package com.gtceu.calcboard;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.BlockPattern;
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate;
import com.gregtechceu.gtceu.api.pattern.predicates.PredicateBlocks;
import com.gregtechceu.gtceu.api.pattern.predicates.PredicateStates;
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

public final class CompatGregtechMultiblocks {
    private CompatGregtechMultiblocks() {}

    public static class Scanner {

        public static void scan(Object emiRecipeManager) {
            if (!CoreUtil.ModCompat.isGTLoaded()) {
                return;
            }

            scanGTCEuRegistries();
            scanGTCEuEmiRecipes(emiRecipeManager);
        }

        private static void scanGTCEuRegistries() {
            try {
                Iterable<?> iterable = CompatGregtechReflection.getMachinesRegistryIterable();
                if (iterable == null) return;

                for (Object def : iterable) {
                    if (def == null) continue;
                    try {
                        processScannedMachineDefinition(def);
                    } catch (Throwable t) {
                        CalcBoard.LOGGER.debug("[GTCalcBoard] [Scanner] Failed to process machine definition: {}", t.getMessage());
                    }
                }
            } catch (Throwable t) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] [Scanner] GTCEu Registry scan failed: {}", t.getMessage());
            }
        }

        private static void processScannedMachineDefinition(Object def) {
            ResourceLocation id = CompatGregtechReflection.getMachineId(def);
            if (id == null) return;

            CompatGregtechMachines.Analyzer.MachineCapabilities caps = CompatGregtechMachines.Analyzer.analyze(id, def);
            if (caps != null) {
                if (caps.isMultiblock()) {
                    CoreCatalogMultiblocks.registerMultiblock(id);
                }
                if (caps.isCoilWorkable()) {
                    CoreCatalogMultiblocks.registerCoilMultiblock(id, null);
                }
                if (caps.isTurbine()) {
                    CoreCatalogMultiblocks.registerTurbine(id, null, caps.turbineTier(), caps.turbineBaseEnergy());
                }
                if (caps.isSteam()) {
                    CoreCatalogMultiblocks.registerSteamMultiblock(id, caps.defaultParallel(), caps.steamDrainRate());
                } else if (caps.defaultParallel() > 1) {
                    CoreCatalogMultiblocks.registerDefaultParallel(id, caps.defaultParallel());
                }
                if (caps.supportsParallelHatch()) {
                    CoreCatalogMultiblocks.registerParallelHatchMultiblock(id);
                }
                if (caps.supportsBatchMode()) {
                    CoreCatalogMultiblocks.registerBatchModeMultiblock(id);
                }
                if (caps.supportsThroughputBoosting()) {
                    CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(id);
                }
                if (caps.supportsBulkProcessing()) {
                    CoreCatalogMultiblocks.registerBulkProcessingMultiblock(id);
                }
                if (caps.supportsOverpressure()) {
                    CoreCatalogMultiblocks.registerOverpressureMultiblock(id);
                }
                if (caps.supportsLaserHatch()) {
                    CoreCatalogMultiblocks.registerLaserHatchMultiblock(id);
                }
                if (caps.hasNativePerfectOverclock()) {
                    CoreCatalogMultiblocks.registerPerfectOverclockMachine(id);
                }
            }

            registerMachineRecipeCategories(id, def, caps);
        }

        private static void registerMachineRecipeCategories(ResourceLocation id, Object def, CompatGregtechMachines.Analyzer.MachineCapabilities caps) {
            if (caps.isTurbine()) {
                CoreCatalogMultiblocks.registerTurbine(id, null, caps.turbineTier(), caps.turbineBaseEnergy());
            }

            List<Object> recipeTypesList = CompatGregtechReflection.getRecipeTypes(def);
            for (Object rt : recipeTypesList) {
                ResourceLocation rl = CoreCatalogMultiblocks.extractRecipeTypeId(rt);
                if (rl == null) continue;

                CoreCatalogMultiblocks.inspectAndRegisterMachine(id, def, rl);
                if (caps.isCoilWorkable()) {
                    CoreCatalogMultiblocks.registerCoilMultiblock(id, rl);
                }
                if (caps.isTurbine()) {
                    CoreCatalogMultiblocks.registerTurbine(id, rl, caps.turbineTier(), caps.turbineBaseEnergy());
                }

                ResourceLocation relRl = CompatGregtechMachines.Capabilities.getRelatedRecipeCategory(rl);
                if (relRl != null && !relRl.equals(rl)) {
                    CoreCatalogMultiblocks.inspectAndRegisterMachine(id, def, relRl);
                    if (caps.isCoilWorkable()) {
                        CoreCatalogMultiblocks.registerCoilMultiblock(id, relRl);
                    }
                    if (caps.isTurbine()) {
                        CoreCatalogMultiblocks.registerTurbine(id, relRl, caps.turbineTier(), caps.turbineBaseEnergy());
                    }
                }
            }
        }

        private static void scanGTCEuEmiRecipes(Object rmObj) {
            if (!com.gtceu.calcboard.CoreUtil.ModCompat.isEmiLoaded()) return;
            EmiGTCEuScanner.scan(rmObj);
        }

        private static class EmiGTCEuScanner {
            private static void scan(Object rmObj) {
                try {
                    if (rmObj == null && com.gtceu.calcboard.ViewerEmi.Lifecycle.isEmiRecipeBakingComplete()) {
                        try {
                            rmObj = dev.emi.emi.api.EmiApi.getRecipeManager();
                        } catch (Throwable ignored) {}
                    }
                    if (rmObj == null) return;

                    if (rmObj instanceof dev.emi.emi.api.recipe.EmiRecipeManager emiManager) {
                        scanEmiManager(emiManager);
                        return;
                    }

                    Iterable<?> recipes = null;
                    if (rmObj instanceof Iterable<?> it) {
                        recipes = it;
                    } else {
                        try {
                            Method mGetRecipes = rmObj.getClass().getMethod("getRecipes");
                            Object res = mGetRecipes.invoke(rmObj);
                            if (res instanceof Iterable<?> it) recipes = it;
                        } catch (Throwable ignored) {}
                    }

                    if (recipes != null) {
                        scanGenericRecipeList(recipes);
                    }
                } catch (Throwable ignored) {}
            }

            private static void scanEmiManager(dev.emi.emi.api.recipe.EmiRecipeManager emiManager) {
                if (emiManager.getCategories() == null) return;
                for (dev.emi.emi.api.recipe.EmiRecipeCategory cat : emiManager.getCategories()) {
                    if (cat == null || cat.getId() == null) continue;
                    if (!isMultiblockCategoryPath(cat.getId().getPath())) continue;
                    List<dev.emi.emi.api.recipe.EmiRecipe> mbRecipes = emiManager.getRecipes(cat);
                    if (mbRecipes == null) continue;
                    for (dev.emi.emi.api.recipe.EmiRecipe recipe : mbRecipes) {
                        processGTCEuEmiMultiblockRecipe(recipe);
                    }
                }
            }

            private static void scanGenericRecipeList(Iterable<?> recipes) {
                for (Object recipeObj : recipes) {
                    if (!(recipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe recipe)) continue;
                    if (recipe.getCategory() == null || recipe.getCategory().getId() == null) continue;
                    if (isMultiblockCategoryPath(recipe.getCategory().getId().getPath())) {
                        processGTCEuEmiMultiblockRecipe(recipe);
                    }
                }
            }

            private static final java.util.Set<String> MULTIBLOCK_CATEGORY_NAMES = java.util.Set.of(
                    "multiblock_info", "multiblock"
            );

            private static boolean isMultiblockCategoryPath(String catPath) {
                if (catPath == null) return false;
                return MULTIBLOCK_CATEGORY_NAMES.contains(catPath)
                        || catPath.startsWith("multiblock_")
                        || catPath.endsWith("_multiblock");
            }

            private static void processGTCEuEmiMultiblockRecipe(dev.emi.emi.api.recipe.EmiRecipe recipe) {
                if (recipe == null) return;
                ResourceLocation controllerId = null;

                if (recipe.getId() != null) {
                    String rPath = recipe.getId().getPath();
                    if (rPath.contains("/")) {
                        String machineName = rPath.substring(rPath.lastIndexOf('/') + 1);
                        controllerId = ResourceLocation.tryParse(recipe.getId().getNamespace() + ":" + machineName);
                    } else {
                        controllerId = recipe.getId();
                    }
                }

                if (controllerId == null && recipe.getOutputs() != null) {
                    for (var es : recipe.getOutputs()) {
                        if (es != null && es.getId() != null) {
                            controllerId = es.getId();
                            break;
                        }
                    }
                }

                if (controllerId == null) return;

                int helixCount = calculateThreadingHelixCount(recipe.getInputs());
                if (helixCount > 0) {
                    CoreCatalogMultiblocks.registerThreadingMultiblock(controllerId, helixCount);
                }
            }

            private static int calculateThreadingHelixCount(java.util.List<dev.emi.emi.api.stack.EmiIngredient> inputs) {
                if (inputs == null) return 0;
                int helixCount = 0;
                for (var ei : inputs) {
                    helixCount = Math.max(helixCount, extractHelixCountFromInput(ei));
                }
                return helixCount;
            }

            private static int extractHelixCountFromInput(dev.emi.emi.api.stack.EmiIngredient ei) {
                if (ei == null || ei.getEmiStacks() == null) return 0;
                int max = 0;
                for (var es : ei.getEmiStacks()) {
                    max = Math.max(max, extractHelixAmountFromStack(es));
                }
                return max;
            }

            private static int extractHelixAmountFromStack(dev.emi.emi.api.stack.EmiStack es) {
                if (es == null) return 0;
                ItemStack stack = es.getItemStack();
                if (stack == null || stack.isEmpty()) return 0;

                ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
                if (itemId == null) return 0;

                boolean isHelix = CoreModelTypes.ThreadingHelix.fromId(itemId) != null || CoreModelTypes.ThreadingHelix.fromId(itemId.toString()) != null;
                return isHelix ? (int) es.getAmount() : 0;
            }
        }

        private static ResourceLocation extractRecipeTypeId(Object rt) {
            if (rt == null) return null;
            if (rt instanceof ResourceLocation rl) return rl;
            try {
                if (rt instanceof RecipeType<?> rType) {
                    ResourceLocation loc = ForgeRegistries.RECIPE_TYPES.getKey(rType);
                    if (loc != null && !loc.getPath().equals("air")) return loc;
                }
            } catch (Throwable ignored) {}
            try {
                Method mGetId = rt.getClass().getMethod("getId");
                Object idVal = mGetId.invoke(rt);
                if (idVal instanceof ResourceLocation rl) return rl;
            } catch (Throwable ignored) {}
            try {
                Method mRegistryName = rt.getClass().getMethod("getRegistryName");
                Object idVal = mRegistryName.invoke(rt);
                if (idVal instanceof ResourceLocation rl) return rl;
            } catch (Throwable ignored) {}
            return null;
        }

        private static Iterable<?> getRegistryIterable(Object registry) {
            if (registry == null) return null;
            if (registry instanceof Iterable<?> iterable) {
                return iterable;
            }
            try {
                Method valuesMethod = registry.getClass().getMethod("values");
                Object result = valuesMethod.invoke(registry);
                if (result instanceof Iterable<?> iterable) {
                    return iterable;
                }
            } catch (Throwable ignored) {}
            return null;
        }
    }

    public static class StructureScanner {

        private static final Map<Item, String> ITEM_NAME_CACHE = new ConcurrentHashMap<>();
        private static final Map<Block, String> BLOCK_NAME_CACHE = new ConcurrentHashMap<>();
        private static final Map<Item, ResourceLocation> ITEM_ID_CACHE = new ConcurrentHashMap<>();
        private static final Map<Block, ResourceLocation> BLOCK_ID_CACHE = new ConcurrentHashMap<>();

        private static volatile Method mGetItemStackCached = null;
        private static volatile Method mGetBlockStateCached = null;
        private static volatile boolean reflectionMethodsInitialized = false;

        public static CoreCatalogParts.StructureDef scanSingle(ResourceLocation controllerId) {
            if (!CoreUtil.ModCompat.isGTLoaded() || controllerId == null) {
                return null;
            }

            CoreCatalogParts.StructureDef existing = CoreCatalogParts.Structures.getStructureCached(controllerId);
            if (existing != null) {
                return existing;
            }

            try {
                Class<?> gtRegistriesCls = Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries");
                Object machinesRegistry = gtRegistriesCls.getField("MACHINES").get(null);
                Method mGet = machinesRegistry.getClass().getMethod("get", ResourceLocation.class);
                Object def = mGet.invoke(machinesRegistry, controllerId);
                if (def == null) return null;
                String defClsName = def.getClass().getName();
                if (!defClsName.contains("MultiblockMachineDefinition")) return null;

                Method mGetMatchingShapes = def.getClass().getMethod("getMatchingShapes");
                List<?> shapes = (List<?>) mGetMatchingShapes.invoke(def);
                if (shapes == null || shapes.isEmpty()) return null;

                List<CoreCatalogParts.StructureDef> variants = new ArrayList<>();
                Method mGetBlocks = null;
                for (Object shape : shapes) {
                    if (shape == null) continue;
                    if (mGetBlocks == null) mGetBlocks = shape.getClass().getMethod("getBlocks");
                    Object[][][] blockGrid = (Object[][][]) mGetBlocks.invoke(shape);
                    if (blockGrid == null) continue;

                    CoreCatalogParts.StructureDef sDef = parseShapeToDef(controllerId, blockGrid);
                    if (sDef != null) {
                        variants.add(sDef);
                    }
                }

                if (variants.isEmpty()) return null;
                return finalizeAndRegisterStructure(controllerId, def, variants);
            } catch (Throwable ignored) {}
            return null;
        }

        public static void scan() {
            if (!CoreUtil.ModCompat.isGTLoaded()) {
                return;
            }

            try {
                Class<?> gtRegistriesCls = Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries");
                Object machinesRegistry = gtRegistriesCls.getField("MACHINES").get(null);
                Method mIterator = machinesRegistry.getClass().getMethod("iterator");
                Iterator<?> it = (Iterator<?>) mIterator.invoke(machinesRegistry);

                Method mGetId = null;
                Method mGetMatchingShapes = null;
                Method mGetBlocks = null;
                int count = 0;

                while (it.hasNext()) {
                    Object def = it.next();
                    if (def == null) continue;
                    String defClsName = def.getClass().getName();
                    if (!defClsName.contains("MultiblockMachineDefinition")) continue;

                    try {
                        if (mGetId == null) mGetId = def.getClass().getMethod("getId");
                        ResourceLocation controllerId = (ResourceLocation) mGetId.invoke(def);
                        if (controllerId == null) continue;

                        if (mGetMatchingShapes == null) mGetMatchingShapes = def.getClass().getMethod("getMatchingShapes");
                        List<?> shapes = (List<?>) mGetMatchingShapes.invoke(def);
                        if (shapes == null || shapes.isEmpty()) continue;

                        List<CoreCatalogParts.StructureDef> variants = new ArrayList<>();
                        for (Object shape : shapes) {
                            if (shape == null) continue;
                            if (mGetBlocks == null) mGetBlocks = shape.getClass().getMethod("getBlocks");
                            Object[][][] blockGrid = (Object[][][]) mGetBlocks.invoke(shape);
                            if (blockGrid == null) continue;

                            CoreCatalogParts.StructureDef sDef = parseShapeToDef(controllerId, blockGrid);
                            if (sDef != null) {
                                variants.add(sDef);
                            }
                        }

                        if (variants.isEmpty()) continue;

                        finalizeAndRegisterStructure(controllerId, def, variants);

                        if ((++count % 3) == 0) {
                            Thread.yield();
                        }
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
        }

        private record ScannedPart(ResourceLocation id, String name) {}

        private static CoreCatalogParts.StructureDef parseShapeToDef(ResourceLocation controllerId, Object[][][] blockGrid) {
            try {
                Map<ResourceLocation, Integer> partCounts = new LinkedHashMap<>();
                Map<ResourceLocation, String> partNames = new HashMap<>();

                for (Object[][] plane : blockGrid) {
                    scanGridPlane(plane, partCounts, partNames);
                }

                if (partCounts.isEmpty()) return null;

                List<CoreCatalogParts.StructurePart> parts = new ArrayList<>();
                int coilSlots = 0;
                int energyHatchSlots = 0;
                int inputBusSlots = 0;
                int outputBusSlots = 0;
                int inputHatchSlots = 0;
                int outputHatchSlots = 0;
                int maintenanceSlots = 0;

                for (Map.Entry<ResourceLocation, Integer> entry : partCounts.entrySet()) {
                    ResourceLocation pId = entry.getKey();
                    int amount = entry.getValue();
                    String pName = partNames.getOrDefault(pId, CoreCatalogParts.Structures.formatMachineName(pId.getPath()));
                    if (!isValidDisplayName(pName)) {
                        pName = CoreCatalogParts.Structures.formatMachineName(pId.getPath());
                    }
                    CoreCatalogParts.Category category = CoreCatalogParts.Structures.classifyPart(pId);

                    String path = pId.getPath().toLowerCase(Locale.ROOT);
                    if (category == CoreCatalogParts.Category.COIL) {
                        coilSlots = Math.max(coilSlots, amount);
                    } else if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch")) || path.contains("laser_target") || path.contains("laser_source")) {
                        energyHatchSlots = Math.max(energyHatchSlots, amount);
                    } else if (path.contains("input_bus") || path.contains("import_bus")) {
                        inputBusSlots = Math.max(inputBusSlots, amount);
                    } else if (path.contains("output_bus") || path.contains("export_bus")) {
                        outputBusSlots = Math.max(outputBusSlots, amount);
                    } else if (path.contains("input_hatch") || path.contains("fluid_import")) {
                        inputHatchSlots = Math.max(inputHatchSlots, amount);
                    } else if (path.contains("output_hatch") || path.contains("fluid_export")) {
                        outputHatchSlots = Math.max(outputHatchSlots, amount);
                    } else if (path.contains("maintenance")) {
                        maintenanceSlots = Math.max(maintenanceSlots, amount);
                    }

                    if (!pId.equals(controllerId)) {
                        parts.add(new CoreCatalogParts.StructurePart(pId, pName, amount, category));
                    }
                }

                String controllerName = CoreCatalogParts.Structures.formatMachineName(controllerId.getPath());
                parts.add(0, new CoreCatalogParts.StructurePart(controllerId, controllerName, 1, CoreCatalogParts.Category.CONTROLLER));

                return new CoreCatalogParts.StructureDef(
                        controllerId,
                        controllerName,
                        parts,
                        coilSlots,
                        energyHatchSlots,
                        inputBusSlots,
                        outputBusSlots,
                        inputHatchSlots,
                        outputHatchSlots,
                        maintenanceSlots
                );
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static void scanGridPlane(Object[][] plane, Map<ResourceLocation, Integer> partCounts, Map<ResourceLocation, String> partNames) {
            if (plane == null) return;
            for (Object[] row : plane) {
                if (row == null) continue;
                for (Object bInfo : row) {
                    processBlockInfo(bInfo, partCounts, partNames);
                }
            }
        }

        private static void processBlockInfo(Object bInfo, Map<ResourceLocation, Integer> partCounts, Map<ResourceLocation, String> partNames) {
            if (bInfo == null) return;
            ensureReflectionMethodsInitialized(bInfo);

            ScannedPart part = extractScannedPart(bInfo);
            if (part == null || part.id() == null || part.id().getPath().equals("air")) return;

            partCounts.merge(part.id(), 1, Integer::sum);
            if (!part.name().isEmpty() && !partNames.containsKey(part.id())) {
                partNames.put(part.id(), part.name());
            }
        }

        private static void ensureReflectionMethodsInitialized(Object bInfo) {
            if (reflectionMethodsInitialized) return;
            try {
                mGetItemStackCached = bInfo.getClass().getMethod("getItemStackForm");
            } catch (Throwable ignored) {}
            try {
                mGetBlockStateCached = bInfo.getClass().getMethod("getBlockState");
            } catch (Throwable ignored) {}
            reflectionMethodsInitialized = true;
        }

        private static ScannedPart extractScannedPart(Object bInfo) {
            try {
                ItemStack itemStack = extractItemStack(bInfo);
                if (itemStack != null && !itemStack.isEmpty()) {
                    ResourceLocation itemId = ITEM_ID_CACHE.computeIfAbsent(itemStack.getItem(), ForgeRegistries.ITEMS::getKey);
                    String name = resolveStackDisplayName(itemStack, itemId);
                    return new ScannedPart(itemId, name);
                }

                if (mGetBlockStateCached != null) {
                    Object bState = mGetBlockStateCached.invoke(bInfo);
                    if (bState instanceof BlockState bs) {
                        Block blk = bs.getBlock();
                        ResourceLocation blockId = BLOCK_ID_CACHE.computeIfAbsent(blk, ForgeRegistries.BLOCKS::getKey);
                        String name = resolveBlockDisplayName(blk, blockId);
                        return new ScannedPart(blockId, name);
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static ItemStack extractItemStack(Object bInfo) {
            if (mGetItemStackCached == null) return null;
            try {
                return (ItemStack) mGetItemStackCached.invoke(bInfo);
            } catch (Throwable ignored) {
                return null;
            }
        }

        public static void invalidateTextCaches() {
            ITEM_NAME_CACHE.clear();
            BLOCK_NAME_CACHE.clear();
        }

        private static String resolveStackDisplayName(ItemStack stack, ResourceLocation id) {
            if (stack == null || stack.isEmpty()) {
                return id != null ? CoreCatalogParts.Structures.formatMachineName(id.getPath()) : "";
            }
            String cached = ITEM_NAME_CACHE.get(stack.getItem());
            if (cached != null) return cached;
            try {
                String hn = stack.getHoverName().getString();
                if (isValidDisplayName(hn)) {
                    ITEM_NAME_CACHE.put(stack.getItem(), hn);
                    return hn;
                }
            } catch (Throwable ignored) {}
            return id != null ? CoreCatalogParts.Structures.formatMachineName(id.getPath()) : "";
        }

        private static String resolveBlockDisplayName(Block block, ResourceLocation id) {
            if (block == null) {
                return id != null ? CoreCatalogParts.Structures.formatMachineName(id.getPath()) : "";
            }
            String cached = BLOCK_NAME_CACHE.get(block);
            if (cached != null) return cached;
            try {
                Item itm = block.asItem();
                if (itm != null && itm != net.minecraft.world.item.Items.AIR) {
                    String hn = new ItemStack(itm).getHoverName().getString();
                    if (isValidDisplayName(hn)) {
                        BLOCK_NAME_CACHE.put(block, hn);
                        return hn;
                    }
                }
            } catch (Throwable ignored) {}
            return id != null ? CoreCatalogParts.Structures.formatMachineName(id.getPath()) : "";
        }

        private static boolean isValidDisplayName(String name) {
            if (name == null || name.isBlank()) return false;
            return !name.startsWith("block.") && !name.startsWith("item.") && !name.startsWith("tagprefix.") && !name.equals("tagprefix.frame");
        }

        private static CoreCatalogParts.StructureDef finalizeAndRegisterStructure(
                ResourceLocation controllerId,
                Object def,
                List<CoreCatalogParts.StructureDef> rawVariants
        ) {
            if (rawVariants == null || rawVariants.isEmpty()) return null;

            rawVariants.sort(Comparator.comparingInt(d -> d.parts().stream().mapToInt(CoreCatalogParts.StructurePart::amount).sum()));
            CoreCatalogParts.StructureDef largest = rawVariants.get(rawVariants.size() - 1);

            Patterns.PatternScanResult patternRes = Patterns.scanPattern(def);
            Class<?> mCls = CompatGregtechReflection.getMachineClass(def);
            boolean supportsCoilAbility = patternRes.allowedAbilities().contains("HEATING_COILS")
                    || (mCls != null && CompatGregtechReflection.isCoilWorkableClass(mCls))
                    || (CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(controllerId).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC);

            int maxCoil = supportsCoilAbility
                    ? rawVariants.stream().mapToInt(CoreCatalogParts.StructureDef::coilSlotCount).max().orElse(0)
                    : 0;
            int maxEnergy = patternRes.maxEnergyHatches() > 0
                    ? patternRes.maxEnergyHatches()
                    : (patternRes.allowedAbilities().contains("INPUT_ENERGY")
                            ? 2
                            : rawVariants.stream().mapToInt(CoreCatalogParts.StructureDef::energyHatchSlotCount).max().orElse(0));

            int maxInBus = rawVariants.stream().mapToInt(CoreCatalogParts.StructureDef::inputBusSlotCount).max().orElse(0);
            int maxOutBus = rawVariants.stream().mapToInt(CoreCatalogParts.StructureDef::outputBusSlotCount).max().orElse(0);
            int maxInHatch = rawVariants.stream().mapToInt(CoreCatalogParts.StructureDef::inputHatchSlotCount).max().orElse(0);
            int maxOutHatch = rawVariants.stream().mapToInt(CoreCatalogParts.StructureDef::outputHatchSlotCount).max().orElse(0);
            int maxMaint = patternRes.maxMaintenanceHatches() > 0
                    ? patternRes.maxMaintenanceHatches()
                    : rawVariants.stream().mapToInt(CoreCatalogParts.StructureDef::maintenanceSlotCount).max().orElse(0);

            Set<String> finalAbilities = new HashSet<>(patternRes.allowedAbilities());
            if (supportsCoilAbility && maxCoil > 0) {
                finalAbilities.add("HEATING_COILS");
                CoreCatalogMultiblocks.registerCoilMultiblock(controllerId, null);
            } else {
                finalAbilities.remove("HEATING_COILS");
            }

            List<CoreCatalogParts.StructurePart> sanitizedParts = sanitizePartsCoilCategory(largest.parts(), supportsCoilAbility);
            List<CoreCatalogParts.StructureDef> sanitizedVariants = sanitizeVariantsCoilCategory(rawVariants, supportsCoilAbility);

            Set<ResourceLocation> allCandidates = new HashSet<>(patternRes.candidateBlocks());
            for (CoreCatalogParts.StructurePart p : sanitizedParts) {
                if (p != null && p.itemId() != null) {
                    allCandidates.add(p.itemId());
                }
            }

            CoreCatalogParts.StructureDef canonicalDef = new CoreCatalogParts.StructureDef(
                    largest.controllerId(),
                    largest.controllerName(),
                    sanitizedParts,
                    maxCoil,
                    maxEnergy,
                    maxInBus,
                    maxOutBus,
                    maxInHatch,
                    maxOutHatch,
                    maxMaint,
                    Collections.unmodifiableSet(finalAbilities),
                    Collections.unmodifiableSet(allCandidates)
            );

            CoreCatalogParts.Structures.registerStructure(canonicalDef, sanitizedVariants);
            return canonicalDef;
        }

        private static List<CoreCatalogParts.StructurePart> sanitizePartsCoilCategory(List<CoreCatalogParts.StructurePart> parts, boolean supportsCoilAbility) {
            if (supportsCoilAbility || parts == null) return parts;
            List<CoreCatalogParts.StructurePart> sanitized = new ArrayList<>(parts.size());
            for (CoreCatalogParts.StructurePart part : parts) {
                if (part != null && part.category() == CoreCatalogParts.Category.COIL) {
                    sanitized.add(new CoreCatalogParts.StructurePart(part.itemId(), part.displayName(), part.amount(), CoreCatalogParts.Category.CASING));
                } else {
                    sanitized.add(part);
                }
            }
            return sanitized;
        }

        private static List<CoreCatalogParts.StructureDef> sanitizeVariantsCoilCategory(List<CoreCatalogParts.StructureDef> variants, boolean supportsCoilAbility) {
            if (supportsCoilAbility || variants == null) return variants;
            List<CoreCatalogParts.StructureDef> sanitized = new ArrayList<>(variants.size());
            for (CoreCatalogParts.StructureDef v : variants) {
                if (v == null) continue;
                Set<String> cleanAbilities = new HashSet<>(v.allowedAbilities());
                cleanAbilities.remove("HEATING_COILS");
                sanitized.add(new CoreCatalogParts.StructureDef(
                        v.controllerId(),
                        v.controllerName(),
                        sanitizePartsCoilCategory(v.parts(), false),
                        0,
                        v.energyHatchSlotCount(),
                        v.inputBusSlotCount(),
                        v.outputBusSlotCount(),
                        v.inputHatchSlotCount(),
                        v.outputHatchSlotCount(),
                        v.maintenanceSlotCount(),
                        Collections.unmodifiableSet(cleanAbilities),
                        v.candidateBlocks()
                ));
            }
            return sanitized;
        }
    }

    public static final class Patterns {

        private Patterns() {}

        private static final Field BLOCK_MATCHES_FIELD;
        private static final Field CANDIDATES_FIELD;
        private static final Method PART_ABILITY_IS_APPLICABLE;
        private static final Map<Object, String> KNOWN_PART_ABILITIES = new IdentityHashMap<>();
        private static final Field STAT_BLOCKS_FIELD;

        static {
            Field fMatches = null;
            try {
                fMatches = BlockPattern.class.getDeclaredField("blockMatches");
                fMatches.setAccessible(true);
            } catch (Throwable ignored) {}
            BLOCK_MATCHES_FIELD = fMatches;

            Field fCand = null;
            try {
                fCand = SimplePredicate.class.getField("candidates");
            } catch (Throwable ignored) {}
            CANDIDATES_FIELD = fCand;

            Method mIsApplicable = null;
            try {
                Class<?> partAbilityCls = Class.forName("com.gregtechceu.gtceu.api.machine.multiblock.PartAbility");
                mIsApplicable = partAbilityCls.getMethod("isApplicable", Block.class);
                for (Field f : partAbilityCls.getFields()) {
                    if (Modifier.isStatic(f.getModifiers()) && partAbilityCls.isAssignableFrom(f.getType())) {
                        Object abilityObj = f.get(null);
                        if (abilityObj != null) {
                            KNOWN_PART_ABILITIES.put(abilityObj, f.getName().toUpperCase(Locale.ROOT));
                        }
                    }
                }
            } catch (Throwable ignored) {}
            PART_ABILITY_IS_APPLICABLE = mIsApplicable;

            Field fStat = null;
            try {
                Class<?> statBlocksCls = Class.forName("com.startechnology.start_core.machine.threading.StarTThreadingStatBlocks");
                fStat = statBlocksCls.getField("statBlocks");
            } catch (Throwable ignored) {}
            STAT_BLOCKS_FIELD = fStat;
        }

        public record PatternScanResult(
                Set<String> allowedAbilities,
                Set<ResourceLocation> candidateBlocks,
                int maxEnergyHatches,
                int maxMaintenanceHatches,
                int maxParallelHatches
        ) {
            public static final PatternScanResult EMPTY = new PatternScanResult(Set.of(), Set.of(), 0, 0, 0);
        }

        private static final class ScanContext {
            final Set<String> abilities = new HashSet<>();
            final Set<ResourceLocation> candidateBlocks = new HashSet<>();
            final Set<Block> coilBlocks = new HashSet<>();
            final Set<SimplePredicate> visitedPredicates = Collections.newSetFromMap(new IdentityHashMap<>());
            int maxEnergyHatches = 0;
            int maxMaintenanceHatches = 0;
            int maxParallelHatches = 0;
        }

        public static PatternScanResult scanPattern(Object machineDef) {
            if (!(machineDef instanceof MultiblockMachineDefinition multiDef)) {
                return PatternScanResult.EMPTY;
            }

            ScanContext ctx = new ScanContext();
            scanPatternFactory(multiDef, ctx);
            enrichFromMachineDefinition(multiDef, ctx.abilities);

            if (ctx.coilBlocks.size() > 1 && isFunctionalCoilMultiblock(multiDef)) {
                ctx.abilities.add("HEATING_COILS");
            }

            int finalMaxEnergy = ctx.maxEnergyHatches;
            if (finalMaxEnergy == 0 && (ctx.abilities.contains("INPUT_ENERGY") || ctx.abilities.contains("OUTPUT_ENERGY"))) {
                finalMaxEnergy = 2;
            }

            return new PatternScanResult(
                    Collections.unmodifiableSet(ctx.abilities),
                    Collections.unmodifiableSet(ctx.candidateBlocks),
                    finalMaxEnergy,
                    ctx.maxMaintenanceHatches,
                    ctx.maxParallelHatches
            );
        }

        private static void scanPatternFactory(MultiblockMachineDefinition multiDef, ScanContext ctx) {
            if (multiDef.getPatternFactory() == null) return;
            BlockPattern pattern = multiDef.getPatternFactory().get();
            if (pattern == null) return;

            TraceabilityPredicate[][][] matches = extractBlockMatches(pattern);
            if (matches != null) {
                scanGrid(matches, ctx);
            }
        }

        private static TraceabilityPredicate[][][] extractBlockMatches(BlockPattern pattern) {
            if (BLOCK_MATCHES_FIELD == null) return null;
            try {
                return (TraceabilityPredicate[][][]) BLOCK_MATCHES_FIELD.get(pattern);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static void scanGrid(TraceabilityPredicate[][][] grid, ScanContext ctx) {
            for (TraceabilityPredicate[][] plane : grid) {
                if (plane != null) scanPlane(plane, ctx);
            }
        }

        private static void scanPlane(TraceabilityPredicate[][] plane, ScanContext ctx) {
            for (TraceabilityPredicate[] row : plane) {
                if (row != null) scanRow(row, ctx);
            }
        }

        private static void scanRow(TraceabilityPredicate[] row, ScanContext ctx) {
            for (TraceabilityPredicate pred : row) {
                if (pred != null) scanTraceabilityPredicate(pred, ctx);
            }
        }

        private static void scanTraceabilityPredicate(TraceabilityPredicate pred, ScanContext ctx) {
            scanSimpleList(pred.common, ctx);
            scanSimpleList(pred.limited, ctx);
        }

        private static void scanSimpleList(List<SimplePredicate> list, ScanContext ctx) {
            if (list == null) return;
            for (SimplePredicate sp : list) {
                if (sp != null) scanSimplePredicate(sp, ctx);
            }
        }

        private static void scanSimplePredicate(SimplePredicate sp, ScanContext ctx) {
            if (sp == null || !ctx.visitedPredicates.add(sp)) return;

            if (sp.type != null && !sp.type.isBlank()) {
                String typeUpper = sp.type.toUpperCase(Locale.ROOT);
                ctx.abilities.add(typeUpper);
                checkTypeLimit(typeUpper, sp.maxCount, ctx);
            }

            List<Block> blocks = collectPredicateBlocks(sp);
            for (Block b : blocks) {
                scanBlock(b, ctx);
            }

            checkBlocksLimit(blocks, sp.maxCount, ctx);
        }

        private static boolean isFunctionalCoilMultiblock(MultiblockMachineDefinition multiDef) {
            if (CompatGregtechReflection.isGenerator(multiDef)) {
                return false;
            }
            Class<?> mCls = CompatGregtechReflection.getMachineClass(multiDef);
            if (mCls != null && CompatGregtechReflection.isCoilWorkableClass(mCls)) {
                return true;
            }
            return CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(multiDef.getId()).kind()
                    != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC;
        }

        private static boolean isEnergyHatchAbility(String typeUpper) {
            return typeUpper.contains("INPUT_ENERGY")
                    || typeUpper.equals("INPUT_LASER")
                    || typeUpper.contains("OUTPUT_ENERGY")
                    || typeUpper.equals("OUTPUT_LASER");
        }

        private static void checkTypeLimit(String typeUpper, int maxCount, ScanContext ctx) {
            if (maxCount <= 0) return;
            if (isEnergyHatchAbility(typeUpper)) {
                ctx.maxEnergyHatches = ctx.maxEnergyHatches == 0 ? maxCount : Math.min(ctx.maxEnergyHatches, maxCount);
            } else if (typeUpper.equals("MAINTENANCE")) {
                ctx.maxMaintenanceHatches = ctx.maxMaintenanceHatches == 0 ? maxCount : Math.min(ctx.maxMaintenanceHatches, maxCount);
            } else if (typeUpper.equals("PARALLEL_HATCH")) {
                ctx.maxParallelHatches = ctx.maxParallelHatches == 0 ? maxCount : Math.min(ctx.maxParallelHatches, maxCount);
            }
        }

        private static void checkBlocksLimit(List<Block> blocks, int maxCount, ScanContext ctx) {
            if (maxCount <= 0 || blocks.isEmpty()) return;
            boolean isEnergy = false;
            boolean isMaint = false;
            boolean isParallel = false;

            for (Block b : blocks) {
                if (!isEnergy && isEnergyInputBlock(b)) isEnergy = true;
                if (!isMaint && isMaintenanceBlock(b)) isMaint = true;
                if (!isParallel && isParallelHatchBlock(b)) isParallel = true;
            }

            if (isEnergy) {
                ctx.maxEnergyHatches = ctx.maxEnergyHatches == 0 ? maxCount : Math.min(ctx.maxEnergyHatches, maxCount);
            }
            if (isMaint) {
                ctx.maxMaintenanceHatches = ctx.maxMaintenanceHatches == 0 ? maxCount : Math.min(ctx.maxMaintenanceHatches, maxCount);
            }
            if (isParallel) {
                ctx.maxParallelHatches = ctx.maxParallelHatches == 0 ? maxCount : Math.min(ctx.maxParallelHatches, maxCount);
            }
        }

        private static boolean isEnergyInputBlock(Block b) {
            if (PART_ABILITY_IS_APPLICABLE == null || KNOWN_PART_ABILITIES.isEmpty() || b == null) return false;
            for (Map.Entry<Object, String> entry : KNOWN_PART_ABILITIES.entrySet()) {
                String name = entry.getValue();
                if (isEnergyHatchAbility(name)) {
                    try {
                        Object res = PART_ABILITY_IS_APPLICABLE.invoke(entry.getKey(), b);
                        if (res instanceof Boolean bool && bool) {
                            return true;
                        }
                    } catch (Throwable ignored) {}
                }
            }
            return false;
        }

        private static boolean isMaintenanceBlock(Block b) {
            if (PART_ABILITY_IS_APPLICABLE == null || KNOWN_PART_ABILITIES.isEmpty() || b == null) return false;
            for (Map.Entry<Object, String> entry : KNOWN_PART_ABILITIES.entrySet()) {
                if ("MAINTENANCE".equals(entry.getValue())) {
                    try {
                        Object res = PART_ABILITY_IS_APPLICABLE.invoke(entry.getKey(), b);
                        if (res instanceof Boolean bool && bool) {
                            return true;
                        }
                    } catch (Throwable ignored) {}
                }
            }
            return false;
        }

        private static boolean isParallelHatchBlock(Block b) {
            if (PART_ABILITY_IS_APPLICABLE == null || KNOWN_PART_ABILITIES.isEmpty() || b == null) return false;
            for (Map.Entry<Object, String> entry : KNOWN_PART_ABILITIES.entrySet()) {
                if ("PARALLEL_HATCH".equals(entry.getValue())) {
                    try {
                        Object res = PART_ABILITY_IS_APPLICABLE.invoke(entry.getKey(), b);
                        if (res instanceof Boolean bool && bool) {
                            return true;
                        }
                    } catch (Throwable ignored) {}
                }
            }
            return false;
        }

        private static List<Block> collectPredicateBlocks(SimplePredicate sp) {
            List<Block> list = new ArrayList<>();
            if (sp instanceof PredicateBlocks pb && pb.blocks != null) {
                for (Block b : pb.blocks) {
                    if (b != null) list.add(b);
                }
                return list;
            }
            if (sp instanceof PredicateStates ps && ps.states != null) {
                for (BlockState state : ps.states) {
                    if (state != null && state.getBlock() != null) list.add(state.getBlock());
                }
                return list;
            }
            extractCandidatesSupplierBlocks(sp, list);
            return list;
        }

        private static void extractCandidatesSupplierBlocks(SimplePredicate sp, List<Block> list) {
            if (CANDIDATES_FIELD == null) return;
            try {
                Object rawSupplier = CANDIDATES_FIELD.get(sp);
                if (!(rawSupplier instanceof Supplier<?> supplier)) return;
                Object rawInfos = supplier.get();
                if (rawInfos instanceof Object[] arr) {
                    appendBlocksFromCandidateArray(arr, list);
                }
            } catch (Throwable ignored) {}
        }

        private static void appendBlocksFromCandidateArray(Object[] arr, List<Block> list) {
            for (Object item : arr) {
                Block b = extractBlockFromCandidate(item);
                if (b != null) list.add(b);
            }
        }

        private static Block extractBlockFromCandidate(Object item) {
            if (item == null) return null;
            try {
                Method mGetBlockState = item.getClass().getMethod("getBlockState");
                Object bState = mGetBlockState.invoke(item);
                if (bState instanceof BlockState bs) return bs.getBlock();
            } catch (Throwable ignored) {}
            try {
                Field fState = item.getClass().getField("blockState");
                Object bState = fState.get(item);
                if (bState instanceof BlockState bs) return bs.getBlock();
            } catch (Throwable ignored) {}
            try {
                Method mStack = item.getClass().getMethod("getItemStackForm");
                Object stackObj = mStack.invoke(item);
                if (stackObj instanceof net.minecraft.world.item.ItemStack stack && !stack.isEmpty()) {
                    return Block.byItem(stack.getItem());
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static void scanBlock(Block b, ScanContext ctx) {
            if (b == null) return;
            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(b);
            if (id != null && !id.getPath().equals("air")) {
                ctx.candidateBlocks.add(id);
            }

            if (GTCEuAPI.HEATING_COILS.containsKey(b)) {
                ctx.coilBlocks.add(b);
            }

            matchPartAbilities(b, ctx.abilities);
        }

        private static void matchPartAbilities(Block b, Set<String> abilities) {
            if (PART_ABILITY_IS_APPLICABLE == null || KNOWN_PART_ABILITIES.isEmpty()) return;
            for (Map.Entry<Object, String> entry : KNOWN_PART_ABILITIES.entrySet()) {
                try {
                    Object isApp = PART_ABILITY_IS_APPLICABLE.invoke(entry.getKey(), b);
                    if (isApp instanceof Boolean bool && bool) {
                        abilities.add(entry.getValue());
                    }
                } catch (Throwable ignored) {}
            }
        }

        private static void enrichFromMachineDefinition(MultiblockMachineDefinition multiDef, Set<String> abilities) {
            if (CompatGregtechReflection.isCoilWorkableClass(CompatGregtechReflection.getMachineClass(multiDef))) {
                abilities.add("HEATING_COILS");
            }
            enrichModifierAbilities(multiDef, abilities);
            enrichIoAbilities(multiDef, abilities);
            enrichStarTThreading(multiDef, abilities);
            enrichStarTBulking(multiDef, abilities);
        }

        private static void enrichModifierAbilities(MultiblockMachineDefinition multiDef, Set<String> abilities) {
            List<Object> modifiers = CompatGregtechReflection.getRecipeModifiers(multiDef);
            if (modifiers == null || modifiers.isEmpty()) return;
            for (Object mod : modifiers) {
                if (mod == null) continue;
                String modId = CompatGregtechReflection.getRecipeModifierName(mod);
                if (modId == null) continue;
                if ("PARALLEL_HATCH".equals(modId) || "ABSOLUTE_PARALLEL".equals(modId)) {
                    abilities.add("PARALLEL_HATCH");
                }
                if ("BATCH_MODE".equals(modId)) abilities.add("BATCH_MODE");
                if ("EBF_OC".equals(modId) || "EBF_OVERCLOCK".equals(modId) || "ELECTRIC_BLAST_FURNACE".equals(modId)
                        || "HELL_FORGE_OC".equals(modId)
                        || "CRACKER_OC".equals(modId) || "CRACKER_OVERCLOCK".equals(modId) || "CRACKING_UNIT".equals(modId)
                        || "PYROLYSE_OVEN_OC".equals(modId) || "PYROLYSE_OVEN_OVERCLOCK".equals(modId) || "PYROLYSE_OVEN".equals(modId)) {
                    abilities.add("HEATING_COILS");
                }
                if ("MULTI_SMELLTER_PARALLEL".equals(modId) || "MULTI_SMELTER_PARALLEL".equals(modId) || "MULTI_SMELTER".equals(modId)) {
                    abilities.add("COIL_PARALLEL");
                    abilities.add("HEATING_COILS");
                }
                if ("CHEMICAL_REACTOR_OC".equals(modId) || "CHEMICAL_REACTOR_OVERCLOCK".equals(modId) || "CHEMICAL_PLANT".equals(modId)
                        || "VACUUM_CHEMICAL_REACTION_CHAMBER".equals(modId)) {
                    abilities.add("HEATING_COILS");
                }
                if ("LIQUEFACTION".equals(modId) || "LIQUEFACTION_TOWER".equals(modId)) {
                    abilities.add("HEATING_COILS");
                }
                if ("THROUGHPUT_BOOSTING".equals(modId)) abilities.add("THROUGHPUT_BOOSTING");
                if ("OVERPRESSURE".equals(modId)) abilities.add("OVERPRESSURE");
                if ("BULK_PROCESSING".equals(modId) || "BULKING".equals(modId)) abilities.add("BULK_PROCESSING");
                if ("THREADING".equals(modId) || "THREADING_MACHINE".equals(modId)) abilities.add("THREADING");
                if ("REFLECTOR_FUSION_REACTOR".equals(modId)) abilities.add("REFLECTOR");
                if ("STEAM_PARALLEL_MULTIBLOCK".equals(modId) || "STEAM_PARALLEL".equals(modId) || modId.contains("STEAM")) {
                    abilities.add("STEAM");
                }
            }
        }

        private static void enrichIoAbilities(MultiblockMachineDefinition multiDef, Set<String> abilities) {
            if (multiDef.getRecipeTypes() == null || multiDef.getRecipeTypes().length == 0) return;

            abilities.add("IMPORT_ITEMS");
            abilities.add("EXPORT_ITEMS");
            abilities.add("IMPORT_FLUIDS");
            abilities.add("EXPORT_FLUIDS");

            ResourceLocation id = multiDef.getId();
            boolean isSteam = abilities.contains("STEAM")
                    || abilities.contains("STEAM_IMPORT_ITEMS")
                    || CoreCatalogMultiblocks.isSteamMultiblock(id);

            if (!isSteam) {
                abilities.add("MAINTENANCE");
                if (multiDef.isGenerator()) {
                    abilities.add("OUTPUT_ENERGY");
                } else {
                    abilities.add("INPUT_ENERGY");
                }
            }
        }

        private static void enrichStarTThreading(MultiblockMachineDefinition multiDef, Set<String> abilities) {
            if (STAT_BLOCKS_FIELD == null) return;
            String clsName = multiDef.getClass().getName().toLowerCase(Locale.ROOT);
            if (!clsName.contains("threading")) return;
            abilities.add("THREADING");
        }

        private static void enrichStarTBulking(MultiblockMachineDefinition multiDef, Set<String> abilities) {
            Class<?> mCls = CompatGregtechReflection.getMachineClass(multiDef);
            if (com.gtceu.calcboard.CompatStarTech.Reflection.isBulkingMachineClass(mCls)) {
                abilities.add("BULK_PROCESSING");
            }
        }
    }

    /**
     * Encapsulates multiblock structure scanning, part categorization, and BOM part resolution for GTCEu.
     */
    public static final class PartsResolver {

        private PartsResolver() {}

        public static CoreCatalogParts.StructureDef scanMultiblockStructure(ResourceLocation machineId) {
            return StructureScanner.scanSingle(machineId);
        }

        public static CoreCatalogParts.Category classifyBOMPart(ResourceLocation itemId) {
            if (itemId == null) return null;
            if (CompatGregtechHardware.Coils.isHeatingCoil(itemId)) {
                return CoreCatalogParts.Category.COIL;
            }
            String ns = itemId.getNamespace().toLowerCase(Locale.ROOT);
            if (!ns.equals("gtceu") && !ns.equals("gtcalcboard") && !ns.contains("start")) {
                return null;
            }
            String path = itemId.getPath().toLowerCase(Locale.ROOT);
            if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch"))
                    || path.contains("laser_target") || path.contains("laser_source") || path.contains("input_bus")
                    || path.contains("output_bus") || path.contains("input_hatch") || path.contains("output_hatch")
                    || path.contains("maintenance") || path.contains("parallel") || path.contains("hatch")
                    || path.contains("bus") || path.contains("target") || path.contains("source")
                    || path.contains("import") || path.contains("export") || path.contains("augment")
                    || path.contains("upgrade")) {
                return CoreCatalogParts.Category.HATCH_BUS;
            } else if (path.contains("casing") || path.contains("pipe") || path.contains("glass") || path.contains("wall")
                    || path.contains("grate") || path.contains("frame") || path.contains("coil") || path.contains("magnet")) {
                return CoreCatalogParts.Category.CASING;
            }
            return null;
        }

        public static List<CoreCatalogParts.StructurePart> resolveStructureParts(CoreModelNode node, boolean dualLowerTierEnergyHatches) {
            return resolveStructureParts(node, dualLowerTierEnergyHatches, com.gtceu.calcboard.CoreCatalogParts.HatchTierMode.MATCH_MACHINE);
        }

        public static List<CoreCatalogParts.StructurePart> resolveStructureParts(CoreModelNode node, boolean dualLowerTierEnergyHatches, com.gtceu.calcboard.CoreCatalogParts.HatchTierMode hatchTierMode) {
            if (node == null) return Collections.emptyList();
            return CompatGregtechParts.resolveGTMultiblockParts(node, dualLowerTierEnergyHatches, hatchTierMode);
        }

        public static void accumulateStructureSlots(
                ResourceLocation itemId,
                CoreCatalogParts.Category category,
                int amount,
                com.gtceu.calcboard.CoreCatalogParts.Structures.StructureSlotCounts slots
        ) {
            if (itemId == null || slots == null) return;
            if (category == CoreCatalogParts.Category.COIL) {
                slots.coilSlots = Math.max(slots.coilSlots, amount);
                return;
            }
            String path = itemId.getPath().toLowerCase(Locale.ROOT);
            if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch")) || path.contains("laser_target") || path.contains("laser_source")) {
                slots.energyHatchSlots = Math.max(slots.energyHatchSlots, amount);
            } else if (path.contains("input_bus") || path.contains("import_bus")) {
                slots.inputBusSlots = Math.max(slots.inputBusSlots, amount);
            } else if (path.contains("output_bus") || path.contains("export_bus")) {
                slots.outputBusSlots = Math.max(slots.outputBusSlots, amount);
            } else if (path.contains("input_hatch") || path.contains("fluid_import")) {
                slots.inputHatchSlots = Math.max(slots.inputHatchSlots, amount);
            } else if (path.contains("output_hatch") || path.contains("fluid_export")) {
                slots.outputHatchSlots = Math.max(slots.outputHatchSlots, amount);
            } else if (path.contains("maintenance")) {
                slots.maintenanceSlots = Math.max(slots.maintenanceSlots, amount);
            }
        }
    }
}
