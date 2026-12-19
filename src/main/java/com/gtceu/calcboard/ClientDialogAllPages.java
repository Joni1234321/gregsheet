package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.line;

import com.gtceu.calcboard.ClientDialog.*;
import com.gtceu.calcboard.ClientGui.Theme;
import com.gtceu.calcboard.CoreCatalogParts.Summary.BOMItemEntry;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * "All Pages": a column of pages to tick, and two tabs about the ticked ones. Totals is what they make and use together,
 * Parts is every block needed to build their multiblocks.
 */
public class ClientDialogAllPages extends ClientDialog.Popup {
    public enum Tab {
        TOTALS, PARTS;

        /** B is Totals; M and Shift+B are Parts. */
        static Tab forKey(int keyCode, boolean shift) {
            return keyCode == GLFW.GLFW_KEY_M || shift ? PARTS : TOTALS;
        }
    }

    private enum Status { DEFICIT, SURPLUS, BALANCED }

    private record TotalsRow(CoreModelRecipe.Stack stack, double net, double made, double used, Status status) {}

    private static final int PAGE_ROW_H = 17;
    private static final int ROW_H = 20;
    private static final String[] PART_FILTERS = {"all", "casings", "coils", "hatches", "controllers"};
    /** The category behind each of those filters; null means all. */
    private static final CoreCatalogParts.Category[] PART_CATEGORIES = {
        null, CoreCatalogParts.Category.CASING, CoreCatalogParts.Category.COIL,
        CoreCatalogParts.Category.HATCH_BUS, CoreCatalogParts.Category.CONTROLLER
    };

    /** Pages ticked by the user, kept while the game runs. Null until then: Totals counts every page, Parts the open one. */
    private static Set<String> chosen;

    private Tab tab = Tab.TOTALS;
    private Set<String> included = Set.of();
    private boolean dirty = true;
    private int filter;
    private final EditBox searchBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.search.placeholder"), 256);
    private final Scroll pageScroll = new Scroll(), rowScroll = new Scroll();

    private CoreSolverSummary.GlobalSummary totals;
    private final ClientGuiWidgets.ContributionPopup contributions = new ClientGuiWidgets.ContributionPopup();

    private CoreCatalogParts.Summary parts;
    private final Set<ResourceLocation> prepared = new HashSet<>();
    private boolean dualLowerTierEnergyHatches;
    private CoreCatalogParts.HatchTierMode hatchTierMode = CoreCatalogParts.HatchTierMode.MATCH_MACHINE;

    public ClientDialogAllPages(ClientGuiScreen parent) {
        super(parent, 580, 320);
        searchBox.setResponder(s -> rowScroll.toTop());
    }

    public void open(Tab t) {
        if (t == Tab.PARTS && !CoreUtil.ModCompat.isBoMSupported()) return;
        if (chosen != null && pages().stream().noneMatch(p -> chosen.contains(p.id))) chosen = null;
        visible = true;
        pageScroll.toTop();
        contributions.close();
        searchBox.setValue("");
        searchBox.setFocused(false);
        showTab(t);
    }

    private void showTab(Tab t) {
        tab = t;
        filter = 0;
        rowScroll.toTop();
        dirty = true;
        if (t == Tab.TOTALS) ClientTutorial.INSTANCE.onGlobalBalanceOpened();
        else ClientTutorial.INSTANCE.onBOMOpened();
    }

    public void markDirty() {
        dirty = true;
    }

    private static String tr(String key, Object... args) {
        return ClientDialog.text("gui.gtcalcboard." + key, args);
    }

    private static List<CoreStoragePages.Page> pages() {
        return CoreStorage.getInstance().pageManager.getPages().stream().filter(p -> !p.isModuleSubPage()).toList();
    }

    private Set<String> includedPages() {
        if (chosen != null) return chosen;
        if (tab == Tab.TOTALS) return pages().stream().map(p -> p.id).collect(Collectors.toSet());
        CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getActivePage();
        while (page.isModuleSubPage()) page = CoreStorage.PageRegistry.resolvePage(page.parentPageId);
        return Set.of(page.id);
    }

    private void choose(Collection<String> pageIds) {
        chosen = new HashSet<>(pageIds);
        dirty = true;
    }

    private void update() {
        dirty = false;
        included = includedPages();
        List<CoreStoragePages.Page> shown = pages().stream().filter(p -> included.contains(p.id)).toList();
        if (tab == Tab.TOTALS) {
            totals = CoreSolverSummary.Global.compute(shown);
        } else {
            parts = CoreCatalogParts.Summary.merge(shown.stream().filter(p -> !p.graph.getNodes().isEmpty())
                    .map(p -> CoreCatalogParts.calculateBOM(p.graph, dualLowerTierEnergyHatches, hatchTierMode)).toList());
        }
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void renderModal(ModalContext ctx) {
        fitSize(580, 320);
        if (dirty) update();
        boolean covered = contributions.visible;
        super.renderModal(covered ? new ModalContext(ctx.graphics(), ctx.screenWidth(), ctx.screenHeight(), -1000, -1000, ctx.partialTicks()) : ctx);
        if (covered) contributions.render(ctx.graphics(), ctx.screenWidth(), ctx.screenHeight(), ctx.mouseX(), ctx.mouseY());
    }

    @Override
    protected void draw(Kit k, int x, int y) {
        frame(k, x, y, tr("all_pages.title"));
        k.tab(tr("all_pages.tab_totals"), x + 8, y + 24, 60, 16, tab == Tab.TOTALS, () -> showTab(Tab.TOTALS));
        if (CoreUtil.ModCompat.isBoMSupported()) k.tab(tr("all_pages.tab_parts"), x + 72, y + 24, 60, 16, tab == Tab.PARTS, () -> showTab(Tab.PARTS));

        int top = y + 44, bodyH = h - 60, sideW = Math.min(130, w / 4);
        drawPages(k, x + 8, top, sideW, bodyH);
        int mainX = x + sideW + 14, mainW = w - sideW - 22;
        if (tab == Tab.TOTALS) drawTotals(k, mainX, top, mainW, bodyH);
        else drawParts(k, mainX, top, mainW, bodyH);
        hint(k, tr(tab == Tab.TOTALS ? "all_pages.hint_totals" : "all_pages.hint_parts"));
    }

    /** The pages to include, with All and None under them. */
    private void drawPages(Kit k, int x, int y, int w, int h) {
        List<CoreStoragePages.Page> pages = pages();
        k.text(k.fit(tr("all_pages.pages", pages.stream().filter(p -> included.contains(p.id)).count(), pages.size()), w), x + 2, y + 2, Theme.MUTED);
        k.list(pageScroll, pages, x, y + 14, w, h - 32, PAGE_ROW_H, (page, i, rx, ry, rw) -> {
            if (k.checkbox(k.fit(page.name, rw - 26), rx, ry, rw, PAGE_ROW_H, included.contains(page.id), () -> {
                Set<String> ids = new HashSet<>(included);
                if (!ids.remove(page.id)) ids.add(page.id);
                choose(ids);
            })) k.tooltip = List.of(Component.literal(page.name));
        });
        int half = (w - 4) / 2;
        k.button(tr("global_balance.select_all"), x, y + h - 14, half, 14, () -> choose(pages.stream().map(p -> p.id).toList()));
        k.button(tr("global_balance.deselect_all"), x + w - half, y + h - 14, half, 14, () -> choose(Set.of()));
    }

    /** Filter buttons from the left and the search box in the space that is left. */
    private void drawFilters(Kit k, int x, int y, int w, String[] labels) {
        int fx = x;
        for (int i = 0; i < labels.length; i++) {
            int index = i, fw = k.font.width(labels[i]) + 8;
            k.tab(labels[i], fx, y, fw, 14, filter == i, () -> {
                filter = index;
                rowScroll.toTop();
            });
            fx += fw + 2;
        }
        int searchW = Math.min(130, x + w - fx - 4);
        if (searchW > 30) k.input(searchBox, x + w - searchW, y, searchW, 14);
    }

    private boolean searchMatches(String name) {
        return name.toLowerCase(Locale.ROOT).contains(searchBox.getValue().trim().toLowerCase(Locale.ROOT));
    }

    // ---------------------------------------------------------------- Totals

    private void drawTotals(Kit k, int x, int y, int w, int h) {
        double gen = totals.totalGeneratedEUt(), drain = totals.totalConsumedEUt(), net = gen - drain;
        boolean even = Math.abs(net) < 0.001;
        String power = tr(even ? "global_balance.power_balanced" : net > 0 ? "global_balance.power_surplus" : "global_balance.power_deficit");
        if (!even) power += ": " + (net > 0 ? "+" : "") + CoreUtil.Numbers.formatEUt(net);
        int end = k.text(power, x + 2, y + 2, even ? Theme.INPUT : net > 0 ? Theme.POWER : Theme.PROBLEM);
        k.text("+" + CoreUtil.Numbers.formatCompactNumber(gen) + " -" + CoreUtil.Numbers.formatCompactNumber(drain), end + 8, y + 2, Theme.FAINT);
        if (k.hover(x + 2, y, end - x, 12)) {
            CoreModelTypes.Voltage tier = totals.highestVoltageTier() != null ? totals.highestVoltageTier() : CoreModelTypes.Voltage.LV;
            k.tooltip = List.of(
                    line(tr("global_balance.power_made"), String.format(Locale.ROOT, "%,.2f EU/t", gen), Theme.POWER),
                    line(tr("global_balance.power_used"), String.format(Locale.ROOT, "%,.2f EU/t", drain), Theme.PROBLEM),
                    line(tr("global_balance.power_net"), String.format(Locale.ROOT, "%,.2f EU/t (%,.2fA %s)", net, Math.abs(net) / tier.voltage, tier.name), Theme.TEXT));
        }
        String machines = tr("summary.machines") + ": " + String.format(Locale.ROOT, "%,d", totals.totalMachineCount());
        int machinesX = k.textRight(machines, x + w - 2, y + 2, Theme.MUTED);
        if (k.hover(machinesX, y, x + w - machinesX, 12) && !totals.machineBreakdown().isEmpty()) {
            k.tooltip = new ArrayList<>(List.of(line(tr("total_machines_breakdown"), Theme.TEXT)));
            totals.machineBreakdown().forEach((name, count) -> k.tooltip.add(line(name, String.valueOf(count), Theme.TEXT)));
        }

        int deficits = totals.rawInputs().size(), surplus = totals.netOutputs().size(), balanced = totals.fullyBalanced().size();
        drawFilters(k, x, y + 14, w, new String[] {
            tr("addon_cat.all") + " (" + (deficits + surplus + balanced) + ")", tr("global_balance.tab_deficits") + " (" + deficits + ")",
            tr("global_balance.tab_surplus") + " (" + surplus + ")", tr("global_balance.tab_balanced") + " (" + balanced + ")"
        });
        List<TotalsRow> rows = totalsRows();
        k.list(rowScroll, rows, x, y + 32, w, h - 32, ROW_H, (row, i, rx, ry, rw) -> drawTotalsRow(k, row, rx, ry, rw));
        if (rows.isEmpty()) k.text(tr("none"), x + 8, y + 40, Theme.FAINT);
    }

    private List<TotalsRow> totalsRows() {
        List<TotalsRow> rows = new ArrayList<>();
        totals.rawInputs().forEach((stack, rate) -> rows.add(new TotalsRow(stack, -rate, rateOf(totals.totalProduction(), stack), rateOf(totals.totalConsumption(), stack), Status.DEFICIT)));
        totals.netOutputs().forEach((stack, rate) -> rows.add(new TotalsRow(stack, rate, rateOf(totals.totalProduction(), stack), rateOf(totals.totalConsumption(), stack), Status.SURPLUS)));
        totals.fullyBalanced().forEach((stack, rate) -> rows.add(new TotalsRow(stack, 0, rate, rate, Status.BALANCED)));
        rows.removeIf(r -> (filter != 0 && filter != r.status.ordinal() + 1) || !searchMatches(r.stack.getDisplayName()));
        return rows;
    }

    private static double rateOf(Map<CoreModelRecipe.Stack, Double> rates, CoreModelRecipe.Stack stack) {
        for (var e : rates.entrySet()) {
            if (e.getKey().equals(stack) || e.getKey().matchesOrAlternative(stack) || stack.matchesOrAlternative(e.getKey())) return e.getValue();
        }
        return 0;
    }

    /** Name, then what is made and used, then the net rate in red, green or blue. */
    private void drawTotalsRow(Kit k, TotalsRow row, int x, int y, int w) {
        CoreModelRecipe.Stack stack = row.stack;
        boolean hov = k.row(x, y, w, ROW_H, false, () -> contributions.open(stack, totals.getContributionsFor(stack), row.net));
        ClientRender.Ingredients.render(k.g, stack, x + 4, y + 2);
        int color = switch (row.status) {
            case DEFICIT -> Theme.PROBLEM;
            case SURPLUS -> Theme.POWER;
            case BALANCED -> Theme.INPUT;
        };
        int netX = k.textRight((row.net > 0 ? "+" : "") + ClientGuiFormat.formatRate(row.net, stack), x + w - 6, y + 6, color);
        int flowX = k.textRight("(" + ClientGuiFormat.formatFlow(row.made, row.used, stack) + ")", Math.min(netX - 8, x + w - 80), y + 6, Theme.FAINT);
        k.text(k.fit(stack.getDisplayName(), flowX - x - 32), x + 24, y + 6, Theme.TEXT);
        if (!hov) return;
        k.tooltip = new ArrayList<>(List.of(Component.literal(stack.getDisplayName()),
                line(tr("global_balance.net_rate"), (row.net > 0 ? "+" : "") + ClientGuiFormat.formatExactRate(row.net, stack), color)));
        addRecirculation(k.tooltip, stack);
    }

    /** How much of the item goes round inside loops, if any. */
    private void addRecirculation(List<Component> tooltip, CoreModelRecipe.Stack stack) {
        double internal = 0, total = 0;
        for (CoreStoragePages.Page page : totals.selectedPages()) {
            for (var loop : CoreSolverEfficiency.precomputeDampedLoopMetas(page.graph, null)) {
                if (!loop.resource().matches(stack)) continue;
                double steady = loop.computeSteadyStateSupply(page.graph, null, null);
                internal += Math.max(0, steady - loop.computeExternalSupply(page.graph, null, null));
                total += steady;
            }
        }
        if (internal <= 0.0001) return;
        tooltip.add(line(tr("tooltip.internal_recirculation"), ClientGuiFormat.formatExactRate(internal, stack), Theme.INPUT));
        tooltip.add(line(tr("tooltip.total_recirculation_throughput"), ClientGuiFormat.formatExactRate(total, stack), Theme.POWER));
    }

    // ---------------------------------------------------------------- Parts

    private void drawParts(Kit k, int x, int y, int w, int h) {
        drawPartsButtons(k, x + w, y - 20);

        String dual = tr(dualLowerTierEnergyHatches ? "bom.dual_hatch_2x" : "bom.dual_hatch_1x");
        int dualW = k.font.width(dual) + 8, dualX = x + w - dualW;
        k.tab(dual, dualX, y - 1, dualW, 14, dualLowerTierEnergyHatches, () -> {
            dualLowerTierEnergyHatches = !dualLowerTierEnergyHatches;
            dirty = true;
        });
        String mode = "bom.hatch_tier." + hatchTierMode.name().toLowerCase(Locale.ROOT);
        int modeW = k.font.width(tr(mode)) + 8, modeX = dualX - modeW - 2;
        k.rightHit(modeX, y - 1, modeW, 14, () -> setHatchTierMode(hatchTierMode.previous()));
        if (k.tab(tr(mode), modeX, y - 1, modeW, 14, hatchTierMode != CoreCatalogParts.HatchTierMode.MATCH_MACHINE, () -> setHatchTierMode(hatchTierMode.next()))) {
            k.tooltip = List.of(line(tr("bom.hatch_tier.title"), tr(mode), Theme.SELECTED),
                    line(tr("bom.hatch_tier.desc." + hatchTierMode.name().toLowerCase(Locale.ROOT)), Theme.MUTED),
                    line(tr("bom.hatch_tier.cycle_hint"), Theme.FAINT));
        }
        int total = parts.totalUniqueItemTypes(), done = parts.getPreparedItems(prepared).size();
        String count = tr("bom.total_multiblocks", parts.totalMultiblockCount()) + ", "
                + (done > 0 ? tr("bom.unique_blocks_remaining", total - done, total) : tr("bom.total_unique_blocks", total));
        k.text(k.fit(count, modeX - x - 8), x + 2, y + 2, Theme.MUTED);

        drawFilters(k, x, y + 16, w, Arrays.stream(PART_FILTERS).map(f -> tr("bom.filter." + f)).toArray(String[]::new));

        int amountRight = x + w * 52 / 100, stacksX = amountRight + 10, usedX = stacksX + 72;
        int headerY = y + 34;
        k.text(tr("bom.col.item"), x + 38, headerY, Theme.FAINT);
        k.textRight(tr("bom.col.required"), amountRight, headerY, Theme.FAINT);
        k.text(tr("bom.col.stacks"), stacksX, headerY, Theme.FAINT);
        k.text(tr("bom.col.used_in"), usedX, headerY, Theme.FAINT);
        List<BOMItemEntry> rows = parts.aggregatedItems().stream()
                .filter(e -> (filter == 0 || e.category() == PART_CATEGORIES[filter])
                        && (searchMatches(e.displayName()) || searchMatches(e.itemId().toString()))).toList();
        k.list(rowScroll, rows, x, y + 44, w, h - 44, ROW_H, (entry, i, rx, ry, rw) -> drawPartsRow(k, entry, rx, ry, rw, amountRight, stacksX, usedX));
        if (rows.isEmpty()) k.text(tr("none"), x + 8, y + 52, Theme.FAINT);
    }

    private void setHatchTierMode(CoreCatalogParts.HatchTierMode mode) {
        hatchTierMode = mode;
        dirty = true;
    }

    /** Copy List, Register in EMI/JEI and Export to AE2, from the right. */
    private void drawPartsButtons(Kit k, int right, int y) {
        var viewer = Viewer.getActiveAdapter();
        boolean canRegister = viewer.isBoMGoalRegistrationSupported();
        int bx = right;
        if (canRegister) {
            String label = tr("emi".equals(viewer.getViewerId()) ? "bom.register_emi" : "bom.register_jei");
            bx -= k.font.width(label) + 12;
            k.button(label, bx, y, k.font.width(label) + 12, 16, Kit.Style.PRIMARY, this::registerGoal);
            bx -= 4;
        }
        String copy = tr("bom.copy_clipboard");
        bx -= k.font.width(copy) + 12;
        k.button(copy, bx, y, k.font.width(copy) + 12, 16, this::copyList);
        if (CoreUtil.ModCompat.isAe2Loaded() && CompatAe2Gui.PatternTerm.isPatternEncodingScreen(parent.previousScreen)) {
            String label = tr("bom.export_ae2");
            bx -= k.font.width(label) + 16;
            if (k.button(label, bx, y, k.font.width(label) + 12, 16, this::exportToAe2)) k.tooltip = List.of(Component.translatable("gui.gtcalcboard.bom.export_ae2.desc"));
        }
    }

    /** Clicking a row ticks the block off as prepared. */
    private void drawPartsRow(Kit k, BOMItemEntry entry, int x, int y, int w, int amountRight, int stacksX, int usedX) {
        boolean done = prepared.contains(entry.itemId());
        boolean hov = k.row(x, y, w, ROW_H, false, () -> {
            if (!prepared.remove(entry.itemId())) prepared.add(entry.itemId());
        });
        k.checkbox("", x - 2, y, 16, ROW_H, done, null);
        ItemStack item = entry.resolveItemStack();
        if (!item.isEmpty()) k.g.renderItem(item, x + 17, y + 2);
        String amount = String.format(Locale.ROOT, "%,d", entry.totalAmount());
        int amountX = k.textRight(amount, amountRight, y + 6, done ? Theme.FAINT : Theme.TEXT);
        int nameEnd = k.text(k.fit(entry.displayName(), amountX - x - 45), x + 37, y + 6, done ? Theme.FAINT : Theme.TEXT);
        if (done) k.g.fill(x + 37, y + 9, nameEnd, y + 10, Theme.FAINT);
        if (entry.stackCount() > 0) {
            k.text(entry.stackCount() + "×64" + (entry.remainder() > 0 ? " + " + entry.remainder() : ""), stacksX, y + 6, done ? Theme.FAINT : Theme.MUTED);
        }
        k.text(k.fit(String.join(", ", entry.usedByMachines()), x + w - usedX - 4), usedX, y + 6, done ? Theme.FAINT : Theme.MUTED);
        if (!hov) return;

        k.tooltip = new ArrayList<>(List.of(Component.literal(entry.displayName()), line(tr("bom.col.required"), amount, Theme.SELECTED)));
        if (entry.stackCount() > 0) k.tooltip.add(line(tr("bom.col.stacks"), entry.stackCount() + "×64 + " + entry.remainder(), Theme.TEXT));
        int category = Arrays.asList(PART_CATEGORIES).indexOf(entry.category());
        if (category > 0) k.tooltip.add(line(tr("bom.category"), tr("bom.filter." + PART_FILTERS[category]), Theme.TEXT));
        k.tooltip.add(line(tr("bom.col.used_in") + ":", Theme.MUTED));
        for (String machine : entry.usedByMachines()) k.tooltip.add(line("  " + machine, Theme.TEXT));
        if (done) k.tooltip.add(line(tr("bom.status_prepared"), Theme.POWER));
    }

    private void copyList() {
        Minecraft.getInstance().keyboardHandler.setClipboard(listAsMarkdown(parts, prepared));
        ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.bom_copied"));
    }

    private static String listAsMarkdown(CoreCatalogParts.Summary all, Set<ResourceLocation> preparedIds) {
        CoreCatalogParts.Summary remaining = all.filterPrepared(preparedIds);
        List<BOMItemEntry> done = all.getPreparedItems(preparedIds);
        StringBuilder sb = new StringBuilder("# Multiblock Parts List\n");
        sb.append(String.format(Locale.ROOT, "Multiblocks: %d | Block types: %d", all.totalMultiblockCount(), all.totalUniqueItemTypes()));
        if (!done.isEmpty()) sb.append(String.format(Locale.ROOT, " (Remaining: %d, Prepared: %d)", remaining.totalUniqueItemTypes(), done.size()));
        sb.append("\n\n");
        if (!done.isEmpty()) sb.append("### Remaining\n");
        appendTable(sb, remaining.aggregatedItems());
        if (!done.isEmpty()) {
            sb.append("\n### Prepared\n");
            appendTable(sb, done);
        }
        return sb.toString();
    }

    private static void appendTable(StringBuilder sb, List<BOMItemEntry> items) {
        sb.append("| Block Name | Amount | Stacks | Used In |\n| :--- | :--- | :--- | :--- |\n");
        for (BOMItemEntry item : items) {
            sb.append(String.format(Locale.ROOT, "| %s | %d | %s | %s |\n",
                    item.displayName(), item.totalAmount(), item.formatStackCount(), String.join(", ", item.usedByMachines())));
        }
    }

    private void registerGoal() {
        CoreCatalogParts.Summary remaining = parts.filterPrepared(prepared);
        if (remaining.totalUniqueItemTypes() > 0) Viewer.getActiveAdapter().registerBoMGoal(remaining);
        else ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.bom_all_prepared"));
    }

    private void exportToAe2() {
        if (!CompatAe2Gui.Transfer.transferBoMToPatternTerminal(parent.previousScreen, parts, prepared)) {
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.bom.export_ae2_empty"));
            return;
        }
        Minecraft.getInstance().player.displayClientMessage(Component.translatable("gui.gtcalcboard.bom.export_ae2_success"), true);
        close();
        parent.onClose();
    }

    // ---------------------------------------------------------------- input

    @Override
    public boolean closesOnOutsideClick() {
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return contributions.visible ? contributions.mouseClicked(mouseX, mouseY, button, parent.width, parent.height) : super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!contributions.visible) return super.mouseScrolled(mouseX, mouseY, delta);
        contributions.mouseScrolled(mouseX, mouseY, delta, parent.width, parent.height);
        return true;
    }

    /** The key of the open tab closes the pop-up; the other tab's key switches to it. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (contributions.visible) return contributions.keyPressed(keyCode, scanCode, modifiers);
        boolean tabKey = (keyCode == GLFW.GLFW_KEY_B || keyCode == GLFW.GLFW_KEY_M) && (modifiers & GLFW.GLFW_MOD_CONTROL) == 0;
        if (!tabKey || kit.focused() != null) return super.keyPressed(keyCode, scanCode, modifiers);
        Tab t = Tab.forKey(keyCode, (modifiers & GLFW.GLFW_MOD_SHIFT) != 0);
        if (t == tab) close();
        else if (t == Tab.TOTALS || CoreUtil.ModCompat.isBoMSupported()) showTab(t);
        return true;
    }
}
