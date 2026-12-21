package net.mehvahdjukaar.polytone.content.biome;

import net.mehvahdjukaar.polytone.common.struc.AssetsFiles;
import com.google.gson.JsonElement;
import net.mehvahdjukaar.polytone.Polytone;
import net.mehvahdjukaar.polytone.common.ClientFrameTicker;
import net.mehvahdjukaar.polytone.common.reloader.ContentManager;
import net.mehvahdjukaar.polytone.common.Parsed;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.phys.Vec2;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

public class BiomeEffectsManager extends ContentManager<BiomeEffectModifier> {

    private final Map<ResourceLocation, BiomeSpecialEffects> vanillaEffects = new HashMap<>();

    private final Map<ResourceLocation, BiomeEffectModifier> effectsToApply = new HashMap<>();
    private boolean needsDynamicApplication = true;

    public BiomeEffectsManager() {
        super(Spec.of("Biome modifier", () -> BiomeEffectModifier.CODEC)
                .wikiPage("Biome-Effect-Modifiers")
                .folders("biome_modifiers", "biome_effects"));
    }


    private final Map<Biome, BiomeEffectModifier> fogParametersModifiers = new HashMap<>();
    private final Map<Biome, Boolean> precipitationOverrides = new HashMap<>();

    @Override
    public void parseWithLevel(AssetsFiles resources, RegistryOps<JsonElement> ops, RegistryAccess access) {
        var jsons = resources.jsons();
        for (var v : Parsed.batchParseOnlyEnabled(jsons, BiomeEffectModifier.CODEC, ops, "biome modifier")) {
            addEffect(v.getKey(), v.getValue(), access);
        }
    }

    private void addEffect(ResourceLocation pathId, BiomeEffectModifier mod, RegistryAccess access) {
        HolderLookup.RegistryLookup<Biome> registry = access.lookupOrThrow(Registries.BIOME);
        for (var biome : mod.targets().compute(pathId, registry)) {
            effectsToApply.merge(biome.unwrapKey().get().location(), mod, BiomeEffectModifier::merge);
        }
    }

    // we need registry ops here since special effects use registry stuff...
    @Override
    public void applyWithLevel(RegistryAccess registryAccess, boolean isLogIn) {
        if (!isLogIn && !needsDynamicApplication) return;

        needsDynamicApplication = false;
        if (isLogIn) vanillaEffects.clear();


        Registry<Biome> biomeReg = registryAccess.registry(Registries.BIOME).get();

        for (var v : effectsToApply.entrySet()) {

            ResourceLocation biomeId = v.getKey();
            BiomeEffectModifier modifier = v.getValue();
            var biome = biomeReg.getOptional(biomeId);
            if (biome.isPresent()) {
                var old = modifier.apply(biome.get());

                vanillaEffects.put(biomeId, old);

                if (modifier.modifyFogParameter()) {
                    fogParametersModifiers.put(biome.get(), modifier);
                }
                modifier.hasPrecipitation().ifPresent(p -> precipitationOverrides.put(biome.get(), p));
            }
        }
        if (!vanillaEffects.isEmpty())
            Polytone.LOGGER.info("Applied {} Custom Biome Effects Properties", vanillaEffects.size());
        //we don't clear effects to apply because we need to re apply on world reload

    }

    @Override
    public void resetWithLevel(boolean isLogOff) {
        this.needsDynamicApplication = true;
        Level level = Minecraft.getInstance().level;
        if (level != null) {
            Registry<Biome> biomeReg = level.registryAccess().registry(Registries.BIOME).get();
            for (var v : vanillaEffects.entrySet()) {
                var biome = biomeReg.getOptional(v.getKey());
                biome.ifPresent(bio -> BiomeEffectModifier.applyEffects(bio, v.getValue()));
            }
            //reset all
        }
        //if we don't have a level, biomes don't exist anymore, so we don't care

        vanillaEffects.clear();

        //whatever happens, we always clear stuff to apply
        effectsToApply.clear();

        fogParametersModifiers.clear();
        precipitationOverrides.clear();
    }

    public boolean hasPrecipitation(Biome biome, boolean original) {
        return precipitationOverrides.getOrDefault(biome, original);
    }

    public Biome.Precipitation getPrecipitationAt(Biome biome, BlockPos pos, Biome.Precipitation original) {
        Boolean has = precipitationOverrides.get(biome);
        if (has == null) return original;
        if (!has) return Biome.Precipitation.NONE;
        if (original != Biome.Precipitation.NONE) return original;
        //vanilla returns NONE early for biomes without precipitation, redo its temperature check
        return biome.coldEnoughToSnow(pos) ? Biome.Precipitation.SNOW : Biome.Precipitation.RAIN;
    }


    private static float lastFogDistanceMult = 1;
    private static float lastFogEndMult = 1;

    @Nullable
    public Vec2 modifyFogParameters(float originalNearPlane, float originalFarPlane) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) return null;

        //dont modify if a mob effect that modifies fog is active
        if (FogRenderer.getPriorityFogFunction(player, mc.getTimer().getGameTimeDeltaPartialTick(false))
                != null) return null;

        Level level = player.level();

        Holder<Biome> biome = level.getBiome(player.blockPosition());
        var fogMod = fogParametersModifiers.get(biome.value());
        Vec2 fogScalars = null;
        if (fogMod != null) {
            fogScalars = fogMod.modifyFogParameters(level);
        }

        if (fogScalars == null && (Mth.abs(lastFogDistanceMult - 1) > 0.02f || Mth.abs(lastFogEndMult - 1) > 0.02f)) {
            fogScalars = new Vec2(1, 1);
        }
        if (fogScalars != null) {
            float deltaTime = ClientFrameTicker.getDeltaTime();
            float interpolationFactor = deltaTime * 0.1f;

            // Interpolate towards the fogScalars values
            lastFogDistanceMult = Mth.lerp(interpolationFactor, lastFogDistanceMult, fogScalars.x);
            lastFogEndMult = Mth.lerp(interpolationFactor, lastFogEndMult, fogScalars.y);
            //fogEvent.scaleNearPlaneDistance(1);
            float distance = originalFarPlane - originalNearPlane;

            return new Vec2((originalFarPlane - distance * lastFogDistanceMult) * lastFogEndMult, originalFarPlane * lastFogEndMult);
        }

        return null;
    }
}
