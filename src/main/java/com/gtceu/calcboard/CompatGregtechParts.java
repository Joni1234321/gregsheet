package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelTypes.Toggle;
import com.gtceu.calcboard.CoreSolverBalance.Counts;
import com.gtceu.calcboard.CoreCatalogParts.*;
import com.gtceu.calcboard.CoreModelTypes.Voltage;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import static com.gtceu.calcboard.CoreUtil.id;
import static com.gtceu.calcboard.CoreUtil.or;
import static com.gtceu.calcboard.CoreUtil.has;
/** GTCEu multiblock parts lists (BOM): structure parts, hatch sizing, coils, helixes and casing reduction. */
public final class CompatGregtechParts {
    private static final ResourceLocation STEAM_INPUT_HATCH_ID = id("gtceu:steam_input_hatch");
    private static final ResourceLocation STEAM_HATCH_ID = id("gtceu:steam_hatch");
    private static final ResourceLocation STEAM_INPUT_BUS_ID = id("gtceu:steam_input_bus");
    private static final ResourceLocation STEAM_OUTPUT_BUS_ID = id("gtceu:steam_output_bus");
    private static final ResourceLocation MAINTENANCE_HATCH_ID = id("gtceu:maintenance_hatch");

    /** The four kinds of bus and hatch slot a multiblock has. */
    enum IoKind {
        ITEM_IN("_input_bus", "STEAM_IMPORT_ITEMS", "item_input_slot_deficit"), ITEM_OUT("_output_bus", "STEAM_EXPORT_ITEMS", "item_slot_deficit"), FLUID_IN("_input_hatch", "STEAM_IMPORT_FLUIDS", "fluid_input_slot_deficit"), FLUID_OUT("_output_hatch", "STEAM_EXPORT_FLUIDS", "fluid_slot_deficit");
        final String idSuffix;
        final String steamAbility;
        final String deficitKey;

        IoKind(String idSuffix, String steamAbility, String deficitKey) {
            this.idSuffix = idSuffix;
            this.steamAbility = steamAbility;
            this.deficitKey = deficitKey;
        }

        boolean isBus() { return this == ITEM_IN || this == ITEM_OUT; }

        /** How many slots of this kind the node's recipe has. */
        int recipeSlots(CoreModelNode node) {
            return (int) switch (this) {
                case ITEM_IN -> node.inputs.stream().filter(CoreModelRecipe.Stack::isItem).count();
                case ITEM_OUT -> node.outputs.stream().filter(CoreModelRecipe.Stack::isItem).count();
                case FLUID_IN -> node.inputs.stream().filter(CoreModelRecipe.Stack::isFluid).count();
                case FLUID_OUT -> node.outputs.stream().filter(CoreModelRecipe.Stack::isFluid).count();
            };
        }
    }
    private CompatGregtechParts() {}
    private static boolean isSteamInputHatchId(ResourceLocation id) { return id != null && (STEAM_INPUT_HATCH_ID.equals(id) || STEAM_HATCH_ID.equals(id)); }
    private static boolean isSteamBusId(ResourceLocation id) { return id != null && (STEAM_INPUT_BUS_ID.equals(id) || STEAM_OUTPUT_BUS_ID.equals(id)); }
    /** A hatch/bus part named after its item. */
    private static StructurePart named(ResourceLocation id, int amount) { return new StructurePart(id, CoreCatalogParts.Names.resolve(id, CoreCatalogParts.Structures.formatMachineName(id.getPath())), amount, Category.HATCH_BUS); }
    private static StructurePart addonPart(CoreCatalogAddon addon, int amount) { return new StructurePart(addon.itemIcon, addon.getName(), amount, Category.HATCH_BUS); }
    private static StructurePart steamInputHatch() { return new StructurePart(STEAM_INPUT_HATCH_ID, CoreCatalogParts.Names.resolve(STEAM_INPUT_HATCH_ID, "Steam Input Hatch"), 1, Category.HATCH_BUS); }
    private static void ensureSteamInputHatch(List<StructurePart> list) { if (list.stream().noneMatch(p -> p != null && isSteamInputHatchId(p.itemId()))) list.add(steamInputHatch()); }
    private static StructurePart maintenancePart(CoreCatalogAddon equippedMaint, int amount) { return equippedMaint != null && equippedMaint.itemIcon != null ? addonPart(equippedMaint, amount) : new StructurePart(MAINTENANCE_HATCH_ID, CoreCatalogParts.Names.resolve(MAINTENANCE_HATCH_ID, "Maintenance Hatch"), amount, Category.HATCH_BUS); }

    private static boolean isSteamMachine(CoreModelNode node, StructureDef def) {
        if (node.getSteamMode() != null && node.getSteamMode().isSteam()) return true;
        if (CoreCatalogMultiblocks.isSteamMultiblock(node)) return true;
        if (node.getMachineIcon() != null && CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())) return true;
        if (node.getMultiblockWorkstation() != null && CoreCatalogMultiblocks.isSteamMultiblock(node.getMultiblockWorkstation())) return true;
        if (def == null) return false;
        if (CoreCatalogMultiblocks.isSteamMultiblock(def.controllerId()) || def.supportsAbility("STEAM") || Arrays.stream(IoKind.values()).anyMatch(kind -> def.supportsAbility(kind.steamAbility))) { return true; }
        return def.parts().stream().anyMatch(p -> p != null && (isSteamInputHatchId(p.itemId()) || isSteamBusId(p.itemId())));
    }

    public static List<StructurePart> resolveGTMultiblockParts(CoreModelNode node, Toggle dualLowerTierEnergyHatches, HatchTierMode tierMode) {
        if (node == null) return List.of();
        ResourceLocation machineId = node.getMachineIcon();
        if (machineId == null && !node.getAvailableWorkstations().isEmpty()) { machineId = node.getAvailableWorkstations().get(0); }
        if (machineId == null) return List.of();
        // Hatches the player equipped lower how many slots the matching structure must offer.
        Map<IoKind, Integer> req = new EnumMap<>(IoKind.class);
        for (IoKind kind : IoKind.values()) req.put(kind, kind.recipeSlots(node));
        boolean isDT = CompatGregtechAddons.Compatibility.DISTILLATION_TOWER_ID.equals(machineId);
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (!(addon instanceof CompatGregtechAddons.Hatch gh)) continue;
            int cap = gh.slotCapacity;
            switch (gh.hatchType) {
                case FLUID_OUTPUT -> reduceRequirement(req, IoKind.FLUID_OUT, cap, isDT ? Toggle.ON : Toggle.OFF);
                case ITEM_OUTPUT -> reduceRequirement(req, IoKind.ITEM_OUT, cap, Toggle.OFF);
                case FLUID_INPUT -> reduceRequirement(req, IoKind.FLUID_IN, cap, Toggle.OFF);
                case ITEM_INPUT -> reduceRequirement(req, IoKind.ITEM_IN, cap, Toggle.OFF);
                case DUAL_OUTPUT -> {
                    reduceRequirement(req, IoKind.FLUID_OUT, cap, isDT ? Toggle.ON : Toggle.OFF);
                    reduceRequirement(req, IoKind.ITEM_OUT, cap, Toggle.OFF);
                }
                case DUAL_INPUT -> {
                    reduceRequirement(req, IoKind.FLUID_IN, cap, Toggle.OFF);
                    reduceRequirement(req, IoKind.ITEM_IN, cap, Toggle.OFF);
                }
                case ME_PATTERN_PROVIDER -> {
                    req.put(IoKind.FLUID_IN, 1);
                    req.put(IoKind.ITEM_IN, 1);
                }
                default -> {}
            }
        }
        StructureDef def = CoreCatalogParts.Structures.getMatchingStructure(machineId, req.get(IoKind.FLUID_OUT), req.get(IoKind.ITEM_OUT), req.get(IoKind.FLUID_IN), req.get(IoKind.ITEM_IN));
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            if (def != null) break;
            if (ws != null) def = CoreCatalogParts.Structures.getMatchingStructure(ws, req.get(IoKind.FLUID_OUT), req.get(IoKind.ITEM_OUT), req.get(IoKind.FLUID_IN), req.get(IoKind.ITEM_IN));
        }
        var list = resolveMachineParts(node, def, dualLowerTierEnergyHatches, tierMode);
        return CompatGregtechCombustion.isModularCombustionFrame(node) ? appendMCFModuleParts(node, list) : list;
    }

    private static void reduceRequirement(Map<IoKind, Integer> req, IoKind kind, int cap, Toggle skip) { if (skip == Toggle.OFF) req.put(kind, Math.max(1, 1 + Math.max(0, req.get(kind) - cap))); }

    private static Voltage determineBusTier(Voltage machineTier, int itemCount, HatchTierMode tierMode) {
        if (tierMode == HatchTierMode.AUTO_MINIMUM) return itemCount <= 4 ? Voltage.LV : itemCount <= 9 ? Voltage.MV : Voltage.HV;
        return determineHatchTier(machineTier, tierMode);
    }

    private static Voltage determineHatchTier(Voltage machineTier, HatchTierMode tierMode) {
        return switch (tierMode == null ? HatchTierMode.MATCH_MACHINE : tierMode) {
            case FORCE_LV, AUTO_MINIMUM -> Voltage.LV;
            case FORCE_MV -> Voltage.MV;
            case FORCE_HV -> Voltage.HV;
            case MATCH_MACHINE -> or(machineTier, Voltage.LV);
        };
    }

    private static List<StructurePart> resolveMachineParts(CoreModelNode node, StructureDef def, Toggle dualLowerTierEnergyHatches, HatchTierMode tierMode) {
        Voltage tier = or(node.getTargetTier(), Voltage.LV);
        boolean isSteam = isSteamMachine(node, def);
        if (def == null) return resolvePartsWithoutStructure(node, tier, isSteam ? Toggle.ON : Toggle.OFF, dualLowerTierEnergyHatches);
        PartsBuild build = new PartsBuild(node, def, tier, isSteam ? Toggle.ON : Toggle.OFF, dualLowerTierEnergyHatches, tierMode);
        for (StructurePart part : def.parts()) { if (part != null) build.placeStructurePart(part); }
        appendCounted(build.list, build.customHatches);
        build.addLeftoverHelixesAndParallel();
        int baseHatchCount = countHatches(def.parts());
        build.addMissingParts(baseHatchCount);
        adjustPrimaryCasing(build.list, def, baseHatchCount);
        return build.list;
    }

    /** Parts for a machine with no known structure: the controller, its power input and its addons. */
    private static List<StructurePart> resolvePartsWithoutStructure(CoreModelNode node, Voltage tier, Toggle isSteam, Toggle dualLowerTierEnergyHatches) {
        var list = new ArrayList<StructurePart>();
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        if (adapter == null) return list;
        ResourceLocation tieredWs = adapter.getWorkstationForTier(node, tier);
        ResourceLocation machineId = tieredWs != null ? tieredWs : node.getMachineIcon();
        if (!adapter.isLikelyMachineOrStructure(node, machineId)) return list;
        if (machineId != null) {
            String controllerName = CoreCatalogParts.Names.resolve(machineId, CoreCatalogParts.Structures.formatMachineName(machineId.getPath()));
            list.add(new StructurePart(machineId, controllerName, 1, Category.CONTROLLER));
        }
        if (isSteam == Toggle.ON) { list.add(steamInputHatch()); }
        else if (node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU) { list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), dualLowerTierEnergyHatches == Toggle.ON ? 2 : 1)); }
        for (CoreCatalogAddon addon : node.getAddons()) { if (addon != null && addon.itemIcon != null) list.add(addonPart(addon, 1)); }
        return list;
    }

    private static int countHatches(List<StructurePart> parts) { return parts.stream().filter(p -> p != null && p.category() == Category.HATCH_BUS).mapToInt(StructurePart::amount).sum(); }

    /** Takes casings away for each hatch added beyond the structure's own, or adds them back for each one fewer. */
    private static void adjustPrimaryCasing(List<StructurePart> list, StructureDef def, int baseHatchCount) {
        int extraHatches = countHatches(list) - baseHatchCount;
        if (extraHatches == 0) return;
        int maxCasingIdx = -1;
        int maxCasingAmount = 0;
        for (int i = 0; i < list.size(); i++) {
            StructurePart p = list.get(i);
            if (p == null || p.category() != Category.CASING) continue;
            if ((def.isCandidateBlock(p.itemId()) || isReplaceableCasing(p.itemId())) && p.amount() > maxCasingAmount) {
                maxCasingAmount = p.amount();
                maxCasingIdx = i;
            }
        }
        if (maxCasingIdx < 0) return;
        StructurePart primaryCasing = list.get(maxCasingIdx);
        int adjustedAmount = Math.max(0, primaryCasing.amount() - extraHatches);
        if (adjustedAmount > 0) { list.set(maxCasingIdx, new StructurePart(primaryCasing.itemId(), primaryCasing.displayName(), adjustedAmount, Category.CASING)); }
        else { list.remove(maxCasingIdx); }
    }

    /** The parts list for one machine with a known structure, built in steps. */
    private static final class PartsBuild {
        final List<StructurePart> list = new ArrayList<>();
        final List<CoreCatalogAddon> customHatches = new ArrayList<>();
        private final CoreModelNode node;
        private final StructureDef def;
        private final Voltage tier;
        private final Toggle isSteam;
        private final Toggle dualLowerTierEnergyHatches;
        private final HatchTierMode tierMode;
        /** Per slot kind: slots the recipe uses, slots still needed after the player's own hatches,
         *  whether the player added a hatch of that kind, and whether the structure already had a slot for it. */
        private final Map<IoKind, Integer> recipeCount = new EnumMap<>(IoKind.class);
        private final Map<IoKind, Integer> needed = new EnumMap<>(IoKind.class);
        private final Set<IoKind> custom = EnumSet.noneOf(IoKind.class);
        private final Set<IoKind> handled = EnumSet.noneOf(IoKind.class);
        private CoreCatalogAddon equippedCoil;
        private CoreCatalogAddon equippedMaint;
        private CoreCatalogAddon equippedMuffler;
        private CoreCatalogAddon equippedParallel;
        private final List<CoreCatalogAddon> equippedEnergyHatches = new ArrayList<>();
        private Map<CoreModelTypes.ThreadingHelix, Integer> equippedHelixes;
        private Toggle handledEnergyHatch = Toggle.OFF;
        private Toggle handledMaint = Toggle.OFF;
        private Toggle handledParallel = Toggle.OFF;
        private Toggle handledHelixes = Toggle.OFF;

        PartsBuild(CoreModelNode node, StructureDef def, Voltage tier, Toggle isSteam, Toggle dualLowerTierEnergyHatches, HatchTierMode tierMode) {
            this.node = node;
            this.def = def;
            this.tier = tier;
            this.isSteam = isSteam;
            this.dualLowerTierEnergyHatches = dualLowerTierEnergyHatches;
            this.tierMode = tierMode;
            for (IoKind kind : IoKind.values()) recipeCount.put(kind, kind.recipeSlots(node));
            needed.putAll(recipeCount);
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon == null) continue;
                if (addon.category == CoreCatalogAddon.Category.COIL && equippedCoil == null) equippedCoil = addon;
                if (addon.category == CoreCatalogAddon.Category.MAINTENANCE) {
                    if (addon.id != null && addon.id.toLowerCase(Locale.ROOT).contains("muffler")) { equippedMuffler = addon; }
                    else if (equippedMaint == null) { equippedMaint = addon; }
                }
                if (addon.category == CoreCatalogAddon.Category.ENERGY_HATCH) equippedEnergyHatches.add(addon);
                if (addon.category == CoreCatalogAddon.Category.PARALLEL && equippedParallel == null) equippedParallel = addon;
            }
            if (node.hasThreading() && CompatStarTech.Threading.getThreadingConfig(node).getTotalHelixCount() > 0) { equippedHelixes = CompatStarTech.Threading.getThreadingConfig(node).helixCounts; }
            for (CoreCatalogAddon addon : node.getAddons()) {
                CompatGregtechAddons.Hatch h;
                if (addon instanceof CompatGregtechAddons.Hatch gh) { h = gh; }
                else if (addon != null && addon.category == CoreCatalogAddon.Category.HATCH_BUS) {
                    var stats = CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, addon.itemIcon);
                    h = stats != null ? new CompatGregtechAddons.Hatch(addon.id, addon.getName(), addon.getDescription(), addon.itemIcon, stats.hatchType(), stats.tier(), stats.slotCapacity(), stats.tankCapacityMB(), stats.isME() ? Toggle.ON : Toggle.OFF) : new CompatGregtechAddons.Hatch(addon.id, addon.getName(), addon.getDescription(), addon.itemIcon);
                }
                else { continue; }
                applyCustomHatch(h);
            }
        }

        /** Counts a hatch the player added, and lowers how many standard hatches are still needed. */
        private void applyCustomHatch(CompatGregtechAddons.Hatch h) {
            customHatches.add(h);
            int cap = h.slotCapacity;
            switch (h.hatchType) {
                case ITEM_INPUT -> useCustom(IoKind.ITEM_IN, cap);
                case ITEM_OUTPUT -> useCustom(IoKind.ITEM_OUT, cap);
                case FLUID_INPUT -> useCustom(IoKind.FLUID_IN, cap);
                case FLUID_OUTPUT -> useCustom(IoKind.FLUID_OUT, cap);
                case DUAL_INPUT -> {
                    useCustom(IoKind.ITEM_IN, cap);
                    useCustom(IoKind.FLUID_IN, cap);
                }
                case DUAL_OUTPUT -> {
                    useCustom(IoKind.ITEM_OUT, cap);
                    useCustom(IoKind.FLUID_OUT, cap);
                }
                case ME_PATTERN_PROVIDER -> {
                    useCustom(IoKind.ITEM_IN, Integer.MAX_VALUE);
                    useCustom(IoKind.FLUID_IN, Integer.MAX_VALUE);
                }
                default -> {}
            }
        }

        private void useCustom(IoKind kind, int cap) {
            custom.add(kind);
            needed.put(kind, Math.max(0, needed.get(kind) - cap));
        }

        /** Adds one slot of the structure, swapped for what the player equipped where that applies. */
        void placeStructurePart(StructurePart part) {
            String path = part.itemId() != null ? part.itemId().getPath().toLowerCase(Locale.ROOT) : "";
            if (path.contains("parallel")) {
                if (equippedParallel != null && equippedParallel.itemIcon != null) {
                    handledParallel = Toggle.ON;
                    list.add(addonPart(equippedParallel, part.amount()));
                }
            } else if (has(path, "data_access", "computing_data", "optical_data", "object_holder")) {
                if (part.itemId() != null && node.getAddons().stream().anyMatch(a -> a != null && part.itemId().equals(a.itemIcon))) { list.add(part); }
            } else if (path.contains("helix")) {
                if (handledHelixes == Toggle.OFF) {
                    handledHelixes = Toggle.ON;
                    appendHelixParts(part);
                }
            } else if (part.category() == Category.COIL || CompatGregtechHardware.Coils.isHeatingCoil(part.itemId())) {
                if (equippedCoil != null && equippedCoil.itemIcon != null && def.coilSlotCount() > 0) { list.add(new StructurePart(equippedCoil.itemIcon, equippedCoil.getName(), part.amount(), Category.COIL)); }
                else { list.add(part); }
            } else if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch")) || has(path, "laser_target", "laser_source")) {
                handledEnergyHatch = Toggle.ON;
                if (!placeSteamOrEquippedEnergy()) {
                    int count = dualLowerTierEnergyHatches == Toggle.ON ? Math.max(2, part.amount() * 2) : part.amount();
                    list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), count));
                }
            }
            else if (has(path, "input_bus", "import_bus", "item_import")) { addIoPart(IoKind.ITEM_IN, part); }
            else if (has(path, "output_bus", "export_bus", "item_export")) { addIoPart(IoKind.ITEM_OUT, part); }
            else if (has(path, "input_hatch", "fluid_import")) { addIoPart(IoKind.FLUID_IN, part); }
            else if (has(path, "output_hatch", "fluid_export")) { addIoPart(IoKind.FLUID_OUT, part); }
            else if (path.contains("maintenance")) {
                handledMaint = Toggle.ON;
                if (isSteam == Toggle.OFF) list.add(maintenancePart(equippedMaint, part.amount()));
            } else if (path.contains("muffler")) {
                if (equippedMuffler != null && equippedMuffler.itemIcon != null) { list.add(addonPart(equippedMuffler, part.amount())); }
                else {
                    Voltage mufflerTier = tier.ordinal() < Voltage.LV.ordinal() ? Voltage.LV : tier;
                    list.add(named(tieredId(mufflerTier, "_muffler_hatch"), part.amount()));
                }
            }
            else { list.add(part); }
        }

        /** Steam machines take a steam hatch and equipped energy hatches replace the default; false if neither applies. */
        private boolean placeSteamOrEquippedEnergy() {
            if (isSteam == Toggle.ON) { ensureSteamInputHatch(list); }
            else if (!equippedEnergyHatches.isEmpty()) { appendCounted(list, equippedEnergyHatches); }
            else { return false; }
            return true;
        }

        /**
         * Adds a bus or hatch of one slot kind: in place of the structure's {@code part}, or, with no part, one the structure
         * lacks. With the player's own hatches of that kind (or no part) it covers only the slots still needed.
         */
        private void addIoPart(IoKind kind, StructurePart part) {
            ResourceLocation partId = part != null ? part.itemId() : null;
            if (part != null) handled.add(kind);
            boolean steam = isSteam == Toggle.ON || def.supportsAbility(kind.steamAbility) || (kind == IoKind.FLUID_IN && def.supportsAbility("STEAM")) || (kind.isBus() ? isSteamBusId(partId) : kind == IoKind.FLUID_IN && isSteamInputHatchId(partId));
            boolean exact = part == null || custom.contains(kind);
            int count = exact ? needed.get(kind) : recipeCount.get(kind);
            ResourceLocation id;
            int amount;
            if (kind.isBus()) {
                Voltage busTier = determineBusTier(tier, count, tierMode);
                int slotsPerBus = steam ? 4 : Math.max(1, CompatGregtechHatches.Hatches.getBusSlotCount(busTier));
                id = steam ? (kind == IoKind.ITEM_IN ? STEAM_INPUT_BUS_ID : STEAM_OUTPUT_BUS_ID) : tieredId(busTier, kind.idSuffix);
                int buses = (int) Math.ceil((double) count / (double) slotsPerBus);
                amount = exact || count > 0 ? buses : part.amount();
            } else {
                id = steam ? (isSteamInputHatchId(partId) ? partId : STEAM_INPUT_HATCH_ID) : tieredId(determineHatchTier(tier, tierMode), kind.idSuffix);
                amount = exact ? count : Math.max(part.amount(), count);
            }
            if (!exact || amount > 0) list.add(named(id, amount));
        }

        private void appendHelixParts(StructurePart part) {
            if (equippedHelixes == null || equippedHelixes.isEmpty()) {
                list.add(part);
                return;
            }
            int totalEquipped = appendHelixes();
            if (totalEquipped < part.amount()) { list.add(new StructurePart(part.itemId(), part.displayName(), part.amount() - totalEquipped, Category.COIL)); }
        }

        private int appendHelixes() {
            int total = 0;
            for (var entry : equippedHelixes.entrySet()) {
                if (entry.getValue() > 0) {
                    total += entry.getValue();
                    list.add(new StructurePart(entry.getKey().id, entry.getKey().englishName, entry.getValue(), Category.COIL));
                }
            }
            return total;
        }

        /** Helixes and parallel hatches the player equipped that the structure has no slot for. */
        void addLeftoverHelixesAndParallel() {
            if (handledHelixes == Toggle.OFF && equippedHelixes != null) appendHelixes();
            if (handledParallel == Toggle.OFF && equippedParallel != null && equippedParallel.itemIcon != null) { list.add(addonPart(equippedParallel, 1)); }
        }

        /** Adds the hatches and buses the recipe needs that the structure did not list. */
        void addMissingParts(int baseHatchCount) {
            if (handledEnergyHatch == Toggle.OFF && !placeSteamOrEquippedEnergy() && baseHatchCount == 0 && !node.isGenerator() && node.getEnergyType() != CoreModelTypes.Energy.NONE && node.getEnergyType() != CoreModelTypes.Energy.KINETIC_SU) { list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), dualLowerTierEnergyHatches == Toggle.ON ? 2 : 1)); }
            for (IoKind kind : IoKind.values()) { if (!handled.contains(kind) && needed.get(kind) > 0 && !custom.contains(kind)) addIoPart(kind, null); }
            if (handledMaint == Toggle.OFF && isSteam == Toggle.OFF) {
                if (equippedMaint != null && equippedMaint.itemIcon != null) { list.add(addonPart(equippedMaint, 1)); }
                else if (baseHatchCount == 0 && node.getEnergyType() != CoreModelTypes.Energy.NONE) { list.add(maintenancePart(null, 1)); }
            }
        }
    }

    /** One part per distinct item, counting how many of the addons use it. */
    private static void appendCounted(List<StructurePart> list, List<CoreCatalogAddon> addons) {
        var counts = new LinkedHashMap<ResourceLocation, Integer>();
        var names = new HashMap<ResourceLocation, String>();
        for (CoreCatalogAddon h : addons) {
            if (h.itemIcon != null) {
                counts.merge(h.itemIcon, 1, Integer::sum);
                names.put(h.itemIcon, h.getName());
            }
        }
        counts.forEach((id, count) -> list.add(new StructurePart(id, names.get(id), count, Category.HATCH_BUS)));
    }

    private static List<StructurePart> appendMCFModuleParts(CoreModelNode node, List<StructurePart> list) {
        var result = new ArrayList<StructurePart>(list);
        if (result.stream().noneMatch(p -> p != null && CompatGregtechCombustion.START_MCF.equals(p.itemId()))) { result.add(0, new StructurePart(CompatGregtechCombustion.START_MCF, "Modular Combustion Frame", 1, Category.CONTROLLER)); }
        Voltage laserTier = CompatGregtechCombustion.getLaserHatchRecommendation(CompatGregtechCombustion.computeMCFTotalPower(node)).tier();
        result.add(new StructurePart(tieredId(laserTier, "_laser_source_hatch"), laserTier.name() + " Laser Source Hatch", 1, Category.HATCH_BUS));
        for (CompatGregtechMultiblocks.Mcf.Slot slot : CompatGregtechMultiblocks.Mcf.SlotConfig.readFromNode(node).getActiveSlots()) {
            CompatGregtechMultiblocks.Mcf.ModuleType type = slot.moduleType;
            if (type == null) continue;
            StructureDef moduleDef = CoreCatalogParts.Structures.getStructure(type.machineId);
            if (moduleDef != null) {
                appendModuleDefParts(result, moduleDef, type);
                continue;
            }
            result.add(new StructurePart(type.machineId, type.displayName + " Controller", 1, Category.CONTROLLER));
            StructurePart inputHatch = named(tieredId(type.tier, "_input_hatch"), 2);
            result.add(inputHatch);
            if (slot.oxidizerBoosted == Toggle.ON) { result.add(new StructurePart(inputHatch.itemId(), inputHatch.displayName(), 1, Category.HATCH_BUS)); }
        }
        return result;
    }

    private static void appendModuleDefParts(List<StructurePart> result, StructureDef moduleDef, CompatGregtechMultiblocks.Mcf.ModuleType type) {
        boolean hasController = false;
        for (StructurePart p : moduleDef.parts()) {
            if (p == null) continue;
            if (p.category() == Category.CONTROLLER || (moduleDef.controllerId() != null && moduleDef.controllerId().equals(p.itemId()))) { hasController = true; }
            result.add(p);
        }
        if (!hasController) { result.add(0, new StructurePart(moduleDef.controllerId() != null ? moduleDef.controllerId() : type.machineId, moduleDef.controllerName() != null ? moduleDef.controllerName() : type.displayName, 1, Category.CONTROLLER)); }
    }

    /** The GTCEu item {@code <tier><suffix>}, e.g. {@code gtceu:hv_input_bus}; no tier means LV. */
    private static ResourceLocation tieredId(Voltage tier, String suffix) { return id("gtceu:" + or(tier, Voltage.LV).name.toLowerCase(Locale.ROOT) + suffix); }

    private static ResourceLocation resolveEnergyHatchId(Voltage tier, Toggle dualLowerTier) {
        Voltage target = or(tier, Voltage.LV);
        if (dualLowerTier == Toggle.ON && target.ordinal() > 0) target = Voltage.getByIndex(target.ordinal() - 1);
        return tieredId(target, "_energy_input_hatch");
    }

    private static boolean isReplaceableCasing(ResourceLocation itemId) {
        if (itemId == null) return false;
        String path = itemId.getPath().toLowerCase(Locale.ROOT);
        for (String notCasing : new String[]{"pipe", "frame", "glass", "gearbox", "firebox", "coil", "filter", "grate", "muffler", "rotor", "turbine"}) { if (path.contains(notCasing)) return false; }
        return has(path, "casing", "wall", "plating", "hull");
    }
}
