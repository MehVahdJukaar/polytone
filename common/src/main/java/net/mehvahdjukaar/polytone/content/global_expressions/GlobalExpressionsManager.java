package net.mehvahdjukaar.polytone.content.global_expressions;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import net.mehvahdjukaar.polytone.Polytone;
import net.mehvahdjukaar.polytone.common.Parsed;
import net.mehvahdjukaar.polytone.common.reloader.ContentManager;
import net.mehvahdjukaar.polytone.common.struc.AssetsFiles;
import net.mehvahdjukaar.polytone.common.struc.MapRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleSupplier;

public class GlobalExpressionsManager extends ContentManager<GlobalExpression> {

    private static final Codec<Double> DEFAULT_VALUE_CODEC = Codec.DOUBLE.fieldOf("default_value").codec();

    private final MapRegistry<GlobalExpression> expressions = new MapRegistry<>("Global Expressions");
    private final Map<String, Slot> values = new ConcurrentHashMap<>();

    public static final class Slot implements DoubleSupplier {
        private volatile double value;

        Slot(double value) {
            this.value = value;
        }

        @Override
        public double getAsDouble() {
            return value;
        }
    }

    public GlobalExpressionsManager() {
        super(Spec.of("Global expression", () -> GlobalExpression.CODEC)
                .wikiPage("Scripting-Expressions")
                .folders("global_expressions"));
    }

    @Override
    protected void parseWithLevel(AssetsFiles resources, RegistryOps<JsonElement> ops, HolderLookup.Provider access) {
        var jsons = resources.jsons();
        for (var j : jsons.entrySet()) {
            Identifier id = j.getKey();
            try {
                GlobalExpression exp = Parsed.parseOptional(GlobalExpression.CODEC, j.getValue(), ops, id, "Global Expression").orNull();
                if (exp != null) {
                    expressions.register(id.toString(), exp);
                    values.put(id.toDebugFileName(), new Slot(exp.defaultValue()));
                }
            } catch (Exception e) {
                String s = "Skipped broken global expression " + id;
                Polytone.logException(e, s);
                Polytone.LOGGER.error(s, e);
                //keeps the name or every script that uses it fails too
                values.put(id.toDebugFileName(), new Slot(DEFAULT_VALUE_CODEC.parse(ops, j.getValue()).result().orElse(0d)));
            }
        }
    }

    @Override
    protected void applyWithLevel(HolderLookup.Provider access, boolean isLogIn) {

    }

    @Override
    protected void resetWithLevel(boolean logOff) {
        expressions.clear();
        values.clear();
    }

    public void tick(Level level) {
        long time = level.getGameTime();
        for (var e : expressions.getEntries()) {
            GlobalExpression exp = e.getValue();
            if (time % exp.updateInterval() == 0) {
                Slot slot = values.get(e.getKey().toDebugFileName());
                if (slot != null) slot.value = exp.exp().evaluate();
            }
        }
    }

    public double getValue(String key) {
        Slot slot = values.get(key);
        return slot == null ? 0 : slot.value;
    }

    public Map<String, Slot> slots() {
        return values;
    }
}
