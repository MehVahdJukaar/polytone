package net.mehvahdjukaar.polytone.content.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.mehvahdjukaar.polytone.Polytone;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;

import java.util.concurrent.atomic.AtomicReference;

public class OptionHolder<T> {
    public final OptionInstance<T> option;
    public final Identifier fileId;
    private final AtomicReference<T> lastSavedValue;

    OptionHolder(OptionInstance<T> option, Identifier registryID, AtomicReference<T> updated) {
        this.option = option;
        this.fileId = registryID;
        this.lastSavedValue = updated;
    }

    public T get() {
        return option.get();
    }

    public void saveToJson(JsonObject target) {
        JsonElement je = option.codec().encodeStart(JsonOps.INSTANCE, option.get())
                .getOrThrow();
        target.add(fileId.toString(), je);

        lastSavedValue.set(option.get());
    }

    public void loadFromJson(JsonObject json) {
        JsonElement element = json.get(fileId.toString());
        if (element == null) return;
        DataResult<T> result = option.codec().parse(JsonOps.INSTANCE, element);

        if (result.isSuccess()) {
            T loaded = result.getOrThrow();
            boolean notAllowed = option.values() instanceof PolyConfig<T> c && c.validateValue(loaded).isEmpty();
            if (notAllowed) Polytone.LOGGER.warn("Config option {} has value {} which is not available, using default", fileId, loaded);
            //neo builds mods before Minecraft exists... and set() uses mc
            else if (Minecraft.getInstance() == null) option.value = loaded;
            else option.set(loaded);
        } else {
            Polytone.LOGGER.error("Failed to load config option {}: {}", fileId, result.error().get().message());
        }

        lastSavedValue.set(option.get());
    }

    public boolean hasUnsavedChanges() {
        return !option.get().equals(lastSavedValue.get());
    }

    public static <T> OptionHolder<T> create(PolyConfig<T> config, Identifier id) {
        AtomicReference<T> lastKnownValue = new AtomicReference<>(config.getDefaultValue());

        OptionInstance.CaptionBasedToString<T> toStr = (name, value) -> {
            MutableComponent valueName;
            String valueKey = value instanceof StringRepresentable sr ? sr.getSerializedName() : String.valueOf(value);
            String perValueKey = id.toLanguageKey("config") + "." + valueKey;
            if (Language.getInstance().has(perValueKey)) {
                valueName = Component.translatable(perValueKey);
            } else if (config.getValueTranslationKey().isPresent()) {
                valueName = Component.translatable(config.getValueTranslationKey().get(), value);
            } else {
                valueName = config.formatValue(value);
            }
            if (!lastKnownValue.get().equals(value)) valueName.withStyle(ChatFormatting.AQUA);
            return Options.genericValueLabel(name, valueName);
        };

        MutableComponent tooltip = Component.translatable(id.toLanguageKey("config", "tooltip"));

        boolean customRendered = !config.getTooltipImages().isEmpty()
                || config.getPerformanceImpact().isPresent();
        OptionInstance.TooltipSupplier<T> tooltipSupplier = customRendered
                ? OptionInstance.noTooltip()
                : OptionInstance.cachedConstantTooltip(tooltip);

        var opt = new OptionInstance<>(id.toLanguageKey("config"),
                tooltipSupplier,
                toStr, config,
                config.codec(), config.getDefaultValue(),
                (v) -> ConfigScreen.onOptionValueChanged()
        );
        return new OptionHolder<>(opt, id, lastKnownValue);
    }

    public void undoChanges() {
        option.set(lastSavedValue.get());
    }

    public void resetToDefault() {
        if (option.values() instanceof PolyConfig<T> c) {
            option.set(c.getDefaultValue());
        }
    }
}
