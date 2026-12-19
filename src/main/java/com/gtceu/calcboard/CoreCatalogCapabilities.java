package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

public class CoreCatalogCapabilities {

    private static final CoreCatalogCapabilities INSTANCE = new CoreCatalogCapabilities();

    /** GTRegistries.MACHINES and its get(ResourceLocation), found by reflection because GregTech is optional. */
    private static final Field MACHINES_FIELD;
    private static final Method GET_MACHINE_METHOD;

    static {
        Field mField = null;
        Method getM = null;
        try {
            mField = Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries", false, CoreCatalogCapabilities.class.getClassLoader())
                    .getField("MACHINES");
            getM = mField.getType().getMethod("get", ResourceLocation.class);
        } catch (ReflectiveOperationException | LinkageError ignored) {}
        MACHINES_FIELD = mField;
        GET_MACHINE_METHOD = getM;
    }

    private final Map<ResourceLocation, Capability> capabilities = new ConcurrentHashMap<>();
    private boolean baked = false;
    private Map<ResourceLocation, CategoryBuilder> currentBuilders = null;

    public static CoreCatalogCapabilities getInstance() {
        return INSTANCE;
    }

    private CoreCatalogCapabilities() {
        initTestDefaults();
    }

    public Capability getCapability(ResourceLocation categoryId) {
        if (categoryId == null) return Capability.DEFAULT;
        Capability cap = capabilities.get(categoryId);
        return cap != null ? cap : buildFallback(categoryId);
    }

    public boolean isBaked() {
        return baked || !capabilities.isEmpty();
    }

    public synchronized void reset() {
        capabilities.clear();
        baked = false;
        initTestDefaults();
    }

    /** During {@link #bake} this returns the shared builder for the category; otherwise a throwaway one. */
    public CategoryBuilder getOrCreateBuilder(ResourceLocation categoryId) {
        if (currentBuilders != null && categoryId != null) return currentBuilders.computeIfAbsent(categoryId, CategoryBuilder::new);
        return new CategoryBuilder(categoryId);
    }

    /** Works out, for every recipe category, which machines can run it and what options they have. */
    public synchronized void bake(Object emiRecipeManager) {
        CalcBoard.LOGGER.info("[GTCalcBoard] [CoreCatalogCapabilities] Starting pre-baking capability matrix...");
        CoreCatalogMultiblocks.reinitialize(emiRecipeManager);

        Map<ResourceLocation, CategoryBuilder> builders = new HashMap<>();
        currentBuilders = builders;
        CoreMods.ViewerBridges.getActiveBridges().forEach(bridge -> bridge.discoverCategoryWorkstations((catId, ws) -> {
            CategoryBuilder b = builders.computeIfAbsent(catId, CategoryBuilder::new);
            b.addWorkstation(ws, CoreCatalogMultiblocks.inspectAndRegisterMachine(ws, queryMachineDefinition(ws), catId));
            if (CoreCatalogMultiblocks.isCoilMultiblock(ws)) {
                b.canUseCoils = true;
                CoreCatalogMultiblocks.registerCoilCategory(catId);
            }
            if (CoreCatalogMultiblocks.isTurbineMachine(ws) && CoreCatalogMultiblocks.isTurbineRecipeCategory(catId)) b.isTurbine = true;
        }));

        for (CoreMods.Adapter adapter : CoreMods.getAllLoadedAdapters()) {
            try {
                adapter.enrichCapabilities(this, emiRecipeManager);
            } catch (Exception e) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] [CoreCatalogCapabilities] Adapter '{}' enrichCapabilities failed: {}", adapter.getModId(), e.getMessage());
            }
        }
        for (ResourceLocation catId : CoreCatalogMultiblocks.getAllCoilCategories()) {
            CategoryBuilder b = builders.computeIfAbsent(catId, CategoryBuilder::new);
            b.canUseCoils = true;
            b.hasMultiblockOption = true;
        }
        for (ResourceLocation catId : CoreCatalogMultiblocks.getAllTurbineCategories()) {
            CategoryBuilder b = builders.computeIfAbsent(catId, CategoryBuilder::new);
            b.isTurbine = true;
            b.hasMultiblockOption = true;
            CoreModelTypes.Voltage t = CoreCatalogMultiblocks.getTurbineBaseTier(catId);
            if (t != null) b.turbineBaseTier = t;
            Double prod = CoreCatalogMultiblocks.getTurbineBaseProduction(catId);
            if (prod != null && prod > 0) b.turbineBaseProduction = prod;
        }

        Map<ResourceLocation, Capability> newMap = new HashMap<>();
        builders.forEach((id, b) -> newMap.put(id, b.build()));
        currentBuilders = null;

        if (newMap.isEmpty()) {
            CalcBoard.LOGGER.info("[GTCalcBoard] [CoreCatalogCapabilities] Pre-baking deferred: recipe list not yet available.");
            return;
        }
        capabilities.clear();
        capabilities.putAll(newMap);
        baked = true;
        CalcBoard.LOGGER.info("[GTCalcBoard] [CoreCatalogCapabilities] Pre-baking completed successfully. Total baked categories: {}", capabilities.size());
    }

    private static boolean isThermalNamespace(ResourceLocation id) {
        String ns = id != null ? id.getNamespace().toLowerCase(Locale.ROOT) : "";
        return ns.equals("thermal") || ns.equals("thermal_expansion") || ns.equals("systeams") || ns.equals("cofh_core");
    }

    /** A guess from the category id alone, for categories the bake did not see. */
    private Capability buildFallback(ResourceLocation categoryId) {
        boolean isCoil = CoreCatalogMultiblocks.isCoilRecipeCategory(categoryId);
        boolean isTurbine = CoreCatalogMultiblocks.isTurbineRecipeCategory(categoryId);
        Double prod = isTurbine ? CoreCatalogMultiblocks.getTurbineBaseProduction(categoryId) : null;
        return new Capability(categoryId, Collections.emptyList(), null, true, isCoil || isTurbine, isCoil, isTurbine,
                isThermalNamespace(categoryId), false, false, null, null,
                isTurbine ? CoreCatalogMultiblocks.getTurbineBaseTier(categoryId) : null, prod != null ? prod : 0.0);
    }

    /** Built-in categories, used in tests and until the recipe viewers have been read. Plain names are gtceu ids. */
    private void initTestDefaults() {
        for (String cat : List.of("electric_blast_furnace", "pyrolyse_oven", "cracker", "multi_smelter")) {
            gt(cat, cat, false, true, true, false, null, 0.0, cat);
        }
        gt("large_chemical_reactor", "large_chemical_reactor", false, true, true, false, null, 0.0,
                "large_chemical_reactor", "extreme_chemical_reactor", "incomprehensible_chemical_reactor");
        gt("chemical_reactor", "chemical_reactor", true, true, true, false, null, 0.0,
                "chemical_reactor", "large_chemical_reactor", "extreme_chemical_reactor", "incomprehensible_chemical_reactor");
        gt("alloy_blast_smelter", "alloy_blast_smelter", false, true, true, false, null, 0.0,
                "alloy_blast_smelter", "super_abs", "mega_abs", "ultimate_abs");
        for (String cat : List.of("steam_turbine", "steam_turbine_fuels")) {
            gt(cat, "steam_large_turbine", true, true, false, true, CoreModelTypes.Voltage.HV, 1024.0,
                    "lv_steam_turbine", "mv_steam_turbine", "hv_steam_turbine", "steam_large_turbine", "large_steam_turbine");
        }
        for (String cat : List.of("gas_turbine", "gas_turbine_fuels")) {
            gt(cat, "gas_large_turbine", true, true, false, true, CoreModelTypes.Voltage.EV, 4096.0,
                    "lv_gas_turbine", "mv_gas_turbine", "hv_gas_turbine", "gas_large_turbine", "large_gas_turbine");
        }
        for (String cat : List.of("combustion_generator", "combustion_generator_fuels")) {
            gt(cat, "large_combustion_engine", true, true, false, false, CoreModelTypes.Voltage.EV, 4096.0,
                    "lv_combustion", "mv_combustion", "hv_combustion", "large_combustion_engine", "extreme_combustion_engine");
        }
        for (String cat : List.of("plasma_turbine", "plasma_generator_fuels")) {
            gt(cat, "plasma_large_turbine", false, true, false, true, CoreModelTypes.Voltage.IV, 16384.0,
                    "plasma_large_turbine", "large_plasma_turbine", "supreme_plasma_turbine", "nyinsane_plasma_turbine");
        }
        ResourceLocation lapidary = ResourceLocation.tryParse("thermal:dynamo_lapidary");
        registerMockCategory(ResourceLocation.tryParse("thermal:lapidary_fuel"), List.of(lapidary), lapidary,
                true, false, false, false, true, false, false, null, null, null, 0.0);
        gt("rock_filtrator", "rock_filtrator", false, true, false, false, null, 0.0, "rock_filtrator");
        for (String cat : List.of("macerator", "ore_crushing", "macerator_recycling")) steam(cat, "macerator", true, "large_macerator");
        steam("compressor", "compressor", false);
        steam("alloy_smelter", "alloy_smelter", true, "combination_smelter");
        for (String machine : List.of("extractor", "forge_hammer", "ore_washer", "rock_breaker")) steam(machine, machine, false);
        gt("thermal_centrifuge", "lv_thermal_centrifuge", true, false, false, false, null, 0.0,
                "lv_thermal_centrifuge", "mv_thermal_centrifuge", "hv_thermal_centrifuge");
        gt("centrifuge", "mv_centrifuge", true, false, false, false, null, 0.0, "mv_centrifuge", "hv_centrifuge");
    }

    private static ResourceLocation gtId(String path) {
        return path != null ? ResourceLocation.tryParse("gtceu:" + path) : null;
    }

    private void gt(String cat, String defWs, boolean single, boolean multi, boolean coil, boolean turbine,
                    CoreModelTypes.Voltage tier, double prod, String... ws) {
        registerMockCategory(gtId(cat), Arrays.stream(ws).map(CoreCatalogCapabilities::gtId).toList(), gtId(defWs),
                single, multi, coil, turbine, false, false, false, null, null, tier, prod);
    }

    /** A machine line with low and high pressure steam versions: lp_steam_X, hp_steam_X, lv_X, then extras. */
    private void steam(String cat, String machine, boolean multi, String... extra) {
        List<ResourceLocation> ws = new ArrayList<>(List.of(gtId("lp_steam_" + machine), gtId("hp_steam_" + machine), gtId("lv_" + machine)));
        for (String e : extra) ws.add(gtId(e));
        registerMockCategory(gtId(cat), List.copyOf(ws), gtId("lv_" + machine), true, multi, false, false, false, true, true,
                gtId("lp_steam_" + machine), gtId("hp_steam_" + machine), null, 0.0);
    }

    public void registerMockCategory(ResourceLocation catId, List<ResourceLocation> ws, ResourceLocation defWs,
                                     boolean single, boolean multi, boolean coil, boolean turbine, boolean thermal,
                                     boolean hasLp, boolean hasHp, ResourceLocation lpWs, ResourceLocation hpWs,
                                     CoreModelTypes.Voltage tTier, double tProd) {
        capabilities.put(catId, new Capability(catId, ws, defWs, single, multi, coil, turbine, thermal, hasLp, hasHp, lpWs, hpWs, tTier, tProd));
    }

    private static Object queryMachineDefinition(ResourceLocation ws) {
        if (MACHINES_FIELD == null || GET_MACHINE_METHOD == null || ws == null) return null;
        try {
            Object machinesReg = MACHINES_FIELD.get(null);
            if (machinesReg != null) {
                GET_MACHINE_METHOD.setAccessible(true);
                return GET_MACHINE_METHOD.invoke(machinesReg, ws);
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {}
        return null;
    }

    /** Collects what is known about one category while baking; the adapters fill in the public fields. */
    public static class CategoryBuilder {
        public final ResourceLocation categoryId;
        public final List<ResourceLocation> workstations = new ArrayList<>();
        public ResourceLocation defaultWorkstation = null;
        public boolean hasSingleblockOption = false;
        public boolean hasMultiblockOption = false;
        public boolean canUseCoils = false;
        public boolean isTurbine = false;
        public boolean isThermal;
        public boolean hasLowPressureSteamOption = false;
        public boolean hasHighPressureSteamOption = false;
        public ResourceLocation lowPressureWorkstation = null;
        public ResourceLocation highPressureWorkstation = null;
        public CoreModelTypes.Voltage turbineBaseTier = null;
        public double turbineBaseProduction = 0.0;

        public CategoryBuilder(ResourceLocation categoryId) {
            this.categoryId = categoryId;
            this.isThermal = isThermalNamespace(categoryId);
        }

        /** A machine named like the category goes first and becomes the default. */
        public void addWorkstation(ResourceLocation ws, boolean isMb) {
            if (ws == null) return;
            if (ws.getPath().equalsIgnoreCase(categoryId.getPath())) {
                workstations.remove(ws);
                workstations.add(0, ws);
                defaultWorkstation = ws;
            } else if (!workstations.contains(ws)) {
                workstations.add(ws);
            }
            if (isMb) hasMultiblockOption = true;
            else hasSingleblockOption = true;
            if (defaultWorkstation == null) defaultWorkstation = ws;
        }

        Capability build() {
            // Order: the machine named like the category, then multiblocks (plain before large/mega/advanced), then by id.
            workstations.sort((a, b) -> {
                boolean aExact = a.getPath().equalsIgnoreCase(categoryId.getPath());
                boolean bExact = b.getPath().equalsIgnoreCase(categoryId.getPath());
                if (aExact != bExact) return aExact ? -1 : 1;
                boolean aMb = CoreCatalogMultiblocks.isMultiblock(a);
                boolean bMb = CoreCatalogMultiblocks.isMultiblock(b);
                if (aMb != bMb) return aMb ? -1 : 1;
                if (aMb && isAdvanced(a) != isAdvanced(b)) return isAdvanced(a) ? 1 : -1;
                return a.toString().compareTo(b.toString());
            });
            // Default: the single-block machine named like the category, else the first single block, else the first machine.
            if (!workstations.isEmpty()) {
                ResourceLocation best = null;
                for (ResourceLocation ws : workstations) {
                    if (CoreCatalogMultiblocks.isMultiblock(ws)) continue;
                    if (ws.getPath().equalsIgnoreCase(categoryId.getPath())) {
                        best = ws;
                        break;
                    }
                    if (best == null) best = ws;
                }
                defaultWorkstation = best != null ? best : workstations.get(0);
            }
            return new Capability(categoryId, Collections.unmodifiableList(workstations),
                    defaultWorkstation != null ? defaultWorkstation : workstations.isEmpty() ? null : workstations.get(0),
                    hasSingleblockOption, hasMultiblockOption, canUseCoils, isTurbine, isThermal,
                    hasLowPressureSteamOption, hasHighPressureSteamOption, lowPressureWorkstation, highPressureWorkstation,
                    turbineBaseTier, turbineBaseProduction);
        }

        private static boolean isAdvanced(ResourceLocation id) {
            String path = id.getPath().toLowerCase(Locale.ROOT);
            return path.startsWith("large_") || path.startsWith("mega_") || path.startsWith("advanced_") || path.startsWith("yielding_");
        }
    }

    /** What a recipe category can run on: its machines, single/multiblock, coils, turbine, steam and thermal options. */
    public record Capability(
            ResourceLocation categoryId,
            List<ResourceLocation> availableWorkstations,
            ResourceLocation defaultWorkstation,
            boolean hasSingleblockOption,
            boolean hasMultiblockOption,
            boolean canUseCoils,
            boolean isTurbine,
            boolean isThermal,
            boolean hasLowPressureSteamOption,
            boolean hasHighPressureSteamOption,
            ResourceLocation lowPressureWorkstation,
            ResourceLocation highPressureWorkstation,
            CoreModelTypes.Voltage turbineBaseTier,
            double turbineBaseProduction
    ) {

        public static final Capability DEFAULT = new Capability(null, Collections.emptyList(), null,
                true, false, false, false, false, false, false, null, null, null, 0.0);

        /** The addon tabs to show for this node. */
        public List<CoreCatalogAddon.Category> getActiveCategoriesForNode(CoreModelNode node) {
            if (node == null) return new ArrayList<>(CoreCatalogAddon.Category.values());
            List<CoreCatalogAddon.Category> cats = new ArrayList<>();
            if (isThermal) {
                cats.add(CoreCatalogAddon.Category.THERMAL_AUGMENT);
                cats.add(CoreCatalogAddon.Category.CUSTOM);
                return cats;
            }

            boolean isMb = node.isMultiblock() || node.hasMultiblockOption() || hasMultiblockOption;
            boolean isTurbineNode = (isTurbine && (node.getMachineIcon() == null || CoreCatalogMultiblocks.isTurbineMachine(node.getMachineIcon()))) || node.isTurbine();
            if (isTurbineNode) {
                if (!isMb) return List.of(CoreCatalogAddon.Category.CUSTOM);
                cats.add(CoreCatalogAddon.Category.ROTOR);
                cats.add(CoreCatalogAddon.Category.MAINTENANCE);
                CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
                if (adapter != null && adapter.isPlasmaTurbine(node)) cats.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
                cats.add(CoreCatalogAddon.Category.CUSTOM);
                return cats;
            }

            if (node.isFusion() || node.getRequiredReflectorTier() > 0) {
                cats.addAll(List.of(CoreCatalogAddon.Category.REFLECTOR, CoreCatalogAddon.Category.ENERGY_HATCH, CoreCatalogAddon.Category.HATCH_BUS,
                        CoreCatalogAddon.Category.PARALLEL, CoreCatalogAddon.Category.MAINTENANCE, CoreCatalogAddon.Category.CUSTOM));
                return cats;
            }

            if (isMb) {
                ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
                var def = mbId != null ? CoreCatalogParts.Structures.getStructure(mbId) : null;
                boolean isSteamMb = (node.getSteamMode() != null && node.getSteamMode().isSteam()) || (mbId != null && CoreCatalogMultiblocks.isSteamMultiblock(mbId));
                CoreModelTypes.Energy energy = node.getEnergyType();
                if (!isSteamMb && !node.isTurbine() && energy != CoreModelTypes.Energy.NONE && energy != CoreModelTypes.Energy.KINETIC_SU) {
                    cats.add(CoreCatalogAddon.Category.ENERGY_HATCH);
                }
                cats.add(CoreCatalogAddon.Category.HATCH_BUS);
                CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
                boolean supportsCoil = (adapter == null || adapter.canUseCoils(node)) && !node.isGenerator()
                        && (CoreCatalogMultiblocks.isCoilMultiblock(mbId) || (mbId == null && canUseCoils) || node.getRecipeTemperature() > 0);
                if (supportsCoil) cats.add(CoreCatalogAddon.Category.COIL);
                boolean supportsPar = mbId != null
                        ? CoreCatalogMultiblocks.supportsParallelHatch(mbId) || (def != null && def.supportsAbility("PARALLEL_HATCH"))
                        : CoreCatalogMultiblocks.supportsParallelHatch(null, node.getAvailableWorkstations(), node.getRecipeCategoryId());
                if (!isSteamMb && supportsPar) cats.add(CoreCatalogAddon.Category.PARALLEL);
                if (!isSteamMb && (def == null || def.supportsAbility("MAINTENANCE") || def.maintenanceSlotCount() > 0 || energy != CoreModelTypes.Energy.NONE)) {
                    cats.add(CoreCatalogAddon.Category.MAINTENANCE);
                }
                if (node.hasThreading()) cats.add(CoreCatalogAddon.Category.THREADING);
                cats.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
            } else if (node.hasThreading()) {
                cats.add(CoreCatalogAddon.Category.THREADING);
            }
            cats.add(CoreCatalogAddon.Category.CUSTOM);
            return cats;
        }

        public boolean supportsSteamMode() {
            return hasLowPressureSteamOption || hasHighPressureSteamOption;
        }
    }
}
