package io.github.shadowpause;

import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.option.ControlValueFormatter;
import net.caffeinemc.mods.sodium.api.config.option.Range;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.OptionBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Adds the settings to the video settings of Sodium. */
public final class SettingsPage implements ConfigEntryPoint {
    private static final String ID = "shadowpause";

    @Override
    public void registerConfigLate(ConfigBuilder builder) {
        Settings settings = ShadowPause.SETTINGS;
        settings.refresh(System.nanoTime());
        builder.registerOwnModOptions().addPage(builder.createOptionPage()
            .setName(Component.translatable("shadowpause.page"))
            .addOptionGroup(builder.createOptionGroup()
                .addOption(flag(builder, "enabled", true, value -> settings.enabled = value, () -> settings.enabled))
                .addOption(number(builder, "start", 10, 0, 200, 5, value -> settings.start = value, () -> settings.start,
                    Settings::decimal))
                .addOption(number(builder, "factor", 300, 100, 300, 5, value -> settings.factor = value,
                    () -> settings.factor, Settings::decimal))
                .addOption(number(builder, "longest", 10, 1, 60, 1, value -> settings.longestWait = value,
                    () -> settings.longestWait))
                .addOption(number(builder, "sun", 1, 1, 16, 1, value -> settings.sunPixels = value,
                    () -> settings.sunPixels))
                .addOption(number(builder, "margin", 25, 0, 60, 1, value -> settings.viewMargin = value,
                    () -> settings.viewMargin))
                .addOption(number(builder, "blocks", 10, 0, 16, 1, value -> settings.blocks = value, () -> settings.blocks))
                .addOption(flag(builder, "translucent", true, value -> settings.translucentShadows = value,
                    () -> settings.translucentShadows))
                .addOption(number(builder, "entities", 32, 8, Settings.ALL_ENTITIES, 8,
                    value -> settings.entityBlocks = value, () -> settings.entityBlocks))
                .addOption(flag(builder, "twice", false, value -> settings.drawEntitiesTwice = value,
                    () -> settings.drawEntitiesTwice))));
    }

    private static OptionBuilder flag(ConfigBuilder builder, String key, boolean fallback, Consumer<Boolean> save,
                                      Supplier<Boolean> load) {
        return builder.createBooleanOption(Identifier.fromNamespaceAndPath(ID, key))
            .setName(Component.translatable("shadowpause." + key))
            .setTooltip(Component.translatable("shadowpause." + key + ".tooltip"))
            .setStorageHandler(ShadowPause.SETTINGS::save)
            .setDefaultValue(fallback)
            .setBinding(save, load);
    }

    private static OptionBuilder number(ConfigBuilder builder, String key, int fallback, int low, int high, int step,
                                        Consumer<Integer> save, Supplier<Integer> load) {
        return number(builder, key, fallback, low, high, step, save, load, value -> value);
    }

    private static OptionBuilder number(ConfigBuilder builder, String key, int fallback, int low, int high, int step,
                                        Consumer<Integer> save, Supplier<Integer> load, IntFunction<Object> text) {
        ControlValueFormatter formatter = value ->
            Component.translatable("shadowpause." + key + ".value", text.apply(value));
        return builder.createIntegerOption(Identifier.fromNamespaceAndPath(ID, key))
            .setName(Component.translatable("shadowpause." + key))
            .setTooltip(Component.translatable("shadowpause." + key + ".tooltip"))
            .setStorageHandler(ShadowPause.SETTINGS::save)
            .setDefaultValue(fallback)
            .setRange(new Range(low, high, step))
            .setValueFormatter(formatter)
            .setBinding(save, load);
    }
}
