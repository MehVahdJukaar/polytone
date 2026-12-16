package net.mehvahdjukaar.polytone.mixins;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.mehvahdjukaar.polytone.Polytone;
import net.mehvahdjukaar.polytone.content.particle.custom.PolytoneAsyncParticles;
import net.mehvahdjukaar.polytone.PolytoneRenderTypes;
import net.mehvahdjukaar.polytone.content.block.TickSource;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;



@Mixin(ParticleEngine.class)
public abstract class ParticleEngineMixin {

    @Shadow
    protected ClientLevel level;

    @ModifyReturnValue(method = "makeParticle", at = @At("RETURN"))
    public @Nullable <T extends ParticleOptions> Particle polytone$applyModifiers(@Nullable Particle original,
                                                                                  @Local(argsOnly = true) T particleData) {
        if (original != null) {
            Polytone.PARTICLE_MODIFIERS.maybeModify(particleData, this.level, original);
            Polytone.COLORED_LIGHTS.onParticleCreated(particleData.getType(), original);
        }
        return original;
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void polytone$joinBeforeTick(CallbackInfo ci) {
        PolytoneAsyncParticles.awaitTicks();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void polytone$afterTick(CallbackInfo ci) {
        Polytone.CUSTOM_PARTICLES.clearExclusionGrids();
        if (Polytone.CONFIGS.particlesOffThread.get()) {
            PolytoneAsyncParticles.dispatch();
        }
    }

    @Inject(method = "extract", at = @At("HEAD"))
    private void polytone$joinBeforeExtract(CallbackInfo ci) {
        PolytoneAsyncParticles.awaitTicks();
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void polytone$joinBeforeLevelChange(CallbackInfo ci) {
        PolytoneAsyncParticles.awaitTicks();
        Polytone.COLORED_LIGHTS.onParticlesCleared();
        Polytone.CUSTOM_PARTICLES.clearExclusionGrids();
    }

    @Inject(method = "clearParticles", at = @At("HEAD"))
    private void polytone$joinBeforeClear(CallbackInfo ci) {
        PolytoneAsyncParticles.awaitTicks();
        Polytone.COLORED_LIGHTS.onParticlesCleared();
        Polytone.CUSTOM_PARTICLES.clearExclusionGrids();
    }

}
