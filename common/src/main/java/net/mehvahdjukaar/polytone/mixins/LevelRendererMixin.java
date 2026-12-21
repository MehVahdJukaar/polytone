package net.mehvahdjukaar.polytone.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.mehvahdjukaar.polytone.Polytone;
import net.mehvahdjukaar.polytone.common.ColorUtils;
import net.mehvahdjukaar.polytone.content.particle.custom.ParticleLightCache;
import net.mehvahdjukaar.polytone.content.shaders.LevelRenderPassTracker;
import net.mehvahdjukaar.polytone.content.particle.custom.PolytoneAsyncParticleHandler;
import net.mehvahdjukaar.polytone.content.shaders.PolytoneRenderHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LevelRenderer.class, priority = 1300)
public class LevelRendererMixin {

    @Shadow
    @Nullable
    private ClientLevel level;

    @ModifyExpressionValue(method = "renderClouds",
            require = 0,
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;getCloudHeight()F"))
    private float polytone$modifyCloudHeight(float original) {
        Float f = Polytone.DIMENSION_MODIFIERS.modifyCloudHeight(this.level);
        return f != null ? f : original;
    }

    @WrapOperation(method = "renderSnowAndRain", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/Biome;hasPrecipitation()Z"))
    private boolean polytone$noRain(Biome biome, Operation<Boolean> original) {
        return Polytone.BIOME_MODIFIERS.hasPrecipitation(biome, original.call(biome));
    }

    @WrapOperation(method = {"renderSnowAndRain", "tickRain"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private Biome.Precipitation polytone$noRain2(Biome biome, BlockPos pos, Operation<Biome.Precipitation> original) {
        return Polytone.BIOME_MODIFIERS.getPrecipitationAt(biome, pos, original.call(biome, pos));
    }

    @WrapOperation(method = "renderHitOutline",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;renderShape(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/shapes/VoxelShape;DDDFFFF)V"))
    private void polytone$changeOutlineColor(PoseStack poseStack, VertexConsumer consumer, VoxelShape shape,
                                             double x, double y, double z, float r, float g, float b, float a,
                                             Operation<Void> original) {
        Integer c = Polytone.COLORS.getBlockOutlineColor();
        if (c == null) {
            original.call(poseStack, consumer, shape, x, y, z, r, g, b, a);
            return;
        }
        float[] col = ColorUtils.unpackWithAlpha(c, a);
        original.call(poseStack, consumer, shape, x, y, z, col[0], col[1], col[2], col[3]);
    }

    @Inject(method = "renderSky", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;blendFuncSeparate(Lcom/mojang/blaze3d/platform/GlStateManager$SourceFactor;Lcom/mojang/blaze3d/platform/GlStateManager$DestFactor;Lcom/mojang/blaze3d/platform/GlStateManager$SourceFactor;Lcom/mojang/blaze3d/platform/GlStateManager$DestFactor;)V"))
    private void polytone$translucentSunAndMoon(CallbackInfo ci) {
        if (Polytone.DIMENSION_MODIFIERS.hasTranslucentSunAndMoon(this.level)) RenderSystem.defaultBlendFunc();
    }

    //fake sky render distance can be past the real far plane, which clips the sky disc (512 out). sky fog reads the unscaled positions so here we shrink it to look identical
    @ModifyArg(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;mulPose(Lorg/joml/Matrix4f;)V"))
    private Matrix4f polytone$hackfitSkyInFarPlane(Matrix4f frustumMatrix) {
        if (Polytone.COLORS.getSkyRenderDistance() == null){
            return frustumMatrix;
        }
        float scale = Minecraft.getInstance().gameRenderer.getDepthFar() / 520f;
        return scale < 1 ? new Matrix4f(frustumMatrix).scale(scale) : frustumMatrix;
    }

    @Inject(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getStarBrightness(F)F"))
    private void polytone$restoreStarBlending(CallbackInfo ci) {
        if (Polytone.DIMENSION_MODIFIERS.hasTranslucentSunAndMoon(this.level)) {
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        }
    }

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void polytone$trackLevelRenderPass(DeltaTracker deltaTracker, boolean renderBlockOutline,
                                               Camera camera, GameRenderer gameRenderer,
                                               LightTexture lightTexture,
                                               Matrix4f frustumMatrix, Matrix4f projectionMatrix,
                                               CallbackInfo ci) {
        LevelRenderPassTracker.push(camera);
    }

    //before GameRenderer clears depth for first-person hand rendering
    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void polytone$captureLevelDepth(DeltaTracker deltaTracker, boolean renderBlockOutline,
                                            Camera camera, GameRenderer gameRenderer,
                                            LightTexture lightTexture,
                                            Matrix4f frustumMatrix, Matrix4f projectionMatrix,
                                            CallbackInfo ci) {
        Polytone.CUSTOM_PARTICLES.gpuParticles.render(camera, gameRenderer, lightTexture, frustumMatrix, projectionMatrix,
                deltaTracker.getGameTimeDeltaPartialTick(false));
        if (!LevelRenderPassTracker.popAndWasMain()) return;

        Polytone.POST_CHAINS.captureLevelDepthSnapshot();
        PolytoneRenderHooks.afterLevelRender(camera, frustumMatrix, projectionMatrix);
    }

    // Join the async particle tick batch
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void polytone$joinAsyncParticles(DeltaTracker deltaTracker, boolean renderBlockOutline,
                                             Camera camera, GameRenderer gameRenderer,
                                             LightTexture lightTexture,
                                             Matrix4f frustumMatrix, Matrix4f projectionMatrix,
                                             CallbackInfo ci) {
        PolytoneAsyncParticleHandler.awaitTicks();
    }

    @ModifyExpressionValue(method = "drawStars", at = @At(value = "CONSTANT", args = "intValue=1500"))
    private int polytone$modifyStarCount(int original) {
        return Polytone.COLORS.getStarCount(original);
    }



    @ModifyVariable(method = "drawStars", at = @At("STORE"), ordinal = 4)
    private float polytone$modifyStarSize(float original) {
        return Polytone.COLORS.getStarSize(original);
    }

    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
    private void polytone$invalidateParticleLight(int x, int y, int z, boolean important, CallbackInfo ci) {
        //rebuild light cache
        ParticleLightCache.markSectionDirty(x, y, z);
    }

    //TODO: add
    /*
    @ModifyArg(method = "renderLevel",
            at = @At(value = "INVOKE",
                    ordinal = 0,
                    target = "Lnet/minecraft/client/renderer/FogRenderer;setupFog(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/FogRenderer$FogMode;Lorg/joml/Vector4f;FZF)Lnet/minecraft/client/renderer/FogParameters;"))
    private Vector4f polytone$modifyTerrainFogColor(Vector4f original, @Local(argsOnly = true) Camera camera,
                                                    @Local(ordinal = 1) float partialTicks,
                                                    @Local(argsOnly = true) GameRenderer gameRenderer) {

        return Polytone.DIMENSION_MODIFIERS.modifyTerrainFogColor(original, this.level,
                camera, partialTicks, gameRenderer, this.minecraft);
    }*/
}
