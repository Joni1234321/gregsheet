package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;
import static com.gtceu.calcboard.ClientDialogMachine.line;
import static com.gtceu.calcboard.CompatGui.*;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientDialogMachine.ChipRow.Chip;
import com.gtceu.calcboard.ClientGui.Theme;
import com.gtceu.calcboard.CompatStarTech.HellForge;
import java.util.*;
import java.util.function.*;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.*;
import net.minecraftforge.registries.ForgeRegistries;

/** GTCEu (and Star Technology) machine header in the machine settings dialog. */
@OnlyIn(Dist.CLIENT)
public class CompatGregtechGui implements CompatGui.Handler {

    @Override
    public String getModId() {
        return "gtceu";
    }

    @Override
    public void drawHeader(ClientDialogMachine d, Kit k, CoreModelNode node, int x, int y, int w) {
        if (CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock()) turbineHeader(d, k, node, x, y, w);
        else if (CompatGregtechCombustion.isCombustionEngine(node)) combustionHeader(d, k, node, x, y, w);
        else if (node.isLiquidBoilerRecipe() || CoreMods.getAdapterForNode(node).isBoilerRecipe(node)) boilerHeader(d, k, node, x, y, w);
        else if (!node.isMultiblock()) steamModeHeader(k, node, x, y);
        else if (node.isFusion() || CompatGregtechHardware.Fusion.isFusion(node)) fusionHeader(d, k, node, x, y, w);
        else if (HellForge.isHellForge(node)) hellForgeHeader(d, k, node, x, y, w);
        else if (isCoilMultiblock(node)) coilHeader(d, k, node, x, y, w);
        else {
            titleLine(k, text("gui.gtcalcboard.config.multiblock_controller_title"), parallelSummary(node), x, y, w);
            controllerRow(d, k, node, x, y + 18, w, 16);
        }
    }

    private static boolean has(String s, String... parts) {
        return Stream.of(parts).anyMatch(s::contains);
    }

    private static boolean isCoilMultiblock(CoreModelNode node) {
        ResourceLocation id = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
        if (id != null) {
            return CoreCatalogMultiblocks.isCoilMultiblock(id)
                    || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(id).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC;
        }
        return CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId()) || requiredCoilTemp(node) > 0;
    }

    private static int requiredCoilTemp(CoreModelNode node) {
        int req = node.properties.get(CompatGregtech.Properties.EBF_TEMPERATURE);
        return req > 0 ? req : node.getRecipeTemperature();
    }

    private static int coilTemp(CoreCatalogAddon coil) {
        return coil instanceof CompatGregtechAddons.Coil gt ? gt.coilTemperature : 1800;
    }

    private static String parallelSummary(CoreModelNode node) {
        int byDefault = CoreMods.getAdapterForNode(node).getDefaultParallel(node);
        boolean base = byDefault <= 1 && node.getTotalParallel() > 1;
        return text(base ? "gui.gtcalcboard.config.parallel_base" : "gui.gtcalcboard.config.parallel_default",
                node.getTotalParallel(), base ? node.getParallel() : Math.max(1, byDefault));
    }

    // ---- controllers ----

    private static boolean supportsParallelHatch(CoreModelNode node) {
        return CoreCatalogMultiblocks.supportsParallelHatch(node.getMachineIcon(), node.getAvailableWorkstations());
    }

    /** One chip per controller. lock tells why a controller is too weak for the recipe, or gives null. */
    private static List<Chip> controllerChips(CoreModelNode node, Function<ResourceLocation, String> lock, Consumer<ResourceLocation> pick) {
        List<ResourceLocation> ws = CoreMods.getAdapterForNode(node).getMultiblockWorkstations(node);
        if (ws.isEmpty() && node.getMachineIcon() != null) ws = List.of(node.getMachineIcon());
        return ws.stream().map(id -> {
            String locked = lock.apply(id);
            boolean current = id.equals(node.getMachineIcon());
            return new Chip(shortLabel(id), current, locked != null, () -> pick.accept(id), () -> {
                var item = ForgeRegistries.ITEMS.getValue(id);
                return List.of(line(Theme.TEXT, item != null && item != Items.AIR ? item.getDescription().getString() : id.getPath()),
                        line(Theme.FAINT, id.toString()),
                        chipState(locked, current, text("gui.gtcalcboard.config.active_controller"), "gui.gtcalcboard.action.click_to_select"));
            });
        }).toList();
    }

    /** Last line of a chip's tooltip: why it can't run the recipe, that it is in use, or that a click picks it. */
    private static Component chipState(String problem, boolean current, String currentText, String clickKey) {
        return problem != null ? line(Theme.PROBLEM, problem) : current ? line(Theme.POWER, currentText) : line(Theme.MUTED, text(clickKey));
    }

    private static List<Component> chipTooltip(String name, String description, Component state) {
        List<Component> tt = new ArrayList<>(List.of(line(Theme.TEXT, name)));
        for (String part : description.split("\n")) tt.add(line(Theme.MUTED, part));
        tt.add(state);
        return tt;
    }

    /** Controller chips, with the parallel hatch button on the right when the machine takes one. */
    private static void controllerRow(ClientDialogMachine d, Kit k, CoreModelNode node, int x, int y, int w, int h) {
        boolean hatch = supportsParallelHatch(node);
        d.headerChips[0].draw(d, k, controllerChips(node, id -> null, id -> selectController(d, node, id)), x, y, hatch ? w - 128 : w, h, 64);
        if (!hatch) return;
        int bx = x + w - 120;
        CoreCatalogAddon equipped = node.getAddons().stream().filter(a -> a.category == CoreCatalogAddon.Category.PARALLEL).findFirst().orElse(null);
        if (equipped == null) {
            k.button(text("gui.gtcalcboard.config.install_parallel_hatch"), bx, y, 120, h, () -> d.setSelectedCategory(CoreCatalogAddon.Category.PARALLEL));
        } else {
            boolean hov = k.hover(bx, y, 120, h);
            k.button(hov ? text("gui.gtcalcboard.config.remove") : text("gui.gtcalcboard.config.parallel_hatch", equipped.parallelMultiplier), bx, y, 120, h,
                    hov ? Kit.Style.DANGER : Kit.Style.PRIMARY, () -> CoreMods.getAdapterForNode(node).handleUninstallAddon(node, equipped));
        }
    }

    private static void selectController(ClientDialogMachine d, CoreModelNode node, ResourceLocation id) {
        boolean threading = CoreCatalogMultiblocks.isThreadingMultiblock(id);
        node.setMachineIcon(id);
        node.setThreadingActive(threading);
        if (!supportsParallelHatch(node)) {
            node.getAddons().removeIf(a -> a.category == CoreCatalogAddon.Category.PARALLEL);
            node.setParallel(1);
            if (d.selectedCategory == CoreCatalogAddon.Category.PARALLEL) d.setSelectedCategory(null);
        }
        if (!threading && d.selectedCategory == CoreCatalogAddon.Category.THREADING) d.setSelectedCategory(null);
    }

    private static String shortLabel(ResourceLocation id) {
        if (id == null) return "Multi";
        String path = id.getPath().toLowerCase(Locale.ROOT);
        if (has(path, "auxiliary_booster_fusion", "auxiliary_fusion", "aux_booster")) {
            if (has(path, "mk2", "mk_2", "ii", "aux2", "aux_2", "uiv")) return "Aux Mk2";
            if (has(path, "mk3", "mk_3", "iii", "aux3", "aux_3", "opv")) return "Aux Mk3";
            return "Aux Mk1";
        }
        if (path.contains("reflector_fusion")) return "Reflector";
        String[] fusionTiers = {"luv", "zpm", "uv", "uev", "uxv", "max"};
        for (int mk = 1; mk <= 6; mk++) {
            if (has(path, fusionTiers[mk - 1] + "_fusion", "mk_" + mk, "mk" + mk, "mk" + ROMAN[mk].toLowerCase(Locale.ROOT))) return "Fusion Mk" + mk;
        }
        if (path.contains("extreme_chemical_reactor") || path.equals("ecr")) return "ECR";
        if (path.contains("incomprehensible_chemical_reactor") || path.equals("icr")) return "ICR";
        if (path.contains("large_chemical_reactor") || path.equals("lcr")) return "LCR";
        if (has(path, "super_cracker", "sdf")) return "SDF Cracker";
        if (path.contains("cracker")) return "Cracker";
        if (path.contains("supreme")) return "Supreme";
        if (path.contains("nyinsane")) return "Nyinsane";
        if (has(path, "large_fluid_distillation", "large_distillation")) return "Large DT";
        if (path.contains("distillation_tower")) return "Distillation";
        if (has(path, "yielding_exhaustor", "yeast")) return "Yeast";

        var item = ForgeRegistries.ITEMS.getValue(id);
        if (item == null || item == Items.AIR) return id.getPath();
        String name = item.getDescription().getString().replaceAll("\\[.*?\\]", "").trim();
        if (name.contains("Fusion Reactor")) {
            for (int mk = 6; mk >= 1; mk--) {
                if (has(name, ROMAN[mk], "Mk " + mk, "Mk." + mk, "MK " + mk)) return "Fusion Mk" + mk;
            }
            return "Fusion";
        }
        if (has(name, "Auxiliary Booster", "Auxiliary Fusion")) {
            if (has(name, "III", "3")) return "Aux Mk3";
            if (has(name, "II", "2")) return "Aux Mk2";
            return "Aux Mk1";
        }
        if (name.contains("Reflector Fusion")) return "Reflector";
        if (name.startsWith("Advanced ")) name = "Adv. " + name.substring(9);
        else if (name.startsWith("Ultimate ")) name = "Ult. " + name.substring(9);
        else if (name.startsWith("Material Processing ")) name = "Mat. Proc. " + name.substring(20);
        return name;
    }

    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI"};

    // ---- fusion ----

    private static void fusionHeader(ClientDialogMachine d, Kit k, CoreModelNode node, int x, int y, int w) {
        long startEU = node.properties.get(CompatGregtech.Properties.FUSION_START_EU);
        k.text(text("gui.gtcalcboard.config.multiblock_controller_title") + " & " + text("gui.gtcalcboard.config.reflector_tier_title"), x, y + 2, Theme.TEXT);
        k.textRight(startEU > 0 ? text("gui.gtcalcboard.config.fusion_start", compact(startEU)) : parallelSummary(node), x + w, y + 2, Theme.MUTED);

        CoreModelTypes.Voltage minTier = node.getMinFusionVoltageTier();
        d.headerChips[0].draw(d, k, controllerChips(node, id -> {
            CoreModelTypes.Voltage tier = CompatGregtechMachines.Workstations.extractVoltageTierFromIcon(id);
            return minTier == null || tier == null || tier.ordinal() >= minTier.ordinal() ? null : text("gui.gtcalcboard.config.fusion_req_tooltip", minTier.name);
        }, id -> {
            node.setMachineIcon(id);
            CoreModelTypes.Voltage tier = CompatGregtechMachines.Workstations.extractVoltageTierFromIcon(id);
            if (tier != null) node.setTargetTier(tier);
        }), x, y + 12, w, 12, 68);

        int installed = node.getInstalledReflectorTier();
        int required = node.properties.get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
        List<Chip> chips = new ArrayList<>();
        for (int t : CompatGregtechHardware.Reflectors.getAvailableReflectorTiers()) {
            boolean weak = required > 0 && t < required;
            chips.add(new Chip(t == 0 ? text("gui.gtcalcboard.reflector.none") : "T" + t, t == installed, weak,
                    () -> CompatGregtechHardware.Reflectors.installReflector(node, t), () -> {
                CoreCatalogAddon refl = t == 0 ? null : CompatGregtechHardware.Reflectors.getReflectorForTier(t);
                String name = t == 0 ? text("gui.gtcalcboard.reflector.none") : refl != null ? refl.getName() : text("gui.gtcalcboard.addon.reflector_tier_name", t);
                String desc = t == 0 ? text("gui.gtcalcboard.reflector.none_desc")
                        : refl != null && refl.getDescription() != null ? refl.getDescription() : text("gui.gtcalcboard.addon.reflector_desc", t);
                return chipTooltip(name, desc, chipState(weak ? text("gui.gtcalcboard.config.reflector_req_tooltip", required) : null,
                        t == installed, text("gui.gtcalcboard.reflector_met"), "gui.gtcalcboard.action.click_to_equip"));
            }));
        }
        d.headerChips[1].draw(d, k, chips, x, y + 26, w, 12, 48);
    }

    // ---- coils ----

    private static void coilHeader(ClientDialogMachine d, Kit k, CoreModelNode node, int x, int y, int w) {
        k.text(text("gui.gtcalcboard.config.multiblock_controller_title") + " & " + text("gui.gtcalcboard.config.coil_tier_title"), x, y + 2, Theme.TEXT);
        k.textRight(parallelSummary(node), x + w, y + 2, Theme.MUTED);
        controllerRow(d, k, node, x, y + 12, w, 12);

        int installed = CompatGregtechHardware.Coils.getInstalledCoilTemperature(node);
        int required = requiredCoilTemp(node);
        d.headerChips[1].draw(d, k, CompatGregtechHardware.Coils.getAllCoils().stream().map(coil -> {
            boolean current = coilTemp(coil) == installed, weak = required > 0 && coilTemp(coil) < required;
            return new Chip(CompatGregtechHardware.Coils.getCoilShortLabel(coil), current, weak, () -> CompatGregtechHardware.Coils.installCoil(node, coil),
                    () -> chipTooltip(coil.getName(), coil.getDescription(), chipState(weak ? text("gui.gtcalcboard.config.coil_req_tooltip", required) : null,
                            current, text("gui.gtcalcboard.coil_met"), "gui.gtcalcboard.action.click_to_equip")));
        }).toList(), x, y + 26, w, 12, 54);
    }

    // ---- Star Technology Hellforge: heating fluids ----

    private static void hellForgeHeader(ClientDialogMachine d, Kit k, CoreModelNode node, int x, int y, int w) {
        HellForge.ensureDefaultHeat(node);
        k.text(text("gui.gtcalcboard.config.multiblock_controller_title") + " & " + text("gui.gtcalcboard.hellforge.crucible_heat"), x, y + 2, Theme.TEXT);
        k.textRight(text("gui.gtcalcboard.hellforge.parallel_summary", node.getTotalParallel(), HellForge.computeInfernalParallel(node)), x + w, y + 2, Theme.MUTED);
        controllerRow(d, k, node, x, y + 12, w, 12);

        int current = HellForge.getOperatingTemperature(node), required = HellForge.getRequiredTemperature(node);
        d.headerChips[1].draw(d, k, HellForge.ALL_FLUIDS.stream().map(fluid -> {
            int temp = fluid.maxTempMK;
            boolean weak = required > 0 && temp < required;
            return new Chip(String.format(Locale.ROOT, "%,d MK", temp), temp == current, weak, () -> HellForge.setOperatingTemperature(node, temp), () -> {
                List<Component> tt = new ArrayList<>(List.of(line(Theme.TEXT, fluid.getDisplayName()),
                        line(Theme.MUTED, text("gui.gtcalcboard.hellforge.fluid_max_temp", String.format(Locale.ROOT, "%,d", temp), fluid.heatPerBucketMK))));
                if (required > 0 && !weak) {
                    tt.add(line(Theme.MUTED, text("gui.gtcalcboard.hellforge.infernal_parallel_tooltip",
                            HellForge.computeInfernalParallelForTemp(required, temp), HellForge.computeExcessTiers(required, temp))));
                }
                tt.add(chipState(weak ? text("gui.gtcalcboard.node_warning.hellforge_temp_deficit", temp, required) : null,
                        temp == current, text("gui.gtcalcboard.hellforge.active_fluid"), "gui.gtcalcboard.action.click_to_select"));
                return tt;
            });
        }).toList(), x, y + 26, w, 12, 58);
    }

    // ---- combustion engines ----

    private static void combustionHeader(ClientDialogMachine d, Kit k, CoreModelNode node, int x, int y, int w) {
        double total = node.getEffectiveTotalEUt();
        CoreModelTypes.Voltage tier = node.getTargetTier() != null ? node.getTargetTier() : CoreModelTypes.Voltage.EV;
        int resetX = resetButton(k, x + w, y + 2, () -> clearCombustionBoosts(node));
        String power = String.format(Locale.ROOT, "+%,.1f EU/t (%.2fA %s)", total, total / Math.max(1L, tier.voltage), tier.name);
        k.textRight(power, resetX - 8, y + 5, Theme.POWER);
        k.text(ClientDialogAddons.ellipsize(k.font, node.name, resetX - 16 - k.font.width(power) - x), x, y + 5, Theme.TEXT);

        if (CompatGregtechCombustion.isLargeCombustionEngine(node)) {
            oxygenBoost(d, k, node, "gui.gtcalcboard.addon.oxygen_boost", "gtceu:oxygen_boost", CompatGregtech.Properties.OXYGEN_BOOST,
                    CompatGregtechCombustion.isOxygenBoosted(node), x, y + 20);
        } else if (CompatGregtechCombustion.isExtremeCombustionEngine(node)) {
            oxygenBoost(d, k, node, "gui.gtcalcboard.addon.liquid_oxygen_boost", "gtceu:liquid_oxygen_boost", CompatGregtech.Properties.LIQUID_OXYGEN_BOOST,
                    CompatGregtechCombustion.isLiquidOxygenBoosted(node), x, y + 20);
        } else {
            int bx = x;
            if (CompatGregtechCombustion.isStarTModule(node)) {
                String oxidizer = node.properties.get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE);
                boolean on = isSet(oxidizer);
                String label = text(on ? "gui.gtcalcboard.config.oxidizer_on" : "gui.gtcalcboard.config.oxidizer", CompatGregtechCombustion.getOxidizerDisplayName(oxidizer));
                if (k.checkbox(label, x - 4, y + 20, 230, 16, on, () -> toggleStarTOxidizer(node))) {
                    d.deferredTooltip = List.of(line(Theme.TEXT, text("gui.gtcalcboard.tooltip.oxidizer_boost")), line(Theme.MUTED, text("gui.gtcalcboard.tooltip.click_toggle")));
                }
                bx += 234;
            }
            if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
                String coolant = CompatGregtechCombustion.getMCFCoolantType(node);
                if (k.tab(text("gui.gtcalcboard.config.coolant", CompatGregtechCombustion.getCoolantDisplayName(coolant)), bx, y + 20, 150, 16, isSet(coolant), () -> cycleStarTCoolant(node))) {
                    d.deferredTooltip = List.of(line(Theme.TEXT, text("gui.gtcalcboard.tooltip.coolant_boost")), line(Theme.MUTED, text("gui.gtcalcboard.tooltip.click_next_coolant")));
                }
            }
        }
    }

    /** The oxygen toggle of a Large or Extreme Combustion Engine. */
    private static void oxygenBoost(ClientDialogMachine d, Kit k, CoreModelNode node, String key, String addonId, CoreModelProps.Key<Boolean> prop, boolean on, int x, int y) {
        boolean hov = k.checkbox(text(key), x - 4, y, 260, 16, on, () -> {
            CoreCatalogAddon addon = on ? null : CoreCatalogAddon.Catalog.getInstance().getAddon(addonId);
            if (on || addon != null) node.getAddons().removeIf(a -> addonId.equals(a.id));
            if (addon != null) node.getAddons().add(addon);
            node.properties.set(prop, !on);
            CompatGregtechCombustion.syncCombustionInputs(node);
        });
        if (hov) d.deferredTooltip = List.of(line(Theme.TEXT, text(key)), line(Theme.MUTED, text(key + ".desc")), line(Theme.MUTED, text("gui.gtcalcboard.tooltip.click_toggle")));
    }

    /** A Reset button that ends at right. Returns its left edge. */
    private static int resetButton(Kit k, int right, int y, Runnable reset) {
        String label = text("gui.gtcalcboard.rotor.reset_btn");
        int w = k.font.width(label) + 12;
        k.button(label, right - w, y, w, 14, reset);
        return right - w;
    }

    private static boolean isSet(String s) {
        return s != null && !s.isEmpty() && !"none".equalsIgnoreCase(s);
    }

    private static void toggleStarTOxidizer(CoreModelNode node) {
        if (CompatGregtechCombustion.isOxidizerBoosted(node)) {
            node.getAddons().removeIf(CompatGregtechCombustion.Addon::isOxidizerAddon);
            node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none");
        } else {
            String addonId = CompatGregtechCombustion.getExpectedOxidizerAddonId(node);
            String oxType = CompatGregtechCombustion.getExpectedOxidizerPropertyType(node);
            if (addonId != null && oxType != null) {
                node.getAddons().removeIf(CompatGregtechCombustion.Addon::isOxidizerAddon);
                CoreCatalogAddon addon = CoreCatalogAddon.Catalog.getInstance().getAddon(addonId);
                if (addon != null) node.getAddons().add(addon);
                node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, oxType);
            }
        }
        CompatGregtechCombustion.syncCombustionInputs(node);
    }

    /** None, then distilled water, then deionized water, then none again. */
    private static void cycleStarTCoolant(CoreModelNode node) {
        String cur = CompatGregtechCombustion.getMCFCoolantType(node);
        node.getAddons().removeIf(CompatGregtechCombustion.Addon::isCoolantAddon);
        String next = !isSet(cur) ? "distilled_water" : "distilled_water".equalsIgnoreCase(cur) ? "deionized_water" : "none";
        if (!next.equals("none")) {
            CoreCatalogAddon addon = CoreCatalogAddon.Catalog.getInstance().getAddon("start_core:" + next + "_coolant");
            if (addon != null) node.getAddons().add(addon);
        }
        CompatGregtechCombustion.setMCFCoolantType(node, next);
    }

    private static void clearCombustionBoosts(CoreModelNode node) {
        node.getAddons().removeIf(a -> a.category == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
        node.properties.set(CompatGregtech.Properties.OXYGEN_BOOST, false);
        node.properties.set(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, false);
        node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none");
        node.properties.set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, "none");
        node.setParallel(1);
        node.setCustomParallel(0);
        CompatGregtechCombustion.syncCombustionInputs(node);
    }

    // ---- boilers and steam ----

    private static void boilerHeader(ClientDialogMachine d, Kit k, CoreModelNode node, int x, int y, int w) {
        k.text(text("gui.gtcalcboard.boiler_type_title"), x, y + 4, Theme.TEXT);
        CoreModelTypes.BoilerTier current = CoreModelTypes.BoilerTier.getBoilerTier(node);
        int throttle = node.getBoilerThrottle();
        if (current.isMultiblock) {
            int tx = x + w - 190;
            k.textRight(text("gui.gtcalcboard.boiler_throttle"), tx - 6, y + 4, Theme.MUTED);
            k.button("-", tx, y + 1, 14, 14, () -> node.setBoilerThrottle(Math.max(25, throttle - 5)));
            k.textCenter(throttle + "%", tx + 30, y + 4, Theme.TEXT);
            k.button("+", tx + 46, y + 1, 14, 14, () -> node.setBoilerThrottle(Math.min(100, throttle + 5)));
            for (int i = 1; i <= 4; i++) {
                int pct = i * 25;
                k.tab(pct + "%", tx + 35 + i * 31, y + 1, 28, 14, throttle == pct, () -> node.setBoilerThrottle(pct));
            }
        }

        boolean liquid = node.isLiquidBoilerRecipe();
        int bx = x;
        for (CoreModelTypes.BoilerTier tier : CoreModelTypes.BoilerTier.values()) {
            int next = option(k, tier.displayName, bx, y, 70, current == tier, () -> {
                node.setMachineIcon(tier.getDefaultIcon(liquid));
                node.setMultiblock(tier.isMultiblock);
            });
            if (k.hover(bx, y + 18, next - 4 - bx, 16)) {
                double mult = tier.isMultiblock ? throttle / 100.0 : 1.0;
                double steam = tier.getSteamRatePerSec(liquid) * mult;
                d.deferredTooltip = List.of(line(Theme.TEXT, tier.displayName),
                        line(Theme.MUTED, text("gui.gtcalcboard.summary.fuel_burn_speed", String.format(Locale.ROOT, "%.2f", tier.getSpeedMultiplier(liquid) * mult),
                                mult < 1 ? " (" + text("gui.gtcalcboard.boiler_throttle") + " " + throttle + "%)" : "")),
                        line(Theme.MUTED, text("gui.gtcalcboard.summary.steam_output", String.format(Locale.ROOT, "%,.0f", steam), String.format(Locale.ROOT, "%,.0f", steam / 20.0))));
            }
            bx = next;
        }
    }

    private static void steamModeHeader(Kit k, CoreModelNode node, int x, int y) {
        if (!node.supportsSteamMode()) {
            singleblockNote(k, x, y);
            return;
        }
        k.text(text("gui.gtcalcboard.config.steam_mode_title"), x, y + 4, Theme.TEXT);
        int bx = x;
        for (CoreModelTypes.SteamMode mode : List.of(CoreModelTypes.SteamMode.LOW_PRESSURE, CoreModelTypes.SteamMode.HIGH_PRESSURE, CoreModelTypes.SteamMode.NONE)) {
            String speed = mode.isSteam() ? String.format(Locale.ROOT, " (%.1fx)", 1 / mode.durationMultiplier) : "";
            bx = option(k, mode.displayName + speed, bx, y, 90, node.getSteamMode() == mode, () -> node.setSteamMode(mode));
        }
    }

    // ---- large turbines ----

    private static void turbineHeader(ClientDialogMachine d, Kit k, CoreModelNode node, int x, int y, int w) {
        int pmax = CompatGregtechPower.getMaxParallelCapacity(node);
        boolean bottleneck = CompatGregtechTurbines.isDynamoBottleneck(node);
        String pmaxText = text("gui.gtcalcboard.config.pmax", pmax) + (bottleneck ? " ⚠" : "");
        int pmaxW = k.font.width(pmaxText) + 12;
        if (k.button(pmaxText, x + w - pmaxW, y + 2, pmaxW, 14, bottleneck ? Kit.Style.DANGER : Kit.Style.NORMAL, () -> node.setParallel(pmax))) {
            d.deferredTooltip = pmaxTooltip(node, pmax, bottleneck);
        }
        int resetX = resetButton(k, x + w - pmaxW - 4, y + 2, () -> resetRotor(node));
        rotorSummary(d, k, node, x, y + 2, resetX - 8 - x);

        int by = y + 20;
        stepper(d, k, text("gui.gtcalcboard.config.turbine_holder_tier"), CompatGregtechTurbines.getRotorHolderTier(node), x, by, 96, false,
                dir -> CompatGregtechTurbines.cycleRotorHolderTier(node, dir));
        boolean dynamoHover = stepper(d, k, text("gui.gtcalcboard.config.turbine_dynamo_tier"), CompatGregtechTurbines.getDynamoTier(node), x + 100, by, 96, bottleneck,
                dir -> CompatGregtechTurbines.cycleDynamoTier(node, dir));
        dynamoHover |= stepper(d, k, text("gui.gtcalcboard.config.turbine_dynamo_amps", CompatGregtechTurbines.getDynamoAmperage(node)), null, x + 200, by, 76, bottleneck,
                dir -> CompatGregtechTurbines.cycleDynamoAmperage(node, dir));
        if (dynamoHover && bottleneck) {
            d.deferredTooltip = List.of(line(Theme.PROBLEM, text("gui.gtcalcboard.tooltip.pmax_dynamo_bottleneck_hatch", compact(CompatGregtechTurbines.getDynamoMaxCapacity(node)),
                    compact(CompatGregtechTurbines.getRotorHolderCapacity(node)))));
        }

        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        if (adapter.supportsBoosterControl(node)) {
            String boost = adapter.getBoosterDisplayComponent(node).getString();
            if (stepper(d, k, boost, null, x + 280, by, k.font.width(boost) + 12, false, dir -> adapter.cycleBooster(node, dir))) {
                List<Component> tt = new ArrayList<>();
                adapter.buildBoosterTooltip(node, tt);
                d.deferredTooltip = tt;
            }
        }
    }

    /** Rotor name, efficiency, power and lifespan on one line, with the full story in the tooltip. */
    private static void rotorSummary(ClientDialogMachine d, Kit k, CoreModelNode node, int x, int y, int w) {
        String rotor = node.getRotorName();
        if (rotor == null || rotor.isEmpty() || rotor.startsWith("Standard")) rotor = text("gui.gtcalcboard.rotor.standard");
        String eff = node.getRotorEfficiency() + "%", power = node.getRotorPower() + "%";
        int bonus = CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node);
        boolean hasRotor = CompatGregtechTurbines.hasRotorAddon(node);
        double hours = hasRotor ? CompatGregtechTurbines.calculateRotorLifespanHours(node) : 0;
        boolean wears = hours > 0 && !Double.isInfinite(hours);

        String info = text("gui.gtcalcboard.config.rotor_summary", rotor, eff + (bonus > 0 ? " +" + bonus + "%" : ""), power)
                + (wears ? String.format(Locale.ROOT, ", %.1f h", hours) : "");
        k.text(ClientDialogAddons.ellipsize(k.font, info, w), x, y + 3, Theme.TEXT);
        if (!k.hover(x, y, w, 14)) return;

        List<Component> tt = new ArrayList<>(List.of(line(Theme.TEXT, rotor),
                line(Theme.MUTED, text("gui.gtcalcboard.addon.rotor.efficiency", eff)), line(Theme.MUTED, text("gui.gtcalcboard.addon.rotor.power", power))));
        if (bonus > 0) tt.add(line(Theme.POWER, text("gui.gtcalcboard.config.holder_bonus_tooltip", bonus + "%", CompatGregtechTurbines.getTotalTurbineEfficiency(node) + "%")));
        if (hasRotor) {
            tt.add(line(Theme.MUTED, text("gui.gtcalcboard.tooltip.rotor_wear_rate")
                    + String.format(Locale.ROOT, ": %,.2f dmg/s", CompatGregtechTurbines.calculateRotorWearPerSecond(node))));
        }
        if (wears) {
            tt.add(line(Theme.MUTED, text("gui.gtcalcboard.tooltip.rotor_lifespan") + String.format(Locale.ROOT, ": %,.2f h", hours)));
            double replaced = CompatGregtechTurbines.calculateRotorReplacementRatePerHour(node);
            if (replaced > 0) tt.add(line(Theme.MUTED, text("gui.gtcalcboard.tooltip.rotor_replacement_rate") + String.format(Locale.ROOT, ": %,.4f /h", replaced)));
        }
        d.deferredTooltip = tt;
    }

    /** A button that steps on click, back on right-click, and both ways with the wheel; it may end in a tier label. */
    private static boolean stepper(ClientDialogMachine d, Kit k, String label, CoreModelTypes.Voltage tier, int x, int y, int w, boolean problem, IntConsumer step) {
        boolean hov = k.button(tier == null ? label : "", x, y, w, 16, problem ? Kit.Style.DANGER : Kit.Style.NORMAL, () -> step.accept(d.button == 1 ? -1 : 1));
        if (tier != null) {
            k.text(label, x + 6, y + 4, problem && !hov ? Theme.PROBLEM : Theme.TEXT);
            ClientGui.TierLabel.draw(k.g, tier, x + w - 5 - ClientGui.TierLabel.width(tier), y + 3);
        }
        if (hov) {
            d.wheel = delta -> {
                step.accept(delta > 0 ? 1 : -1);
                d.changed();
            };
        }
        return hov;
    }

    private static String compact(double eut) {
        return CoreUtil.Numbers.formatCompactNumber(eut);
    }

    private static List<Component> pmaxTooltip(CoreModelNode node, int pmax, boolean bottleneck) {
        Component title = line(Theme.TEXT, text("gui.gtcalcboard.config.pmax_title") + ": " + pmax + "x");
        if (!bottleneck) {
            return List.of(title, line(Theme.POWER, text("gui.gtcalcboard.tooltip.pmax_fully_utilized")),
                    line(Theme.MUTED, text("gui.gtcalcboard.tooltip.pmax_max_cap", compact(CompatGregtechTurbines.getGeneratorMaxEUt(node)))));
        }
        return List.of(title, line(Theme.PROBLEM, text("gui.gtcalcboard.tooltip.pmax_dynamo_limited")),
                line(Theme.MUTED, text("gui.gtcalcboard.tooltip.pmax_holder_cap", compact(CompatGregtechTurbines.getRotorHolderCapacity(node)), CompatGregtechTurbines.getRotorHolderMaxParallel(node))),
                line(Theme.MUTED, text("gui.gtcalcboard.tooltip.pmax_dynamo_cap", compact(CompatGregtechTurbines.getDynamoMaxCapacity(node)), pmax)),
                line(Theme.MUTED, text("gui.gtcalcboard.tooltip.pmax_dynamo_tip")));
    }

    private static void resetRotor(CoreModelNode node) {
        var adapter = CoreMods.getAdapterForNode(node);
        node.getAddons().stream().filter(a -> a.category == CoreCatalogAddon.Category.ROTOR).toList()
                .forEach(r -> adapter.handleUninstallAddon(node, r));
        node.setRotorEfficiency(100);
        node.setRotorPower(100);
        node.setRotorName(null);
    }
}
