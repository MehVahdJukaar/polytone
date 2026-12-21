package net.mehvahdjukaar.polytone.content.biome;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.mehvahdjukaar.codecui.SchemaCodecs;
import net.mehvahdjukaar.polytone.PlatStuff;
import net.mehvahdjukaar.polytone.Polytone;
import net.mehvahdjukaar.polytone.common.expressions.impl.IBlockExp;
import net.mehvahdjukaar.polytone.common.ClientFrameTicker;
import net.mehvahdjukaar.polytone.common.ColorUtils;
import net.mehvahdjukaar.polytone.common.Targets;
import net.mehvahdjukaar.polytone.common.Weather;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Optional;

public record BiomeEffectModifier(Optional<Integer> fogColor, Optional<Integer> waterColor,
                                  Optional<Integer> waterFogColor, Optional<Integer> skyColor,
                                  Optional<Integer> foliageColorOverride, Optional<Integer> grassColorOverride,
                                  Optional<BiomeSpecialEffects.GrassColorModifier> grassColorModifier,
                                  Optional<AmbientParticleSettings> ambientParticleSettings,
                                  Optional<Holder<SoundEvent>> ambientLoopSoundEvent,
                                  Optional<AmbientMoodSettings> ambientMoodSettings,
                                  Optional<AmbientAdditionsSettings> ambientAdditionsSettings,
                                  Optional<Music> backgroundMusic,
                                  Optional<FogParam> fogStart, Optional<FogParam> fogEnd,
                                  Optional<Boolean> hasPrecipitation,
                                  Targets targets) {

    //0 means off, do nothing
    private static final Codec<Optional<Integer>> CONFIG_COLOR = ResourceLocation.CODEC.fieldOf("config").codec().flatXmap(
            id -> Polytone.CONFIGS.getValue(id) instanceof Integer c
                    ? DataResult.success(c == 0 ? Optional.empty() : Optional.of(c))
                    : DataResult.error(() -> "Config " + id + " is not a color config"),
            o -> DataResult.error(() -> "Can't encode a config color"));

    private static final Codec<Optional<Integer>> COLOR_OR_CONFIG = SchemaCodecs.withAlternative(
            SchemaCodecs.alt("color", ColorUtils.CODEC.xmap(Optional::of, o -> o.orElse(0))),
            SchemaCodecs.alt("config", CONFIG_COLOR));

    private static MapCodec<Optional<Integer>> colorField(String name) {
        return COLOR_OR_CONFIG.optionalFieldOf(name).xmap(o -> o.flatMap(c -> c), o -> o.map(Optional::of));
    }

    public static final Codec<BiomeEffectModifier> CODEC = RecordCodecBuilder.create((instance) -> instance.group(
            colorField("fog_color").forGetter(BiomeEffectModifier::fogColor),
            colorField("water_color").forGetter(BiomeEffectModifier::waterColor),
            colorField("water_fog_color").forGetter(BiomeEffectModifier::waterFogColor),
            colorField("sky_color").forGetter(BiomeEffectModifier::skyColor),
            colorField("foliage_color").forGetter(BiomeEffectModifier::foliageColorOverride),
            colorField("grass_color").forGetter(BiomeEffectModifier::grassColorOverride),
            BiomeSpecialEffects.GrassColorModifier.CODEC.optionalFieldOf("grass_color_modifier").forGetter(BiomeEffectModifier::grassColorModifier),
            AmbientParticleSettings.CODEC.optionalFieldOf("particle").forGetter(BiomeEffectModifier::ambientParticleSettings),
            SoundEvent.CODEC.optionalFieldOf("ambient_sound").forGetter(BiomeEffectModifier::ambientLoopSoundEvent),
            AmbientMoodSettings.CODEC.optionalFieldOf("mood_sound").forGetter(BiomeEffectModifier::ambientMoodSettings),
            AmbientAdditionsSettings.CODEC.optionalFieldOf("additions_sound").forGetter(BiomeEffectModifier::ambientAdditionsSettings),
            Music.CODEC.optionalFieldOf("music").forGetter(BiomeEffectModifier::backgroundMusic),
            SchemaCodecs.optionalAlias(FogParam.CODEC, "fog_fade", "fog_start").forGetter(BiomeEffectModifier::fogStart),
            SchemaCodecs.optionalAlias(FogParam.CODEC, "fog_radius", "fog_end").forGetter(BiomeEffectModifier::fogEnd),
            Codec.BOOL.optionalFieldOf("has_precipitation").forGetter(BiomeEffectModifier::hasPrecipitation),
            Targets.codec(Registries.BIOME).optionalFieldOf("targets", Targets.EMPTY).forGetter(BiomeEffectModifier::targets)
    ).apply(instance, BiomeEffectModifier::new));

    public static BiomeEffectModifier ofWaterColor(int waterColor) {
        return new BiomeEffectModifier(Optional.empty(), Optional.of(waterColor),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Targets.EMPTY);
    }

    // Other has priority
    public BiomeEffectModifier merge(BiomeEffectModifier newMod) {
        return new BiomeEffectModifier(
                newMod.fogColor.isPresent() ? newMod.fogColor() : this.fogColor(),
                newMod.waterColor().isPresent() ? newMod.waterColor() : this.waterColor(),
                newMod.waterFogColor().isPresent() ? newMod.waterFogColor() : this.waterFogColor(),
                newMod.skyColor().isPresent() ? newMod.skyColor() : this.skyColor(),
                newMod.foliageColorOverride().isPresent() ? newMod.foliageColorOverride() : this.foliageColorOverride(),
                newMod.grassColorOverride().isPresent() ? newMod.grassColorOverride() : this.grassColorOverride(),
                newMod.grassColorModifier().isPresent() ? newMod.grassColorModifier() : this.grassColorModifier(),
                newMod.ambientParticleSettings().isPresent() ? newMod.ambientParticleSettings() : this.ambientParticleSettings(),
                newMod.ambientLoopSoundEvent().isPresent() ? newMod.ambientLoopSoundEvent() : this.ambientLoopSoundEvent(),
                newMod.ambientMoodSettings().isPresent() ? newMod.ambientMoodSettings() : this.ambientMoodSettings(),
                newMod.ambientAdditionsSettings().isPresent() ? newMod.ambientAdditionsSettings() : this.ambientAdditionsSettings(),
                newMod.backgroundMusic().isPresent() ? newMod.backgroundMusic() : this.backgroundMusic(),
                newMod.fogStart().isPresent() ? newMod.fogStart() : this.fogStart(),
                newMod.fogEnd().isPresent() ? newMod.fogEnd() : this.fogEnd(),
                newMod.hasPrecipitation().isPresent() ? newMod.hasPrecipitation() : this.hasPrecipitation(),
                this.targets.merge(newMod.targets)
        );
    }

    //Returns vanilla effect that got replaced
    public BiomeSpecialEffects apply(Biome biome) {
        //on forge this will get the modified ones if they exist
        BiomeSpecialEffects effects = biome.getSpecialEffects();
        var builder = getBuilder(effects);

        Optional<Integer> newFoliageColorOverride = effects.getFoliageColorOverride();
        if (foliageColorOverride.isPresent()) {
            newFoliageColorOverride = foliageColorOverride;
        }
        newFoliageColorOverride.ifPresent(builder::foliageColorOverride);

        Optional<Integer> newGrassColorOverride = effects.getGrassColorOverride();
        if (grassColorOverride.isPresent()) {
            newGrassColorOverride = grassColorOverride;
        }
        newGrassColorOverride.ifPresent(builder::grassColorOverride);

        BiomeSpecialEffects.GrassColorModifier newGrassColorModifier = effects.getGrassColorModifier();
        if (grassColorModifier.isPresent()) {
            newGrassColorModifier = grassColorModifier.get();
        }
        builder.grassColorModifier(newGrassColorModifier);


        Optional<AmbientParticleSettings> newParticle = effects.getAmbientParticleSettings();
        if (ambientParticleSettings.isPresent()) {
            newParticle = ambientParticleSettings;
        }
        newParticle.ifPresent(builder::ambientParticle);

        Optional<Holder<SoundEvent>> newAmbientSound = effects.getAmbientLoopSoundEvent();
        if (ambientLoopSoundEvent.isPresent()) {
            newAmbientSound = ambientLoopSoundEvent;
        }
        newAmbientSound.ifPresent(builder::ambientLoopSound);

        Optional<AmbientMoodSettings> newMood = effects.getAmbientMoodSettings();
        if (ambientMoodSettings.isPresent()) {
            newMood = ambientMoodSettings;
        }
        newMood.ifPresent(builder::ambientMoodSound);

        Optional<AmbientAdditionsSettings> newAdditions = effects.getAmbientAdditionsSettings();
        if (ambientAdditionsSettings.isPresent()) {
            newAdditions = ambientAdditionsSettings;
        }
        newAdditions.ifPresent(builder::ambientAdditionsSound);

        Optional<Music> newMusic = effects.getBackgroundMusic();
        if (backgroundMusic.isPresent()) {
            newMusic = backgroundMusic;
        }
        newMusic.ifPresent(builder::backgroundMusic);

        // merged and saved old. now we can apply

        // freaking forge field to methods...
        //biome.specialEffects = builder.build();
        BiomeSpecialEffects copy = copy(effects);
        // applyInplace(biome, builder.build());

        applyEffects(biome, builder.build());
        //return a copy of the old effects
        return copy;
    }

    private BiomeSpecialEffects.Builder getBuilder(BiomeSpecialEffects effects) {
        var builder = new BiomeSpecialEffects.Builder();

        int newFog = effects.getFogColor();
        if (fogColor.isPresent()) {
            newFog = fogColor.get();
        }
        builder.fogColor(newFog);

        int newWaterColor = effects.getWaterColor();
        if (waterColor.isPresent()) {
            newWaterColor = waterColor.get();
        }
        builder.waterColor(newWaterColor);

        int newWaterFogColor = effects.getWaterFogColor();
        if (waterFogColor.isPresent()) {
            newWaterFogColor = waterFogColor.get();
        }
        builder.waterFogColor(newWaterFogColor);


        int newSkyColor = effects.getSkyColor();
        if (skyColor.isPresent()) {
            newSkyColor = skyColor.get();
        }
        builder.skyColor(newSkyColor);
        return builder;
    }

    private BiomeSpecialEffects copy(BiomeSpecialEffects effects) {
        var builder = new BiomeSpecialEffects.Builder();
        builder.fogColor(effects.getFogColor());
        builder.waterColor(effects.getWaterColor());
        builder.waterFogColor(effects.getWaterFogColor());
        builder.skyColor(effects.getSkyColor());
        effects.getFoliageColorOverride().ifPresent(builder::foliageColorOverride);
        effects.getGrassColorOverride().ifPresent(builder::grassColorOverride);
        builder.grassColorModifier(effects.getGrassColorModifier());
        effects.getAmbientParticleSettings().ifPresent(builder::ambientParticle);
        effects.getAmbientLoopSoundEvent().ifPresent(builder::ambientLoopSound);
        effects.getAmbientMoodSettings().ifPresent(builder::ambientMoodSound);
        effects.getAmbientAdditionsSettings().ifPresent(builder::ambientAdditionsSound);
        effects.getBackgroundMusic().ifPresent(builder::backgroundMusic);
        return builder.build();
    }

    public static void applyEffects(Biome biome, BiomeSpecialEffects newEffects) {
        //we cant replace field in biome because forge replaces it
        //we cant replace fields in the effects object becuase embeddium relies on it.
        //applyInplace(biome, modifier);
        //we use reflections on fabric and a special hackery for forge
        PlatStuff.applyBiomeSurgery(biome, newEffects);
    }

    private static void applyInplace(Biome biome, BiomeSpecialEffects newEffects) {
        //we cant replcate biome effects object so we set its fields
        //we cant do this either because embeddium doesnt like it
        var oldEffects = biome.getSpecialEffects();
        oldEffects.fogColor = -1;//newEffects.getFogColor();
        oldEffects.waterColor = newEffects.getWaterColor();
        oldEffects.waterFogColor = newEffects.getWaterFogColor();
        oldEffects.skyColor = -1;//newEffects.getSkyColor();
        oldEffects.foliageColorOverride = newEffects.getFoliageColorOverride();
        oldEffects.grassColorOverride = Optional.of(-1);//newEffects.getGrassColorOverride();
        oldEffects.grassColorModifier = newEffects.getGrassColorModifier();
        oldEffects.ambientParticleSettings = newEffects.getAmbientParticleSettings();
        oldEffects.ambientLoopSoundEvent = newEffects.getAmbientLoopSoundEvent();
        oldEffects.ambientMoodSettings = newEffects.getAmbientMoodSettings();
        oldEffects.ambientAdditionsSettings = newEffects.getAmbientAdditionsSettings();
        oldEffects.backgroundMusic = newEffects.getBackgroundMusic();
    }

    public boolean modifyFogParameter() {
        return fogStart.isPresent() || fogEnd.isPresent();
    }

    public Vec2 modifyFogParameters(Level level) {
        return new Vec2(fogStart.map(f -> f.get(level)).orElse(1f),
                fogEnd.map(f -> f.get(level)).orElse(1f));
    }

    public interface FogParam {
        float get(Level level);

        Codec<FogParam> SIMPLE_CODEC = Codec.FLOAT.xmap(f -> (l) -> f, fogParam -> fogParam.get(null));
        Codec<FogParam> CODEC = Codec.withAlternative(
                Codec.withAlternative(SIMPLE_CODEC,
                        Codec.simpleMap(Weather.CODEC, SIMPLE_CODEC, StringRepresentable.keys(Weather.values()))
                                .xmap(FogMap::new, FogMap::map).codec()
                ),
                IBlockExp.CODEC_LEGACY_RAND_SEEDED.xmap(
                        FogExpression::new,
                        fogMap -> fogMap.map
                )
        );
    }

    public record FogExpression(IBlockExp map) implements FogParam {

        @Override
        public float get(Level level) {
            BlockPos pos = ClientFrameTicker.getCameraPos();
            return (float) map.evaluate(level, Vec3.atLowerCornerOf(pos), Blocks.AIR.defaultBlockState());
        }
    }

    public record FogMap(Map<Weather, FogParam> map) implements FogParam {

        @Override
        public float get(Level level) {
            Weather w = Weather.get(level);
            return map.getOrDefault(w, (l) -> 1).get(level);
        }
    }


}
