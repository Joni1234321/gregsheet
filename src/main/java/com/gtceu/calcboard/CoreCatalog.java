package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;

public final class CoreCatalog {
    private CoreCatalog() {}

    /** Client-side recipes and language, kept behind an interface so the core has no client code. */
    public interface LevelRecipes {

        boolean isRecipeBakingComplete();

        void collectClientRecipes(Consumer<ItemStack> collector);

        ItemStack getRecipeResultItem(Recipe<?> recipe);

        String getSelectedLanguage();

        default net.minecraft.core.RegistryAccess getRegistryAccess() {
            return null;
        }
    }

    public static final class NativeSearch {

        private NativeSearch() {}

        public static CoreModelRecipe.Searchable createRecipe(
                CoreModelNode templateNode,
                ResourceLocation itemId,
                String categoryId,
                String categoryName,
                Supplier<CoreModelNode> nodeSupplier
        ) {
            String displayName = templateNode.getName();

            List<String> inputNames = new ArrayList<>();
            List<ResourceLocation> inputIds = new ArrayList<>();
            populateStackMetadata(templateNode.getInputs(), inputNames, inputIds);

            List<String> outputNames = new ArrayList<>();
            List<ResourceLocation> outputIds = new ArrayList<>();
            populateStackMetadata(templateNode.getOutputs(), outputNames, outputIds);
            if (itemId != null) {
                outputIds.add(itemId);
                outputNames.add(displayName.toLowerCase(Locale.ROOT));
            }

            StringBuilder ws = new StringBuilder();
            if (templateNode.getMachineIcon() != null) appendId(ws, templateNode.getMachineIcon());
            for (ResourceLocation id : templateNode.getAvailableWorkstations()) {
                if (id != null) appendId(ws, id);
            }

            return new CoreModelRecipe.Searchable(
                    nodeSupplier,
                    ResourceLocation.tryParse("gtcalcboard:native/" + (itemId != null ? itemId.getNamespace() + "/" + itemId.getPath() : "node")),
                    displayName,
                    (itemId != null ? itemId.getNamespace() : "minecraft").intern(),
                    categoryId != null ? categoryId.intern() : "",
                    categoryName != null ? categoryName.intern() : "",
                    buildSearchIndex(inputNames, inputIds, displayName, templateNode),
                    buildSearchIndex(outputNames, outputIds, displayName, templateNode),
                    inputIds.toArray(new ResourceLocation[0]),
                    outputIds.toArray(new ResourceLocation[0]),
                    inputNames.toArray(new String[0]),
                    outputNames.toArray(new String[0]),
                    true,
                    ws.toString().trim()
            );
        }

        private static void appendId(StringBuilder sb, ResourceLocation id) {
            sb.append(id.toString().toLowerCase(Locale.ROOT)).append(' ').append(id.getPath().toLowerCase(Locale.ROOT)).append(' ');
        }

        private static void populateStackMetadata(List<CoreModelRecipe.Stack> stacks, List<String> names, List<ResourceLocation> ids) {
            for (CoreModelRecipe.Stack stack : stacks) {
                if (stack == null) continue;
                if (stack.getId() != null) ids.add(stack.getId());
                if (stack.getDisplayName() != null && !stack.getDisplayName().isEmpty()) {
                    names.add(stack.getDisplayName().toLowerCase(Locale.ROOT));
                }
                if (stack.isStressUnit()) names.addAll(List.of("su", "stress", "units", "kinetic"));
            }
        }

        private static String buildSearchIndex(List<String> names, List<ResourceLocation> ids, String displayName, CoreModelNode node) {
            StringBuilder sb = new StringBuilder();
            for (String name : names) sb.append(name).append(' ');
            for (ResourceLocation id : ids) appendId(sb, id);
            sb.append(displayName.toLowerCase(Locale.ROOT)).append(' ');
            if (node.isGenerator()) sb.append("generator generator_node ");
            if (node.getEnergyType() != null) sb.append(node.getEnergyType().name().toLowerCase(Locale.ROOT)).append(' ');
            return sb.toString().trim();
        }
    }

    /** Base voltage tier and base EU/t output of the large turbines, by controller or recipe type id. */
    public static final class Turbines {

        private static final Map<ResourceLocation, CoreModelTypes.Voltage> TURBINE_BASE_TIERS = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, Double> TURBINE_BASE_PRODUCTIONS = new ConcurrentHashMap<>();

        /** Known turbine ids, used when nothing was registered for an id. */
        private static final Map<ResourceLocation, CoreModelTypes.Voltage> KNOWN_TIERS = new HashMap<>();

        static {
            known(CoreModelTypes.Voltage.EV, "gtceu:large_gas_turbine", "gtceu:gas_large_turbine", "gtceu:gas_turbine", "gtceu:gas_turbine_fuels");
            known(CoreModelTypes.Voltage.IV, "gtceu:large_plasma_turbine", "gtceu:plasma_large_turbine", "gtceu:supreme_plasma_turbine",
                    "start_core:supreme_plasma_turbine", "gtceu:nyinsane_plasma_turbine", "start_core:nyinsane_plasma_turbine",
                    "gtceu:plasma_turbine", "gtceu:plasma_generator", "gtceu:plasma_generator_fuels");
            known(CoreModelTypes.Voltage.HV, "gtceu:large_steam_turbine", "gtceu:steam_large_turbine", "gtceu:steam_turbine",
                    "gtceu:steam_turbine_fuels", "gtceu:steam_turbine_superheated");
        }

        private static void known(CoreModelTypes.Voltage tier, String... ids) {
            for (String id : ids) KNOWN_TIERS.put(ResourceLocation.tryParse(id), tier);
        }

        private Turbines() {}

        public static CoreModelTypes.Voltage classifyTurbineId(ResourceLocation id) {
            return id == null ? null : KNOWN_TIERS.get(id);
        }

        public static void registerTurbineTierAndProduction(ResourceLocation id, CoreModelTypes.Voltage baseTier, double baseProduction) {
            if (id == null) return;
            if (baseTier != null) TURBINE_BASE_TIERS.put(id, baseTier);
            if (baseProduction > 0) TURBINE_BASE_PRODUCTIONS.put(id, baseProduction);
        }

        public static void clear() {
            TURBINE_BASE_TIERS.clear();
            TURBINE_BASE_PRODUCTIONS.clear();
        }

        public static void registerBaselineTurbines() {
            turbine("gtceu:large_steam_turbine", "gtceu:steam_turbine", CoreModelTypes.Voltage.HV, 1024.0);
            turbine("gtceu:steam_large_turbine", "gtceu:steam_turbine_fuels", CoreModelTypes.Voltage.HV, 1024.0);
            turbine(null, "gtceu:steam_turbine_superheated", CoreModelTypes.Voltage.HV, 1024.0);
            turbine("gtceu:large_gas_turbine", "gtceu:gas_turbine", CoreModelTypes.Voltage.EV, 4096.0);
            turbine("gtceu:gas_large_turbine", "gtceu:gas_turbine_fuels", CoreModelTypes.Voltage.EV, 4096.0);
            turbine("gtceu:large_plasma_turbine", "gtceu:plasma_turbine", CoreModelTypes.Voltage.IV, 16384.0);
            turbine("gtceu:plasma_large_turbine", "gtceu:plasma_generator", CoreModelTypes.Voltage.IV, 16384.0);
            turbine(null, "gtceu:plasma_generator_fuels", CoreModelTypes.Voltage.IV, 16384.0);
            turbine("gtceu:supreme_plasma_turbine", null, CoreModelTypes.Voltage.IV, 98304.0);
            turbine("start_core:supreme_plasma_turbine", null, CoreModelTypes.Voltage.IV, 98304.0);
            turbine("gtceu:nyinsane_plasma_turbine", null, CoreModelTypes.Voltage.IV, 196608.0);
            turbine("start_core:nyinsane_plasma_turbine", null, CoreModelTypes.Voltage.IV, 196608.0);
        }

        private static void turbine(String controller, String category, CoreModelTypes.Voltage tier, double production) {
            CoreCatalogMultiblocks.registerTurbine(controller != null ? ResourceLocation.tryParse(controller) : null,
                    category != null ? ResourceLocation.tryParse(category) : null, tier, production);
        }

        /** large_X_turbine and X_large_turbine name the same machine in different packs. */
        public static ResourceLocation getTurbineAlias(ResourceLocation id) {
            if (id == null) return null;
            String path = id.getPath();
            if (path.startsWith("large_") && path.endsWith("_turbine")) {
                String middle = path.substring("large_".length(), path.length() - "_turbine".length());
                return ResourceLocation.tryParse(id.getNamespace() + ":" + middle + "_large_turbine");
            } else if (path.endsWith("_large_turbine")) {
                String prefix = path.substring(0, path.length() - "_large_turbine".length());
                return ResourceLocation.tryParse(id.getNamespace() + ":large_" + prefix + "_turbine");
            }
            return null;
        }

        /** Looks up the id, then its alias. */
        private static <T> T lookup(Map<ResourceLocation, T> map, ResourceLocation id) {
            T value = map.get(id);
            if (value == null) {
                ResourceLocation alias = getTurbineAlias(id);
                if (alias != null) value = map.get(alias);
            }
            return value;
        }

        public static CoreModelTypes.Voltage getTurbineBaseTier(ResourceLocation id) {
            if (id == null) return null;
            CoreModelTypes.Voltage tier = lookup(TURBINE_BASE_TIERS, id);
            return tier != null ? tier : classifyTurbineId(id);
        }

        /** Falls back to twice the base tier's voltage. */
        public static Double getTurbineBaseProduction(ResourceLocation id) {
            if (id == null) return null;
            Double prod = lookup(TURBINE_BASE_PRODUCTIONS, id);
            if (prod != null) return prod;
            CoreModelTypes.Voltage tier = getTurbineBaseTier(id);
            return tier != null ? (double) (tier.getVoltage() * 2L) : null;
        }

        /** Tries the machine, the recipe type, then each workstation; HV if none is known. */
        private static <T> T firstKnown(CoreModelNode node, Function<ResourceLocation, T> get) {
            List<ResourceLocation> ids = new ArrayList<>();
            ids.add(node.getMachineIcon());
            ids.add(node.getRecipeCategoryId());
            ids.addAll(node.getAvailableWorkstations());
            for (ResourceLocation id : ids) {
                T value = get.apply(id);
                if (value != null) return value;
            }
            return null;
        }

        public static CoreModelTypes.Voltage getTurbineBaseTier(CoreModelNode node) {
            if (node == null) return CoreModelTypes.Voltage.HV;
            CoreModelTypes.Voltage tier = firstKnown(node, Turbines::getTurbineBaseTier);
            return tier != null ? tier : CoreModelTypes.Voltage.HV;
        }

        public static double getTurbineBaseProduction(CoreModelNode node) {
            if (node == null) return 1024.0;
            Double prod = firstKnown(node, id -> {
                Double p = getTurbineBaseProduction(id);
                return p != null && p > 0 ? p : null;
            });
            return prod != null ? prod : (double) (getTurbineBaseTier(node).getVoltage() * 2L);
        }

        public static boolean requiresMinimumBaseTier(ResourceLocation turbineId) {
            CoreModelTypes.Voltage baseTier = getTurbineBaseTier(turbineId);
            return baseTier != null && baseTier.ordinal() >= CoreModelTypes.Voltage.IV.ordinal();
        }
    }

    /** A machine's hardware setup (tier, overclock, parallel, addons...), copied onto other recipes. */
    public static class Template {
        private final String displayName;
        private final ResourceLocation machineId;
        private final CoreModelTypes.Voltage voltageTier;
        private final CoreModelTypes.Overclock overclockMode;
        private final int parallelLimit;
        private final CoreModelTypes.SteamMode steamMode;
        private final boolean isMultiblock;
        private final CoreModelProps.Store properties = new CoreModelProps.Store();
        private final List<CoreCatalogAddon> addons = new ArrayList<>();

        /** templateId is no longer used; kept so callers need not change. */
        public Template(String templateId, String displayName, ResourceLocation machineId,
                        CoreModelTypes.Voltage voltageTier, CoreModelTypes.Overclock overclockMode, int parallelLimit,
                        CoreModelTypes.SteamMode steamMode, boolean isMultiblock) {
            this.displayName = displayName != null ? displayName : "Template";
            this.machineId = machineId;
            this.voltageTier = voltageTier != null ? voltageTier : CoreModelTypes.Voltage.LV;
            this.overclockMode = overclockMode != null ? overclockMode : CoreModelTypes.Overclock.STANDARD;
            this.parallelLimit = Math.max(1, parallelLimit);
            this.steamMode = steamMode != null ? steamMode : CoreModelTypes.SteamMode.NONE;
            this.isMultiblock = isMultiblock;
        }

        public static Template fromNode(CoreModelNode node) {
            Template template = new Template(null, node.getMachineDisplayName(), node.getMachineIcon(), node.getTargetTier(),
                    node.getOverclockMode(), node.getParallel(), node.getSteamMode(), node.isMultiblock());
            template.properties.copyFrom(node.getProperties());
            template.addons.addAll(node.getAddons());
            return template;
        }

        public CoreModelNode applyToRecipe(CoreModelNode recipeTemplateNode, double posX, double posY) {
            if (recipeTemplateNode == null) return null;
            CoreModelNode node = recipeTemplateNode.copy();
            node.setId(UUID.randomUUID().toString());
            node.setPosX(posX);
            node.setPosY(posY);
            if (machineId != null) node.setMachineIcon(machineId);
            node.setTargetTier(voltageTier);
            node.setOverclockMode(overclockMode);
            node.setParallel(parallelLimit);
            node.setSteamMode(steamMode);
            node.setMultiblock(isMultiblock);
            node.getProperties().copyFrom(properties);
            node.getAddons().clear();
            node.getAddons().addAll(addons);
            return node;
        }

        public String getDisplayName() {
            return displayName;
        }

        public String getHardwareSummary() {
            List<String> parts = new ArrayList<>();
            parts.add(voltageTier.name());
            if (parallelLimit > 1) parts.add(parallelLimit + "x Parallel");
            if (overclockMode != CoreModelTypes.Overclock.STANDARD) parts.add(overclockMode.name());
            if (isMultiblock) parts.add("Multiblock");
            if (steamMode != CoreModelTypes.SteamMode.NONE) parts.add(steamMode.name());
            for (CoreCatalogAddon addon : addons) {
                if (addon != null && addon.getCategory() == CoreCatalogAddon.Category.COIL) parts.add(addon.getName());
            }
            return String.join(" / ", parts);
        }
    }
}
