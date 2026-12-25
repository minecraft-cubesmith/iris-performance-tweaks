package net.caffeinemc.mods.sodium.api.config.structure;

public interface ConfigBuilder { ModOptionsBuilder registerOwnModOptions(); OptionPageBuilder createOptionPage(); OptionGroupBuilder createOptionGroup(); BooleanOptionBuilder createBooleanOption(net.minecraft.resources.Identifier id); IntegerOptionBuilder createIntegerOption(net.minecraft.resources.Identifier id); }
