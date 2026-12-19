package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class ApiModelTypes {
    private ApiModelTypes() {}

    /**
     * Visual presentation mode of a shared machine pool frame.
     */
    public enum PoolView {
        EXPANDED_FRAME,
        EMBEDDED_PANEL,
        FOLDED_CARD
    }

    /**
     * Dedicated GUI Scale override options for the Calculator Board screen.
     * Allows decoupling the Board Screen resolution from Minecraft's global game GUI scale.
     */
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

        public String getTranslationKey() {
            return translationKey;
        }

        public String getDisplayName() {
            return net.minecraft.network.chat.Component.translatable(translationKey).getString();
        }

        public GuiScale next() {
            GuiScale[] values = values();
            return values[(ordinal() + 1) % values.length];
        }

        public int resolveEffectiveScale(int gameGuiScale) {
            return resolveEffectiveScale(gameGuiScale, 1920, 1080);
        }

        public int resolveEffectiveScale(int gameGuiScale, int windowPhysW, int windowPhysH) {
            if (this.scaleFactor > 0) {
                return this.scaleFactor;
            }
            if (gameGuiScale <= 2) {
                return Math.max(1, gameGuiScale);
            }
            if (windowPhysW >= 1920 && windowPhysH >= 1080) {
                return 2;
            }
            if (windowPhysW < 1280 || windowPhysH < 720) {
                return 2;
            }
            return Math.max(1, gameGuiScale - 1);
        }
    }

    /**
     * Energy and driving mechanics type for RecipeNodes (RFC-004).
     */
    public enum Energy {
        /** GregTech electric machine (LV~MAX voltage tiers, 4x overclocking, EU/t) */
        ELECTRIC_EU("EU/t", 0xFF55FFFF, true, true),

        /** Thermal / Mekanism RF/FE electric machine or generator */
        ELECTRIC_FE("FE/t", 0xFFFF5555, false, false),

        /** Create kinetic machinery (Stress Units & RPM) */
        KINETIC_SU("SU", 0xFFFFAA00, false, false),

        /** Thermal Systeams Steam Boiler or self-combustion thermal generator (0 EU/t, Steam output) */
        HEAT_OR_SELF("Steam", 0xFF55FF88, false, false),

        /** Botania Mana machinery */
        MANA("Mana/t", 0xFF55FFFF, false, false),

        /** Passive / manual / unpowered recipe (Crafting table, stonecutter, campfire, stone barrel, etc.) */
        NONE("-", 0xFF888888, false, false);

        private final String unitLabel;
        private final int accentColor;
        private final boolean supportsGtVoltageTiers;
        private final boolean supportsGtOverclockMode;

        Energy(String unitLabel, int accentColor, boolean supportsGtVoltageTiers, boolean supportsGtOverclockMode) {
            this.unitLabel = unitLabel;
            this.accentColor = accentColor;
            this.supportsGtVoltageTiers = supportsGtVoltageTiers;
            this.supportsGtOverclockMode = supportsGtOverclockMode;
        }

        public String getUnitLabel() {
            return unitLabel;
        }

        public boolean supportsGtVoltageTiers() {
            return supportsGtVoltageTiers;
        }

        public boolean supportsGtOverclockMode() {
            return supportsGtOverclockMode;
        }
    }

    /**
     * Defines the flow splitting behavior for outgoing lines on a Junction/Reroute node.
     */
    public enum SplitMode {
        PROPORTIONAL("gui.gtcalcboard.junction.split_mode.proportional"),
        EQUAL("gui.gtcalcboard.junction.split_mode.equal"),
        WEIGHTED("gui.gtcalcboard.junction.split_mode.weighted");

        private final String translationKey;

        SplitMode(String translationKey) {
            this.translationKey = translationKey;
        }

        public String getTranslationKey() {
            return translationKey;
        }
    }

    /**
     * Display mode for fluid rates and amounts.
     * Supports AUTO (adaptive mB/B scaling), ALWAYS_MB (forced mB), and ALWAYS_B (forced Buckets).
     */
    public enum FluidUnit {
        AUTO("Auto", "gui.gtcalcboard.config.fluid_unit.auto"),
        ALWAYS_MB("mB", "gui.gtcalcboard.config.fluid_unit.always_mb"),
        ALWAYS_B("B", "gui.gtcalcboard.config.fluid_unit.always_b");

        private final String label;
        private final String translationKey;

        FluidUnit(String label, String translationKey) {
            this.label = label;
            this.translationKey = translationKey;
        }

        public String getLabel() {
            return label;
        }

        public String getTranslationKey() {
            return translationKey;
        }

        public String getLangKey() {
            return translationKey;
        }

        public FluidUnit next() {
            FluidUnit[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    /**
     * Represents the boiler type/tier for GregTech steam boilers.
     */
    public enum BoilerTier {
        LP_BRONZE("LP Bronze", "§6", 1.0, 1.0, 120.0, 300.0, 0xFFD28C38, ResourceLocation.tryParse("gtceu:lp_steam_solid_boiler"), ResourceLocation.tryParse("gtceu:lp_steam_liquid_boiler"), false),
        HP_STEEL("HP Steel", "§7", 2.5, 2.0, 300.0, 600.0, 0xFFAAAAAA, ResourceLocation.tryParse("gtceu:hp_steam_solid_boiler"), ResourceLocation.tryParse("gtceu:hp_steam_liquid_boiler"), false),
        LARGE_BRONZE("L-Bronze", "§6", 800.0 / 6.0, 800.0 / 15.0, 16000.0, 16000.0, 0xFFD28C38, ResourceLocation.tryParse("gtceu:bronze_large_boiler"), ResourceLocation.tryParse("gtceu:bronze_large_boiler"), true),
        LARGE_STEEL("L-Steel", "§7", 1800.0 / 6.0, 1800.0 / 15.0, 36000.0, 36000.0, 0xFFAAAAAA, ResourceLocation.tryParse("gtceu:steel_large_boiler"), ResourceLocation.tryParse("gtceu:steel_large_boiler"), true),
        LARGE_TITANIUM("L-Titanium", "§b", 3200.0 / 6.0, 3200.0 / 15.0, 64000.0, 64000.0, 0xFF55FFFF, ResourceLocation.tryParse("gtceu:titanium_large_boiler"), ResourceLocation.tryParse("gtceu:titanium_large_boiler"), true),
        LARGE_TUNGSTENSTEEL("L-Tungsten", "§1", 6400.0 / 6.0, 6400.0 / 15.0, 128000.0, 128000.0, 0xFF5555FF, ResourceLocation.tryParse("gtceu:tungstensteel_large_boiler"), ResourceLocation.tryParse("gtceu:tungstensteel_large_boiler"), true);

        private final String displayName;
        private final String formatCode;
        private final double speedMultiplierSolid;
        private final double speedMultiplierLiquid;
        private final double steamRatePerSecSolid;
        private final double steamRatePerSecLiquid;
        private final int color;
        private final ResourceLocation defaultSolidIcon;
        private final ResourceLocation defaultLiquidIcon;
        private final boolean isMultiblock;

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

        public String getDisplayName() {
            return displayName;
        }

        public String getFormatCode() {
            return formatCode;
        }

        public double getSpeedMultiplier(boolean isLiquid) {
            return isLiquid ? speedMultiplierLiquid : speedMultiplierSolid;
        }

        public double getLargeBoilerSpeedMultiplier(boolean isLiquid) {
            return switch (this) {
                case LARGE_BRONZE -> 1.0;
                case LARGE_STEEL -> 1800.0 / 800.0;
                case LARGE_TITANIUM -> 3200.0 / 800.0;
                case LARGE_TUNGSTENSTEEL -> 6400.0 / 800.0;
                case LP_BRONZE -> (isLiquid ? 15.0 : 6.0) / 800.0;
                case HP_STEEL -> (isLiquid ? 30.0 : 15.0) / 800.0;
            };
        }

        public double getSpeedMultiplier(boolean isLiquid, boolean isLargeBoiler) {
            return isLargeBoiler ? getLargeBoilerSpeedMultiplier(isLiquid) : getSpeedMultiplier(isLiquid);
        }

        public double getSpeedMultiplier() {
            return speedMultiplierSolid;
        }

        public double getSteamRatePerSec(boolean isLiquid) {
            return isLiquid ? steamRatePerSecLiquid : steamRatePerSecSolid;
        }

        public int getColor() {
            return color;
        }

        public ResourceLocation getDefaultIcon() {
            return defaultSolidIcon != null ? defaultSolidIcon : defaultLiquidIcon;
        }

        public ResourceLocation getDefaultIcon(boolean isLiquid) {
            return isLiquid ? defaultLiquidIcon : defaultSolidIcon;
        }

        public boolean isMultiblock() {
            return isMultiblock;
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

        public static BoilerTier getBoilerTier(ApiModelNode node) {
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
            if (node.isMultiblock()) return LARGE_BRONZE;
            return LP_BRONZE;
        }
    }

    /**
     * Star Technology threading helix definitions with voltage tiers, categories, and speed/parallel stats.
     */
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
            SUPREME("gui.gtcalcboard.threading.cat.supreme", "Supreme (General)"),
            OVERDRIVE("gui.gtcalcboard.threading.cat.overdrive", "Overdrive (Speed)"),
            COPROCESSOR("gui.gtcalcboard.threading.cat.coprocessor", "Co-Processor (Parallels)"),
            WEAVING("gui.gtcalcboard.threading.cat.weaving", "Weaving (Multi-thread)");

            private final String translationKey;
            private final String englishName;

            Category(String translationKey, String englishName) {
                this.translationKey = translationKey;
                this.englishName = englishName;
            }

            public String getTranslationKey() {
                return translationKey;
            }

            public String getEnglishName() {
                return englishName;
            }
        }

        private final ResourceLocation id;
        private final String englishName;
        private final Voltage tier;
        private final Category category;
        private final int general;
        private final int speed;
        private final int efficiency;
        private final int parallels;
        private final int threading;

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

        public ResourceLocation getId() {
            return id;
        }

        public String getEnglishName() {
            return englishName;
        }

        public Component getDisplayName() {
            try {
                if (id != null && net.minecraftforge.registries.ForgeRegistries.ITEMS != null) {
                    net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id);
                    if (item != null && item != net.minecraft.world.item.Items.AIR) {
                        return item.getDescription();
                    }
                }
            } catch (Throwable ignored) {}
            String key = "gui.gtcalcboard.threading.helix." + name().toLowerCase(java.util.Locale.ROOT);
            return Component.translatable(key);
        }

        public Voltage getTier() {
            return tier;
        }

        public Category getCategory() {
            return category;
        }

        public int getGeneral() {
            return general;
        }

        public int getSpeed() {
            return speed;
        }

        public int getEfficiency() {
            return efficiency;
        }

        public int getParallels() {
            return parallels;
        }

        public int getThreading() {
            return threading;
        }

        public static ThreadingHelix fromId(ResourceLocation id) {
            if (id == null) return null;
            for (ThreadingHelix h : values()) {
                if (h.id != null && h.id.equals(id)) return h;
            }
            return null;
        }

        public static ThreadingHelix fromId(String idStr) {
            if (idStr == null) return null;
            for (ThreadingHelix h : values()) {
                if (h.id != null && h.id.toString().equals(idStr)) return h;
                if (h.name().equalsIgnoreCase(idStr)) return h;
            }
            return null;
        }
    }

    /**
     * GregTech voltage tiers (ULV to MAX) with exact EU/t voltage ratings, badge colors, and text formatting codes.
     */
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

        private final String name;
        private final long voltage;
        private final int color;
        private final String formatCode;

        Voltage(String name, long voltage, int color, String formatCode) {
            this.name = name;
            this.voltage = voltage;
            this.color = color;
            this.formatCode = formatCode;
        }

        public String getName() {
            return name;
        }

        public long getVoltage() {
            return voltage;
        }

        public int getColor() {
            return color;
        }

        public String getFormatCode() {
            return formatCode;
        }

        public static Voltage getTierForVoltage(long voltage) {
            if (voltage <= 8) return ULV;
            for (int i = 1; i < values().length; i++) {
                if (voltage <= values()[i].voltage) {
                    return values()[i];
                }
            }
            return MAX;
        }

        public static Voltage getMaxTierProvided(long totalEUtCapacity) {
            Voltage tier = ULV;
            for (Voltage t : values()) {
                if (totalEUtCapacity >= t.voltage) {
                    tier = t;
                } else {
                    break;
                }
            }
            return tier;
        }

        public static Voltage getByIndex(int index) {
            if (index < 0) return ULV;
            if (index >= values().length) return MAX;
            return values()[index];
        }

        public static Voltage fromVoltage(long voltage) {
            return getTierForVoltage(voltage);
        }

        public static Voltage fromName(String name) {
            if (name == null || name.isEmpty()) return null;
            for (Voltage t : values()) {
                if (t.name().equalsIgnoreCase(name) || t.getName().equalsIgnoreCase(name)) {
                    return t;
                }
            }
            return null;
        }
    }

    /**
     * Overclock calculation modes defining energy and processing speed multipliers per voltage tier step.
     */
    public enum Overclock {
        STANDARD("Standard (4x EU / 2x Speed)", 4.0, 2.0),
        PERFECT("Perfect (4x EU / 4x Speed)", 4.0, 4.0),
        LOSSLESS("Lossless (2x EU / 2x Speed)", 2.0, 2.0);

        private final String displayName;
        private final double energyFactor;
        private final double speedFactor;

        Overclock(String displayName, double energyFactor, double speedFactor) {
            this.displayName = displayName;
            this.energyFactor = energyFactor;
            this.speedFactor = speedFactor;
        }

        public String getDisplayName() {
            return displayName;
        }

        public double getEnergyFactor() {
            return energyFactor;
        }

        public double getSpeedFactor() {
            return speedFactor;
        }

        /**
         * Calculates resulting duration (ticks) and energy (EU/t) given base values and tier delta.
         */
        public OverclockResult calculate(double baseDurationTicks, double baseEUt, int tierDelta) {
            if (tierDelta <= 0) {
                return new OverclockResult(baseDurationTicks, baseEUt, 1.0, 0);
            }

            double currentDuration = baseDurationTicks;
            double currentEUt = baseEUt;
            int performedOcs = 0;

            for (int i = 0; i < tierDelta; i++) {
                currentEUt *= energyFactor;
                currentDuration /= speedFactor;
                performedOcs++;
            }

            // Calculate batches per tick if duration falls below 1 tick (sub-tick execution)
            double batchesPerTick = 1.0;
            double effectiveDurationTicks = currentDuration;
            if (currentDuration < 1.0 && currentDuration > 0) {
                batchesPerTick = 1.0 / currentDuration;
                effectiveDurationTicks = 1.0;
            }

            return new OverclockResult(effectiveDurationTicks, currentEUt, batchesPerTick, performedOcs);
        }

        public static record OverclockResult(
            double durationTicks,
            double eut,
            double batchesPerTick,
            int overclocks
        ) {
            public double getCyclesPerSecond() {
                if (durationTicks <= 0) return 20.0 * batchesPerTick;
                return (20.0 / durationTicks) * batchesPerTick;
            }
        }
    }

    /**
     * Display mode for power (EU/t vs Amperes).
     */
    public enum PowerDisplay {
        EUT("EU/t", "gui.gtcalcboard.power_mode.eut"),
        AMPS("Amperes (A)", "gui.gtcalcboard.power_mode.amps"),
        BOTH("Both (EU/t + A)", "gui.gtcalcboard.power_mode.both");

        private final String label;
        private final String translatableKey;

        PowerDisplay(String label, String translatableKey) {
            this.label = label;
            this.translatableKey = translatableKey;
        }

        public String getLabel() {
            return label;
        }

        public String getDisplayName() {
            return Component.translatable(translatableKey).getString();
        }

        public PowerDisplay next() {
            PowerDisplay[] vals = values();
            return vals[(this.ordinal() + 1) % vals.length];
        }

        /**
         * Formats an Amperes number with up to 2 decimal places cleanly (e.g. 1A, 2.5A, 0.25A).
         */
        public static String formatAmps(double amps, Voltage tier) {
            return ApiUtil.Numbers.formatAmps(amps, tier);
        }

        public static String formatEUtVal(double eut) {
            return ApiUtil.Numbers.formatEUt(eut);
        }

        /**
         * Formats power for a single node card.
         */
        public String formatNodePower(ApiModelNode node) {
            if (node == null) return "0 EU/t";
            if (node.getEnergyType() == Energy.NONE) {
                return Component.translatable("gui.gtcalcboard.energy_passive_stat").getString();
            }
            if (node.getEnergyType() == Energy.HEAT_OR_SELF) {
                return "§6♨";
            }
            if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                double steamPerSec = node.getBaseEUt() * 2.0 * 20.0 * node.getMachineCount();
                return String.format(java.util.Locale.ROOT, "§b♨ %,.0f mB/s", steamPerSec);
            }
            double totalEUt = node.getEffectiveTotalEUt();
            Voltage tier = node.getTargetTier();
            if (tier == null) tier = Voltage.LV;
            long voltage = tier.getVoltage();
            double amps = totalEUt / (double) voltage;
            boolean isGen = node.isGenerator();

            String genTag = Component.translatable("gui.gtcalcboard.gen_tag").getString();
            String drainTag = Component.translatable("gui.gtcalcboard.drain_tag").getString();
            String formattedEUt = formatEUtVal(totalEUt);
            String formattedAmps = formatAmps(amps, tier);

            String formattedAmpsFull = (Math.abs(amps) >= 10_000.0 || (Math.abs(amps) < 0.0001 && amps != 0.0))
                    ? formattedAmps
                    : String.format(java.util.Locale.ROOT, "%.1fA %s", amps, tier.getName());

            if (node.isModule()) {
                String tag = isGen ? genTag : drainTag;
                return switch (this) {
                    case EUT -> isGen 
                        ? String.format("§a+%s §7(%s)", formattedEUt, tag)
                        : String.format("§e%s §7(%s)", formattedEUt, tag);
                    case AMPS -> isGen
                        ? String.format("§a+%s §7(%s)", formattedAmpsFull, tag)
                        : String.format("§e%s §7(%s)", formattedAmpsFull, tag);
                    case BOTH -> isGen
                        ? String.format("§a+%s §7(%s, %s)", formattedEUt, formattedAmps, tag)
                        : String.format("§e%s §7(%s, %s)", formattedEUt, formattedAmps, tag);
                };
            }

            return switch (this) {
                case EUT -> isGen
                    ? String.format("§a+%s §7(%s)", formattedEUt, tier.getName())
                    : String.format("§e%s §7(%s)", formattedEUt, tier.getName());
                case AMPS -> isGen
                    ? String.format("§a+%s", formattedAmpsFull)
                    : String.format("§e%s", formattedAmpsFull);
                case BOTH -> isGen
                    ? String.format("§a+%s §7(%s)", formattedEUt, formattedAmps)
                    : String.format("§e%s §7(%s)", formattedEUt, formattedAmps);
            };
        }

        /**
         * Formats power for the ClientGuiSummary.
         */
        public String formatSummaryPower(double totalEUt, Voltage tier) {
            if (tier == null) tier = Voltage.LV;
            long voltage = tier.getVoltage();
            String genTag = Component.translatable("gui.gtcalcboard.gen_tag").getString();

            if (totalEUt < -0.001) {
                double posEUt = -totalEUt;
                double amps = posEUt / (double) voltage;
                String formattedEUt = formatEUtVal(posEUt);
                String formattedAmps = formatAmps(amps, tier);
                return switch (this) {
                    case EUT -> String.format("§a+%s §7(%s) §2(%s)", formattedEUt, formattedAmps, genTag);
                    case AMPS -> String.format("§a+%s §2(%s)", formattedAmps, genTag);
                    case BOTH -> String.format("§a+%s §7(%s) §2(%s)", formattedEUt, formattedAmps, genTag);
                };
            } else {
                double amps = totalEUt / (double) voltage;
                String formattedEUt = formatEUtVal(totalEUt);
                String formattedAmps = formatAmps(amps, tier);
                return switch (this) {
                    case EUT -> String.format("§e%s §7(%s)", formattedEUt, formattedAmps);
                    case AMPS -> String.format("§e%s", formattedAmps);
                    case BOTH -> String.format("§e%s §7(%s)", formattedEUt, formattedAmps);
                };
            }
        }
    }

    /**
     * Flexible rate time units for scaling and rendering ingredient flow rates.
     * Supports /t (tick), /s (second), /min (minute), /h (hour), /d (day), 1x (per craft).
     */
    public enum RateUnit {
        PER_TICK("/t", 0.05, "gui.gtcalcboard.unit.per_tick"),
        PER_SECOND("/s", 1.0, "gui.gtcalcboard.unit.per_second"),
        PER_MINUTE("/min", 60.0, "gui.gtcalcboard.unit.per_minute"),
        PER_HOUR("/h", 3600.0, "gui.gtcalcboard.unit.per_hour"),
        PER_DAY("/d", 86400.0, "gui.gtcalcboard.unit.per_day"),
        PER_RECIPE("1x", 1.0, "gui.gtcalcboard.unit.per_recipe");

        private final String suffix;
        private final double factor;
        private final String translationKey;

        RateUnit(String suffix, double factor, String translationKey) {
            this.suffix = suffix;
            this.factor = factor;
            this.translationKey = translationKey;
        }

        public String getSuffix() {
            return suffix;
        }

        public double getFactor() {
            return factor;
        }

        public String getTranslationKey() {
            return translationKey;
        }

        public boolean isRecipeBatchMode() {
            return this == PER_RECIPE;
        }

        public RateUnit next() {
            RateUnit[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    /**
     * Represents the Steam Processing Mode for GregTech CEu steam-era machines.
     */
    public enum SteamMode {
        NONE("Electric", "§f", 1.0, 0xFFFFFFFF),
        LOW_PRESSURE("LP Steam", "§6", 2.0, 0xFFD28C38),
        HIGH_PRESSURE("HP Steam", "§7", 1.0, 0xFFAAAAAA);

        private final String displayName;
        private final String formatCode;
        private final double durationMultiplier;
        private final int color;

        SteamMode(String displayName, String formatCode, double durationMultiplier, int color) {
            this.displayName = displayName;
            this.formatCode = formatCode;
            this.durationMultiplier = durationMultiplier;
            this.color = color;
        }

        public boolean isSteam() {
            return this != NONE;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getFormatCode() {
            return formatCode;
        }

        public double getDurationMultiplier() {
            return durationMultiplier;
        }

        public int getColor() {
            return color;
        }

        public String getShortName() {
            return this == HIGH_PRESSURE ? "HP" : (this == LOW_PRESSURE ? "LP" : "EL");
        }

        public static SteamMode fromString(String name) {
            if (name == null) return NONE;
            try {
                return valueOf(name.toUpperCase());
            } catch (IllegalArgumentException e) {
                return NONE;
            }
        }
    }

    /**
     * Defines the external supply behavior of a Junction/Reroute node.
     */
    public enum Supply {
        NONE("gui.gtcalcboard.junction.supply_mode.none", false, false),
        INFINITE("gui.gtcalcboard.junction.supply_mode.infinite", true, false),
        FIXED_RATE("gui.gtcalcboard.junction.supply_mode.fixed_rate", true, false),
        VOID_SINK("gui.gtcalcboard.junction.supply_mode.void_sink", false, true),
        FIXED_DRAIN("gui.gtcalcboard.junction.supply_mode.fixed_drain", false, true),
        LINKED_JUNCTION("gui.gtcalcboard.junction.supply_mode.linked_junction", true, false);

        private final String translationKey;
        private final boolean isExternal;
        private final boolean isSink;

        Supply(String translationKey, boolean isExternal) {
            this(translationKey, isExternal, false);
        }

        Supply(String translationKey, boolean isExternal, boolean isSink) {
            this.translationKey = translationKey;
            this.isExternal = isExternal;
            this.isSink = isSink;
        }

        public String getTranslationKey() {
            return translationKey;
        }

        public boolean isExternal() {
            return isExternal;
        }

        public boolean isSink() {
            return isSink;
        }

        public boolean isFixedDrain() {
            return this == FIXED_DRAIN;
        }
    }

    /**
     * Display modes for the top toolbar widget.
     * Controls whether buttons render in full text, compact icon-only mode, or automatically adapt.
     */
    public enum ToolbarMode {
        AUTO("gui.gtcalcboard.toolbar.auto"),
        COMPACT("gui.gtcalcboard.toolbar.compact"),
        FULL("gui.gtcalcboard.toolbar.full");

        private final String translationKey;

        ToolbarMode(String translationKey) {
            this.translationKey = translationKey;
        }

        public String getTranslationKey() {
            return translationKey;
        }

        public String getDisplayName() {
            return net.minecraft.network.chat.Component.translatable(translationKey).getString();
        }

        public ToolbarMode next() {
            ToolbarMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    /**
     * Visual mode for canvas wire pulse flow animations.
     */
    public enum WireAnimation {
        RATE_MODULATED("gui.gtcalcboard.wire_anim.rate_modulated"),
        UNIFORM_LEGACY("gui.gtcalcboard.wire_anim.uniform"),
        DISABLED("gui.gtcalcboard.wire_anim.disabled");

        private final String translationKey;

        WireAnimation(String translationKey) {
            this.translationKey = translationKey;
        }

        public String getTranslationKey() {
            return translationKey;
        }

        public String getDisplayName() {
            return Component.translatable(translationKey).getString();
        }

        public WireAnimation next() {
            WireAnimation[] values = values();
            return values[(this.ordinal() + 1) % values.length];
        }
    }

    /**
     * Color preset palette for customizable canvas wires and connection themes.
     * Provides ARGB color codes and localization keys.
     */
    public enum WireColors {
        CYAN("cyan", 0xFF00E5FF, "gui.gtcalcboard.color.cyan"),
        GREEN("green", 0xFF00E676, "gui.gtcalcboard.color.green"),
        GOLD("gold", 0xFFFFD700, "gui.gtcalcboard.color.gold"),
        VIOLET("violet", 0xFFB388FF, "gui.gtcalcboard.color.violet"),
        ORANGE("orange", 0xFFFFAA00, "gui.gtcalcboard.color.orange"),
        ICE_BLUE("ice_blue", 0xFF80D8FF, "gui.gtcalcboard.color.ice_blue"),
        CRIMSON("crimson", 0xFFFF5252, "gui.gtcalcboard.color.crimson"),
        WHITE("white", 0xFFE0E0E0, "gui.gtcalcboard.color.white");

        private final String id;
        private final int argb;
        private final String translationKey;

        WireColors(String id, int argb, String translationKey) {
            this.id = id;
            this.argb = argb;
            this.translationKey = translationKey;
        }

        public String getId() {
            return id;
        }

        public int getArgb() {
            return argb;
        }

        public String getTranslationKey() {
            return translationKey;
        }

        public Component getDisplayName() {
            return Component.translatable(translationKey);
        }

        public static WireColors fromId(String id, WireColors fallback) {
            if (id == null) return fallback;
            for (WireColors p : values()) {
                if (p.id.equalsIgnoreCase(id) || p.name().equalsIgnoreCase(id)) {
                    return p;
                }
            }
            return fallback;
        }
    }
}
