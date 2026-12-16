package net.mehvahdjukaar.polytone.common;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.mehvahdjukaar.codecui.Schema;
import net.mehvahdjukaar.codecui.SchemaCodec;
import net.mehvahdjukaar.polytone.mixins.accessor.BiomeAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.awt.Color;
import java.util.Locale;

//ML class
public class ColorUtils {

    public static final SchemaCodec<Integer> CODEC = SchemaCodec.of(
            Codec.either(Codec.INT,
                    Codec.STRING.flatXmap(ColorUtils::isValidStringOrError, s -> isValidStringOrError(s)
                            .map(ColorUtils::formatString))).xmap(
                    either -> either.map(integer -> integer, s -> Integer.parseUnsignedInt(s, 16)),
                    integer -> Either.right("#" + String.format("%08X", integer))
            ),
            new Schema.Color(true, true));

    private static String formatString(String s){
        return "#"+ s.toUpperCase(Locale.ROOT);
    }

    public static DataResult<String> isValidStringOrError(String s) {
        String st = s;
        if (s.startsWith("0x")) {
            st = s.substring(2);
        } else if (s.startsWith("#")) {
            st = s.substring(1);
        }

        // Enforce the maximum length of eight characters (including prefix)
        if (st.length() > 8) {
            return DataResult.error(()-> "Invalid color format. Hex value must have up to 8 characters.");
        }

        try {
            int parsedValue = Integer.parseUnsignedInt(st, 16);
            return DataResult.success(st);
        } catch (NumberFormatException e) {
            return DataResult.error(()-> "Invalid color format. Must be in hex format (0xff00ff00, #ff00ff00, ff00ff00) or integer value");
        }
    }

    public static boolean isValidString(String s) {
        return isValidStringOrError(s).result().isPresent();
    }

    public static int parseHex(String s) {
        return Integer.parseUnsignedInt(isValidStringOrError(s).getOrThrow(), 16);
    }

    public static String toHexString(int color, boolean hasAlpha) {
        return hasAlpha
                ? "#" + String.format("%08X", color)
                : "#" + String.format("%06X", color & 0xFFFFFF);
    }

    //0 to 1
    public static double luminance(int r, int g, int b) {
        return (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255d;
    }

    public static double chroma(int r, int g, int b) {
        return (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b))) / 255d;
    }

    //NativeImage pixels are abgr
    public static int abgrToArgb(int abgr) {
        return FastColor.ARGB32.color(FastColor.ABGR32.alpha(abgr), FastColor.ABGR32.red(abgr),
                FastColor.ABGR32.green(abgr), FastColor.ABGR32.blue(abgr));
    }

    //drops alpha
    public static int scaleRgb(int rgb, float scale) {
        int r = Mth.clamp((int) (((rgb >> 16) & 0xFF) * scale), 0, 255);
        int g = Mth.clamp((int) (((rgb >> 8) & 0xFF) * scale), 0, 255);
        int b = Mth.clamp((int) ((rgb & 0xFF) * scale), 0, 255);
        return r << 16 | g << 8 | b;
    }

    //full brightness and more saturation. boosts pastels a lot, grays stay gray
    public static int makeVibrant(int rgb) {
        float[] hsv = argbToHsv(rgb);
        float grayness = 1 - hsv[1];
        float saturation = 1 - grayness * grayness;

        return Color.HSBtoRGB(hsv[0], saturation, 1) & 0xFFFFFF;
    }

    public static float[] argbToHsv(int argb) {
        return Color.RGBtoHSB((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, null);
    }


    public static int pack(float... components) {
        int n = (int) (components[0] * 255.0F) << 16;
        int o = (int) (components[1] * 255.0F) << 8;
        int p = (int) (components[2] * 255.0F);
        return (n & 0xFF0000) | (o & 0xFF00) | (p & 0xFF);
    }

    public static float[] unpack(int value) {
        int n = (value & 16711680) >> 16;
        int o = (value & '\uff00') >> 8;
        int p = (value & 255);
        return new float[]{n / 255.0F, o / 255.0F, p / 255.0F};
    }

    public static float[] unpackWithAlpha(int value, float fallbackAlpha) {
        int alpha = value >>> 24;
        return new float[]{((value >> 16) & 255) / 255.0F, ((value >> 8) & 255) / 255.0F, (value & 255) / 255.0F,
                alpha == 0 ? fallbackAlpha : alpha / 255.0F};
    }


    public static Biome.ClimateSettings getClimateSettings(Level level, BlockPos pos){
        return getClimateSettings(level.getBiome(pos).value());
    }
    public static Biome.ClimateSettings getClimateSettings(Biome biome){
        return ((BiomeAccessor) (Object)biome).getClimateSettings();
    }


}
