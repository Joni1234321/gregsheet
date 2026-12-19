package com.gtceu.calcboard;

import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Dedicated Mod Adapter for Create: New Age (create_new_age).
 * Encapsulates Electricity Generation, Motors, Energising processing, and Magnet addons.
 */
public class CompatNewAge implements CoreMods.Adapter {

    private static final Set<Class<? extends CoreMods.Extension>> SUPPORTED_EXTENSIONS = Set.of(
            CoreMods.HardwareAddons.class,
            CoreMods.PartsProvider.class,
            CoreMods.EnergySimulation.class,
            CoreMods.CapabilityMatrixProvider.class
    );

    @Override
    public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
        return SUPPORTED_EXTENSIONS;
    }

    static {
        com.gtceu.calcboard.CoreCatalogAddon.Factories.register(com.gtceu.calcboard.CoreCatalogAddon.Category.MAGNET, (id, name, desc, icon, tag) -> new com.gtceu.calcboard.CompatNewAge.MagnetAddon(id, name, desc, icon, 0));
    }

    public static final String MOD_ID = "create_new_age";
    private static final ResourceLocation CAT_GENERATOR = ResourceLocation.tryParse("create_new_age:generator");
    private static final ResourceLocation ITEM_CARBON_BRUSHES = ResourceLocation.tryParse("create_new_age:carbon_brushes");
    private static final ResourceLocation ITEM_GENERATOR_COIL = ResourceLocation.tryParse("create_new_age:generator_coil");

    @Override
    public String getModId() {
        return MOD_ID;
    }

    @Override
    public int getPriority() {
        return 105;
    }

    @Override
    public boolean isLoaded() {
        try {
            if (ModList.get() != null) {
                return ModList.get().isLoaded(MOD_ID) || !FMLLoader.isProduction();
            }
        } catch (Throwable t) {
            return true; // Test environment fallback
        }
        return true;
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        return categoryId.getNamespace().equals(MOD_ID);
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        if (node.getMachineIcon() != null && node.getMachineIcon().getNamespace().equals(MOD_ID)) return true;
        return node.getRecipeCategoryId() != null && node.getRecipeCategoryId().getNamespace().equals(MOD_ID);
    }

    @Override
    public boolean supportsAddons(CoreModelNode node) {
        if (node == null) return false;
        if (CAT_GENERATOR.equals(node.getRecipeCategoryId())) return true;
        ResourceLocation icon = node.getMachineIcon();
        if (icon != null) {
            return ITEM_GENERATOR_COIL.equals(icon) || ITEM_CARBON_BRUSHES.equals(icon);
        }
        return false;
    }

    @Override
    public List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
        if (supportsAddons(node)) {
            return List.of(CoreCatalogAddon.Category.MAGNET, CoreCatalogAddon.Category.CUSTOM);
        }
        return List.of();
    }

    @Override
    public boolean isAddonCompatible(CoreModelNode node, CoreCatalogAddon addon) {
        if (node == null || addon == null) return false;
        if (addon.getCategory().equals(CoreCatalogAddon.Category.CUSTOM)) return true;
        if (supportsAddons(node) && addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET)) {
            return true;
        }
        return false;
    }

    @Override
    public boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        if (node == null || addon == null) return false;
        if (!isAddonCompatible(node, addon)) return false;
        if (addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET)) {
            long magnetCount = node.getAddons().stream().filter(a -> a.getCategory().equals(CoreCatalogAddon.Category.MAGNET)).count();
            return magnetCount < 12;
        }
        return true;
    }

    @Override
    public void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
        Crawler.discoverMagnets(collector);
    }

    @Override
    public CoreCatalogAddon tailorAddon(CoreCatalogAddon addon, CoreModelNode node) {
        if (addon instanceof MagnetAddon magnet) {
            return magnet.forMachine(node);
        }
        return addon;
    }

    @Override
    public boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
        return Recipes.adaptRecipeDetails(emiRecipe, backingRecipe, details);
    }

    @Override
    public void enrichCapabilities(CoreCatalogCapabilities matrix, Object emiRecipeManager) {
    }

    @Override
    public void handleInstallAddon(CoreModelNode node, CoreCatalogAddon addon, boolean shiftClick) {
        if (node == null || addon == null) return;
        if (addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET)) {
            handleInstallMagnetAddon(node, addon, shiftClick);
        } else {
            node.addAddon(addon.copy());
        }
        syncGeneratorCoilInput(node);
    }

    private void handleInstallMagnetAddon(CoreModelNode node, CoreCatalogAddon addon, boolean shiftClick) {
        if (shiftClick) {
            handleShiftClickMagnet(node, addon);
        } else {
            handleRegularClickMagnet(node, addon);
        }
    }

    private void handleShiftClickMagnet(CoreModelNode node, CoreCatalogAddon addon) {
        int targetCount = (int) node.getAddons().stream().filter(a -> a.getId().equals(addon.getId())).count();
        long totalMagnets = node.getAddons().stream().filter(a -> a.getCategory().equals(CoreCatalogAddon.Category.MAGNET)).count();
        int toAdd = (int) (12 - totalMagnets);

        if (toAdd > 0) {
            addMultipleAddons(node, addon, toAdd);
            return;
        }
        if (targetCount < 12) {
            node.getAddons().removeIf(a -> a.getCategory().equals(CoreCatalogAddon.Category.MAGNET) || a.getMagneticForce() > 0);
            addMultipleAddons(node, addon, 12);
            return;
        }
        node.getAddons().removeIf(a -> a.getId().equals(addon.getId()));
    }

    private void handleRegularClickMagnet(CoreModelNode node, CoreCatalogAddon addon) {
        int targetCount = (int) node.getAddons().stream().filter(a -> a.getId().equals(addon.getId())).count();
        long totalMagnets = node.getAddons().stream().filter(a -> a.getCategory().equals(CoreCatalogAddon.Category.MAGNET)).count();

        if (totalMagnets < 12) {
            node.addAddon(addon.copy());
            return;
        }
        if (targetCount < 12) {
            replaceFirstDifferentMagnet(node, addon);
            return;
        }
        node.removeSingleAddon(addon.getId());
    }

    private void addMultipleAddons(CoreModelNode node, CoreCatalogAddon addon, int count) {
        for (int k = 0; k < count; k++) {
            node.addAddon(addon.copy());
        }
    }

    private void replaceFirstDifferentMagnet(CoreModelNode node, CoreCatalogAddon addon) {
        for (CoreCatalogAddon existing : new java.util.ArrayList<>(node.getAddons())) {
            if (isDifferentMagnet(existing, addon)) {
                node.removeSingleAddon(existing.getId());
                node.addAddon(addon.copy());
                break;
            }
        }
    }

    private boolean isDifferentMagnet(CoreCatalogAddon existing, CoreCatalogAddon addon) {
        boolean isMagnet = existing.getCategory().equals(CoreCatalogAddon.Category.MAGNET) || existing.getMagneticForce() > 0;
        return isMagnet && !existing.getId().equals(addon.getId());
    }

    @Override
    public void handleUninstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        if (node == null || addon == null) return;
        if (addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET)) {
            node.removeSingleAddon(addon.getId());
        } else {
            node.removeAddon(addon.getId());
        }
        syncGeneratorCoilInput(node);
    }

    @Override
    public String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
        if (addon == null) return "";
        if (addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET) || addon.getMagneticForce() > 0) {
            return String.format("⚡ %dx", addon.getMagneticForce());
        }
        return "";
    }

    @Override
    public String formatAddonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
        if (addon == null) return "";
        if (addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET) || addon.getMagneticForce() > 0) {
            return String.format("Magnetic Force: %dx", addon.getMagneticForce());
        }
        return addon.getName();
    }

    @Override
    public void buildAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
        if (addon == null || tooltip == null) return;
        int force = addon.getMagneticForce();
        tooltip.add(Component.literal("§6⚡ ").append(Component.translatable("gui.gtcalcboard.addon.magnetic_force", force)));

        long totalMagnets = node.getAddons().stream().filter(a -> a.getCategory().equals(CoreCatalogAddon.Category.MAGNET)).count();
        int targetCount = (int) node.getAddons().stream().filter(a -> a.getId().equals(addon.getId())).count();

        if (isActiveAddon) {
            tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.cna.ring_slot", totalMagnets)));
            tooltip.add(Component.literal("§c").append(Component.translatable("gui.gtcalcboard.cna.remove_magnet_simple")));
        } else {
            tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.cna.ring_slots", totalMagnets)));
            if (targetCount > 0) {
                tooltip.add(Component.literal("§a").append(Component.translatable("gui.gtcalcboard.cna.installed_magnets", targetCount)));
            }
            if (totalMagnets < 12) {
                tooltip.add(Component.literal("§a").append(Component.translatable("gui.gtcalcboard.cna.add_magnet_action")));
                tooltip.add(Component.literal("§d").append(Component.translatable("gui.gtcalcboard.cna.fill_all_action")));
            } else {
                tooltip.add(Component.literal("§e").append(Component.translatable("gui.gtcalcboard.cna.ring_full")));
            }
            if (targetCount > 0) {
                tooltip.add(Component.literal("§c").append(Component.translatable("gui.gtcalcboard.cna.remove_magnet_action")));
            }
        }
    }

    @Override
    public void populateExtraBOMParts(CoreModelNode node, List<com.gtceu.calcboard.CoreCatalogParts.StructurePart> parts) {
        if (node == null || parts == null) return;
        ResourceLocation icon = node.getMachineIcon();
        if (ITEM_CARBON_BRUSHES.equals(icon)) {
            parts.add(new com.gtceu.calcboard.CoreCatalogParts.StructurePart(ITEM_GENERATOR_COIL, "Generator Coil", 1, com.gtceu.calcboard.CoreCatalogParts.Category.COIL));
        }
    }

    public static int calculateTotalMagnetStrength(CoreModelNode node) {
        if (node == null) return 0;
        int totalStrength = 0;
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET) || addon.getMagneticForce() > 0) {
                totalStrength += addon.getMagneticForce();
            }
        }
        return totalStrength;
    }

    public static double calculateGeneratorCoilSuRequired(CoreModelNode node) {
        if (node == null) return 0.0;
        int totalStrength = calculateTotalMagnetStrength(node);
        int rpm = Math.abs(node.getRpm());
        return (24.0 + totalStrength) * rpm;
    }

    public static void syncGeneratorCoilInput(CoreModelNode node) {
        if (node == null) return;
        if (!node.getInputs().isEmpty() && node.getInputs().get(0).isStressUnit()) {
            double req = calculateGeneratorCoilSuRequired(node);
            if (Math.abs(node.getInputs().get(0).getAmount() - req) > 1e-6) {
                node.getInputs().set(0, CoreModelRecipe.Stack.stressUnit(req));
            }
        }
    }

    public boolean isGeneratorCoil(CoreModelNode node) {
        if (node == null) return false;
        if (node.isGenerator() && node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) {
            return true;
        }
        ResourceLocation icon = node.getMachineIcon();
        return ITEM_GENERATOR_COIL.equals(icon) || ITEM_CARBON_BRUSHES.equals(icon);
    }

    @Override
    public double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        if (node != null && stack != null && isInput && stack.isStressUnit() && isGeneratorCoil(node)) {
            double baseAmount = stack.getAmount();
            double scale = baseAmount > 0.0001 ? (defaultRate / baseAmount) : (node.getMachineCount() * node.getTotalParallel() * node.getEfficiency());
            return calculateGeneratorCoilSuRequired(node) * scale;
        }
        return defaultRate;
    }

    @Override
    public double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        if (node != null && stack != null && isInput && stack.isStressUnit() && isGeneratorCoil(node)) {
            double baseAmount = stack.getAmount();
            double scale = baseAmount > 0.0001 ? (defaultRate / baseAmount) : (double) node.getTotalParallel();
            return calculateGeneratorCoilSuRequired(node) * scale;
        }
        return defaultRate;
    }

    @Override
    public CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
        int rpm = node.getRpm();
        double baseDuration = node.getBaseDurationTicks();
        double basePower = node.getBaseEUt();

        if (isGenerator && node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) {
            int totalStrength = calculateTotalMagnetStrength(node);
            double suToEnergy = getSuToEnergyRatio();
            double generatedFePerTick = totalStrength * Math.abs(rpm) * suToEnergy;
            syncGeneratorCoilInput(node);
            return new CoreModelTypes.Overclock.OverclockResult(baseDuration, generatedFePerTick, 1.0, 0);
        }

        // Standard kinetic consumers / motors
        double speedFactor = Math.max(0.01, rpm / 32.0);
        double rawDuration = (baseDuration * node.getCombinedDurationMultiplier()) / speedFactor;
        double durationTicks = Math.max(1.0, rawDuration);
        double batchesPerTick = (rawDuration < 1.0 && rawDuration > 0.0) ? (1.0 / rawDuration) : 1.0;

        double effectivePower;
        if (isGenerator) {
            effectivePower = basePower * node.getCombinedEutMultiplier();
        } else {
            effectivePower = basePower * speedFactor * node.getCombinedEutMultiplier();
        }

        return new CoreModelTypes.Overclock.OverclockResult(durationTicks, effectivePower, batchesPerTick, 0);
    }

    @Override
    public String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
        if (node == null) return "";
        if (node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) {
            double effectivePower = node.getSingleMachineEUt() * node.getMachineCount() * node.getEfficiency();
            String unit = "FE/t";
            if (node.isGenerator()) {
                return String.format(Locale.ROOT, "+%,.2f %s", effectivePower, unit);
            } else {
                return String.format(Locale.ROOT, "-%,.2f %s", effectivePower, unit);
            }
        } else {
            double basePower = node.getBaseEUt();
            double speedFactor = Math.max(0.01, node.getRpm() / 32.0);
            double effectiveSu = (node.isGenerator() ? basePower : (basePower * speedFactor)) * node.getMachineCount() * node.getEfficiency();
            if (node.isGenerator()) {
                return String.format(Locale.ROOT, "+%,.0f SU", effectiveSu);
            } else {
                return String.format(Locale.ROOT, "-%,.0f SU", effectiveSu);
            }
        }
    }

    @Override
    public List<Component> buildEnergyTooltip(CoreModelNode node) {
        List<Component> tooltipLines = new ArrayList<>();
        if (node == null) return tooltipLines;
        if (node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) {
            double singlePower = node.getSingleMachineEUt();
            double totPower = node.getTotalEUt();
            if (node.isGenerator()) {
                tooltipLines.add(Component.literal("§e⚡ ").append(Component.translatable("gui.gtcalcboard.single_gen")));
                tooltipLines.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.cna.generation", String.format(Locale.ROOT, "%,.2f", singlePower), String.format(Locale.ROOT, "%,.2f", singlePower / 4.0))));
            } else {
                tooltipLines.add(Component.literal("§e⚡ ").append(Component.translatable("gui.gtcalcboard.single_power")));
                tooltipLines.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.cna.consumption", String.format(Locale.ROOT, "%,.2f", singlePower), String.format(Locale.ROOT, "%,.2f", singlePower / 4.0))));
            }
            tooltipLines.add(Component.literal(String.format(Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
        } else {
            double totSU = node.getEffectiveTotalEUt();
            if (node.isGenerator()) {
                tooltipLines.add(Component.literal("§6⚙ ").append(Component.translatable("gui.gtcalcboard.total_gen")));
                tooltipLines.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.cna.total_capacity", String.format(Locale.ROOT, "%,.0f", totSU))));
            } else {
                tooltipLines.add(Component.literal("§e⚙ ").append(Component.translatable("gui.gtcalcboard.total_power")));
                tooltipLines.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.cna.total_stress_impact", String.format(Locale.ROOT, "%,.0f", totSU))));
            }
            tooltipLines.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.cna.rotation_speed", node.getRpm())));
            tooltipLines.add(Component.literal(String.format(Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
        }
        return tooltipLines;
    }

    public static CoreModelNode createKineticGeneratorNode(ItemStack stack) {
        return Recipes.createKineticGeneratorNode(stack);
    }

    public static CoreModelNode createKineticGeneratorNode(ResourceLocation itemId, String displayName) {
        return Recipes.createKineticGeneratorNode(itemId, displayName);
    }

    public static Double testSuToEnergyOverride = null;

    public static double getSuToEnergyRatio() {
        if (testSuToEnergyOverride != null) {
            return testSuToEnergyOverride;
        }
        try {
            Class<?> configClass = Class.forName("org.antarcticgardens.newage.config.NewAgeConfig");
            java.lang.reflect.Method getCommon = configClass.getMethod("getCommon");
            Object common = getCommon.invoke(null);
            if (common != null) {
                var field = common.getClass().getField("suToEnergy");
                Object configValue = field.get(common);
                if (configValue instanceof net.minecraftforge.common.ForgeConfigSpec.ConfigValue<?> cv) {
                    Object val = cv.get();
                    if (val instanceof Number n) {
                        return n.doubleValue();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return 15.0 / 512.0;
    }

    @Override
    public void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
        Recipes.collectNativeCatalogRecipes(collector);
    }

    /**
     * Deductively discovers Create: New Age magnets from official IMagneticBlock interface reflection
     * and official block tags in strict compliance with Rule 5.
     */
    public static class Crawler {

        public static final String MOD_ID = "create_new_age";

        public static TagKey<Item> getMagnetItemTag() {
            try {
                return TagKey.create(Registries.ITEM, ResourceLocation.tryParse("create_new_age:magnet"));
            } catch (Throwable t) {
                return null;
            }
        }

        public static TagKey<Block> getCustomMagnetBlockTag() {
            try {
                return TagKey.create(Registries.BLOCK, ResourceLocation.tryParse("create_new_age:custom_magnet"));
            } catch (Throwable t) {
                return null;
            }
        }

        public static void discoverMagnets(List<CoreCatalogAddon> collector) {
            if (collector == null || ForgeRegistries.ITEMS == null) return;
            Set<String> seenIds = collectExistingIds(collector);
            TagKey<Item> magnetTag = getMagnetItemTag();
            TagKey<Block> customMagnetTag = getCustomMagnetBlockTag();

            try {
                for (Item item : ForgeRegistries.ITEMS) {
                    processItem(item, collector, seenIds, magnetTag, customMagnetTag);
                }
            } catch (Throwable ignored) {}
        }

        private static Set<String> collectExistingIds(List<CoreCatalogAddon> collector) {
            Set<String> seenIds = new HashSet<>();
            for (CoreCatalogAddon existing : collector) {
                seenIds.add(existing.getId());
            }
            return seenIds;
        }

        private static void processItem(Item item, List<CoreCatalogAddon> collector, Set<String> seenIds,
                                        TagKey<Item> magnetTag, TagKey<Block> customMagnetTag) {
            if (item == null) return;
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
            if (id == null || seenIds.contains(id.toString())) return;

            ItemStack stack = new ItemStack(item);
            Block block = (item instanceof BlockItem bi) ? bi.getBlock() : null;

            if (!isMagnetItemOrBlock(stack, block, magnetTag, customMagnetTag)) return;

            int force = extractMagneticForce(item, stack, block);
            if (force <= 0) return;

            MagnetAddon addon = createMagnetAddon(id, stack, force);
            collector.add(addon);
            seenIds.add(id.toString());
        }

        private static boolean isMagnetItemOrBlock(ItemStack stack, Block block, TagKey<Item> magnetTag, TagKey<Block> customMagnetTag) {
            if (magnetTag != null && stack.is(magnetTag)) return true;
            if (block == null) return false;
            if (customMagnetTag != null && block.defaultBlockState().is(customMagnetTag)) return true;
            return implementsMagneticBlock(block.getClass());
        }

        private static boolean implementsMagneticBlock(Class<?> blockClass) {
            for (Class<?> iface : blockClass.getInterfaces()) {
                if ("IMagneticBlock".equals(iface.getSimpleName()) || iface.getName().endsWith(".IMagneticBlock")) {
                    return true;
                }
            }
            return false;
        }

        private static MagnetAddon createMagnetAddon(ResourceLocation id, ItemStack stack, int force) {
            String name = resolveDisplayName(stack, id);
            MagnetAddon addon = new MagnetAddon(id.toString(), name, "", id, force);
            addon.setItemStackSample(stack);
            addon.setDiscoverySource("create_new_age:magnet_spec");
            return addon;
        }

        private static String resolveDisplayName(ItemStack stack, ResourceLocation id) {
            String name = stack.getHoverName().getString();
            if (name.isEmpty() || name.startsWith("item.") || name.startsWith("block.")) {
                return formatDisplayName(id.getPath());
            }
            return name;
        }

        public static int extractMagneticForce(Item item, ItemStack stack, Block block) {
            if (block != null) {
                int force = invokeGetStrengthReflection(block);
                if (force > 0) return force;
            }
            if (item != null) {
                int force = invokeGetStrengthReflection(item);
                if (force > 0) return force;
            }

            int tagForce = extractForceFromBlockTags(block);
            if (tagForce > 0) return tagForce;

            return extractForceFromNbt(stack);
        }

        private static int extractForceFromBlockTags(Block block) {
            if (block == null) return 0;
            try {
                for (TagKey<Block> tag : block.defaultBlockState().getTags().toList()) {
                    int force = parseForceFromTag(tag);
                    if (force > 0) return force;
                }
            } catch (Throwable ignored) {}
            return 0;
        }

        private static int parseForceFromTag(TagKey<Block> tag) {
            ResourceLocation tagLoc = tag.location();
            if (tagLoc == null || !MOD_ID.equals(tagLoc.getNamespace())) return 0;
            String path = tagLoc.getPath();
            if (!path.startsWith("magnets/strength_")) return 0;
            try {
                return Math.max(0, Integer.parseInt(path.substring("magnets/strength_".length())));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }

        private static int extractForceFromNbt(ItemStack stack) {
            if (stack == null || !stack.hasTag()) return 0;
            var tag = stack.getTag();
            if (tag == null) return 0;
            if (tag.contains("Strength")) return tag.getInt("Strength");
            if (tag.contains("strength")) return tag.getInt("strength");
            if (tag.contains("MagneticForce")) return tag.getInt("MagneticForce");
            if (tag.contains("magnetic_force")) return tag.getInt("magnetic_force");
            return 0;
        }

        private static int invokeGetStrengthReflection(Object obj) {
            if (obj == null) return 0;
            Class<?> cls = obj.getClass();
            String[] methodNames = {"getStrength", "getMagneticForce", "getForce", "getMagnetForce", "strength", "force"};
            for (String mName : methodNames) {
                try {
                    Method m = cls.getMethod(mName);
                    Object res = m.invoke(obj);
                    if (res instanceof Number num && num.intValue() > 0) {
                        return num.intValue();
                    }
                } catch (Throwable ignored) {}
            }
            return 0;
        }

        private static String formatDisplayName(String path) {
            if (path == null || path.isEmpty()) return "Magnet";
            String[] parts = path.split("_");
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                if (p.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" ");
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
            return sb.toString();
        }
    }

    /**
     * Handles Create: New Age recipe parsing, energising processing, and generator/motor node creation.
     */
    public static class Recipes {

        public static final String MOD_ID = "create_new_age";

        public static boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
            ResourceLocation catId = null;
            if (com.gtceu.calcboard.CoreUtil.ModCompat.isEmiLoaded()) {
                catId = EmiCreateNewAgeHelper.getCategoryId(emiRecipe);
            }
            if (catId != null && catId.getNamespace().equals(MOD_ID)) {
                String path = catId.getPath().toLowerCase(Locale.ROOT);

                if ("energising".equals(path) || "energizing".equals(path)) {
                    details.energyType = CoreModelTypes.Energy.ELECTRIC_FE;
                    int duration = 100;
                    double energy = 5000.0;
                    if (backingRecipe != null) {
                        try {
                            var getEnergyMethod = backingRecipe.getClass().getMethod("getEnergy");
                            energy = ((Number) getEnergyMethod.invoke(backingRecipe)).doubleValue();
                        } catch (Throwable ignored) {
                            try {
                                var energyField = backingRecipe.getClass().getField("energy");
                                energy = ((Number) energyField.get(backingRecipe)).doubleValue();
                            } catch (Throwable ignored2) {}
                        }
                        try {
                            var getDurationMethod = backingRecipe.getClass().getMethod("getDuration");
                            duration = (int) getDurationMethod.invoke(backingRecipe);
                        } catch (Throwable ignored) {
                            try {
                                var durationField = backingRecipe.getClass().getField("duration");
                                duration = (int) durationField.get(backingRecipe);
                            } catch (Throwable ignored2) {}
                        }
                    }
                    details.durationTicks = duration > 0 ? duration : 100;
                    details.eut = energy / (double) details.durationTicks;
                    details.tier = CoreModelTypes.Voltage.getTierForVoltage((long) (details.eut / 4.0));
                    return true;
                }

                details.energyType = CoreModelTypes.Energy.KINETIC_SU;
                details.tier = CoreModelTypes.Voltage.ULV;
                details.durationTicks = 100;
                details.eut = 128.0;
                details.extraInputs.add(CoreModelRecipe.Stack.stressUnit(128.0 * (100.0 / 20.0)));
                return true;
            }
            return false;
        }

        public static CoreModelNode createKineticGeneratorNode(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return null;
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (itemId == null) return null;
            return createKineticGeneratorNode(itemId, stack.getHoverName().getString());
        }

        public static CoreModelNode createKineticGeneratorNode(ResourceLocation itemId, String displayName) {
            if (itemId == null) return null;
            String path = itemId.getPath();
            String namespace = itemId.getNamespace();
            String name = CompatCreate.Recipes.getItemDisplayName(itemId, displayName);

            if (namespace.equals(MOD_ID)) {
                if ("generator_coil".equals(path)) {
                    CoreModelNode node = CoreModelNode.create(name != null ? name : "Generator Coil", 20.0, 512.0, CoreModelTypes.Voltage.ULV);
                    node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
                    node.setGenerator(true);
                    node.setMachineIcon(itemId);
                    node.setRecipeCategoryId(ResourceLocation.tryParse("create_new_age:generator"));
                    node.addInput(CoreModelRecipe.Stack.stressUnit(768.0)); // 24.0 base stress * 32 RPM
                    return node;
                } else if ("carbon_brushes".equals(path)) {
                    CoreModelNode node = CoreModelNode.create(name != null ? name : "Carbon Brushes", 20.0, 256.0, CoreModelTypes.Voltage.ULV);
                    node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
                    node.setGenerator(true);
                    node.setMachineIcon(itemId);
                    node.setRecipeCategoryId(ResourceLocation.tryParse("create_new_age:generator"));
                    node.addInput(CoreModelRecipe.Stack.stressUnit(768.0));
                    return node;
                } else if (path.equals("basic_motor")) {
                    CoreModelNode node = CoreModelNode.create(name != null ? name : "Basic Motor", 20.0, 256.0, CoreModelTypes.Voltage.ULV);
                    node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
                    node.setGenerator(false);
                    node.setMachineIcon(itemId);
                    node.setRecipeCategoryId(ResourceLocation.tryParse("create_new_age:motor"));
                    node.addOutput(CoreModelRecipe.Stack.stressUnit(512.0));
                    return node;
                } else if (path.equals("advanced_motor")) {
                    CoreModelNode node = CoreModelNode.create(name != null ? name : "Advanced Motor", 20.0, 1024.0, CoreModelTypes.Voltage.LV);
                    node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
                    node.setGenerator(false);
                    node.setMachineIcon(itemId);
                    node.setRecipeCategoryId(ResourceLocation.tryParse("create_new_age:motor"));
                    node.addOutput(CoreModelRecipe.Stack.stressUnit(2048.0));
                    return node;
                } else if (path.equals("reinforced_motor")) {
                    CoreModelNode node = CoreModelNode.create(name != null ? name : "Reinforced Motor", 20.0, 4096.0, CoreModelTypes.Voltage.MV);
                    node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
                    node.setGenerator(false);
                    node.setMachineIcon(itemId);
                    node.setRecipeCategoryId(ResourceLocation.tryParse("create_new_age:motor"));
                    node.addOutput(CoreModelRecipe.Stack.stressUnit(8192.0));
                    return node;
                } else if (path.equals("stirling_engine")) {
                    CoreModelNode node = CoreModelNode.create(name != null ? name : "Stirling Engine", 20.0, 1024.0, CoreModelTypes.Voltage.LV);
                    node.setEnergyType(CoreModelTypes.Energy.KINETIC_SU);
                    node.setGenerator(true);
                    node.setMachineIcon(itemId);
                    node.setRecipeCategoryId(ResourceLocation.tryParse("create_new_age:stirling_engine"));
                    node.addOutput(CoreModelRecipe.Stack.stressUnit(1024.0));
                    return node;
                } else if ("solar_heating_plate".equals(path)) {
                    CoreModelNode node = CoreModelNode.create(name != null ? name : "Solar Heating Plate", 20.0, 256.0, CoreModelTypes.Voltage.ULV);
                    node.setEnergyType(CoreModelTypes.Energy.KINETIC_SU);
                    node.setGenerator(true);
                    node.setMachineIcon(itemId);
                    node.setRecipeCategoryId(ResourceLocation.tryParse("create_new_age:solar_heat"));
                    node.addOutput(CoreModelRecipe.Stack.stressUnit(256.0));
                    return node;
                } else if (path.startsWith("energiser") || path.startsWith("energizer")) {
                    CoreModelNode node = CoreModelNode.create(name != null ? name : "Energiser", 20.0, 256.0, CoreModelTypes.Voltage.ULV);
                    node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
                    node.setMachineIcon(itemId);
                    node.setRecipeCategoryId(ResourceLocation.tryParse("create_new_age:energising"));
                    return node;
                }
            }
            return null;
        }

        public static void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
            if (!CoreUtil.ModCompat.isCreateNewAgeLoaded()) return;

            record CNACandidate(String path, String defaultName, com.gtceu.calcboard.CompatCreate.Kinetic category) {}

            List<CNACandidate> candidates = List.of(
                    new CNACandidate("generator_coil", "Generator Coil", com.gtceu.calcboard.CompatCreate.Kinetic.ALTERNATOR),
                    new CNACandidate("carbon_brushes", "Carbon Brushes", com.gtceu.calcboard.CompatCreate.Kinetic.ALTERNATOR),
                    new CNACandidate("basic_motor", "Basic Motor", com.gtceu.calcboard.CompatCreate.Kinetic.MOTOR),
                    new CNACandidate("advanced_motor", "Advanced Motor", com.gtceu.calcboard.CompatCreate.Kinetic.MOTOR),
                    new CNACandidate("reinforced_motor", "Reinforced Motor", com.gtceu.calcboard.CompatCreate.Kinetic.MOTOR),
                    new CNACandidate("stirling_engine", "Stirling Engine", com.gtceu.calcboard.CompatCreate.Kinetic.FUEL_ENGINE)
            );

            for (CNACandidate c : candidates) {
                ResourceLocation itemId = ResourceLocation.tryParse(MOD_ID + ":" + c.path);
                String name = c.defaultName;

                if (CompatCreate.Recipes.isRealModLoaded(MOD_ID) && ForgeRegistries.ITEMS != null) {
                    var item = ForgeRegistries.ITEMS.getValue(itemId);
                    if (item == null || item == net.minecraft.world.item.Items.AIR) continue;
                    if (CoreCatalogCrawler.isItemDisabledOrHidden(item, null)) continue;
                    String hover = new ItemStack(item).getHoverName().getString();
                    if (hover != null && !hover.isEmpty()) {
                        name = hover;
                    }
                }

                final String finalName = name;
                CoreModelNode templateNode = createKineticGeneratorNode(itemId, finalName);
                if (templateNode == null) continue;

                String catId = c.category.getCategoryId().toString();
                String catName = Component.translatable(c.category.getLangKey()).getString();

                collector.add(com.gtceu.calcboard.CoreCatalog.NativeSearch.createRecipe(
                        templateNode,
                        itemId,
                        catId,
                        catName,
                        () -> createKineticGeneratorNode(itemId, finalName)
                ));
            }
        }

        private static class EmiCreateNewAgeHelper {
            private static ResourceLocation getCategoryId(Object emiRecipe) {
                if (emiRecipe instanceof dev.emi.emi.api.recipe.EmiRecipe recipe && recipe.getCategory() != null) {
                    return recipe.getCategory().getId();
                }
                return null;
            }
        }
    }

    /**
     * Represents a Create: New Age Magnet block/item installed in a Generator Coil / Carbon Brushes setup.
     * Scales the electricity (FE/t) output based on its deterministic Magnetic Force.
     */
    public static class MagnetAddon extends CoreCatalogAddon {

        public MagnetAddon(String id, String name, String description, ResourceLocation itemIcon, int magneticForce) {
            super(id, name, CoreCatalogAddon.Category.MAGNET, description, itemIcon);
            setModId("create_new_age");
            setMagneticForce(magneticForce);
            setEutMultiplier(Math.max(1.0, (double) magneticForce));
        }

        @Override
        public CoreCatalogAddon forMachine(CoreModelNode node) {
            MagnetAddon cp = new MagnetAddon(getId(), getName(), getRawDescription(), getItemIcon(), getMagneticForce());
            cp.setModId(getModId());
            cp.setItemStackSample(getItemStackSample() != null ? getItemStackSample().copy() : null);
            cp.setDiscoverySource(getDiscoverySource());
            cp.setEutMultiplier(Math.max(1.0, (double) getMagneticForce()));
            return cp;
        }

        @Override
        public CoreCatalogAddon copy() {
            MagnetAddon cp = new MagnetAddon(getId(), getName(), getRawDescription(), getItemIcon(), getMagneticForce());
            cp.setModId(getModId());
            cp.setItemStackSample(getItemStackSample() != null ? getItemStackSample().copy() : null);
            cp.setDiscoverySource(getDiscoverySource());
            cp.setDurationMultiplier(getDurationMultiplier());
            cp.setEutMultiplier(getEutMultiplier());
            cp.setParallelMultiplier(getParallelMultiplier());
            cp.setPowerConstant(isPowerConstant());
            return cp;
        }
    }
}
