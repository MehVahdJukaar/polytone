package net.mehvahdjukaar.polytone.content.particle.custom;

import net.mehvahdjukaar.polytone.common.struc.AssetsFiles;
import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.mehvahdjukaar.codecui.SchemaCodec;
import net.mehvahdjukaar.codecui.SchemaCodecs;
import net.mehvahdjukaar.polytone.PlatStuff;
import net.mehvahdjukaar.polytone.Polytone;
import net.mehvahdjukaar.polytone.common.reloader.ContentManager;
import net.mehvahdjukaar.polytone.common.struc.MapRegistry;
import net.mehvahdjukaar.polytone.content.particle.ParticleParticleEmitter;
import net.mehvahdjukaar.polytone.content.particle.gpu.GpuParticleRenderer;
import net.mehvahdjukaar.polytone.content.particle.gpu.GpuParticleType;
import net.mehvahdjukaar.polytone.content.particle.gpu.GpuParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.level.Level;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

public class CustomParticlesManager extends ContentManager<ICustomParticleFactory> {

    public final MapRegistry<ICustomParticleFactory> customParticleFactories = new MapRegistry<>("Custom Particles");
    private final Map<ParticleType<?>, ParticleProvider<?>> overwrittenVanillaProviders = new HashMap<>();
    public final GpuParticles gpuParticles = new GpuParticles();
    private final Map<CustomParticleType, ExclusionGrid> exclusionGrids = new IdentityHashMap<>();

    // labeled() only adds the editor labels, the wire codec does its own dispatch
    public static final SchemaCodec<ICustomParticleFactory> CUSTOM_OR_SEMI_CUSTOM_CODEC = SchemaCodecs.labeled(
            CustomParticleFactoryCodec.INSTANCE,
            SchemaCodecs.alt("semi_custom", SemiCustomParticleType.CODEC),
            SchemaCodecs.alt("custom", CustomParticleType.CODEC),
            SchemaCodecs.alt("gpu", GpuParticleType.CODEC));

    public CustomParticlesManager() {
        super(Spec.of("Custom particle", () -> CUSTOM_OR_SEMI_CUSTOM_CODEC)
                .wikiPage("Custom-Particle-Types")
                .folders("custom_particles"));
    }


    public ExclusionGrid exclusionGrid(CustomParticleType type) {
        return exclusionGrids.computeIfAbsent(type, ExclusionGrid::new);
    }

    public void clearExclusionGrids() {
        exclusionGrids.clear();
    }

    //just gathers the custom models if any are there
    @Override
    protected void earlyProcess(ResourceManager resourceManager) {
        var jsons = this.getJsonsInDirectories(resourceManager);
        for (var j : jsons.entrySet()) {
            JsonElement json = j.getValue();
            ResourceLocation id = j.getKey();
            var model = CustomParticleType.CUSTOM_MODEL_ONLY_CODEC.decode(JsonOps.INSTANCE, json)
                    .getOrThrow(errorMsg -> new IllegalStateException("Could not decode Custom Particle with json id " + id + "\n error: " + errorMsg))
                    .getFirst();
            if (model.orElse(null) instanceof BakedParticleModel baked) {
                Polytone.addCustomModel(baked.getModelLocation());
            }
        }
    }

    @Override
    protected void resetWithLevel(boolean isLogOff) {
        for (var id : customParticleFactories.orderedKeys()) {
            ICustomParticleFactory p = customParticleFactories.getValue(id);
            if (p instanceof CustomParticleType cp) {
                cp.setUnregistered();
            }
            PlatStuff.unregisterParticleProvider(id);
            PlatStuff.unregisterDynamic(BuiltInRegistries.PARTICLE_TYPE, id);
        }
        customParticleFactories.clear();
        gpuParticles.retireAll();
        for (var v : overwrittenVanillaProviders.entrySet()) {
            PlatStuff.setParticleProvider(v.getKey(), v.getValue());
        }
        overwrittenVanillaProviders.clear();
    }

    // not ideal. early process or something
    public void addSpriteSets(ResourceManager resourceManager) {
        ParticleEngine engine = Minecraft.getInstance().particleEngine;
        try {
            var jsons = this.getJsonsInDirectories(resourceManager);
            for (ResourceLocation v : jsons.keySet()) {
                //just add missing ones; never remove them as it could crash with already spawned particles
                engine.spriteSets.computeIfAbsent(v, a -> new ParticleEngine.MutableSpriteSet());
            }
        } catch (Exception e) {
            Polytone.LOGGER.error("Error adding custom particle sprite sets from resource packs", e);
        }
    }

    @Override
    protected void applyWithLevel(RegistryAccess access, boolean isLogIn) {

    }

    @Override
    protected void parseWithLevel(AssetsFiles resources, RegistryOps<JsonElement> ops,
                                  RegistryAccess access) {
        var jsons = resources.jsons();
        ParticleEngine particleEngine = Minecraft.getInstance().particleEngine;

        Set<CustomParticleType> customTypes = new HashSet<>();

        for (var j : parseEnabledJsons(jsons, ops)) {
            var factory = j.getValue();
            ResourceLocation id = j.getKey();

            if (factory instanceof CustomParticleType c) {
                customTypes.add(c);
                c.debugId = id;
            } else if (factory instanceof GpuParticleRenderer g) {
                g.setId(id);
                gpuParticles.add(g);
            }

            factory.setSpriteSet(particleEngine.spriteSets.get(id));

            ParticleType<?> oldType = BuiltInRegistries.PARTICLE_TYPE.get(id);
            if (oldType != null) {
                var oldFactory = PlatStuff.getParticleProvider(oldType);
                //override vanilla particle
                try {
                    particleEngine.register(oldType, new OverridingParticleFactory<>(factory));
                    overwrittenVanillaProviders.put(oldType, oldFactory);
                } catch (Exception e) {
                    Polytone.LOGGER.error("Can't override existing particle with ID {}. Particle type not supported", id, e);
                }
            } else {
                ParticleType<ParticleOptions> type = PlatStuff.makeParticleType(factory.forceSpawns());
                PlatStuff.registerDynamic(BuiltInRegistries.PARTICLE_TYPE, id, type);
                particleEngine.register(type, factory);
                customParticleFactories.register(id, factory);
            }
        }

        logBatch("Registered custom particles: ",
                customParticleFactories.keySet());
        logBatch("Overridden vanilla particles: ",
                overwrittenVanillaProviders.keySet()
                        .stream().map(BuiltInRegistries.PARTICLE_TYPE::getKey).toList());

        //initialize recursive stuff
        for (var c : customTypes) {
            if (c.lazyEmitters != null) {
                for (var d : c.lazyEmitters) {
                    c.particleEmitters.add(runCodec(ops, d));
                }
                c.lazyEmitters = null;
            }
        }
    }

    private static <T> void logBatch(String prefix, Iterable<T> entries) {
        StringBuilder sb = new StringBuilder(prefix);
        boolean first = true;

        for (T entry : entries) {
            if (entry == null) continue;

            if (!first) sb.append(", ");
            sb.append(entry);
            first = false;
        }

        if (!first) { // at least one entry was appended
           Polytone.LOGGER.info(sb.toString());
        }
    }

    private static <T> ParticleParticleEmitter runCodec(DynamicOps o, Dynamic<T> dynamic) {
        DynamicOps<T> ops = (DynamicOps<T>) o;
        return ParticleParticleEmitter.CODEC.decode(ops, dynamic.getValue()).getOrThrow().getFirst();
    }

    public Codec<ICustomParticleFactory> byNameCodec() {
        return customParticleFactories;
    }

    public boolean isDynamicParticle(ResourceLocation entryId) {
        return customParticleFactories.containsKey(entryId);
    }

    @Nullable
    public ResourceLocation getId(CustomParticleType customParticleType) {
        return customParticleFactories.getKey(customParticleType);
    }

    public void spawnInWorld(ParticleOptions options, Level level, double x, double y, double z,
                             double dx, double dy, double dz) {
        PolytoneAsyncParticleHandler.deferToMain(() -> level.addParticle(options, x, y, z, dx, dy, dz));
    }

    @Nullable
    public Particle makeParticle(ParticleOptions options, double x, double y, double z,
                                 double dx, double dy, double dz) {
        // makeParticle is widened via the access widener (createParticle = makeParticle + add).
        return Minecraft.getInstance().particleEngine.makeParticle(options, x, y, z, dx, dy, dz);
    }

    // detached from the live engine; custom types skip collision, async and exclusion radius handling
    @Nullable
    public Particle createPreviewParticle(ParticleOptions options, ClientLevel level,
                                          double x, double y, double z, double dx, double dy, double dz) {
        ResourceLocation id = BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType());
        if (id != null && customParticleFactories.getValue(id) instanceof CustomParticleType ct
                && ct.getSpriteSet() != null) {
            CustomParticleInstance child = ct.createPreviewInstance(level, x, y, z, null);
            child.xd = dx;
            child.yd = dy;
            child.zd = dz;
            if (options instanceof ExtraDataParticleOptions ep) ep.apply(child);
            return child;
        }
        return makeParticle(options, x, y, z, dx, dy, dz);
    }
}
