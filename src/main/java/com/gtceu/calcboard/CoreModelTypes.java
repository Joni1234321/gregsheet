package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.Event;
import net.minecraft.nbt.*;

public final class CoreModelTypes {
    private CoreModelTypes() {}

    /** The constant after this one, wrapping round. */
    private static <E extends Enum<E>> E nextOf(E e) {
        E[] all = e.getDeclaringClass().getEnumConstants();
        return all[(e.ordinal() + 1) % all.length];
    }

    /** How a shared machine pool frame is drawn. */
    public enum PoolView {
        EXPANDED_FRAME,
        EMBEDDED_PANEL,
        FOLDED_CARD
    }

    /** The board's own GUI scale, apart from the game's. */
    public enum GuiScale {
        AUTO(0, "gui.gtcalcboard.scale.auto"),
        SCALE_1X(1, "gui.gtcalcboard.scale.1x"),
        SCALE_2X(2, "gui.gtcalcboard.scale.2x"),
        SCALE_3X(3, "gui.gtcalcboard.scale.3x"),
        SCALE_4X(4, "gui.gtcalcboard.scale.4x");

        private final int scaleFactor;
        private final String translationKey;

        GuiScale(int scaleFactor, String translationKey) {
            this.scaleFactor = scaleFactor;
            this.translationKey = translationKey;
        }

        public String getDisplayName() {
            return Component.translatable(translationKey).getString();
        }

        public GuiScale next() {
            return nextOf(this);
        }

        public int resolveEffectiveScale(int gameGuiScale) {
            return resolveEffectiveScale(gameGuiScale, 1920, 1080);
        }

        /** Auto uses the game's own GUI scale, so the board is the same size as the rest of Minecraft. */
        public int resolveEffectiveScale(int gameGuiScale, int windowPhysW, int windowPhysH) {
            return this.scaleFactor > 0 ? this.scaleFactor : Math.max(1, gameGuiScale);
        }
    }

    /** What drives a recipe. */
    public enum Energy {
        ELECTRIC_EU("EU/t"),   // GregTech electric
        ELECTRIC_FE("FE/t"),   // Thermal / Mekanism RF
        KINETIC_SU("SU"),      // Create stress units
        HEAT_OR_SELF("Steam"), // steam boilers and self-burning generators
        MANA("Mana/t"),
        NONE("-");             // crafting table, campfire and other unpowered recipes

        public final String unitLabel;

        Energy(String unitLabel) {
            this.unitLabel = unitLabel;
        }

    }

    /** How a junction splits its flow over its outgoing wires. */
    public enum SplitMode {
        PROPORTIONAL,
        EQUAL,
        WEIGHTED
    }

    /** Fluid amounts in mB, in buckets, or whichever fits. */
    public enum FluidUnit {
        AUTO("Auto", "gui.gtcalcboard.config.fluid_unit.auto"),
        ALWAYS_MB("mB", "gui.gtcalcboard.config.fluid_unit.always_mb"),
        ALWAYS_B("B", "gui.gtcalcboard.config.fluid_unit.always_b");

        public final String label;
        public final String translationKey;

        FluidUnit(String label, String translationKey) {
            this.label = label;
            this.translationKey = translationKey;
        }

        public FluidUnit next() {
            return nextOf(this);
        }
    }

    /** GregTech steam boiler types. */
    public enum BoilerTier {
        LP_BRONZE("LP Bronze", "§6", 1.0, 1.0, 120.0, 300.0, 0xFFD28C38, ResourceLocation.tryParse("gtceu:lp_steam_solid_boiler"), ResourceLocation.tryParse("gtceu:lp_steam_liquid_boiler"), false),
        HP_STEEL("HP Steel", "§7", 2.5, 2.0, 300.0, 600.0, 0xFFAAAAAA, ResourceLocation.tryParse("gtceu:hp_steam_solid_boiler"), ResourceLocation.tryParse("gtceu:hp_steam_liquid_boiler"), false),
        LARGE_BRONZE("L-Bronze", "§6", 800.0 / 6.0, 800.0 / 15.0, 16000.0, 16000.0, 0xFFD28C38, ResourceLocation.tryParse("gtceu:bronze_large_boiler"), ResourceLocation.tryParse("gtceu:bronze_large_boiler"), true),
        LARGE_STEEL("L-Steel", "§7", 1800.0 / 6.0, 1800.0 / 15.0, 36000.0, 36000.0, 0xFFAAAAAA, ResourceLocation.tryParse("gtceu:steel_large_boiler"), ResourceLocation.tryParse("gtceu:steel_large_boiler"), true),
        LARGE_TITANIUM("L-Titanium", "§b", 3200.0 / 6.0, 3200.0 / 15.0, 64000.0, 64000.0, 0xFF55FFFF, ResourceLocation.tryParse("gtceu:titanium_large_boiler"), ResourceLocation.tryParse("gtceu:titanium_large_boiler"), true),
        LARGE_TUNGSTENSTEEL("L-Tungsten", "§1", 6400.0 / 6.0, 6400.0 / 15.0, 128000.0, 128000.0, 0xFF5555FF, ResourceLocation.tryParse("gtceu:tungstensteel_large_boiler"), ResourceLocation.tryParse("gtceu:tungstensteel_large_boiler"), true);

        public final String displayName;
        public final String formatCode;
        private final double speedMultiplierSolid;
        private final double speedMultiplierLiquid;
        private final double steamRatePerSecSolid;
        private final double steamRatePerSecLiquid;
        public final int color;
        private final ResourceLocation defaultSolidIcon;
        private final ResourceLocation defaultLiquidIcon;
        public final boolean isMultiblock;

        BoilerTier(String displayName, String formatCode,
                     double speedMultiplierSolid, double speedMultiplierLiquid,
                     double steamRatePerSecSolid, double steamRatePerSecLiquid,
                     int color, ResourceLocation defaultSolidIcon, ResourceLocation defaultLiquidIcon, boolean isMultiblock) {
            this.displayName = displayName;
            this.formatCode = formatCode;
            this.speedMultiplierSolid = speedMultiplierSolid;
            this.speedMultiplierLiquid = speedMultiplierLiquid;
            this.steamRatePerSecSolid = steamRatePerSecSolid;
            this.steamRatePerSecLiquid = steamRatePerSecLiquid;
            this.color = color;
            this.defaultSolidIcon = defaultSolidIcon;
            this.defaultLiquidIcon = defaultLiquidIcon;
            this.isMultiblock = isMultiblock;
        }

        public double getSpeedMultiplier(boolean isLiquid) {
            return isLiquid ? speedMultiplierLiquid : speedMultiplierSolid;
        }

        /** For a large boiler recipe the speed is relative to the bronze large boiler. */
        public double getSpeedMultiplier(boolean isLiquid, boolean isLargeBoiler) {
            if (!isLargeBoiler) return getSpeedMultiplier(isLiquid);
            return switch (this) {
                case LARGE_BRONZE -> 1.0;
                case LARGE_STEEL -> 1800.0 / 800.0;
                case LARGE_TITANIUM -> 3200.0 / 800.0;
                case LARGE_TUNGSTENSTEEL -> 6400.0 / 800.0;
                case LP_BRONZE -> (isLiquid ? 15.0 : 6.0) / 800.0;
                case HP_STEEL -> (isLiquid ? 30.0 : 15.0) / 800.0;
            };
        }

        public double getSteamRatePerSec(boolean isLiquid) {
            return isLiquid ? steamRatePerSecLiquid : steamRatePerSecSolid;
        }

        public ResourceLocation getDefaultIcon() {
            return defaultSolidIcon != null ? defaultSolidIcon : defaultLiquidIcon;
        }

        public ResourceLocation getDefaultIcon(boolean isLiquid) {
            return isLiquid ? defaultLiquidIcon : defaultSolidIcon;
        }

        private static final java.util.Map<ResourceLocation, BoilerTier> EXACT_MAP = new java.util.HashMap<>();

        static {
            for (BoilerTier tier : values()) {
                if (tier.defaultSolidIcon != null) EXACT_MAP.put(tier.defaultSolidIcon, tier);
                if (tier.defaultLiquidIcon != null) EXACT_MAP.put(tier.defaultLiquidIcon, tier);
            }
            EXACT_MAP.put(ResourceLocation.tryParse("gtceu:lp_steam_solar_boiler"), LP_BRONZE);
            EXACT_MAP.put(ResourceLocation.tryParse("gtceu:hp_steam_solar_boiler"), HP_STEEL);
            EXACT_MAP.put(ResourceLocation.tryParse("gtceu:large_bronze_boiler"), LARGE_BRONZE);
            EXACT_MAP.put(ResourceLocation.tryParse("gtceu:large_steel_boiler"), LARGE_STEEL);
            EXACT_MAP.put(ResourceLocation.tryParse("gtceu:large_titanium_boiler"), LARGE_TITANIUM);
            EXACT_MAP.put(ResourceLocation.tryParse("gtceu:large_tungstensteel_boiler"), LARGE_TUNGSTENSTEEL);
        }

        public static BoilerTier getBoilerTier(CoreModelNode node) {
            if (node == null) return LP_BRONZE;
            ResourceLocation icon = node.getMachineIcon();
            if (icon != null) {
                BoilerTier exact = EXACT_MAP.get(icon);
                if (exact != null) return exact;

                String p = icon.getPath().toLowerCase(java.util.Locale.ROOT);
                if (p.contains("tungstensteel")) return LARGE_TUNGSTENSTEEL;
                if (p.contains("titanium")) return LARGE_TITANIUM;
                if (p.contains("steel_large_boiler") || (p.contains("steel") && p.contains("large"))) return LARGE_STEEL;
                if (p.contains("bronze_large_boiler") || (p.contains("bronze") && p.contains("large")) || p.contains("large_boiler")) return LARGE_BRONZE;
                if (p.contains("steel_boiler") || p.contains("hp_") || p.contains("high_pressure") || p.contains("steel_liquid_boiler")) return HP_STEEL;
                if (p.contains("bronze_boiler") || p.contains("lp_") || p.contains("small_boiler") || p.contains("bronze_liquid_boiler")) return LP_BRONZE;
            }
            return node.isMultiblock() ? LARGE_BRONZE : LP_BRONZE;
        }
    }

    /** Star Technology threading helixes and their stats. */
    public enum ThreadingHelix {
        // Supreme
        UEV_SUPREME("start_core:uev_supreme_thread_helix", "UEV Supreme", Voltage.UEV, Category.SUPREME, 20, 0, 0, 0, 0),
        UXV_SUPREME("start_core:uxv_supreme_thread_helix", "UXV Supreme", Voltage.UXV, Category.SUPREME, 40, 0, 0, 0, 0),
        MAX_SUPREME("start_core:max_supreme_thread_helix", "MAX Supreme", Voltage.MAX, Category.SUPREME, 60, 0, 0, 0, 0),

        // Overdrive (Speed)
        UHV_OVERDRIVE("start_core:uhv_overdrive_thread_helix", "UHV Overdrive", Voltage.UHV, Category.OVERDRIVE, 4, 12, 4, 0, 0),
        UIV_OVERDRIVE("start_core:uiv_overdrive_thread_helix", "UIV Overdrive", Voltage.UIV, Category.OVERDRIVE, 6, 18, 6, 0, 0),
        OPV_OVERDRIVE("start_core:opv_overdrive_thread_helix", "OpV Overdrive", Voltage.OpV, Category.OVERDRIVE, 9, 33, 8, 0, 0),

        // Co-Processor (Parallels)
        UHV_COPROCESSOR("start_core:uhv_coprocessor_thread_helix", "UHV Co-Processor", Voltage.UHV, Category.COPROCESSOR, 3, 5, 2, 10, 0),
        UIV_COPROCESSOR("start_core:uiv_coprocessor_thread_helix", "UIV Co-Processor", Voltage.UIV, Category.COPROCESSOR, 6, 5, 4, 15, 0),
        OPV_COPROCESSOR("start_core:opv_coprocessor_thread_helix", "OpV Co-Processor", Voltage.OpV, Category.COPROCESSOR, 9, 10, 6, 25, 0),

        // Weaving (Multi-threading)
        UHV_WEAVING("start_core:uhv_weaving_thread_helix", "UHV Weaving", Voltage.UHV, Category.WEAVING, 3, 2, 5, 0, 10),
        UIV_WEAVING("start_core:uiv_weaving_thread_helix", "UIV Weaving", Voltage.UIV, Category.WEAVING, 6, 4, 5, 0, 15),
        OPV_WEAVING("start_core:opv_weaving_thread_helix", "OpV Weaving", Voltage.OpV, Category.WEAVING, 9, 6, 10, 0, 25);

        public enum Category {
            SUPREME,
            OVERDRIVE,
            COPROCESSOR,
            WEAVING
        }

        public final ResourceLocation id;
        public final String englishName;
        public final Voltage tier;
        public final Category category;
        public final int general;
        public final int speed;
        public final int efficiency;
        public final int parallels;
        public final int threading;

        ThreadingHelix(String id, String englishName, Voltage tier, Category category,
                         int general, int speed, int efficiency, int parallels, int threading) {
            this.id = ResourceLocation.tryParse(id);
            this.englishName = englishName;
            this.tier = tier;
            this.category = category;
            this.general = general;
            this.speed = speed;
            this.efficiency = efficiency;
            this.parallels = parallels;
            this.threading = threading;
        }

        public Component getDisplayName() {
            try {
                net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id);
                if (item != null && item != net.minecraft.world.item.Items.AIR) return item.getDescription();
            } catch (Throwable ignored) {} // no registry in tests or without Star Technology
            return Component.translatable("gui.gtcalcboard.threading.helix." + name().toLowerCase(java.util.Locale.ROOT));
        }

        public static ThreadingHelix fromId(ResourceLocation id) {
            for (ThreadingHelix h : values()) {
                if (h.id.equals(id)) return h;
            }
            return null;
        }

        /** By item id or by constant name. */
        public static ThreadingHelix fromId(String idStr) {
            if (idStr == null) return null;
            for (ThreadingHelix h : values()) {
                if (h.id.toString().equals(idStr) || h.name().equalsIgnoreCase(idStr)) return h;
            }
            return null;
        }
    }

    /** GregTech voltage tiers, ULV to MAX. */
    public enum Voltage {
        ULV("ULV", 8L, 0xFF8C8C8C, "§7"),
        LV("LV", 32L, 0xFFFFFFFF, "§f"),
        MV("MV", 128L, 0xFF55FFFF, "§b"),
        HV("HV", 512L, 0xFFFFAA00, "§6"),
        EV("EV", 2048L, 0xFFAA00AA, "§5"),
        IV("IV", 8192L, 0xFF0000AA, "§1"),
        LuV("LuV", 32768L, 0xFFFF55FF, "§d"),
        ZPM("ZPM", 131072L, 0xFFFF5555, "§c"),
        UV("UV", 524288L, 0xFF55FF55, "§a"),
        UHV("UHV", 2097152L, 0xFF00AA00, "§2"),
        UEV("UEV", 8388608L, 0xFF00AAAA, "§3"),
        UIV("UIV", 33554432L, 0xFFAA0000, "§4"),
        UXV("UXV", 134217728L, 0xFFFFD700, "§e"),
        OpV("OpV", 536870912L, 0xFF40E0D0, "§3"),
        MAX("MAX", 2147483647L, 0xFFFF0055, "§c");

        public final String name;
        public final long voltage;
        public final int color;
        public final String formatCode;

        Voltage(String name, long voltage, int color, String formatCode) {
            this.name = name;
            this.voltage = voltage;
            this.color = color;
            this.formatCode = formatCode;
        }

        public static Voltage getTierForVoltage(long voltage) {
            for (Voltage t : values()) {
                if (voltage <= t.voltage) return t;
            }
            return MAX;
        }

        public static Voltage getMaxTierProvided(long totalEUtCapacity) {
            Voltage tier = ULV;
            for (Voltage t : values()) {
                if (totalEUtCapacity < t.voltage) break;
                tier = t;
            }
            return tier;
        }

        public static Voltage getByIndex(int index) {
            return index < 0 ? ULV : index >= values().length ? MAX : values()[index];
        }

        public static Voltage fromVoltage(long voltage) {
            return getTierForVoltage(voltage);
        }

        public static Voltage fromName(String name) {
            if (name == null || name.isEmpty()) return null;
            for (Voltage t : values()) {
                if (t.name().equalsIgnoreCase(name) || t.name.equalsIgnoreCase(name)) return t;
            }
            return null;
        }
    }

    /** How much EU and speed each tier of overclock gives. */
    public enum Overclock {
        STANDARD("Standard (4x EU / 2x Speed)", 4.0, 2.0),
        PERFECT("Perfect (4x EU / 4x Speed)", 4.0, 4.0),
        LOSSLESS("Lossless (2x EU / 2x Speed)", 2.0, 2.0);

        public final String displayName;
        public final double energyFactor;
        public final double speedFactor;

        Overclock(String displayName, double energyFactor, double speedFactor) {
            this.displayName = displayName;
            this.energyFactor = energyFactor;
            this.speedFactor = speedFactor;
        }

        /** Duration and EU/t after overclocking {@code tierDelta} tiers. */
        public OverclockResult calculate(double baseDurationTicks, double baseEUt, int tierDelta) {
            if (tierDelta <= 0) return new OverclockResult(baseDurationTicks, baseEUt, 1.0, 0);
            double duration = baseDurationTicks;
            double eut = baseEUt;
            // Step by step, not Math.pow, so the numbers stay exactly as before.
            for (int i = 0; i < tierDelta; i++) {
                eut *= energyFactor;
                duration /= speedFactor;
            }
            // Below one tick it runs several batches per tick.
            if (duration < 1.0 && duration > 0) return new OverclockResult(1.0, eut, 1.0 / duration, tierDelta);
            return new OverclockResult(duration, eut, 1.0, tierDelta);
        }

        public record OverclockResult(double durationTicks, double eut, double batchesPerTick, int overclocks) {
            public double getCyclesPerSecond() {
                return durationTicks <= 0 ? 20.0 * batchesPerTick : (20.0 / durationTicks) * batchesPerTick;
            }
        }
    }

    /** Power shown as EU/t, Amperes or both. */
    public enum PowerDisplay {
        EUT("EU/t", "gui.gtcalcboard.power_mode.eut"),
        AMPS("Amperes (A)", "gui.gtcalcboard.power_mode.amps"),
        BOTH("Both (EU/t + A)", "gui.gtcalcboard.power_mode.both");

        public final String label;
        private final String translatableKey;

        PowerDisplay(String label, String translatableKey) {
            this.label = label;
            this.translatableKey = translatableKey;
        }

        public String getDisplayName() {
            return Component.translatable(translatableKey).getString();
        }

        public PowerDisplay next() {
            return nextOf(this);
        }

        /** The power line of a machine card. */
        public String formatNodePower(CoreModelNode node) {
            if (node == null) return "0 EU/t";
            if (node.getEnergyType() == Energy.NONE) return Component.translatable("gui.gtcalcboard.energy_passive_stat").getString();
            if (node.getEnergyType() == Energy.HEAT_OR_SELF) return "§6♨";
            if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                double steamPerSec = node.getBaseEUt() * 2.0 * 20.0 * node.getMachineCount();
                return String.format(java.util.Locale.ROOT, "§b♨ %,.0f mB/s", steamPerSec);
            }
            double totalEUt = node.getEffectiveTotalEUt();
            Voltage tier = node.getTargetTier() != null ? node.getTargetTier() : Voltage.LV;
            double amps = totalEUt / (double) tier.voltage;
            String head = node.isGenerator() ? "§a+" : "§e";
            String eut = CoreUtil.Numbers.formatEUt(totalEUt);
            String ampsText = CoreUtil.Numbers.formatAmps(amps, tier);
            String ampsFull = (Math.abs(amps) >= 10_000.0 || (Math.abs(amps) < 0.0001 && amps != 0.0))
                    ? ampsText
                    : String.format(java.util.Locale.ROOT, "%.1fA %s", amps, tier.name);

            if (node.isModule()) {
                String tag = Component.translatable(node.isGenerator() ? "gui.gtcalcboard.gen_tag" : "gui.gtcalcboard.drain_tag").getString();
                return head + switch (this) {
                    case EUT -> eut + " §7(" + tag + ")";
                    case AMPS -> ampsFull + " §7(" + tag + ")";
                    case BOTH -> eut + " §7(" + ampsText + ", " + tag + ")";
                };
            }
            return head + switch (this) {
                case EUT -> eut + " §7(" + tier.name + ")";
                case AMPS -> ampsFull;
                case BOTH -> eut + " §7(" + ampsText + ")";
            };
        }

        /** The power line of the Overview panel; below zero the page makes power. */
        public String formatSummaryPower(double totalEUt, Voltage tier) {
            if (tier == null) tier = Voltage.LV;
            boolean generates = totalEUt < -0.001;
            double shown = generates ? -totalEUt : totalEUt;
            String eut = CoreUtil.Numbers.formatEUt(shown);
            String amps = CoreUtil.Numbers.formatAmps(shown / (double) tier.voltage, tier);
            if (generates) {
                String genTag = Component.translatable("gui.gtcalcboard.gen_tag").getString();
                return this == AMPS ? "§a+" + amps + " §2(" + genTag + ")" : "§a+" + eut + " §7(" + amps + ") §2(" + genTag + ")";
            }
            return this == AMPS ? "§e" + amps : "§e" + eut + " §7(" + amps + ")";
        }
    }

    /** The time unit rates are shown in; 1x is per craft. */
    public enum RateUnit {
        PER_TICK("/t", 0.05, "gui.gtcalcboard.unit.per_tick"),
        PER_SECOND("/s", 1.0, "gui.gtcalcboard.unit.per_second"),
        PER_MINUTE("/min", 60.0, "gui.gtcalcboard.unit.per_minute"),
        PER_HOUR("/h", 3600.0, "gui.gtcalcboard.unit.per_hour"),
        PER_DAY("/d", 86400.0, "gui.gtcalcboard.unit.per_day"),
        PER_RECIPE("1x", 1.0, "gui.gtcalcboard.unit.per_recipe");

        public final String suffix;
        public final double factor;
        public final String translationKey;

        RateUnit(String suffix, double factor, String translationKey) {
            this.suffix = suffix;
            this.factor = factor;
            this.translationKey = translationKey;
        }

        public boolean isRecipeBatchMode() {
            return this == PER_RECIPE;
        }

        public RateUnit next() {
            return nextOf(this);
        }
    }

    /** Steam-era GregTech machines: electric, low or high pressure steam. */
    public enum SteamMode {
        NONE("Electric", "§f", 1.0),
        LOW_PRESSURE("LP Steam", "§6", 2.0),
        HIGH_PRESSURE("HP Steam", "§7", 1.0);

        public final String displayName;
        public final String formatCode;
        public final double durationMultiplier;

        SteamMode(String displayName, String formatCode, double durationMultiplier) {
            this.displayName = displayName;
            this.formatCode = formatCode;
            this.durationMultiplier = durationMultiplier;
        }

        public boolean isSteam() {
            return this != NONE;
        }

    }

    /** Where a junction gets its supply from, or whether it drains. */
    public enum Supply {
        NONE("gui.gtcalcboard.junction.supply_mode.none", false),
        INFINITE("gui.gtcalcboard.junction.supply_mode.infinite", true),
        FIXED_RATE("gui.gtcalcboard.junction.supply_mode.fixed_rate", true),
        VOID_SINK("gui.gtcalcboard.junction.supply_mode.void_sink", false),
        FIXED_DRAIN("gui.gtcalcboard.junction.supply_mode.fixed_drain", false),
        LINKED_JUNCTION("gui.gtcalcboard.junction.supply_mode.linked_junction", true);

        public final String translationKey;
        public final boolean isExternal;

        Supply(String translationKey, boolean isExternal) {
            this.translationKey = translationKey;
            this.isExternal = isExternal;
        }

    }

    /** Toolbar layout; saved in the settings by name. */
    public enum ToolbarMode {
        AUTO,
        COMPACT,
        FULL
    }

    /** How the moving dots on wires behave. */
    public enum WireAnimation {
        RATE_MODULATED("gui.gtcalcboard.wire_anim.rate_modulated"),
        UNIFORM_LEGACY("gui.gtcalcboard.wire_anim.uniform"),
        DISABLED("gui.gtcalcboard.wire_anim.disabled");

        private final String translationKey;

        WireAnimation(String translationKey) {
            this.translationKey = translationKey;
        }

        public String getDisplayName() {
            return Component.translatable(translationKey).getString();
        }

        public WireAnimation next() {
            return nextOf(this);
        }
    }

    public static final class Ports {
        private Ports() {}

        /** A module's boundary pin node; its pin role is fixed-size (32x32) and always operational. */
        public abstract static class BoundaryPin extends CoreModelNode {

            public enum PinDirection {
                INPUT,
                OUTPUT
            }

            BoundaryPin(String id, String name, PinDirection direction, CoreModelRecipe.Stack ingredient) {
                super(id, name, 20.0, 0.0, CoreModelTypes.Voltage.LV);
                setRole(new CoreModelRoles.BoundaryPin(direction, name, 0, ingredient));
            }

            public PinDirection getDirection() {
                return asBoundaryPin().direction;
            }

            @Override
            public void setName(String name) {
                super.setName(name);
                if (!Objects.equals(asBoundaryPin().pinLabel, name)) {
                    asBoundaryPin().setPinLabel(name != null ? name : "");
                }
            }

            public String getPinLabel() {
                return asBoundaryPin().pinLabel;
            }

            public CoreModelRecipe.Stack getBoundIngredient() {
                return asBoundaryPin().boundIngredient;
            }

            public void setTargetPortIndex(int targetPortIndex) {
                asBoundaryPin().setTargetPortIndex(targetPortIndex);
            }

            @Override
            public boolean isBoundaryPin() {
                return true;
            }
        }

        /** Input pin inside a module page: supplies what enters the module to the nodes inside. */
        public static class ModuleInput extends BoundaryPin {
            public ModuleInput(String id, String name, CoreModelRecipe.Stack ingredient) {
                super(id, name != null ? name : "Input Pin", PinDirection.INPUT, ingredient);
                if (ingredient != null) addOutput(ingredient.copy());
            }
        }

        /** Output pin inside a module page: collects what the module hands to the parent page. */
        public static class ModuleOutput extends BoundaryPin {
            public ModuleOutput(String id, String name, CoreModelRecipe.Stack ingredient) {
                super(id, name != null ? name : "Output Pin", PinDirection.OUTPUT, ingredient);
                if (ingredient != null) addInput(ingredient.copy());
            }
        }

        /** A slot as shown on the card: a base-recipe slot or one added by hardware (steam, coolant...). */
        public record Projected(CoreModelRecipe.Stack stack, Role role, int coreIndex, String sourceAddonId) {
            public Projected {
                Objects.requireNonNull(stack, "stack cannot be null");
                if (role == null) role = Role.CORE_RECIPE;
            }

            public static Projected ofCore(CoreModelRecipe.Stack stack, int coreIndex) {
                return new Projected(stack, Role.CORE_RECIPE, coreIndex, null);
            }

            public static Projected ofAuxInput(CoreModelRecipe.Stack stack, String sourceAddonId) {
                return new Projected(stack, Role.AUXILIARY_INPUT, -1, sourceAddonId);
            }

            public boolean isCore() {
                return role == Role.CORE_RECIPE;
            }

            public boolean isAuxiliary() {
                return role != Role.CORE_RECIPE;
            }
        }

        /** Where a junction exports to on another page, with a priority (0-99) and an optional flow cap. */
        public record CrossPageTarget(String targetPageId, int priority, double fixedLimit) {
            public CrossPageTarget {
                if (targetPageId == null || targetPageId.isBlank()) {
                    throw new IllegalArgumentException("targetPageId cannot be blank");
                }
                priority = Math.max(0, Math.min(99, priority));
                fixedLimit = Double.isFinite(fixedLimit) ? Math.max(0.0, fixedLimit) : 0.0;
            }

            public boolean hasFixedLimit() {
                return fixedLimit > 0.0001;
            }

            public boolean hasLimit() {
                return hasFixedLimit();
            }
        }

        /** Base-recipe slots keep stable 0-based indices; auxiliary ones are added by hardware settings. */
        public enum Role {
            CORE_RECIPE,
            AUXILIARY_INPUT,
            AUXILIARY_OUTPUT
        }
    }

    /**
     * Forge events. Forge needs each event class to have a public no-arg constructor and its own listener list.
     */
    public static final class Events {
        private Events() {}

        /**
         * Base Forge event for catalog lifecycle transitions (Recipes, Addons, Multiblock structures).
         */
        public abstract static class CatalogLifecycle extends Event {
            private static ListenerList LISTENER_LIST = new ListenerList();

            @Override public ListenerList getListenerList() { return LISTENER_LIST; }

            /**
             * Fired when global recipe search indexing and capability matrices are fully baked.
             */
            public static class RecipesReady extends CatalogLifecycle {
                private static ListenerList LISTENER_LIST = new ListenerList(CatalogLifecycle.LISTENER_LIST);
                public final int recipeCount;
                public final long elapsedMs;

                public RecipesReady() { this(0, 0); }

                public RecipesReady(int recipeCount, long elapsedMs) {
                    this.recipeCount = recipeCount;
                    this.elapsedMs = elapsedMs;
                }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }

            /**
             * Fired when machine hardware addons (hatches, coils, rotors, augments) are crawled and cached.
             */
            public static class AddonsReady extends CatalogLifecycle {
                private static ListenerList LISTENER_LIST = new ListenerList(CatalogLifecycle.LISTENER_LIST);
                public final int addonCount;

                public AddonsReady() { this(0); }

                public AddonsReady(int addonCount) { this.addonCount = addonCount; }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }

            /**
             * Fired when GTCEu 3D multiblock structures and EMI fallback blueprints are fully indexed.
             */
            public static class MultiblocksReady extends CatalogLifecycle {
                private static ListenerList LISTENER_LIST = new ListenerList(CatalogLifecycle.LISTENER_LIST);
                public final int structureCount;

                public MultiblocksReady() { this(0); }

                public MultiblocksReady(int structureCount) { this.structureCount = structureCount; }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }
        }

        /**
         * Base Forge event for flow graph solver lifecycle hooks.
         */
        public abstract static class Graph extends Event {
            private static ListenerList LISTENER_LIST = new ListenerList();
            public final CoreModelGraph graph;

            public Graph() { this(null); }

            public Graph(CoreModelGraph graph) { this.graph = graph; }

            @Override public ListenerList getListenerList() { return LISTENER_LIST; }

            /**
             * Fired before flow graph solving starts (AutoRatio BFS, bottleneck solving).
             */
            public static class PreSolve extends Graph {
                private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);

                public PreSolve() { super(null); }

                public PreSolve(CoreModelGraph graph) { super(graph); }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }

            /**
             * Fired after flow graph solving completes.
             */
            public static class PostSolve extends Graph {
                private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);

                public PostSolve() { super(null); }

                public PostSolve(CoreModelGraph graph) { super(graph); }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }

            /**
             * Fired when a connection wire is created between two nodes.
             */
            public static class WireConnected extends Graph {
                private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);
                public final CoreModelGraph.ConnectionEdge edge;
                public final boolean shiftDown;

                public WireConnected() { this(null, null, false); }

                public WireConnected(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, boolean shiftDown) {
                    super(graph);
                    this.edge = edge;
                    this.shiftDown = shiftDown;
                }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }

            /**
             * Fired when a connection wire is cut or removed.
             */
            public static class WireDisconnected extends Graph {
                private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);
                public final CoreModelGraph.ConnectionEdge edge;

                public WireDisconnected() { this(null, null); }

                public WireDisconnected(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge) {
                    super(graph);
                    this.edge = edge;
                }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }

            /**
             * Fired when a wire is split by inserting a reroute junction node.
             */
            public static class JunctionInserted extends Graph {
                private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);
                public final CoreModelGraph.ConnectionEdge originalEdge;
                public final CoreModelNode junction;

                public JunctionInserted() { this(null, null, null); }

                public JunctionInserted(CoreModelGraph graph, CoreModelGraph.ConnectionEdge originalEdge, CoreModelNode junction) {
                    super(graph);
                    this.originalEdge = originalEdge;
                    this.junction = junction;
                }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }

            /**
             * Fired when a junction node's external supply mode, drain, or buffer configuration is modified.
             */
            public static class JunctionConfigured extends Graph {
                private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);
                public final CoreModelNode junction;
                public final CoreModelTypes.Supply mode;

                public JunctionConfigured() { this(null, null, null); }

                public JunctionConfigured(CoreModelGraph graph, CoreModelNode junction, CoreModelTypes.Supply mode) {
                    super(graph);
                    this.junction = junction;
                    this.mode = mode;
                }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }
        }

        /**
         * Event fired when discovering hardware addons (hatches, coils, rotors, augments, traits).
         * Allows third-party mods and KubeJS scripts to register custom machine addons.
         */
        public static class AddonRegister extends Event {
            private static ListenerList LISTENER_LIST = new ListenerList();
            private final List<CoreCatalogAddon> registeredAddons = new ArrayList<>();

            /**
             * Registers a custom machine addon.
             */
            public void register(CoreCatalogAddon addon) {
                if (addon != null) registeredAddons.add(addon);
            }

            /**
             * Gets an unmodifiable list of registered custom addons.
             */
            public List<CoreCatalogAddon> getRegisteredAddons() { return Collections.unmodifiableList(registeredAddons); }

            @Override public ListenerList getListenerList() { return LISTENER_LIST; }
        }

        /**
         * Forge event fired when CoreMods is initializing.
         * Allows third-party mods to register custom CoreMods.Adapter implementations.
         */
        public static class AdapterRegister extends Event {
            private static ListenerList LISTENER_LIST = new ListenerList();
            private final List<CoreMods.Adapter> registeredAdapters = new ArrayList<>();

            /**
             * Registers a custom mod adapter with its defined priority and category handlers.
             */
            public void register(CoreMods.Adapter adapter) {
                if (adapter != null) registeredAdapters.add(adapter);
            }

            /**
             * Gets an unmodifiable list of all registered custom adapters.
             */
            public List<CoreMods.Adapter> getRegisteredAdapters() { return Collections.unmodifiableList(registeredAdapters); }

            @Override public ListenerList getListenerList() { return LISTENER_LIST; }
        }

        /**
         * Base Forge event for lifecycle hooks and calculation events of CoreModelNode instances.
         */
        public abstract static class Node extends Event {
            private static ListenerList LISTENER_LIST = new ListenerList();
            public final CoreModelNode node;

            public Node() { this(null); }

            public Node(CoreModelNode node) { this.node = node; }

            @Override public ListenerList getListenerList() { return LISTENER_LIST; }

            /**
             * Fired when a CoreModelNode is created or initialized from EMI/Search.
             */
            public static class Created extends Node {
                private static ListenerList LISTENER_LIST = new ListenerList(Node.LISTENER_LIST);

                public Created() { super(null); }

                public Created(CoreModelNode node) { super(node); }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }

            /**
             * Fired before overclocking, duration, and energy calculations are computed.
             */
            public static class PreCalculation extends Node {
                private static ListenerList LISTENER_LIST = new ListenerList(Node.LISTENER_LIST);

                public PreCalculation() { super(null); }

                public PreCalculation(CoreModelNode node) { super(node); }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }

            /**
             * Fired after effective input/output rates are calculated.
             * Listeners can read and modify the effective rate mappings.
             */
            public static class PostCalculation extends Node {
                private static ListenerList LISTENER_LIST = new ListenerList(Node.LISTENER_LIST);
                public final Map<CoreModelRecipe.Stack, Double> inputRates;
                public final Map<CoreModelRecipe.Stack, Double> outputRates;

                public PostCalculation() { this(null, Collections.emptyMap(), Collections.emptyMap()); }

                public PostCalculation(CoreModelNode node, Map<CoreModelRecipe.Stack, Double> inputRates, Map<CoreModelRecipe.Stack, Double> outputRates) {
                    super(node);
                    this.inputRates = inputRates;
                    this.outputRates = outputRates;
                }

                @Override public ListenerList getListenerList() { return LISTENER_LIST; }
            }
        }
    }

    /** Default machine settings per recipe category, applied to new machines of that category. */
    public static class Presets {

        public static final Presets INSTANCE = new Presets();

        // A null category is never stored, so lookups with null simply miss.
        private final Map<ResourceLocation, Preset> presets = new LinkedHashMap<>();

        private Presets() {}

        public synchronized Preset getPreset(ResourceLocation categoryId) {
            return presets.get(categoryId);
        }

        public synchronized boolean hasPreset(ResourceLocation categoryId) {
            return presets.containsKey(categoryId);
        }

        public synchronized void setPreset(Preset preset) {
            if (preset != null) presets.put(preset.categoryId, preset);
        }

        public synchronized boolean removePreset(ResourceLocation categoryId) {
            return presets.remove(categoryId) != null;
        }

        public synchronized void clearAll() {
            presets.clear();
        }

        public synchronized Map<ResourceLocation, Preset> getAllPresets() {
            return Collections.unmodifiableMap(new LinkedHashMap<>(presets));
        }

        public synchronized boolean applyPresetIfPresent(CoreModelNode node) {
            Preset preset = presets.get(categoryOf(node));
            if (preset == null) return false;
            preset.applyTo(node);
            return true;
        }

        private static ResourceLocation categoryOf(CoreModelNode node) {
            return node.getRecipeCategoryId() != null ? node.getRecipeCategoryId() : node.getMachineIcon();
        }

        public synchronized CompoundTag serializeNBT() {
            ListTag list = new ListTag();
            for (Preset preset : presets.values()) list.add(preset.serializeNBT());
            CompoundTag root = new CompoundTag();
            root.put("presets", list);
            return root;
        }

        public synchronized void deserializeNBT(CompoundTag root) {
            presets.clear();
            if (root == null || !root.contains("presets", Tag.TAG_LIST)) return;
            ListTag list = root.getList("presets", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) setPreset(Preset.deserializeNBT(list.getCompound(i)));
        }

        /** One category's defaults: machine, multiblock, tier, parallel, overclock, steam mode, addons and extra properties. */
        public static class Preset {

            private final ResourceLocation categoryId;
            public ResourceLocation machineIcon;
            public boolean isMultiblock = false;
            public CoreModelTypes.Voltage targetTier = CoreModelTypes.Voltage.ULV;
            public int parallel = 1;
            private CoreModelTypes.Overclock overclockMode = CoreModelTypes.Overclock.STANDARD;
            private CoreModelTypes.SteamMode steamMode = CoreModelTypes.SteamMode.NONE;
            public final List<CoreCatalogAddon> addons = new ArrayList<>();
            private final CoreModelProps.Store properties = new CoreModelProps.Store();

            public Preset(ResourceLocation categoryId) {
                this.categoryId = Objects.requireNonNull(categoryId, "categoryId cannot be null");
            }

            public static Preset fromNode(CoreModelNode node) {
                ResourceLocation catId = categoryOf(node);
                if (catId == null) return null;
                Preset preset = new Preset(catId);
                preset.machineIcon = node.getMachineIcon();
                preset.isMultiblock = node.isMultiblock();
                preset.targetTier = Objects.requireNonNullElse(node.getTargetTier(), CoreModelTypes.Voltage.ULV);
                preset.parallel = Math.max(1, node.getParallel());
                preset.overclockMode = Objects.requireNonNullElse(node.getOverclockMode(), CoreModelTypes.Overclock.STANDARD);
                preset.steamMode = Objects.requireNonNullElse(node.getSteamMode(), CoreModelTypes.SteamMode.NONE);
                for (CoreCatalogAddon addon : node.getAddons()) {
                    if (addon != null) preset.addons.add(addon.copy());
                }
                preset.properties.copyFrom(node.properties);
                return preset;
            }

            public void applyTo(CoreModelNode node) {
                if (!isMultiblock) node.setMultiblock(false);
                else if (node.hasMultiblockOption()) node.setMultiblock(true);
                if (machineIcon != null) {
                    node.setMachineIcon(machineIcon);
                    if (!node.getAvailableWorkstations().contains(machineIcon)) node.getAvailableWorkstations().add(0, machineIcon);
                }
                // Never below what the recipe needs.
                CoreModelTypes.Voltage recTier = node.getRecipeTier();
                node.setTargetTier(recTier.compareTo(targetTier) > 0 ? recTier : targetTier);
                node.setCustomParallel(0);
                if (parallel > 1) node.setParallel(parallel);
                node.setOverclockMode(overclockMode);
                if (steamMode.isSteam()) node.setSteamMode(steamMode);
                node.clearAddons();
                for (CoreCatalogAddon a : addons) node.addAddon(a.copy());
                node.properties.copyFrom(properties);
                node.autoCalculateTurbineParallel();
            }

            public CompoundTag serializeNBT() {
                CompoundTag tag = new CompoundTag();
                tag.putString("categoryId", categoryId.toString());
                if (machineIcon != null) tag.putString("machineIcon", machineIcon.toString());
                tag.putBoolean("isMultiblock", isMultiblock);
                tag.putString("targetTier", targetTier.name());
                tag.putInt("parallel", parallel);
                tag.putString("overclockMode", overclockMode.name());
                if (steamMode.isSteam()) tag.putString("steamMode", steamMode.name());
                if (!addons.isEmpty()) {
                    ListTag addonList = new ListTag();
                    for (CoreCatalogAddon a : addons) addonList.add(a.serializeNBT());
                    tag.put("addons", addonList);
                }
                CompoundTag propTag = properties.serializeNBT();
                if (!propTag.isEmpty()) tag.put("properties", propTag);
                return tag;
            }

            public static Preset deserializeNBT(CompoundTag tag) {
                if (!tag.contains("categoryId")) return null;
                ResourceLocation catId = ResourceLocation.tryParse(tag.getString("categoryId"));
                if (catId == null) return null;
                Preset preset = new Preset(catId);
                if (tag.contains("machineIcon")) preset.machineIcon = ResourceLocation.tryParse(tag.getString("machineIcon"));
                preset.isMultiblock = tag.getBoolean("isMultiblock");
                preset.targetTier = readEnum(tag, "targetTier", CoreModelTypes.Voltage.class, preset.targetTier);
                if (tag.contains("parallel")) preset.parallel = Math.max(1, tag.getInt("parallel"));
                preset.overclockMode = readEnum(tag, "overclockMode", CoreModelTypes.Overclock.class, preset.overclockMode);
                preset.steamMode = readEnum(tag, "steamMode", CoreModelTypes.SteamMode.class, preset.steamMode);
                if (tag.contains("addons", Tag.TAG_LIST)) {
                    ListTag addonList = tag.getList("addons", Tag.TAG_COMPOUND);
                    for (int i = 0; i < addonList.size(); i++) {
                        CoreCatalogAddon a = CoreCatalogAddon.deserializeNBT(addonList.getCompound(i));
                        if (a != null) preset.addons.add(a);
                    }
                }
                if (tag.contains("properties", Tag.TAG_COMPOUND)) {
                    preset.properties.deserializeNBT(tag.getCompound("properties"));
                } else if (tag.contains("threadingJson")) {
                    CompoundTag legacyProps = new CompoundTag();
                    legacyProps.putString("threadingJson", tag.getString("threadingJson"));
                    preset.properties.deserializeNBT(legacyProps);
                }
                return preset;
            }

            /** A missing or unknown name keeps {@code current}. */
            private static <E extends Enum<E>> E readEnum(CompoundTag tag, String key, Class<E> type, E current) {
                if (!tag.contains(key)) return current;
                try {
                    return Enum.valueOf(type, tag.getString(key));
                } catch (IllegalArgumentException ignored) {
                    return current;
                }
            }
        }
    }
}
