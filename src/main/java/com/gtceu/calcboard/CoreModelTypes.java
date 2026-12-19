package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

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

    /** What drives a recipe. */
    public enum Energy {
        ELECTRIC_EU("EU/t"),   // GregTech electric
        ELECTRIC_FE("FE/t"),   // Thermal / Mekanism RF
        KINETIC_SU("SU"),      // Create stress units
        HEAT_OR_SELF("Steam"), // steam boilers and self-burning generators
        MANA("Mana/t"),
        NONE("-");             // crafting table, campfire and other unpowered recipes

        private final String unitLabel;

        Energy(String unitLabel) {
            this.unitLabel = unitLabel;
        }

        public String getUnitLabel() {
            return unitLabel;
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
                net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id);
                if (item != null && item != net.minecraft.world.item.Items.AIR) return item.getDescription();
            } catch (Throwable ignored) {} // no registry in tests or without Star Technology
            return Component.translatable("gui.gtcalcboard.threading.helix." + name().toLowerCase(java.util.Locale.ROOT));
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
            double amps = totalEUt / (double) tier.getVoltage();
            String head = node.isGenerator() ? "§a+" : "§e";
            String eut = CoreUtil.Numbers.formatEUt(totalEUt);
            String ampsText = CoreUtil.Numbers.formatAmps(amps, tier);
            String ampsFull = (Math.abs(amps) >= 10_000.0 || (Math.abs(amps) < 0.0001 && amps != 0.0))
                    ? ampsText
                    : String.format(java.util.Locale.ROOT, "%.1fA %s", amps, tier.getName());

            if (node.isModule()) {
                String tag = Component.translatable(node.isGenerator() ? "gui.gtcalcboard.gen_tag" : "gui.gtcalcboard.drain_tag").getString();
                return head + switch (this) {
                    case EUT -> eut + " §7(" + tag + ")";
                    case AMPS -> ampsFull + " §7(" + tag + ")";
                    case BOTH -> eut + " §7(" + ampsText + ", " + tag + ")";
                };
            }
            return head + switch (this) {
                case EUT -> eut + " §7(" + tier.getName() + ")";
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
            String amps = CoreUtil.Numbers.formatAmps(shown / (double) tier.getVoltage(), tier);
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
            return nextOf(this);
        }
    }

    /** Steam-era GregTech machines: electric, low or high pressure steam. */
    public enum SteamMode {
        NONE("Electric", "§f", 1.0),
        LOW_PRESSURE("LP Steam", "§6", 2.0),
        HIGH_PRESSURE("HP Steam", "§7", 1.0);

        private final String displayName;
        private final String formatCode;
        private final double durationMultiplier;

        SteamMode(String displayName, String formatCode, double durationMultiplier) {
            this.displayName = displayName;
            this.formatCode = formatCode;
            this.durationMultiplier = durationMultiplier;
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
    }

    /** Where a junction gets its supply from, or whether it drains. */
    public enum Supply {
        NONE("gui.gtcalcboard.junction.supply_mode.none", false),
        INFINITE("gui.gtcalcboard.junction.supply_mode.infinite", true),
        FIXED_RATE("gui.gtcalcboard.junction.supply_mode.fixed_rate", true),
        VOID_SINK("gui.gtcalcboard.junction.supply_mode.void_sink", false),
        FIXED_DRAIN("gui.gtcalcboard.junction.supply_mode.fixed_drain", false),
        LINKED_JUNCTION("gui.gtcalcboard.junction.supply_mode.linked_junction", true);

        private final String translationKey;
        private final boolean isExternal;

        Supply(String translationKey, boolean isExternal) {
            this.translationKey = translationKey;
            this.isExternal = isExternal;
        }

        public String getTranslationKey() {
            return translationKey;
        }

        public boolean isExternal() {
            return isExternal;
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
}
