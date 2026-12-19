package com.gtceu.calcboard;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.pattern.*;
import com.gregtechceu.gtceu.api.pattern.predicates.*;
import com.gtceu.calcboard.CoreCatalogParts.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import com.google.gson.*;

public final class CompatGregtechMultiblocks {
    private CompatGregtechMultiblocks() {}

    public static class Scanner {

        public static void scan(Object emiRecipeManager) {
            if (!CoreUtil.ModCompat.isGTLoaded()) return;
            try {
                Iterable<?> iterable = CompatGregtechReflection.getMachinesRegistryIterable();
                if (iterable != null) {
                    for (Object def : iterable) {
                        if (def == null) continue;
                        try {
                            processScannedMachineDefinition(def);
                        } catch (Throwable t) {
                            CalcBoard.LOGGER.debug("[GTCalcBoard] [Scanner] Failed to process machine definition: {}", t.getMessage());
                        }
                    }
                }
            } catch (Throwable t) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] [Scanner] GTCEu Registry scan failed: {}", t.getMessage());
            }
            if (CoreUtil.ModCompat.isEmiLoaded()) EmiGTCEuScanner.scan(emiRecipeManager);
        }

        private static void processScannedMachineDefinition(Object def) {
            ResourceLocation id = CompatGregtechReflection.getMachineId(def);
            if (id == null) return;

            CompatGregtechMachines.Analyzer.MachineCapabilities caps = CompatGregtechMachines.Analyzer.analyze(id, def);
            if (caps == null) return;
            if (caps.isMultiblock()) CoreCatalogMultiblocks.registerMultiblock(id);
            if (caps.isCoilWorkable()) CoreCatalogMultiblocks.registerCoilMultiblock(id, null);
            if (caps.isTurbine()) CoreCatalogMultiblocks.registerTurbine(id, null, caps.turbineTier(), caps.turbineBaseEnergy());
            if (caps.isSteam()) {
                CoreCatalogMultiblocks.registerSteamMultiblock(id, caps.defaultParallel(), caps.steamDrainRate());
            } else if (caps.defaultParallel() > 1) {
                CoreCatalogMultiblocks.registerDefaultParallel(id, caps.defaultParallel());
            }
            if (caps.supportsParallelHatch()) CoreCatalogMultiblocks.registerParallelHatchMultiblock(id);
            if (caps.supportsBatchMode()) CoreCatalogMultiblocks.registerBatchModeMultiblock(id);
            if (caps.supportsThroughputBoosting()) CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(id);
            if (caps.supportsBulkProcessing()) CoreCatalogMultiblocks.registerBulkProcessingMultiblock(id);
            if (caps.supportsOverpressure()) CoreCatalogMultiblocks.registerOverpressureMultiblock(id);
            if (caps.supportsLaserHatch()) CoreCatalogMultiblocks.registerLaserHatchMultiblock(id);
            if (caps.hasNativePerfectOverclock()) CoreCatalogMultiblocks.registerPerfectOverclockMachine(id);

            // Register the machine for each of its recipe types, and for the related category of each.
            for (Object rt : CompatGregtechReflection.getRecipeTypes(def)) {
                ResourceLocation rl = CoreCatalogMultiblocks.extractRecipeTypeId(rt);
                if (rl == null) continue;
                ResourceLocation relRl = CompatGregtechMachines.Capabilities.getRelatedRecipeCategory(rl);
                for (ResourceLocation cat : relRl != null && !relRl.equals(rl) ? List.of(rl, relRl) : List.of(rl)) {
                    CoreCatalogMultiblocks.inspectAndRegisterMachine(id, def, cat);
                    if (caps.isCoilWorkable()) CoreCatalogMultiblocks.registerCoilMultiblock(id, cat);
                    if (caps.isTurbine()) CoreCatalogMultiblocks.registerTurbine(id, cat, caps.turbineTier(), caps.turbineBaseEnergy());
                }
            }
        }

        /** Reads the threading helix count of StarT multiblocks from EMI's multiblock preview recipes. */
        private static class EmiGTCEuScanner {
            private static void scan(Object rmObj) {
                try {
                    if (rmObj == null && ViewerEmi.Lifecycle.isEmiRecipeBakingComplete()) {
                        try {
                            rmObj = dev.emi.emi.api.EmiApi.getRecipeManager();
                        } catch (Throwable ignored) {}
                    }
                    if (rmObj == null) return;

                    if (rmObj instanceof dev.emi.emi.api.recipe.EmiRecipeManager emiManager) {
                        if (emiManager.getCategories() == null) return;
                        for (dev.emi.emi.api.recipe.EmiRecipeCategory cat : emiManager.getCategories()) {
                            if (cat == null || cat.getId() == null || !isMultiblockCategoryPath(cat.getId().getPath())) continue;
                            List<dev.emi.emi.api.recipe.EmiRecipe> mbRecipes = emiManager.getRecipes(cat);
                            if (mbRecipes != null) mbRecipes.forEach(EmiGTCEuScanner::processGTCEuEmiMultiblockRecipe);
                        }
                        return;
                    }

                    Object recipes = rmObj;
                    if (!(rmObj instanceof Iterable<?>)) {
                        try {
                            recipes = rmObj.getClass().getMethod("getRecipes").invoke(rmObj);
                        } catch (Throwable ignored) {}
                    }
                    if (!(recipes instanceof Iterable<?> list)) return;
                    for (Object recipeObj : list) {
                        if (recipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe recipe && recipe.getCategory() != null
                                && recipe.getCategory().getId() != null && isMultiblockCategoryPath(recipe.getCategory().getId().getPath())) {
                            processGTCEuEmiMultiblockRecipe(recipe);
                        }
                    }
                } catch (Throwable ignored) {}
            }

            private static boolean isMultiblockCategoryPath(String catPath) {
                return catPath != null && (catPath.equals("multiblock_info") || catPath.equals("multiblock")
                        || catPath.startsWith("multiblock_") || catPath.endsWith("_multiblock"));
            }

            private static void processGTCEuEmiMultiblockRecipe(dev.emi.emi.api.recipe.EmiRecipe recipe) {
                if (recipe == null) return;
                ResourceLocation controllerId = null;
                if (recipe.getId() != null) {
                    String rPath = recipe.getId().getPath();
                    controllerId = rPath.contains("/")
                            ? ResourceLocation.tryParse(recipe.getId().getNamespace() + ":" + rPath.substring(rPath.lastIndexOf('/') + 1))
                            : recipe.getId();
                }
                if (controllerId == null && recipe.getOutputs() != null) {
                    controllerId = recipe.getOutputs().stream().filter(es -> es != null && es.getId() != null)
                            .map(dev.emi.emi.api.stack.EmiStack::getId).findFirst().orElse(null);
                }
                if (controllerId == null || recipe.getInputs() == null) return;

                int helixCount = 0;
                for (var ei : recipe.getInputs()) {
                    if (ei == null || ei.getEmiStacks() == null) continue;
                    for (var es : ei.getEmiStacks()) {
                        if (es == null) continue;
                        ItemStack stack = es.getItemStack();
                        if (stack == null || stack.isEmpty()) continue;
                        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
                        if (itemId != null && (CoreModelTypes.ThreadingHelix.fromId(itemId) != null
                                || CoreModelTypes.ThreadingHelix.fromId(itemId.toString()) != null)) {
                            helixCount = Math.max(helixCount, (int) es.getAmount());
                        }
                    }
                }
                if (helixCount > 0) CoreCatalogMultiblocks.registerThreadingMultiblock(controllerId, helixCount);
            }
        }
    }

    public static class StructureScanner {

        private static final Map<Item, String> ITEM_NAME_CACHE = new ConcurrentHashMap<>();
        private static final Map<Block, String> BLOCK_NAME_CACHE = new ConcurrentHashMap<>();
        private static final Map<Item, ResourceLocation> ITEM_ID_CACHE = new ConcurrentHashMap<>();
        private static final Map<Block, ResourceLocation> BLOCK_ID_CACHE = new ConcurrentHashMap<>();

        // The block info class is the same for every shape, so its getters are looked up once.
        private static volatile Method mGetItemStackCached = null;
        private static volatile Method mGetBlockStateCached = null;
        private static volatile boolean reflectionMethodsInitialized = false;

        private static Object machinesRegistry() throws ReflectiveOperationException {
            return Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries").getField("MACHINES").get(null);
        }

        public static StructureDef scanSingle(ResourceLocation controllerId) {
            if (!CoreUtil.ModCompat.isGTLoaded() || controllerId == null) return null;
            StructureDef existing = CoreCatalogParts.Structures.getStructureCached(controllerId);
            if (existing != null) return existing;
            try {
                Object registry = machinesRegistry();
                Object def = registry.getClass().getMethod("get", ResourceLocation.class).invoke(registry, controllerId);
                return def == null ? null : scanDefinition(controllerId, def);
            } catch (Throwable ignored) {
                return null;
            }
        }

        public static void scan() {
            if (!CoreUtil.ModCompat.isGTLoaded()) return;
            try {
                Object registry = machinesRegistry();
                Iterator<?> it = (Iterator<?>) registry.getClass().getMethod("iterator").invoke(registry);
                int count = 0;
                while (it.hasNext()) {
                    Object def = it.next();
                    if (def == null) continue;
                    try {
                        ResourceLocation controllerId = CompatGregtechReflection.getMachineId(def);
                        if (controllerId != null && scanDefinition(controllerId, def) != null && (++count % 3) == 0) {
                            Thread.yield();
                        }
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
        }

        /** Builds and registers the structure of a multiblock definition from its preview shapes; null if it has none. */
        private static StructureDef scanDefinition(ResourceLocation controllerId, Object def) throws ReflectiveOperationException {
            if (!def.getClass().getName().contains("MultiblockMachineDefinition")) return null;
            List<?> shapes = (List<?>) def.getClass().getMethod("getMatchingShapes").invoke(def);
            if (shapes == null) return null;
            List<StructureDef> variants = new ArrayList<>();
            for (Object shape : shapes) {
                if (shape == null) continue;
                Object[][][] blockGrid = (Object[][][]) shape.getClass().getMethod("getBlocks").invoke(shape);
                StructureDef sDef = blockGrid != null ? parseShapeToDef(controllerId, blockGrid) : null;
                if (sDef != null) variants.add(sDef);
            }
            return variants.isEmpty() ? null : finalizeAndRegisterStructure(controllerId, def, variants);
        }

        private static StructureDef parseShapeToDef(ResourceLocation controllerId, Object[][][] blockGrid) {
            try {
                Map<ResourceLocation, Integer> partCounts = new LinkedHashMap<>();
                Map<ResourceLocation, String> partNames = new HashMap<>();
                for (Object[][] plane : blockGrid) {
                    if (plane == null) continue;
                    for (Object[] row : plane) {
                        if (row == null) continue;
                        for (Object bInfo : row) {
                            if (bInfo != null) countBlockInfo(bInfo, partCounts, partNames);
                        }
                    }
                }
                if (partCounts.isEmpty()) return null;

                List<StructurePart> parts = new ArrayList<>();
                CoreCatalogParts.Structures.StructureSlotCounts slots = new CoreCatalogParts.Structures.StructureSlotCounts();
                for (Map.Entry<ResourceLocation, Integer> entry : partCounts.entrySet()) {
                    ResourceLocation pId = entry.getKey();
                    String pName = partNames.get(pId);
                    if (!isValidDisplayName(pName)) pName = CoreCatalogParts.Structures.formatMachineName(pId.getPath());
                    Category category = CoreCatalogParts.Structures.classifyPart(pId);
                    PartsResolver.accumulateStructureSlots(pId, category, entry.getValue(), slots);
                    if (!pId.equals(controllerId)) parts.add(new StructurePart(pId, pName, entry.getValue(), category));
                }

                String controllerName = CoreCatalogParts.Structures.formatMachineName(controllerId.getPath());
                parts.add(0, new StructurePart(controllerId, controllerName, 1, Category.CONTROLLER));
                return new StructureDef(controllerId, controllerName, parts, slots.coilSlots, slots.energyHatchSlots,
                        slots.inputBusSlots, slots.outputBusSlots, slots.inputHatchSlots, slots.outputHatchSlots, slots.maintenanceSlots);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static void countBlockInfo(Object bInfo, Map<ResourceLocation, Integer> partCounts, Map<ResourceLocation, String> partNames) {
            if (!reflectionMethodsInitialized) {
                try {
                    mGetItemStackCached = bInfo.getClass().getMethod("getItemStackForm");
                } catch (Throwable ignored) {}
                try {
                    mGetBlockStateCached = bInfo.getClass().getMethod("getBlockState");
                } catch (Throwable ignored) {}
                reflectionMethodsInitialized = true;
            }

            ResourceLocation id = null;
            String name = null;
            try {
                ItemStack itemStack = null;
                try {
                    if (mGetItemStackCached != null) itemStack = (ItemStack) mGetItemStackCached.invoke(bInfo);
                } catch (Throwable ignored) {}
                if (itemStack != null && !itemStack.isEmpty()) {
                    id = ITEM_ID_CACHE.computeIfAbsent(itemStack.getItem(), ForgeRegistries.ITEMS::getKey);
                    name = cachedName(ITEM_NAME_CACHE, itemStack.getItem(), itemStack, id);
                } else if (mGetBlockStateCached != null && mGetBlockStateCached.invoke(bInfo) instanceof BlockState bs) {
                    Block blk = bs.getBlock();
                    id = BLOCK_ID_CACHE.computeIfAbsent(blk, ForgeRegistries.BLOCKS::getKey);
                    Item itm = blk.asItem();
                    name = cachedName(BLOCK_NAME_CACHE, blk, itm != null && itm != net.minecraft.world.item.Items.AIR ? new ItemStack(itm) : null, id);
                }
            } catch (Throwable ignored) {
                id = null;
            }
            if (id == null || id.getPath().equals("air")) return;

            partCounts.merge(id, 1, Integer::sum);
            if (!name.isEmpty()) partNames.putIfAbsent(id, name);
        }

        /** The hover name of {@code stack}, cached under {@code key}; the formatted id if there is no usable name. */
        private static <K> String cachedName(Map<K, String> cache, K key, ItemStack stack, ResourceLocation id) {
            String cached = cache.get(key);
            if (cached != null) return cached;
            try {
                String hn = stack != null ? stack.getHoverName().getString() : null;
                if (isValidDisplayName(hn)) {
                    cache.put(key, hn);
                    return hn;
                }
            } catch (Throwable ignored) {}
            return id != null ? CoreCatalogParts.Structures.formatMachineName(id.getPath()) : "";
        }

        public static void invalidateTextCaches() {
            ITEM_NAME_CACHE.clear();
            BLOCK_NAME_CACHE.clear();
        }

        private static boolean isValidDisplayName(String name) {
            return name != null && !name.isBlank()
                    && !name.startsWith("block.") && !name.startsWith("item.") && !name.startsWith("tagprefix.");
        }

        private static int maxOf(List<StructureDef> variants, ToIntFunction<StructureDef> count) {
            return variants.stream().mapToInt(count).max().orElse(0);
        }

        private static StructureDef finalizeAndRegisterStructure(ResourceLocation controllerId, Object def, List<StructureDef> rawVariants) {
            rawVariants.sort(Comparator.comparingInt(d -> d.parts().stream().mapToInt(StructurePart::amount).sum()));
            StructureDef largest = rawVariants.get(rawVariants.size() - 1);

            Patterns.PatternScanResult patternRes = Patterns.scanPattern(def);
            boolean supportsCoilAbility = patternRes.allowedAbilities().contains("HEATING_COILS")
                    || CompatGregtechReflection.isCoilWorkableClass(CompatGregtechReflection.getMachineClass(def))
                    || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(controllerId).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC;

            int maxCoil = supportsCoilAbility ? maxOf(rawVariants, StructureDef::coilSlotCount) : 0;
            int maxEnergy = patternRes.maxEnergyHatches() > 0 ? patternRes.maxEnergyHatches()
                    : patternRes.allowedAbilities().contains("INPUT_ENERGY") ? 2 : maxOf(rawVariants, StructureDef::energyHatchSlotCount);
            int maxMaint = patternRes.maxMaintenanceHatches() > 0 ? patternRes.maxMaintenanceHatches() : maxOf(rawVariants, StructureDef::maintenanceSlotCount);

            Set<String> finalAbilities = new HashSet<>(patternRes.allowedAbilities());
            if (supportsCoilAbility && maxCoil > 0) {
                finalAbilities.add("HEATING_COILS");
                CoreCatalogMultiblocks.registerCoilMultiblock(controllerId, null);
            } else {
                finalAbilities.remove("HEATING_COILS");
            }

            List<StructurePart> sanitizedParts = sanitizePartsCoilCategory(largest.parts(), supportsCoilAbility);
            List<StructureDef> sanitizedVariants = rawVariants;
            if (!supportsCoilAbility) {
                // Coil-looking blocks of a machine without coil bonuses are plain casings.
                sanitizedVariants = new ArrayList<>(rawVariants.size());
                for (StructureDef v : rawVariants) {
                    Set<String> cleanAbilities = new HashSet<>(v.allowedAbilities());
                    cleanAbilities.remove("HEATING_COILS");
                    sanitizedVariants.add(new StructureDef(v.controllerId(), v.controllerName(), sanitizePartsCoilCategory(v.parts(), false), 0,
                            v.energyHatchSlotCount(), v.inputBusSlotCount(), v.outputBusSlotCount(), v.inputHatchSlotCount(),
                            v.outputHatchSlotCount(), v.maintenanceSlotCount(), Collections.unmodifiableSet(cleanAbilities), v.candidateBlocks()));
                }
            }

            Set<ResourceLocation> allCandidates = new HashSet<>(patternRes.candidateBlocks());
            for (StructurePart p : sanitizedParts) {
                if (p != null && p.itemId() != null) allCandidates.add(p.itemId());
            }

            StructureDef canonicalDef = new StructureDef(largest.controllerId(), largest.controllerName(), sanitizedParts,
                    maxCoil, maxEnergy, maxOf(rawVariants, StructureDef::inputBusSlotCount), maxOf(rawVariants, StructureDef::outputBusSlotCount),
                    maxOf(rawVariants, StructureDef::inputHatchSlotCount), maxOf(rawVariants, StructureDef::outputHatchSlotCount), maxMaint,
                    Collections.unmodifiableSet(finalAbilities), Collections.unmodifiableSet(allCandidates));
            CoreCatalogParts.Structures.registerStructure(canonicalDef, sanitizedVariants);
            return canonicalDef;
        }

        private static List<StructurePart> sanitizePartsCoilCategory(List<StructurePart> parts, boolean supportsCoilAbility) {
            if (supportsCoilAbility) return parts;
            List<StructurePart> sanitized = new ArrayList<>(parts.size());
            for (StructurePart part : parts) {
                sanitized.add(part != null && part.category() == Category.COIL
                        ? new StructurePart(part.itemId(), part.displayName(), part.amount(), Category.CASING) : part);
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
        private static final boolean STAR_T_THREADING_PRESENT;
        /** Recipe modifier name -> abilities it gives the multiblock. */
        private static final Map<String, List<String>> MODIFIER_ABILITIES = new HashMap<>();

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
                        if (abilityObj != null) KNOWN_PART_ABILITIES.put(abilityObj, f.getName().toUpperCase(Locale.ROOT));
                    }
                }
            } catch (Throwable ignored) {}
            PART_ABILITY_IS_APPLICABLE = mIsApplicable;

            boolean starT = false;
            try {
                Class.forName("com.startechnology.start_core.machine.threading.StarTThreadingStatBlocks").getField("statBlocks");
                starT = true;
            } catch (Throwable ignored) {}
            STAR_T_THREADING_PRESENT = starT;

            modifierGives(List.of("PARALLEL_HATCH"), "PARALLEL_HATCH", "ABSOLUTE_PARALLEL");
            modifierGives(List.of("BATCH_MODE"), "BATCH_MODE");
            modifierGives(List.of("HEATING_COILS"), "EBF_OC", "EBF_OVERCLOCK", "ELECTRIC_BLAST_FURNACE", "HELL_FORGE_OC",
                    "CRACKER_OC", "CRACKER_OVERCLOCK", "CRACKING_UNIT", "PYROLYSE_OVEN_OC", "PYROLYSE_OVEN_OVERCLOCK", "PYROLYSE_OVEN",
                    "CHEMICAL_REACTOR_OC", "CHEMICAL_REACTOR_OVERCLOCK", "CHEMICAL_PLANT", "VACUUM_CHEMICAL_REACTION_CHAMBER",
                    "LIQUEFACTION", "LIQUEFACTION_TOWER");
            modifierGives(List.of("COIL_PARALLEL", "HEATING_COILS"), "MULTI_SMELLTER_PARALLEL", "MULTI_SMELTER_PARALLEL", "MULTI_SMELTER");
            modifierGives(List.of("THROUGHPUT_BOOSTING"), "THROUGHPUT_BOOSTING");
            modifierGives(List.of("OVERPRESSURE"), "OVERPRESSURE");
            modifierGives(List.of("BULK_PROCESSING"), "BULK_PROCESSING", "BULKING");
            modifierGives(List.of("THREADING"), "THREADING", "THREADING_MACHINE");
            modifierGives(List.of("REFLECTOR"), "REFLECTOR_FUSION_REACTOR");
        }

        private static void modifierGives(List<String> abilities, String... modifierNames) {
            for (String name : modifierNames) MODIFIER_ABILITIES.put(name, abilities);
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
            if (!(machineDef instanceof MultiblockMachineDefinition multiDef)) return PatternScanResult.EMPTY;

            ScanContext ctx = new ScanContext();
            if (multiDef.getPatternFactory() != null) {
                BlockPattern pattern = multiDef.getPatternFactory().get();
                TraceabilityPredicate[][][] grid = null;
                try {
                    if (pattern != null && BLOCK_MATCHES_FIELD != null) grid = (TraceabilityPredicate[][][]) BLOCK_MATCHES_FIELD.get(pattern);
                } catch (Throwable ignored) {}
                if (grid != null) {
                    for (TraceabilityPredicate[][] plane : grid) {
                        if (plane == null) continue;
                        for (TraceabilityPredicate[] row : plane) {
                            if (row == null) continue;
                            for (TraceabilityPredicate pred : row) {
                                if (pred == null) continue;
                                scanSimpleList(pred.common, ctx);
                                scanSimpleList(pred.limited, ctx);
                            }
                        }
                    }
                }
            }
            enrichFromMachineDefinition(multiDef, ctx.abilities);

            if (ctx.coilBlocks.size() > 1 && isFunctionalCoilMultiblock(multiDef)) ctx.abilities.add("HEATING_COILS");

            int finalMaxEnergy = ctx.maxEnergyHatches;
            if (finalMaxEnergy == 0 && (ctx.abilities.contains("INPUT_ENERGY") || ctx.abilities.contains("OUTPUT_ENERGY"))) {
                finalMaxEnergy = 2;
            }
            return new PatternScanResult(Collections.unmodifiableSet(ctx.abilities), Collections.unmodifiableSet(ctx.candidateBlocks),
                    finalMaxEnergy, ctx.maxMaintenanceHatches, ctx.maxParallelHatches);
        }

        private static void scanSimpleList(List<SimplePredicate> list, ScanContext ctx) {
            if (list == null) return;
            for (SimplePredicate sp : list) {
                if (sp == null || !ctx.visitedPredicates.add(sp)) continue;

                int maxCount = sp.maxCount;
                if (sp.type != null && !sp.type.isBlank()) {
                    String typeUpper = sp.type.toUpperCase(Locale.ROOT);
                    ctx.abilities.add(typeUpper);
                    if (maxCount > 0) applyHatchLimits(ctx, maxCount, isEnergyHatchAbility(typeUpper),
                            typeUpper.equals("MAINTENANCE"), typeUpper.equals("PARALLEL_HATCH"));
                }

                Set<String> blockAbilities = new HashSet<>();
                for (Block b : collectPredicateBlocks(sp)) {
                    ResourceLocation id = ForgeRegistries.BLOCKS.getKey(b);
                    if (id != null && !id.getPath().equals("air")) ctx.candidateBlocks.add(id);
                    if (GTCEuAPI.HEATING_COILS.containsKey(b)) ctx.coilBlocks.add(b);
                    blockAbilities.addAll(partAbilitiesOf(b));
                }
                ctx.abilities.addAll(blockAbilities);
                if (maxCount > 0) {
                    applyHatchLimits(ctx, maxCount, blockAbilities.stream().anyMatch(Patterns::isEnergyHatchAbility),
                            blockAbilities.contains("MAINTENANCE"), blockAbilities.contains("PARALLEL_HATCH"));
                }
            }
        }

        /** Keeps the smallest positive hatch limit seen for each hatch kind. */
        private static void applyHatchLimits(ScanContext ctx, int maxCount, boolean energy, boolean maintenance, boolean parallel) {
            if (energy) ctx.maxEnergyHatches = tighter(ctx.maxEnergyHatches, maxCount);
            if (maintenance) ctx.maxMaintenanceHatches = tighter(ctx.maxMaintenanceHatches, maxCount);
            if (parallel) ctx.maxParallelHatches = tighter(ctx.maxParallelHatches, maxCount);
        }

        private static int tighter(int current, int maxCount) {
            return current == 0 ? maxCount : Math.min(current, maxCount);
        }

        private static boolean isFunctionalCoilMultiblock(MultiblockMachineDefinition multiDef) {
            if (CompatGregtechReflection.isGenerator(multiDef)) return false;
            return CompatGregtechReflection.isCoilWorkableClass(CompatGregtechReflection.getMachineClass(multiDef))
                    || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(multiDef.getId()).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC;
        }

        private static boolean isEnergyHatchAbility(String typeUpper) {
            return typeUpper.contains("INPUT_ENERGY") || typeUpper.equals("INPUT_LASER")
                    || typeUpper.contains("OUTPUT_ENERGY") || typeUpper.equals("OUTPUT_LASER");
        }

        /** Names of the GregTech part abilities (hatch kinds) that accept this block. */
        private static Set<String> partAbilitiesOf(Block b) {
            Set<String> names = new HashSet<>();
            if (PART_ABILITY_IS_APPLICABLE == null) return names;
            for (Map.Entry<Object, String> entry : KNOWN_PART_ABILITIES.entrySet()) {
                try {
                    if (PART_ABILITY_IS_APPLICABLE.invoke(entry.getKey(), b) instanceof Boolean bool && bool) names.add(entry.getValue());
                } catch (Throwable ignored) {}
            }
            return names;
        }

        private static List<Block> collectPredicateBlocks(SimplePredicate sp) {
            List<Block> list = new ArrayList<>();
            if (sp instanceof PredicateBlocks pb && pb.blocks != null) {
                for (Block b : pb.blocks) {
                    if (b != null) list.add(b);
                }
            } else if (sp instanceof PredicateStates ps && ps.states != null) {
                for (BlockState state : ps.states) {
                    if (state != null && state.getBlock() != null) list.add(state.getBlock());
                }
            } else if (CANDIDATES_FIELD != null) {
                try {
                    if (CANDIDATES_FIELD.get(sp) instanceof Supplier<?> supplier && supplier.get() instanceof Object[] arr) {
                        for (Object item : arr) {
                            Block b = extractBlockFromCandidate(item);
                            if (b != null) list.add(b);
                        }
                    }
                } catch (Throwable ignored) {}
            }
            return list;
        }

        private static Block extractBlockFromCandidate(Object item) {
            if (item == null) return null;
            try {
                if (item.getClass().getMethod("getBlockState").invoke(item) instanceof BlockState bs) return bs.getBlock();
            } catch (Throwable ignored) {}
            try {
                if (item.getClass().getField("blockState").get(item) instanceof BlockState bs) return bs.getBlock();
            } catch (Throwable ignored) {}
            try {
                if (item.getClass().getMethod("getItemStackForm").invoke(item) instanceof ItemStack stack && !stack.isEmpty()) {
                    return Block.byItem(stack.getItem());
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static void enrichFromMachineDefinition(MultiblockMachineDefinition multiDef, Set<String> abilities) {
            Class<?> mCls = CompatGregtechReflection.getMachineClass(multiDef);
            if (CompatGregtechReflection.isCoilWorkableClass(mCls)) abilities.add("HEATING_COILS");

            for (Object mod : CompatGregtechReflection.getRecipeModifiers(multiDef)) {
                String modId = CompatGregtechReflection.getRecipeModifierName(mod);
                if (modId == null) continue;
                abilities.addAll(MODIFIER_ABILITIES.getOrDefault(modId, List.of()));
                if (modId.contains("STEAM")) abilities.add("STEAM");
            }

            if (multiDef.getRecipeTypes() != null && multiDef.getRecipeTypes().length > 0) {
                abilities.addAll(List.of("IMPORT_ITEMS", "EXPORT_ITEMS", "IMPORT_FLUIDS", "EXPORT_FLUIDS"));
                boolean isSteam = abilities.contains("STEAM") || abilities.contains("STEAM_IMPORT_ITEMS")
                        || CoreCatalogMultiblocks.isSteamMultiblock(multiDef.getId());
                if (!isSteam) {
                    abilities.add("MAINTENANCE");
                    abilities.add(multiDef.isGenerator() ? "OUTPUT_ENERGY" : "INPUT_ENERGY");
                }
            }

            if (STAR_T_THREADING_PRESENT && multiDef.getClass().getName().toLowerCase(Locale.ROOT).contains("threading")) {
                abilities.add("THREADING");
            }
            if (CompatStarTech.Reflection.isBulkingMachineClass(mCls)) abilities.add("BULK_PROCESSING");
        }
    }

    /** Multiblock structure scanning, part categories and parts-list (BOM) resolution for GTCEu. */
    public static final class PartsResolver {

        private PartsResolver() {}

        private static boolean containsAny(String path, String... parts) {
            for (String p : parts) {
                if (path.contains(p)) return true;
            }
            return false;
        }

        public static Category classifyBOMPart(ResourceLocation itemId) {
            if (itemId == null) return null;
            if (CompatGregtechHardware.Coils.isHeatingCoil(itemId)) return Category.COIL;
            String ns = itemId.getNamespace().toLowerCase(Locale.ROOT);
            if (!ns.equals("gtceu") && !ns.equals("gtcalcboard") && !ns.contains("start")) return null;
            String path = itemId.getPath().toLowerCase(Locale.ROOT);
            if (containsAny(path, "maintenance", "parallel", "hatch", "bus", "target", "source", "import", "export", "augment", "upgrade")) {
                return Category.HATCH_BUS;
            }
            return containsAny(path, "casing", "pipe", "glass", "wall", "grate", "frame", "coil", "magnet") ? Category.CASING : null;
        }

        public static List<StructurePart> resolveStructureParts(CoreModelNode node, boolean dualLowerTierEnergyHatches, CoreCatalogParts.HatchTierMode hatchTierMode) {
            if (node == null) return Collections.emptyList();
            return CompatGregtechParts.resolveGTMultiblockParts(node, dualLowerTierEnergyHatches, hatchTierMode);
        }

        public static void accumulateStructureSlots(ResourceLocation itemId, Category category, int amount, CoreCatalogParts.Structures.StructureSlotCounts slots) {
            if (itemId == null || slots == null) return;
            if (category == Category.COIL) {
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

    public static final class Mcf {
        private Mcf() {}

        /** Fuels for GTCEu combustion engines and the Star Technology modular combustion frame. */
        public enum Fuel {
            CETANE_DIESEL("Cetane Diesel", "cetane_boosted_diesel", 720.0),
            DIESEL("Diesel", "diesel", 480.0),
            HIGH_OCTANE_GASOLINE("High Octane Gas", "high_octane_gasoline", 3200.0),
            GASOLINE("Gasoline", "gasoline", 1600.0),
            BIO_DIESEL("Bio Diesel", "bio_diesel", 256.0),
            ROCKET_FUEL("Rocket Fuel", "rocket_fuel", 5120.0),
            RP_1("RP-1", "rp_1", 7680.0),
            MONOMETHYLHYDRAZINE("Monomethylhydrazine", "monomethylhydrazine", 12800.0),
            SORBITOL_HYPERGOLIC_FUEL("Sorbitol Hypergolic Fuel", "sorbitol_hypergolic_fuel", 20480.0);

            public final String displayName;
            public final ResourceLocation fluidId;
            public final double energyPerMb;

            Fuel(String displayName, String fluid, double energyPerMb) {
                this.displayName = displayName;
                this.fluidId = ResourceLocation.tryParse("gtceu:" + fluid);
                this.energyPerMb = energyPerMb;
            }

            public static Fuel fromFluidId(ResourceLocation id) {
                for (Fuel f : values()) if (f.fluidId.equals(id)) return f;
                return null;
            }

            static Fuel fromIdOrDefault(String id, ModuleType moduleType) {
                for (Fuel f : values()) {
                    if (f.fluidId.toString().equalsIgnoreCase(id) || f.name().equalsIgnoreCase(id) || f.displayName.equalsIgnoreCase(id)) return f;
                }
                return moduleType.getDefaultFuel();
            }
        }

        /** One docked module slot of the Modular Combustion Frame. */
        public static class Slot {
            private final int slotIndex;
            public boolean enabled;
            public ModuleType moduleType;
            public Fuel fuel;
            public boolean oxidizerBoosted;

            Slot(int slotIndex, boolean enabled, ModuleType moduleType, Fuel fuel, boolean oxidizerBoosted) {
                this.slotIndex = slotIndex;
                this.enabled = enabled;
                this.moduleType = moduleType;
                setFuel(fuel);
                this.oxidizerBoosted = oxidizerBoosted;
            }

            public void setModuleType(ModuleType moduleType) {
                this.moduleType = moduleType != null ? moduleType : ModuleType.UCM;
                setFuel(fuel);
            }

            public void setFuel(Fuel fuel) {
                this.fuel = fuel != null && moduleType.getAvailableFuels().contains(fuel) ? fuel : moduleType.getDefaultFuel();
            }

            JsonObject toJson() {
                JsonObject json = new JsonObject();
                json.addProperty("slot", slotIndex);
                json.addProperty("enabled", enabled);
                json.addProperty("type", moduleType.name());
                json.addProperty("fuel", fuel.name());
                json.addProperty("oxBoost", oxidizerBoosted);
                return json;
            }

            static Slot fromJson(JsonObject json) {
                ModuleType type = ModuleType.fromNameOrDefault(json.has("type") ? json.get("type").getAsString() : "UCM");
                return new Slot(json.has("slot") ? json.get("slot").getAsInt() : 0,
                        json.has("enabled") && json.get("enabled").getAsBoolean(),
                        type,
                        Fuel.fromIdOrDefault(json.has("fuel") ? json.get("fuel").getAsString() : "CETANE_DIESEL", type),
                        !json.has("oxBoost") || json.get("oxBoost").getAsBoolean());
            }
        }

        /** Star Technology modular combustion and rocket modules. */
        public enum ModuleType {
            UCM("UCM (LuV)", CompatGregtechCombustion.START_T1_COMBUSTION, CoreModelTypes.Voltage.LuV, 1, 5,
                    CompatGregtechCombustion.LUBRICANT, 100.0, CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID, 324.0),
            SCM("SCM (ZPM)", CompatGregtechCombustion.START_T2_COMBUSTION, CoreModelTypes.Voltage.ZPM, 1, 6,
                    CompatGregtechCombustion.LUBRICANT, 200.0, CompatGregtechCombustion.RED_FUMING_NITRIC_ACID, 432.0),
            SRM("SRM (UV)", CompatGregtechCombustion.START_T3_ROCKET, CoreModelTypes.Voltage.UV, 2, 8,
                    CompatGregtechCombustion.TUNGSTEN_DISULFIDE, 200.0, CompatGregtechCombustion.DIOXYGEN_DIFLUORIDE, 756.0),
            NRM("NRM (UEV)", CompatGregtechCombustion.START_T4_ROCKET, CoreModelTypes.Voltage.UEV, 2, 12,
                    CompatGregtechCombustion.TUNGSTEN_DISULFIDE, 400.0, CompatGregtechCombustion.FERROCENIUM_SUPEROXIDE, 864.0);

            private static final List<Fuel> COMBUSTION_FUELS = List.of(Fuel.CETANE_DIESEL, Fuel.HIGH_OCTANE_GASOLINE, Fuel.GASOLINE, Fuel.DIESEL, Fuel.BIO_DIESEL);
            private static final List<Fuel> ROCKET_FUELS = List.of(Fuel.ROCKET_FUEL, Fuel.RP_1, Fuel.MONOMETHYLHYDRAZINE, Fuel.SORBITOL_HYPERGOLIC_FUEL);

            public final String displayName;
            public final ResourceLocation machineId;
            public final CoreModelTypes.Voltage tier;
            public final int baseAmps;
            public final int boostAmps;
            public final ResourceLocation lubricantFluid;
            public final double lubricantMbPerPeriod;
            public final ResourceLocation oxidizerFluid;
            public final double oxidizerMbPerPeriod;

            ModuleType(String displayName, ResourceLocation machineId, CoreModelTypes.Voltage tier, int baseAmps, int boostAmps,
                       ResourceLocation lubricantFluid, double lubricantMbPerPeriod, ResourceLocation oxidizerFluid, double oxidizerMbPerPeriod) {
                this.displayName = displayName;
                this.machineId = machineId;
                this.tier = tier;
                this.baseAmps = baseAmps;
                this.boostAmps = boostAmps;
                this.lubricantFluid = lubricantFluid;
                this.lubricantMbPerPeriod = lubricantMbPerPeriod;
                this.oxidizerFluid = oxidizerFluid;
                this.oxidizerMbPerPeriod = oxidizerMbPerPeriod;
            }

            /** The addon that turns on this module's oxidizer boost: t1 for UCM up to t4 for NRM. */
            public String getOxidizerAddonId() { return "start_core:t" + (ordinal() + 1) + "_oxidizer_boost"; }

            public ModuleType next() { return values()[(ordinal() + 1) % values().length]; }

            List<Fuel> getAvailableFuels() { return this == SRM || this == NRM ? ROCKET_FUELS : COMBUSTION_FUELS; }

            Fuel getDefaultFuel() { return getAvailableFuels().get(0); }

            public Fuel stepFuel(Fuel current, int step) {
                List<Fuel> fuels = getAvailableFuels();
                int idx = fuels.indexOf(current);
                return idx < 0 ? getDefaultFuel() : fuels.get((idx + step + fuels.size()) % fuels.size());
            }

            public static ModuleType fromMachineId(ResourceLocation id) {
                for (ModuleType t : values()) if (t.machineId.equals(id)) return t;
                return null;
            }

            static ModuleType fromNameOrDefault(String name) {
                for (ModuleType t : values()) {
                    if (t.name().equalsIgnoreCase(name) || t.displayName.equalsIgnoreCase(name)) return t;
                }
                return UCM;
            }
        }

        /** The 8 docked module slots of a Modular Combustion Frame, saved as JSON in the node's properties. */
        public static class SlotConfig {
            public static final int MAX_SLOTS = 8;
            private final Slot[] slots = new Slot[MAX_SLOTS];

            public SlotConfig() {
                for (int i = 0; i < MAX_SLOTS; i++) slots[i] = new Slot(i, false, ModuleType.UCM, Fuel.CETANE_DIESEL, true);
            }

            public Slot getSlot(int index) { return slots[index]; }

            public int getActiveSlotCount() { return getActiveSlots().size(); }

            public List<Slot> getActiveSlots() {
                List<Slot> list = new ArrayList<>();
                for (Slot slot : slots) if (slot.enabled) list.add(slot);
                return Collections.unmodifiableList(list);
            }

            public void fillAll(ModuleType type) {
                for (Slot slot : slots) {
                    slot.enabled = true;
                    slot.setModuleType(type);
                    slot.setFuel(Fuel.CETANE_DIESEL);
                    slot.oxidizerBoosted = true;
                }
            }

            public void clearAll() {
                for (Slot slot : slots) slot.enabled = false;
            }

            public static SlotConfig readFromNode(CoreModelNode node) {
                try {
                    SlotConfig config = new SlotConfig();
                    for (JsonElement elem : JsonParser.parseString(node.properties.get(CompatGregtech.Properties.MCF_SLOTS_DATA)).getAsJsonArray()) {
                        if (!elem.isJsonObject()) continue;
                        Slot slot = Slot.fromJson(elem.getAsJsonObject());
                        if (slot.slotIndex >= 0 && slot.slotIndex < MAX_SLOTS) config.slots[slot.slotIndex] = slot;
                    }
                    return config;
                } catch (Exception e) {
                    return new SlotConfig();
                }
            }

            public void saveToNode(CoreModelNode node) {
                com.google.gson.JsonArray array = new com.google.gson.JsonArray();
                for (Slot slot : slots) array.add(slot.toJson());
                node.properties.set(CompatGregtech.Properties.MCF_SLOTS_DATA, array.toString());
            }
        }
    }
}
