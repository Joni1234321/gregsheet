package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;

public final class CoreCatalog {
    private CoreCatalog() {}

    /**
     * Service Provider Interface (SPI) for abstracting client-side level recipes and language environments safely.
     */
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
            String modId = itemId != null ? itemId.getNamespace() : "minecraft";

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

            String inIndex = buildSearchIndex(inputNames, inputIds, displayName, templateNode);
            String outIndex = buildSearchIndex(outputNames, outputIds, displayName, templateNode);

            StringBuilder wsSb = new StringBuilder();
            if (templateNode.getMachineIcon() != null) {
                wsSb.append(templateNode.getMachineIcon().toString().toLowerCase(Locale.ROOT)).append(' ');
                wsSb.append(templateNode.getMachineIcon().getPath().toLowerCase(Locale.ROOT)).append(' ');
            }
            for (ResourceLocation ws : templateNode.getAvailableWorkstations()) {
                if (ws != null) {
                    wsSb.append(ws.toString().toLowerCase(Locale.ROOT)).append(' ');
                    wsSb.append(ws.getPath().toLowerCase(Locale.ROOT)).append(' ');
                }
            }
            String wsIndex = wsSb.toString().trim();

            ResourceLocation recipeId = ResourceLocation.tryParse(
                    "gtcalcboard:native/" + (itemId != null ? itemId.getNamespace() + "/" + itemId.getPath() : "node")
            );

            return new CoreModelRecipe.Searchable(
                    nodeSupplier,
                    recipeId,
                    displayName,
                    modId.intern(),
                    categoryId != null ? categoryId.intern() : "",
                    categoryName != null ? categoryName.intern() : "",
                    inIndex,
                    outIndex,
                    inputIds.toArray(new ResourceLocation[0]),
                    outputIds.toArray(new ResourceLocation[0]),
                    inputNames.toArray(new String[0]),
                    outputNames.toArray(new String[0]),
                    true,
                    wsIndex
            );
        }

        private static void populateStackMetadata(
                List<CoreModelRecipe.Stack> stacks,
                List<String> names,
                List<ResourceLocation> ids
        ) {
            for (CoreModelRecipe.Stack stack : stacks) {
                if (stack == null) continue;
                if (stack.getId() != null) ids.add(stack.getId());
                if (stack.getDisplayName() != null && !stack.getDisplayName().isEmpty()) {
                    names.add(stack.getDisplayName().toLowerCase(Locale.ROOT));
                }
                if (stack.isStressUnit()) {
                    names.add("su");
                    names.add("stress");
                    names.add("units");
                    names.add("kinetic");
                }
            }
        }

        private static String buildSearchIndex(
                List<String> names,
                List<ResourceLocation> ids,
                String displayName,
                CoreModelNode node
        ) {
            StringBuilder sb = new StringBuilder();
            for (String name : names) {
                sb.append(name).append(' ');
            }
            for (ResourceLocation id : ids) {
                sb.append(id.toString().toLowerCase(Locale.ROOT)).append(' ');
                sb.append(id.getPath().toLowerCase(Locale.ROOT)).append(' ');
            }
            sb.append(displayName.toLowerCase(Locale.ROOT)).append(' ');
            if (node.isGenerator()) {
                sb.append("generator generator_node ");
            }
            if (node.getEnergyType() != null) {
                sb.append(node.getEnergyType().name().toLowerCase(Locale.ROOT)).append(' ');
            }
            return sb.toString().trim();
        }
    }

    /**
     * Catalog managing baseline and custom GT voltage tiers and baseline productions for large turbines.
     */
    public static final class Turbines {

        private static final Map<ResourceLocation, CoreModelTypes.Voltage> TURBINE_BASE_TIERS = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, Double> TURBINE_BASE_PRODUCTIONS = new ConcurrentHashMap<>();

        private static final java.util.Set<ResourceLocation> GAS_TURBINE_IDS = java.util.Set.of(
                ResourceLocation.tryParse("gtceu:large_gas_turbine"),
                ResourceLocation.tryParse("gtceu:gas_large_turbine"),
                ResourceLocation.tryParse("gtceu:gas_turbine"),
                ResourceLocation.tryParse("gtceu:gas_turbine_fuels")
        );
        private static final java.util.Set<ResourceLocation> PLASMA_TURBINE_IDS = java.util.Set.of(
                ResourceLocation.tryParse("gtceu:large_plasma_turbine"),
                ResourceLocation.tryParse("gtceu:plasma_large_turbine"),
                ResourceLocation.tryParse("gtceu:supreme_plasma_turbine"),
                ResourceLocation.tryParse("start_core:supreme_plasma_turbine"),
                ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine"),
                ResourceLocation.tryParse("start_core:nyinsane_plasma_turbine"),
                ResourceLocation.tryParse("gtceu:plasma_turbine"),
                ResourceLocation.tryParse("gtceu:plasma_generator"),
                ResourceLocation.tryParse("gtceu:plasma_generator_fuels")
        );
        private static final java.util.Set<ResourceLocation> STEAM_TURBINE_IDS = java.util.Set.of(
                ResourceLocation.tryParse("gtceu:large_steam_turbine"),
                ResourceLocation.tryParse("gtceu:steam_large_turbine"),
                ResourceLocation.tryParse("gtceu:steam_turbine"),
                ResourceLocation.tryParse("gtceu:steam_turbine_fuels"),
                ResourceLocation.tryParse("gtceu:steam_turbine_superheated")
        );

        public static CoreModelTypes.Voltage classifyTurbineId(ResourceLocation id) {
            if (id == null) return null;
            if (GAS_TURBINE_IDS.contains(id)) return CoreModelTypes.Voltage.EV;
            if (PLASMA_TURBINE_IDS.contains(id)) return CoreModelTypes.Voltage.IV;
            if (STEAM_TURBINE_IDS.contains(id)) return CoreModelTypes.Voltage.HV;
            return null;
        }

        private Turbines() {}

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
            ResourceLocation lst1 = ResourceLocation.tryParse("gtceu:large_steam_turbine");
            ResourceLocation lst2 = ResourceLocation.tryParse("gtceu:steam_large_turbine");
            ResourceLocation lgt1 = ResourceLocation.tryParse("gtceu:large_gas_turbine");
            ResourceLocation lgt2 = ResourceLocation.tryParse("gtceu:gas_large_turbine");
            ResourceLocation lpt1 = ResourceLocation.tryParse("gtceu:large_plasma_turbine");
            ResourceLocation lpt2 = ResourceLocation.tryParse("gtceu:plasma_large_turbine");
            ResourceLocation spt = ResourceLocation.tryParse("gtceu:supreme_plasma_turbine");
            ResourceLocation sptStart = ResourceLocation.tryParse("start_core:supreme_plasma_turbine");
            ResourceLocation npt = ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine");
            ResourceLocation nptStart = ResourceLocation.tryParse("start_core:nyinsane_plasma_turbine");

            ResourceLocation st = ResourceLocation.tryParse("gtceu:steam_turbine");
            ResourceLocation stFuels = ResourceLocation.tryParse("gtceu:steam_turbine_fuels");
            ResourceLocation stSuper = ResourceLocation.tryParse("gtceu:steam_turbine_superheated");
            ResourceLocation gt = ResourceLocation.tryParse("gtceu:gas_turbine");
            ResourceLocation gtFuels = ResourceLocation.tryParse("gtceu:gas_turbine_fuels");
            ResourceLocation pt = ResourceLocation.tryParse("gtceu:plasma_turbine");
            ResourceLocation plasmaGen = ResourceLocation.tryParse("gtceu:plasma_generator");
            ResourceLocation plasmaGenFuels = ResourceLocation.tryParse("gtceu:plasma_generator_fuels");

            CoreCatalogMultiblocks.registerTurbine(lst1, st, CoreModelTypes.Voltage.HV, 1024.0);
            CoreCatalogMultiblocks.registerTurbine(lst2, stFuels, CoreModelTypes.Voltage.HV, 1024.0);
            CoreCatalogMultiblocks.registerTurbine(null, stSuper, CoreModelTypes.Voltage.HV, 1024.0);

            CoreCatalogMultiblocks.registerTurbine(lgt1, gt, CoreModelTypes.Voltage.EV, 4096.0);
            CoreCatalogMultiblocks.registerTurbine(lgt2, gtFuels, CoreModelTypes.Voltage.EV, 4096.0);

            CoreCatalogMultiblocks.registerTurbine(lpt1, pt, CoreModelTypes.Voltage.IV, 16384.0);
            CoreCatalogMultiblocks.registerTurbine(lpt2, plasmaGen, CoreModelTypes.Voltage.IV, 16384.0);
            CoreCatalogMultiblocks.registerTurbine(null, plasmaGenFuels, CoreModelTypes.Voltage.IV, 16384.0);

            CoreCatalogMultiblocks.registerTurbine(spt, null, CoreModelTypes.Voltage.IV, 98304.0);
            CoreCatalogMultiblocks.registerTurbine(sptStart, null, CoreModelTypes.Voltage.IV, 98304.0);
            CoreCatalogMultiblocks.registerTurbine(npt, null, CoreModelTypes.Voltage.IV, 196608.0);
            CoreCatalogMultiblocks.registerTurbine(nptStart, null, CoreModelTypes.Voltage.IV, 196608.0);
        }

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

        public static CoreModelTypes.Voltage getTurbineBaseTier(ResourceLocation id) {
            if (id == null) return null;
            CoreModelTypes.Voltage tier = TURBINE_BASE_TIERS.get(id);
            if (tier == null) {
                ResourceLocation alias = getTurbineAlias(id);
                if (alias != null) tier = TURBINE_BASE_TIERS.get(alias);
            }
            if (tier == null) {
                tier = classifyTurbineId(id);
            }
            return tier;
        }

        public static Double getTurbineBaseProduction(ResourceLocation id) {
            if (id == null) return null;
            Double prod = TURBINE_BASE_PRODUCTIONS.get(id);
            if (prod == null) {
                ResourceLocation alias = getTurbineAlias(id);
                if (alias != null) prod = TURBINE_BASE_PRODUCTIONS.get(alias);
            }
            if (prod == null) {
                CoreModelTypes.Voltage tier = getTurbineBaseTier(id);
                if (tier != null) {
                    prod = (double) (tier.getVoltage() * 2L);
                }
            }
            return prod;
        }

        public static CoreModelTypes.Voltage getTurbineBaseTier(CoreModelNode node) {
            if (node == null) return CoreModelTypes.Voltage.HV;
            if (node.getMachineIcon() != null) {
                CoreModelTypes.Voltage t = getTurbineBaseTier(node.getMachineIcon());
                if (t != null) return t;
            }
            if (node.getRecipeCategoryId() != null) {
                CoreModelTypes.Voltage t = getTurbineBaseTier(node.getRecipeCategoryId());
                if (t != null) return t;
            }
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws != null) {
                    CoreModelTypes.Voltage t = getTurbineBaseTier(ws);
                    if (t != null) return t;
                }
            }
            ResourceLocation cat = node.getRecipeCategoryId();
            if (cat != null) {
                CoreModelTypes.Voltage t = classifyTurbineId(cat);
                if (t != null) return t;
            }
            ResourceLocation icon = node.getMachineIcon();
            if (icon != null) {
                CoreModelTypes.Voltage t = classifyTurbineId(icon);
                if (t != null) return t;
            }
            if (node.getSteamMode() != null && node.getSteamMode().isSteam()) return CoreModelTypes.Voltage.HV;
            return CoreModelTypes.Voltage.HV;
        }

        public static double getTurbineBaseProduction(CoreModelNode node) {
            if (node == null) return 1024.0;
            if (node.getMachineIcon() != null) {
                Double prod = getTurbineBaseProduction(node.getMachineIcon());
                if (prod != null && prod > 0) return prod;
            }
            if (node.getRecipeCategoryId() != null) {
                Double prod = getTurbineBaseProduction(node.getRecipeCategoryId());
                if (prod != null && prod > 0) return prod;
            }
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws != null) {
                    Double prod = getTurbineBaseProduction(ws);
                    if (prod != null && prod > 0) return prod;
                }
            }
            CoreModelTypes.Voltage baseTier = getTurbineBaseTier(node);
            return baseTier != null ? (double) (baseTier.getVoltage() * 2L) : 1024.0;
        }

        public static boolean requiresMinimumBaseTier(ResourceLocation turbineId) {
            if (turbineId == null) return false;
            CoreModelTypes.Voltage baseTier = getTurbineBaseTier(turbineId);
            return baseTier != null && baseTier.ordinal() >= CoreModelTypes.Voltage.IV.ordinal();
        }
    }

    /**
     * Pure domain model encapsulating a machine's hardware specifications and addon configurations.
     * Allows cloning hardware setups across different recipes without manual reconfiguration.
     */
    public static class Template {
        private final String templateId;
        private String displayName;
        private ResourceLocation machineId;
        private CoreModelTypes.Voltage voltageTier;
        private CoreModelTypes.Overclock overclockMode;
        private int parallelLimit;
        private CoreModelTypes.SteamMode steamMode;
        private boolean isMultiblock;
        private final CoreModelProps.Store properties = new CoreModelProps.Store();
        private final List<CoreCatalogAddon> addons = new ArrayList<>();

        public Template(String templateId, String displayName, ResourceLocation machineId,
                                      CoreModelTypes.Voltage voltageTier, CoreModelTypes.Overclock overclockMode, int parallelLimit,
                                      CoreModelTypes.SteamMode steamMode, boolean isMultiblock) {
            this.templateId = templateId != null ? templateId : UUID.randomUUID().toString();
            this.displayName = displayName != null ? displayName : "Template";
            this.machineId = machineId;
            this.voltageTier = voltageTier != null ? voltageTier : CoreModelTypes.Voltage.LV;
            this.overclockMode = overclockMode != null ? overclockMode : CoreModelTypes.Overclock.STANDARD;
            this.parallelLimit = Math.max(1, parallelLimit);
            this.steamMode = steamMode != null ? steamMode : CoreModelTypes.SteamMode.NONE;
            this.isMultiblock = isMultiblock;
        }

        public static Template fromNode(CoreModelNode node) {
            if (node == null) {
                return new Template(UUID.randomUUID().toString(), "Default Template", null, CoreModelTypes.Voltage.LV, CoreModelTypes.Overclock.STANDARD, 1, CoreModelTypes.SteamMode.NONE, false);
            }
            String name = node.getMachineDisplayName();
            Template template = new Template(
                    UUID.randomUUID().toString(),
                    name,
                    node.getMachineIcon(),
                    node.getTargetTier(),
                    node.getOverclockMode(),
                    node.getParallel(),
                    node.getSteamMode(),
                    node.isMultiblock()
            );
            template.properties.copyFrom(node.getProperties());
            template.addons.addAll(node.getAddons());
            return template;
        }

        public CoreModelNode applyToRecipe(CoreModelNode recipeTemplateNode, double posX, double posY) {
            if (recipeTemplateNode == null) {
                return null;
            }
            CoreModelNode node = recipeTemplateNode.copy();
            node.setId(UUID.randomUUID().toString());
            node.setPosX(posX);
            node.setPosY(posY);

            if (machineId != null) {
                node.setMachineIcon(machineId);
            }
            node.setTargetTier(voltageTier);
            node.setOverclockMode(overclockMode);
            node.setParallel(parallelLimit);
            node.setSteamMode(steamMode);
            node.setMultiblock(isMultiblock);
            node.getProperties().copyFrom(this.properties);
            node.getAddons().clear();
            node.getAddons().addAll(this.addons);

            return node;
        }

        public String getTemplateId() {
            return templateId;
        }

        public String getDisplayName() {
            return displayName;
        }

        public ResourceLocation getMachineId() {
            return machineId;
        }

        public CoreModelTypes.Voltage getVoltageTier() {
            return voltageTier;
        }

        public void setVoltageTier(CoreModelTypes.Voltage voltageTier) {
            this.voltageTier = voltageTier;
        }

        public CoreModelTypes.Overclock getOverclockMode() {
            return overclockMode;
        }

        public void setOverclockMode(CoreModelTypes.Overclock overclockMode) {
            this.overclockMode = overclockMode;
        }

        public int getParallelLimit() {
            return parallelLimit;
        }

        public CoreModelTypes.SteamMode getSteamMode() {
            return steamMode;
        }

        public void setSteamMode(CoreModelTypes.SteamMode steamMode) {
            this.steamMode = steamMode;
        }

        public boolean isMultiblock() {
            return isMultiblock;
        }

        public void setMultiblock(boolean multiblock) {
            isMultiblock = multiblock;
        }

        public CoreModelProps.Store getProperties() {
            return properties;
        }

        public List<CoreCatalogAddon> getAddons() {
            return addons;
        }

        public String getHardwareSummary() {
            StringBuilder sb = new StringBuilder();
            if (voltageTier != null) {
                sb.append(voltageTier.name());
            }
            if (parallelLimit > 1) {
                if (sb.length() > 0) sb.append(" / ");
                sb.append(parallelLimit).append("x Parallel");
            }
            if (overclockMode != null && overclockMode != CoreModelTypes.Overclock.STANDARD) {
                if (sb.length() > 0) sb.append(" / ");
                sb.append(overclockMode.name());
            }
            if (isMultiblock) {
                if (sb.length() > 0) sb.append(" / ");
                sb.append("Multiblock");
            }
            if (steamMode != null && steamMode != CoreModelTypes.SteamMode.NONE) {
                if (sb.length() > 0) sb.append(" / ");
                sb.append(steamMode.name());
            }
            for (CoreCatalogAddon addon : addons) {
                if (addon != null && addon.getCategory() == com.gtceu.calcboard.CoreCatalogAddon.Category.COIL) {
                    if (sb.length() > 0) sb.append(" / ");
                    sb.append(addon.getName());
                }
            }
            return sb.length() > 0 ? sb.toString() : "Standard";
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("templateId", templateId);
            tag.putString("displayName", displayName);
            if (machineId != null) {
                tag.putString("machineId", machineId.toString());
            }
            tag.putString("voltageTier", voltageTier.name());
            tag.putString("overclockMode", overclockMode.name());
            tag.putInt("parallelLimit", parallelLimit);
            tag.putString("steamMode", steamMode.name());
            tag.putBoolean("isMultiblock", isMultiblock);
            tag.put("properties", properties.serializeNBT());

            ListTag addonList = new ListTag();
            for (CoreCatalogAddon addon : addons) {
                addonList.add(addon.serializeNBT());
            }
            tag.put("addons", addonList);

            return tag;
        }

        public static Template deserializeNBT(CompoundTag tag) {
            String tid = tag.getString("templateId");
            String name = tag.getString("displayName");
            ResourceLocation mid = tag.contains("machineId") ? ResourceLocation.tryParse(tag.getString("machineId")) : null;

            CoreModelTypes.Voltage tier = CoreModelTypes.Voltage.LV;
            if (tag.contains("voltageTier")) {
                try {
                    tier = CoreModelTypes.Voltage.valueOf(tag.getString("voltageTier"));
                } catch (Exception ignored) {}
            }

            CoreModelTypes.Overclock oc = CoreModelTypes.Overclock.STANDARD;
            if (tag.contains("overclockMode")) {
                try {
                    oc = CoreModelTypes.Overclock.valueOf(tag.getString("overclockMode"));
                } catch (Exception ignored) {}
            }

            int par = tag.contains("parallelLimit") ? tag.getInt("parallelLimit") : 1;

            CoreModelTypes.SteamMode steam = CoreModelTypes.SteamMode.NONE;
            if (tag.contains("steamMode")) {
                try {
                    steam = CoreModelTypes.SteamMode.valueOf(tag.getString("steamMode"));
                } catch (Exception ignored) {}
            }

            boolean mb = tag.getBoolean("isMultiblock");

            Template template = new Template(tid, name, mid, tier, oc, par, steam, mb);
            if (tag.contains("properties", Tag.TAG_COMPOUND)) {
                template.properties.deserializeNBT(tag.getCompound("properties"));
            }
            if (tag.contains("addons", Tag.TAG_LIST)) {
                ListTag list = tag.getList("addons", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    template.addons.add(CoreCatalogAddon.deserializeNBT(list.getCompound(i)));
                }
            }
            return template;
        }
    }
}
