package net.mehvahdjukaar.polytone.content.shaders.post;

import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.mehvahdjukaar.polytone.Polytone;
import net.mehvahdjukaar.polytone.PolytoneRenderTypes;
import net.mehvahdjukaar.polytone.common.reloader.ContentManager;
import net.mehvahdjukaar.polytone.common.struc.AssetsFiles;
import net.mehvahdjukaar.polytone.api.IShaderInputs;
import net.mehvahdjukaar.polytone.api.IShaderInputPatch;
import net.mehvahdjukaar.polytone.content.shaders.PolytoneRenderHooks;
import net.mehvahdjukaar.polytone.content.shaders.ShaderUniformsManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.packs.resources.PreparableReloadListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

public class PostChainsManager extends ContentManager<PostChainActivator> implements IShaderInputPatch {

    private final List<PostChainActivator> activators = new ArrayList<>();
    private final Map<Identifier, List<Map<String, Identifier>>> samplersByPassPipeline = new HashMap<>();

    private TextureTarget worldDepthSnapshot;
    private boolean worldDepthCaptured = false;
    private boolean levelRenderedThisFrame = false;
    //after the hand we are outside the level pass, still world space though
    private boolean processingAfterHand = false;

    public PostChainsManager() {
        super(Spec.of("Post chain", () -> PostChainActivator.CODEC)
                .wikiPage("Shaders")
                .folders("post_chains", "post_shaders"));
    }

    @Override
    protected void prepareSharedState(PreparableReloadListener.SharedState sharedState) {
        //early do this since vanill builds shader before we can do stuff
        for (var json : getJsonsInDirectories(sharedState.resourceManager()).values()) {
            if (json instanceof JsonObject jo) {
                JsonElement expUni = jo.get("expression_uniforms");
                ShaderUniformsManager.registerUniformNames(expUni);
            }
        }
    }

    @Override
    protected void parseWithLevel(AssetsFiles resources, RegistryOps<JsonElement> ops, HolderLookup.Provider access) {
        synchronized (activators) {
            for (var j : parseEnabledJsons(resources.jsons(), ops)) {
                if (j != null) {
                    activators.add(j.getValue());
                }
            }
        }
    }

    @Override
    protected void resetWithLevel(boolean logOff) {
        synchronized (activators) {
            for (var a : activators) a.close();
            activators.clear();
        }
        samplersByPassPipeline.clear();
        PolytoneRenderHooks.invalidateInputPatches();
    }

    public void registerSamplers(Identifier pipelineLocation, Map<String, Identifier> samplers) {
        if (samplers.isEmpty()) return;
        samplersByPassPipeline.computeIfAbsent(pipelineLocation, k -> new ArrayList<>()).add(samplers);
        PolytoneRenderHooks.invalidateInputPatches();
    }

    public void unregisterSamplers(Identifier pipelineLocation, Map<String, Identifier> samplers) {
        List<Map<String, Identifier>> list = samplersByPassPipeline.get(pipelineLocation);
        if (list != null) {
            list.remove(samplers);
            if (list.isEmpty()) samplersByPassPipeline.remove(pipelineLocation);
        }
        PolytoneRenderHooks.invalidateInputPatches();
    }

    @Override
    public List<String> getEnablingUniforms() {
        return List.of();
    }

    @Override
    public boolean appliesToShader(IShaderInputs shader) {
        return samplersByPassPipeline.containsKey(shader.pipeline().getLocation());
    }

    @Override
    public void bindToShader(IShaderInputs shader) {
        List<Map<String, Identifier>> list = samplersByPassPipeline.get(shader.pipeline().getLocation());
        if (list == null) return;
        var textureManager = Minecraft.getInstance().getTextureManager();
        GpuSampler sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR);
        for (Map<String, Identifier> samplers : list) {
            for (var e : samplers.entrySet()) {
                GpuTextureView view = textureManager.getTexture(e.getValue()).getTextureView();
                shader.setSampler(e.getKey(), view, sampler);
            }
        }
    }

    public void onClose() {
        synchronized (activators) {
            for (var a : activators) a.close();
        }
        if (worldDepthSnapshot != null) {
            worldDepthSnapshot.destroyBuffers();
            worldDepthSnapshot = null;
        }
        Polytone.POST_TARGETS.close();
    }

    public void tick() {
        synchronized (activators) {
            for (var a : activators) {
                a.refreshActive();
            }
        }
    }

    private List<PostChain> activeChains() {
        ShaderManager shaderManager = Minecraft.getInstance().getShaderManager();
        List<PostChain> active = new ArrayList<>();
        synchronized (activators) {
            for (var a : activators) {
                PostChain chain = a.getPostChain(shaderManager);
                if (chain != null) active.add(chain);
            }
        }

        return active;
    }

    private boolean anyActiveChainReadsMainDepth() {
        synchronized (activators) {
            for (var a : activators) {
                if (a.readsMainDepth()) return true;
            }
        }
        return false;
    }

    public void addChainsToFrameGraph(int width, int height, LevelTargetBundle targets, FrameGraphBuilder frameGraphBuilder,
                                      GpuBufferSlice fog, CameraRenderState cameraRenderState) {
        Polytone.POST_TARGETS.ensureAllocated(width, height);
        PostChain.TargetBundle bundle = Polytone.POST_TARGETS.wrap(targets, frameGraphBuilder);
        for (PostChain chain : activeChains()) {
            chain.addToFrame(frameGraphBuilder, width, height, bundle);
        }
    }

    public void snapshotWorldDepth(RenderTarget main) {
        levelRenderedThisFrame = true;
        worldDepthCaptured = false;
        if (!anyActiveChainReadsMainDepth()) return;
        ensureSnapshotSized(main);
        worldDepthSnapshot.copyDepthFrom(main);
        worldDepthCaptured = true;
    }

    public void runChainsAfterHand(RenderTarget main, GraphicsResourceAllocator resourceAllocator) {
        if (!levelRenderedThisFrame) return;
        levelRenderedThisFrame = false;

        List<PostChain> active = activeChains();
        if (active.isEmpty()) return;

        if (worldDepthCaptured) combineWorldDepthIntoMain(main);
        worldDepthCaptured = false;
        //not chain.process(): its bundle only holds main, so pack post_targets would be missing
        Polytone.POST_TARGETS.ensureAllocated(main.width, main.height);
        processingAfterHand = true;
        try {
            for (PostChain chain : active) {
                FrameGraphBuilder frameGraph = new FrameGraphBuilder();
                PostChain.TargetBundle mainOnly = PostChain.TargetBundle.of(PostChain.MAIN_TARGET_ID, frameGraph.importExternal("main", main));
                chain.addToFrame(frameGraph, main.width, main.height, Polytone.POST_TARGETS.wrap(mainOnly, frameGraph));
                frameGraph.execute(resourceAllocator);
            }
        } finally {
            processingAfterHand = false;
        }
    }

    public boolean isProcessing() {
        return processingAfterHand;
    }

    private void ensureSnapshotSized(RenderTarget main) {
        //neo stencil sutff
        GpuFormat depthFormat = main.getDepthTexture().getFormat();
        if (worldDepthSnapshot != null && worldDepthSnapshot.getDepthTexture().getFormat() != depthFormat) {
            worldDepthSnapshot.destroyBuffers();
            worldDepthSnapshot = null;
        }


        if (worldDepthSnapshot == null) {
            worldDepthSnapshot = new TextureTarget("Polytone World Depth Snapshot", main.width, main.height,
                    GpuFormat.RGBA8_UNORM, depthFormat);
        } else if (worldDepthSnapshot.width != main.width || worldDepthSnapshot.height != main.height) {
            worldDepthSnapshot.resize(main.width, main.height);
        }
    }

    private void combineWorldDepthIntoMain(RenderTarget main) {
        GpuTextureView worldDepth = worldDepthSnapshot.getDepthTextureView();
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Polytone depth combine",
                main.getColorTextureView(), Optional.empty(),
                main.getDepthTextureView(), OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PolytoneRenderTypes.DEPTH_COMBINE_PIPELINE));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", worldDepth, sampler);
            pass.draw(3, 1, 0, 0);
        }
    }
}
