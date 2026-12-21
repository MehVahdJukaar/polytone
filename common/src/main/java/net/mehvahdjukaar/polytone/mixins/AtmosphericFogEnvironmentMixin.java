package net.mehvahdjukaar.polytone.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.mehvahdjukaar.polytone.Polytone;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(AtmosphericFogEnvironment.class)
public class AtmosphericFogEnvironmentMixin {

    //we scale the target so vanilla easing smooths biome changes
    @ModifyExpressionValue(method = "updateRainFogState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"))
    private float polytone$scaleRainFog(float original) {
        return original * Polytone.DIMENSION_MODIFIERS.getRainFogStrength();
    }

    @WrapOperation(method = "updateRainFogState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/Biome;hasPrecipitation()Z"))
    private boolean polytone$noRain(Biome biome, Operation<Boolean> original) {
        return Polytone.BIOME_MODIFIERS.hasPrecipitation(biome, original.call(biome));
    }

    @ModifyExpressionValue(method = "getBaseColor", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getRainLevel(F)F"),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;getThunderLevel(F)F")})
    private float polytone$skipWeatherDarken(float original) {
        return Polytone.DIMENSION_MODIFIERS.noWeatherFogDarken() ? 0 : original;
    }

    @ModifyExpressionValue(method = "setupFog", at = @At(value = "CONSTANT", args = "floatValue=96.0F", ordinal = 1))
    private float polytone$bossFogEnd(float original) {
        return Polytone.COLORS.getBossFogDistance(original);
    }

    @ModifyExpressionValue(method = "setupFog", at = @At(value = "CONSTANT", args = "floatValue=10.0F"))
    private float polytone$bossFogStart(float original) {
        return Polytone.COLORS.getBossFogDistance(96) * original / 96;
    }

    @ModifyArg(method = "setupFog", index = 0, at = @At(value = "INVOKE", ordinal = 1, target = "Ljava/lang/Math;min(FF)F"))
    private float polytone$skyRenderDistanceFog(float renderDistance) {
        Integer skyRenderDistance = Polytone.COLORS.getSkyRenderDistance();
        return skyRenderDistance != null ? skyRenderDistance * 16 : renderDistance;
    }
}
