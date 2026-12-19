package com.gtceu.calcboard;

import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

/** Create: New Age: generator coils with magnets, electric motors, the stirling engine and energising. */
public class CompatNewAge implements CoreMods.Adapter {

    public static final String MOD_ID = "create_new_age";
    private static final ResourceLocation CAT_GENERATOR = ResourceLocation.tryParse("create_new_age:generator");
    private static final ResourceLocation ITEM_CARBON_BRUSHES = ResourceLocation.tryParse("create_new_age:carbon_brushes");
    private static final ResourceLocation ITEM_GENERATOR_COIL = ResourceLocation.tryParse("create_new_age:generator_coil");
    private static final int MAX_MAGNETS = 12;

    static {
        CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.MAGNET, (id, name, desc, icon, tag) -> new MagnetAddon(id, name, desc, icon, 0));
    }

    @Override
    public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
        return Set.of(
                CoreMods.HardwareAddons.class,
                CoreMods.PartsProvider.class,
                CoreMods.EnergySimulation.class,
                CoreMods.CapabilityMatrixProvider.class);
    }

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
        return Compat.anyModLoaded(true, MOD_ID);
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        return categoryId != null && categoryId.getNamespace().equals(MOD_ID);
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        return (node.getMachineIcon() != null && node.getMachineIcon().getNamespace().equals(MOD_ID))
                || handlesCategory(node.getRecipeCategoryId());
    }

    @Override
    public boolean supportsAddons(CoreModelNode node) {
        if (node == null) return false;
        ResourceLocation icon = node.getMachineIcon();
        return CAT_GENERATOR.equals(node.getRecipeCategoryId()) || ITEM_GENERATOR_COIL.equals(icon) || ITEM_CARBON_BRUSHES.equals(icon);
    }

    @Override
    public List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
        return supportsAddons(node) ? List.of(CoreCatalogAddon.Category.MAGNET, CoreCatalogAddon.Category.CUSTOM) : List.of();
    }

    private static boolean isMagnetCategory(CoreCatalogAddon addon) {
        return addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET);
    }

    /** A magnet by category, or any addon that has a magnetic force. */
    static boolean isMagnet(CoreCatalogAddon addon) {
        return isMagnetCategory(addon) || addon.getMagneticForce() > 0;
    }

    private static long magnetCount(CoreModelNode node) {
        return node.getAddons().stream().filter(CompatNewAge::isMagnetCategory).count();
    }

    private static int countOf(CoreModelNode node, CoreCatalogAddon addon) {
        return (int) node.getAddons().stream().filter(a -> a.getId().equals(addon.getId())).count();
    }

    @Override
    public boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        if (!isAddonCompatible(node, addon)) return false;
        return !isMagnetCategory(addon) || magnetCount(node) < MAX_MAGNETS;
    }

    @Override
    public void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
        Crawler.discoverMagnets(collector);
    }

    @Override
    public CoreCatalogAddon tailorAddon(CoreCatalogAddon addon, CoreModelNode node) {
        return addon instanceof MagnetAddon magnet ? magnet.forMachine(node) : addon;
    }

    @Override
    public boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
        return Recipes.adaptRecipeDetails(emiRecipe, backingRecipe, details);
    }

    /**
     * Click adds one magnet, or swaps out a different one when the ring is full, or removes one when the ring is all this magnet.
     * Shift-click fills the ring, or replaces all magnets with this one, or removes this magnet.
     */
    @Override
    public void handleInstallAddon(CoreModelNode node, CoreCatalogAddon addon, boolean shiftClick) {
        if (node == null || addon == null) return;
        if (!isMagnetCategory(addon)) {
            node.addAddon(addon.copy());
        } else {
            int targetCount = countOf(node, addon);
            long totalMagnets = magnetCount(node);
            if (shiftClick) {
                if (totalMagnets < MAX_MAGNETS) {
                    addCopies(node, addon, (int) (MAX_MAGNETS - totalMagnets));
                } else if (targetCount < MAX_MAGNETS) {
                    node.getAddons().removeIf(CompatNewAge::isMagnet);
                    addCopies(node, addon, MAX_MAGNETS);
                } else {
                    node.getAddons().removeIf(a -> a.getId().equals(addon.getId()));
                }
            } else if (totalMagnets < MAX_MAGNETS) {
                node.addAddon(addon.copy());
            } else if (targetCount < MAX_MAGNETS) {
                for (CoreCatalogAddon existing : new ArrayList<>(node.getAddons())) {
                    if (isMagnet(existing) && !existing.getId().equals(addon.getId())) {
                        node.removeSingleAddon(existing.getId());
                        node.addAddon(addon.copy());
                        break;
                    }
                }
            } else {
                node.removeSingleAddon(addon.getId());
            }
        }
        syncGeneratorCoilInput(node);
    }

    private static void addCopies(CoreModelNode node, CoreCatalogAddon addon, int count) {
        for (int k = 0; k < count; k++) {
            node.addAddon(addon.copy());
        }
    }

    @Override
    public void handleUninstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        if (node == null || addon == null) return;
        if (isMagnetCategory(addon)) {
            node.removeSingleAddon(addon.getId());
        } else {
            node.removeAddon(addon.getId());
        }
        syncGeneratorCoilInput(node);
    }

    @Override
    public String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
        return addon != null && isMagnet(addon) ? String.format("⚡ %dx", addon.getMagneticForce()) : "";
    }

    @Override
    public String formatAddonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
        if (addon == null) return "";
        return isMagnet(addon) ? String.format("Magnetic Force: %dx", addon.getMagneticForce()) : addon.getName();
    }

    @Override
    public void buildAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
        if (addon == null || tooltip == null) return;
        tooltip.add(Component.literal("§6⚡ ").append(Component.translatable("gui.gtcalcboard.addon.magnetic_force", addon.getMagneticForce())));

        long totalMagnets = magnetCount(node);
        int targetCount = countOf(node, addon);
        if (isActiveAddon) {
            tooltip.add(line("§7", "ring_slot", totalMagnets));
            tooltip.add(line("§c", "remove_magnet_simple"));
            return;
        }
        tooltip.add(line("§7", "ring_slots", totalMagnets));
        if (targetCount > 0) tooltip.add(line("§a", "installed_magnets", targetCount));
        if (totalMagnets < MAX_MAGNETS) {
            tooltip.add(line("§a", "add_magnet_action"));
            tooltip.add(line("§d", "fill_all_action"));
        } else {
            tooltip.add(line("§e", "ring_full"));
        }
        if (targetCount > 0) tooltip.add(line("§c", "remove_magnet_action"));
    }

    private static Component line(String color, String key, Object... args) {
        return Component.literal(color).append(Component.translatable("gui.gtcalcboard.cna." + key, args));
    }

    @Override
    public void populateExtraBOMParts(CoreModelNode node, List<CoreCatalogParts.StructurePart> parts) {
        if (node != null && ITEM_CARBON_BRUSHES.equals(node.getMachineIcon())) {
            parts.add(new CoreCatalogParts.StructurePart(ITEM_GENERATOR_COIL, "Generator Coil", 1, CoreCatalogParts.Category.COIL));
        }
    }

    static int calculateTotalMagnetStrength(CoreModelNode node) {
        return node.getAddons().stream().filter(CompatNewAge::isMagnet).mapToInt(CoreCatalogAddon::getMagneticForce).sum();
    }

    /** SU a generator coil takes: (24 + total magnet force) x RPM. */
    private static double calculateGeneratorCoilSuRequired(CoreModelNode node) {
        return (24.0 + calculateTotalMagnetStrength(node)) * Math.abs(node.getRpm());
    }

    private static void syncGeneratorCoilInput(CoreModelNode node) {
        if (!node.getInputs().isEmpty() && node.getInputs().get(0).isStressUnit()) {
            double req = calculateGeneratorCoilSuRequired(node);
            if (Math.abs(node.getInputs().get(0).getAmount() - req) > 1e-6) {
                node.getInputs().set(0, CoreModelRecipe.Stack.stressUnit(req));
            }
        }
    }

    private static boolean isGeneratorCoil(CoreModelNode node) {
        if (node.isGenerator() && node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) return true;
        ResourceLocation icon = node.getMachineIcon();
        return ITEM_GENERATOR_COIL.equals(icon) || ITEM_CARBON_BRUSHES.equals(icon);
    }

    /** The SU input of a generator coil follows its magnets and RPM, scaled like the default rate. */
    private static double coilSuRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate, boolean singleMachine) {
        if (node == null || stack == null || !isInput || !stack.isStressUnit() || !isGeneratorCoil(node)) return defaultRate;
        double baseAmount = stack.getAmount();
        double scale = baseAmount > 0.0001 ? defaultRate / baseAmount
                : singleMachine ? node.getTotalParallel() : node.getMachineCount() * node.getTotalParallel() * node.getEfficiency();
        return calculateGeneratorCoilSuRequired(node) * scale;
    }

    @Override
    public double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        return coilSuRate(node, stack, isInput, defaultRate, false);
    }

    @Override
    public double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        return coilSuRate(node, stack, isInput, defaultRate, true);
    }

    @Override
    public CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
        int rpm = node.getRpm();
        double baseDuration = node.getBaseDurationTicks();

        if (isGenerator && node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) {
            double generatedFePerTick = calculateTotalMagnetStrength(node) * Math.abs(rpm) * getSuToEnergyRatio();
            syncGeneratorCoilInput(node);
            return new CoreModelTypes.Overclock.OverclockResult(baseDuration, generatedFePerTick, 1.0, 0);
        }

        // Kinetic consumers and motors
        double speedFactor = Math.max(0.01, rpm / 32.0);
        double rawDuration = (baseDuration * node.getCombinedDurationMultiplier()) / speedFactor;
        double batchesPerTick = (rawDuration < 1.0 && rawDuration > 0.0) ? (1.0 / rawDuration) : 1.0;
        double effectivePower = node.getBaseEUt() * (isGenerator ? 1.0 : speedFactor) * node.getCombinedEutMultiplier();
        return new CoreModelTypes.Overclock.OverclockResult(Math.max(1.0, rawDuration), effectivePower, batchesPerTick, 0);
    }

    @Override
    public String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
        if (node == null) return "";
        String sign = node.isGenerator() ? "+" : "-";
        if (node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) {
            double effectivePower = node.getSingleMachineEUt() * node.getMachineCount() * node.getEfficiency();
            return String.format(Locale.ROOT, "%s%,.2f FE/t", sign, effectivePower);
        }
        double speedFactor = node.isGenerator() ? 1.0 : Math.max(0.01, node.getRpm() / 32.0);
        double effectiveSu = node.getBaseEUt() * speedFactor * node.getMachineCount() * node.getEfficiency();
        return String.format(Locale.ROOT, "%s%,.0f SU", sign, effectiveSu);
    }

    @Override
    public List<Component> buildEnergyTooltip(CoreModelNode node) {
        List<Component> lines = new ArrayList<>();
        if (node == null) return lines;
        boolean gen = node.isGenerator();
        if (node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) {
            double singlePower = node.getSingleMachineEUt();
            lines.add(Component.literal("§e⚡ ").append(Component.translatable(gen ? "gui.gtcalcboard.single_gen" : "gui.gtcalcboard.single_power")));
            lines.add(line("§7", gen ? "generation" : "consumption",
                    String.format(Locale.ROOT, "%,.2f", singlePower), String.format(Locale.ROOT, "%,.2f", singlePower / 4.0)));
        } else {
            String totSU = String.format(Locale.ROOT, "%,.0f", node.getEffectiveTotalEUt());
            lines.add(Component.literal(gen ? "§6⚙ " : "§e⚙ ").append(Component.translatable(gen ? "gui.gtcalcboard.total_gen" : "gui.gtcalcboard.total_power")));
            lines.add(line("§7", gen ? "total_capacity" : "total_stress_impact", totSU));
            lines.add(line("§7", "rotation_speed", node.getRpm()));
        }
        lines.add(Component.literal(String.format(Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
        return lines;
    }

    /** New Age's SU to FE ratio from its config, else its default of 15/512. */
    private static double getSuToEnergyRatio() {
        try {
            Object common = Class.forName("org.antarcticgardens.newage.config.NewAgeConfig").getMethod("getCommon").invoke(null);
            if (common != null
                    && common.getClass().getField("suToEnergy").get(common) instanceof net.minecraftforge.common.ForgeConfigSpec.ConfigValue<?> cv
                    && cv.get() instanceof Number n) {
                return n.doubleValue();
            }
        } catch (Throwable ignored) {}
        return 15.0 / 512.0;
    }

    @Override
    public void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
        Recipes.collectNativeCatalogRecipes(collector);
    }

    /** Finds New Age magnets by item tag, block tag, or the IMagneticBlock interface, and reads their strength. */
    public static class Crawler {

        private static final String[] STRENGTH_METHODS = {"getStrength", "getMagneticForce", "getForce", "getMagnetForce", "strength", "force"};
        private static final String[] STRENGTH_NBT_KEYS = {"Strength", "strength", "MagneticForce", "magnetic_force"};

        public static void discoverMagnets(List<CoreCatalogAddon> collector) {
            Set<String> seenIds = new HashSet<>();
            for (CoreCatalogAddon existing : collector) seenIds.add(existing.getId());
            try {
                TagKey<Item> magnetTag = TagKey.create(Registries.ITEM, ResourceLocation.tryParse("create_new_age:magnet"));
                TagKey<Block> customMagnetTag = TagKey.create(Registries.BLOCK, ResourceLocation.tryParse("create_new_age:custom_magnet"));
                for (Item item : ForgeRegistries.ITEMS) {
                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                    if (id == null || seenIds.contains(id.toString())) continue;

                    ItemStack stack = new ItemStack(item);
                    Block block = item instanceof BlockItem bi ? bi.getBlock() : null;
                    boolean magnet = stack.is(magnetTag) || (block != null
                            && (block.defaultBlockState().is(customMagnetTag) || implementsMagneticBlock(block.getClass())));
                    if (!magnet) continue;

                    int force = extractMagneticForce(item, stack, block);
                    if (force <= 0) continue;

                    String name = stack.getHoverName().getString();
                    if (name.isEmpty() || name.startsWith("item.") || name.startsWith("block.")) name = formatDisplayName(id.getPath());
                    MagnetAddon addon = new MagnetAddon(id.toString(), name, "", id, force);
                    addon.setItemStackSample(stack);
                    addon.setDiscoverySource("create_new_age:magnet_spec");
                    collector.add(addon);
                    seenIds.add(id.toString());
                }
            } catch (Throwable ignored) {}
        }

        private static boolean implementsMagneticBlock(Class<?> blockClass) {
            for (Class<?> iface : blockClass.getInterfaces()) {
                if ("IMagneticBlock".equals(iface.getSimpleName()) || iface.getName().endsWith(".IMagneticBlock")) return true;
            }
            return false;
        }

        /** Strength from a getter on the block or item, then a strength tag on the block, then the item's NBT. */
        private static int extractMagneticForce(Item item, ItemStack stack, Block block) {
            int force = invokeGetStrength(block);
            if (force > 0) return force;
            force = invokeGetStrength(item);
            if (force > 0) return force;
            force = extractForceFromBlockTags(block);
            if (force > 0) return force;
            if (stack.hasTag()) {
                for (String key : STRENGTH_NBT_KEYS) {
                    if (stack.getTag().contains(key)) return stack.getTag().getInt(key);
                }
            }
            return 0;
        }

        private static int extractForceFromBlockTags(Block block) {
            if (block == null) return 0;
            try {
                for (TagKey<Block> tag : block.defaultBlockState().getTags().toList()) {
                    ResourceLocation tagLoc = tag.location();
                    if (!MOD_ID.equals(tagLoc.getNamespace()) || !tagLoc.getPath().startsWith("magnets/strength_")) continue;
                    try {
                        int force = Math.max(0, Integer.parseInt(tagLoc.getPath().substring("magnets/strength_".length())));
                        if (force > 0) return force;
                    } catch (NumberFormatException ignored) {}
                }
            } catch (Throwable ignored) {}
            return 0;
        }

        private static int invokeGetStrength(Object obj) {
            if (obj == null) return 0;
            for (String mName : STRENGTH_METHODS) {
                try {
                    if (obj.getClass().getMethod(mName).invoke(obj) instanceof Number num && num.intValue() > 0) return num.intValue();
                } catch (Throwable ignored) {}
            }
            return 0;
        }

        private static String formatDisplayName(String path) {
            if (path.isEmpty()) return "Magnet";
            StringBuilder sb = new StringBuilder();
            for (String p : path.split("_")) {
                if (p.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" ");
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
            return sb.toString();
        }
    }

    /** New Age recipe details and the generator, motor and energiser nodes. */
    public static class Recipes {

        public static final String MOD_ID = "create_new_age";

        public static boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
            ResourceLocation catId = CoreUtil.ModCompat.isEmiLoaded() ? Compat.EmiCategory.of(emiRecipe) : null;
            if (catId == null || !catId.getNamespace().equals(MOD_ID)) return false;

            String path = catId.getPath().toLowerCase(Locale.ROOT);
            if ("energising".equals(path) || "energizing".equals(path)) {
                details.energyType = CoreModelTypes.Energy.ELECTRIC_FE;
                double energy = 5000.0;
                int duration = 100;
                if (backingRecipe != null) {
                    Number e = reflectNumber(backingRecipe, "getEnergy", "energy");
                    if (e != null) energy = e.doubleValue();
                    Number d = reflectNumber(backingRecipe, "getDuration", "duration");
                    if (d != null) duration = d.intValue();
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

        /** The value of a public no-argument method, else of a public field, when it is a number. */
        private static Number reflectNumber(Object target, String method, String field) {
            try {
                return (Number) target.getClass().getMethod(method).invoke(target);
            } catch (Throwable ignored) {}
            try {
                return (Number) target.getClass().getField(field).get(target);
            } catch (Throwable ignored) {}
            return null;
        }

        public static CoreModelNode createKineticGeneratorNode(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return null;
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
            return itemId == null ? null : createKineticGeneratorNode(itemId, stack.getHoverName().getString());
        }

        public static CoreModelNode createKineticGeneratorNode(ResourceLocation itemId, String displayName) {
            if (itemId == null || !itemId.getNamespace().equals(MOD_ID)) return null;
            String path = itemId.getPath();
            String name = CompatCreate.Recipes.getItemDisplayName(itemId, displayName);
            var FE = CoreModelTypes.Energy.ELECTRIC_FE;
            var SU = CoreModelTypes.Energy.KINETIC_SU;
            var ULV = CoreModelTypes.Voltage.ULV;
            var LV = CoreModelTypes.Voltage.LV;
            return switch (path) {
                // 768 SU = 24 base stress x 32 RPM
                case "generator_coil" -> node(itemId, name, 512.0, ULV, FE, true, "generator", -768.0);
                case "carbon_brushes" -> node(itemId, name, 256.0, ULV, FE, true, "generator", -768.0);
                case "basic_motor" -> node(itemId, name, 256.0, ULV, FE, false, "motor", 512.0);
                case "advanced_motor" -> node(itemId, name, 1024.0, LV, FE, false, "motor", 2048.0);
                case "reinforced_motor" -> node(itemId, name, 4096.0, CoreModelTypes.Voltage.MV, FE, false, "motor", 8192.0);
                case "stirling_engine" -> node(itemId, name, 1024.0, LV, SU, true, "stirling_engine", 1024.0);
                case "solar_heating_plate" -> node(itemId, name, 256.0, ULV, SU, true, "solar_heat", 256.0);
                default -> path.startsWith("energiser") || path.startsWith("energizer")
                        ? node(itemId, name, 256.0, ULV, FE, false, "energising", 0.0) : null;
            };
        }

        /** A machine node; su is the SU it makes (positive) or takes (negative). */
        private static CoreModelNode node(ResourceLocation itemId, String name, double eut, CoreModelTypes.Voltage tier,
                                          CoreModelTypes.Energy energy, boolean generator, String category, double su) {
            CoreModelNode node = CoreModelNode.create(name, 20.0, eut, tier);
            node.setEnergyType(energy);
            node.setGenerator(generator);
            node.setMachineIcon(itemId);
            node.setRecipeCategoryId(ResourceLocation.tryParse(MOD_ID + ":" + category));
            if (su < 0) node.addInput(CoreModelRecipe.Stack.stressUnit(-su));
            else if (su > 0) node.addOutput(CoreModelRecipe.Stack.stressUnit(su));
            return node;
        }

        public static void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
            if (!CoreUtil.ModCompat.isCreateNewAgeLoaded()) return;
            addRecipe(collector, "generator_coil", "Generator Coil", CompatCreate.Kinetic.ALTERNATOR);
            addRecipe(collector, "carbon_brushes", "Carbon Brushes", CompatCreate.Kinetic.ALTERNATOR);
            addRecipe(collector, "basic_motor", "Basic Motor", CompatCreate.Kinetic.MOTOR);
            addRecipe(collector, "advanced_motor", "Advanced Motor", CompatCreate.Kinetic.MOTOR);
            addRecipe(collector, "reinforced_motor", "Reinforced Motor", CompatCreate.Kinetic.MOTOR);
            addRecipe(collector, "stirling_engine", "Stirling Engine", CompatCreate.Kinetic.FUEL_ENGINE);
        }

        private static void addRecipe(List<CoreModelRecipe.Searchable> collector, String path, String defaultName, CompatCreate.Kinetic category) {
            CompatCreate.Recipes.addNativeRecipe(collector, MOD_ID, path, defaultName, category, Recipes::createKineticGeneratorNode);
        }
    }

    /** A New Age magnet in a generator coil ring. Its force multiplies the FE output. */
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
            return cp;
        }

        @Override
        public CoreCatalogAddon copy() {
            CoreCatalogAddon cp = forMachine((CoreModelNode) null);
            cp.setDurationMultiplier(getDurationMultiplier());
            cp.setEutMultiplier(getEutMultiplier());
            cp.setParallelMultiplier(getParallelMultiplier());
            cp.setPowerConstant(isPowerConstant());
            return cp;
        }
    }
}
