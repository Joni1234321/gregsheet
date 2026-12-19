package com.gtceu.calcboard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Dialog for choosing which recipe categories the search shows, with a category search box. */
public class ClientSearchFilter {
    private record CategoryEntry(String id, String displayName, int count) {}

    /** Where everything in the dialog sits. The three preset buttons are All, None and Defaults. */
    private record Layout(int x, int y, int w, int h, int[] btnX, int[] btnW, int listX, int listY, int listW, int listH) {
        int unsuppY() {
            return listY + listH + 4;
        }

        int doneX() {
            return x + (w - 60) / 2;
        }

        int doneY() {
            return y + h - 20;
        }
    }

    private static final Component[] PRESETS = {Component.translatable("gui.gtcalcboard.filter.all"),
            Component.translatable("gui.gtcalcboard.filter.none"), Component.translatable("gui.gtcalcboard.filter.defaults")};
    private static final int ROW_HEIGHT = 18;
    private static Map<String, ClientSearch.CategoryInfo> LAST_DISCOVERED = null;

    private boolean visible = false;
    private final EditBox searchBox;
    private final List<CategoryEntry> allCategories = new ArrayList<>();
    private final List<CategoryEntry> filteredCategories = new ArrayList<>();
    private int scrollOffset = 0;
    private Runnable onFilterChanged;

    public ClientSearchFilter() {
        searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 100, 14, Component.translatable("gui.gtcalcboard.search"));
        searchBox.setMaxLength(256);
        searchBox.setResponder(this::applyFilter);
        searchBox.setHint(Component.translatable("gui.gtcalcboard.filter.search_hint"));
    }

    public boolean isVisible() {
        return visible;
    }

    public static void updateDiscoveredCategories(Map<String, ClientSearch.CategoryInfo> discovered) {
        LAST_DISCOVERED = discovered;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
        if (visible) {
            scrollOffset = 0;
            searchBox.setValue("");
            searchBox.setFocused(true);
            if (LAST_DISCOVERED != null) updateCategories(LAST_DISCOVERED);
            applyFilter("");
        }
    }

    public void setOnFilterChanged(Runnable onFilterChanged) {
        this.onFilterChanged = onFilterChanged;
    }

    public void updateCategories(Map<String, ClientSearch.CategoryInfo> discovered) {
        LAST_DISCOVERED = discovered;
        allCategories.clear();
        if (discovered != null) {
            discovered.forEach((id, info) -> allCategories.add(new CategoryEntry(id, info.displayName(), info.count())));
            allCategories.sort(Comparator.comparing(CategoryEntry::displayName, String.CASE_INSENSITIVE_ORDER));
        }
        applyFilter(searchBox.getValue());
    }

    private void applyFilter(String query) {
        filteredCategories.clear();
        String lower = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (CategoryEntry entry : allCategories) {
            if (entry.displayName().toLowerCase(Locale.ROOT).contains(lower) || entry.id().toLowerCase(Locale.ROOT).contains(lower)) {
                filteredCategories.add(entry);
            }
        }
        scrollOffset = 0;
    }

    private Layout layout(Font font, int screenW, int screenH) {
        int w = Math.min(340, screenW - 20);
        int h = Math.min(260, screenH - 20);
        int x = (screenW - w) / 2;
        int y = (screenH - h) / 2;
        int[] btnX = new int[3], btnW = new int[3];
        int bx = x + 8;
        for (int i = 0; i < 3; i++) {
            btnX[i] = bx;
            btnW[i] = font.width(PRESETS[i].getString()) + 8;
            bx += btnW[i] + 4;
        }
        return new Layout(x, y, w, h, btnX, btnW, x + 8, y + 44, w - 16, h - 90);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private int visibleRows(Layout l) {
        return Math.max(1, l.listH() / ROW_HEIGHT);
    }

    public void render(GuiGraphics graphics, int mouseX, int mouseY, int screenW, int screenH) {
        if (!visible) return;

        Font font = Minecraft.getInstance().font;
        Layout l = layout(font, screenW, screenH);
        int x = l.x(), y = l.y(), dialogW = l.w();

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 1000);

        graphics.fill(0, 0, screenW, screenH, 0x99000000);
        graphics.fill(x, y, x + dialogW, y + l.h(), 0xFF14171E);
        graphics.renderOutline(x, y, dialogW, l.h(), 0xFF38BDF8);

        graphics.fill(x, y, x + dialogW, y + 22, 0xFF1E293B);
        graphics.drawString(font, "§6⚙ " + Component.translatable("gui.gtcalcboard.filter.title").getString(), x + 8, y + 7, 0xFFFFFFFF, false);

        int closeX = x + dialogW - 16;
        graphics.drawString(font, "✕", closeX, y + 6, in(mouseX, mouseY, closeX, y + 6, 12, 12) ? 0xFFFF5555 : 0xFF94A3B8, false);

        int btnY = y + 26;
        for (int i = 0; i < 3; i++) {
            int bx = l.btnX()[i], bw = l.btnW()[i];
            boolean hov = in(mouseX, mouseY, bx, btnY, bw, 14);
            graphics.fill(bx, btnY, bx + bw, btnY + 14, hov ? 0xFF334155 : 0xFF1E293B);
            graphics.renderOutline(bx, btnY, bw, 14, 0xFF475569);
            graphics.drawCenteredString(font, PRESETS[i].getString(), bx + bw / 2, btnY + 3, hov ? 0xFFFFFFFF : 0xFF94A3B8);
        }

        int searchBoxX = l.btnX()[2] + l.btnW()[2] + 6;
        int searchBoxW = (x + dialogW - 8) - searchBoxX;
        if (searchBoxW > 40) {
            searchBox.setX(searchBoxX);
            searchBox.setY(btnY);
            searchBox.setWidth(searchBoxW);
            searchBox.setHeight(14);
            searchBox.render(graphics, mouseX, mouseY, 0);
        }

        int listX = l.listX(), listY = l.listY(), listW = l.listW(), listH = l.listH();
        graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF0B0F17);
        graphics.renderOutline(listX, listY, listW, listH, 0xFF1E293B);

        int visibleRows = visibleRows(l);
        int maxScroll = Math.max(0, filteredCategories.size() - visibleRows);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));

        Config config = Config.getInstance();
        if (filteredCategories.isEmpty()) {
            graphics.drawCenteredString(font, "§7" + Component.translatable("gui.gtcalcboard.no_matching_recipes").getString(), listX + listW / 2, listY + listH / 2 - 4, 0xFF888888);
        } else {
            for (int i = 0; i < visibleRows && scrollOffset + i < filteredCategories.size(); i++) {
                CategoryEntry entry = filteredCategories.get(scrollOffset + i);
                int rowY = listY + i * ROW_HEIGHT;
                boolean rowHover = in(mouseX, mouseY, listX, rowY, listW, ROW_HEIGHT);
                graphics.fill(listX + 1, rowY + 1, listX + listW - 1, rowY + ROW_HEIGHT - 1, rowHover ? 0xFF1E293B : (i % 2 == 0 ? 0xFF0F141F : 0xFF0B0F17));

                boolean included = !config.isCategoryExcluded(entry.id());
                graphics.drawString(font, included ? "§a[✔]" : "§c[  ]", listX + 4, rowY + 5, 0xFFFFFFFF, false);
                graphics.drawString(font, font.plainSubstrByWidth(entry.displayName(), listW - 70), listX + 26, rowY + 5, included ? 0xFFFFFFFF : 0xFF64748B, false);
                String countStr = "§8(" + entry.count() + ")";
                graphics.drawString(font, countStr, listX + listW - font.width(countStr) - 6, rowY + 5, 0xFF888888, false);
            }

            if (filteredCategories.size() > visibleRows) {
                int trackH = listH - 4;
                int barH = Math.max(12, (int) ((double) visibleRows / filteredCategories.size() * trackH));
                int barY = listY + 2 + (int) ((double) scrollOffset / maxScroll * (trackH - barH));
                int barX = listX + listW - 4;
                graphics.fill(barX, barY, barX + 3, barY + barH, 0xFF38BDF8);
            }
        }

        int unsuppY = l.unsuppY();
        boolean unsuppHover = in(mouseX, mouseY, listX, unsuppY, listW, 14);
        if (unsuppHover) {
            graphics.fill(listX, unsuppY, listX + listW, unsuppY + 14, 0xFF1E293B);
            graphics.renderOutline(listX, unsuppY, listW, 14, 0xFF38BDF8);
        }
        boolean incUnsupp = config.isIncludeUnsupported();
        graphics.drawString(font, incUnsupp ? "§e[✔]" : "§8[  ]", listX + 4, unsuppY + 3, 0xFFFFFFFF, false);
        graphics.drawString(font, (incUnsupp ? "§f" : "§7") + Component.translatable("gui.gtcalcboard.filter.include_unsupported").getString(),
                listX + 26, unsuppY + 3, incUnsupp ? 0xFFFFFFFF : 0xFFAAAAAA, false);
        if (unsuppHover) {
            ClientRenderTooltips.Board.renderTooltip(graphics, font,
                    Component.literal(Component.translatable("gui.gtcalcboard.filter.include_unsupported.desc").getString()), mouseX, mouseY, screenW, screenH);
        }

        int doneX = l.doneX(), doneY = l.doneY();
        graphics.fill(doneX, doneY, doneX + 60, doneY + 16, in(mouseX, mouseY, doneX, doneY, 60, 16) ? 0xFF2563EB : 0xFF1D4ED8);
        graphics.renderOutline(doneX, doneY, 60, 16, 0xFF38BDF8);
        graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.filter.done").getString(), doneX + 30, doneY + 4, 0xFFFFFFFF);

        graphics.pose().popPose();
    }

    private void changed() {
        if (onFilterChanged != null) onFilterChanged.run();
    }

    private boolean close() {
        setVisible(false);
        changed();
        return true;
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
        if (!visible) return false;

        Layout l = layout(Minecraft.getInstance().font, screenW, screenH);
        int x = l.x(), y = l.y();
        if (in(mouseX, mouseY, x + l.w() - 16, y + 6, 12, 12)) return close();

        Config config = Config.getInstance();
        boolean searching = !searchBox.getValue().trim().isEmpty();
        for (int i = 0; i < 3; i++) {
            if (!in(mouseX, mouseY, l.btnX()[i], y + 26, l.btnW()[i], 14)) continue;
            if (i == 2) {
                config.resetDefaults();
            } else if (searching) {
                boolean exclude = i == 1;
                filteredCategories.forEach(c -> config.setCategoryExcluded(c.id(), exclude));
            } else if (i == 0) {
                config.selectAll();
            } else {
                config.deselectAll(allCategories.stream().map(CategoryEntry::id).toList());
            }
            changed();
            return true;
        }

        searchBox.mouseClicked(mouseX, mouseY, button);

        if (in(mouseX, mouseY, l.listX(), l.listY(), l.listW(), l.listH())) {
            int idx = scrollOffset + (int) ((mouseY - l.listY()) / ROW_HEIGHT);
            if (idx >= 0 && idx < filteredCategories.size()) {
                String id = filteredCategories.get(idx).id();
                config.setCategoryExcluded(id, !config.isCategoryExcluded(id));
                changed();
                return true;
            }
        }

        if (in(mouseX, mouseY, l.listX(), l.unsuppY(), l.listW(), 14)) {
            config.setIncludeUnsupported(!config.isIncludeUnsupported());
            changed();
            return true;
        }

        if (in(mouseX, mouseY, l.doneX(), l.doneY(), 60, 16) || !in(mouseX, mouseY, x, y, l.w(), l.h())) return close();
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta, int screenW, int screenH) {
        if (!visible) return false;
        Layout l = layout(Minecraft.getInstance().font, screenW, screenH);
        if (in(mouseX, mouseY, l.x(), l.y(), l.w(), l.h())) {
            int maxScroll = Math.max(0, filteredCategories.size() - visibleRows(l));
            scrollOffset = Math.max(0, Math.min(maxScroll, (int) (scrollOffset - delta * 2)));
        }
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (keyCode == 256) return close(); // Escape
        searchBox.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        return visible && searchBox.charTyped(codePoint, modifiers);
    }

    public EditBox getSearchBox() {
        return searchBox;
    }

    /** Which recipe categories are hidden, saved to a JSON file in the config folder. */
    public static class Config {
        private static final Set<String> DEFAULT_EXCLUSIONS = Set.of(
                "gtceu:world_interaction", "world_interaction",
                "gtceu:fluid_canning", "fluid_canning",
                "gtceu:fluid_encapsulation", "fluid_encapsulation");

        private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
        private static final Config INSTANCE = new Config();

        private final Set<String> excludedCategories = new HashSet<>(DEFAULT_EXCLUSIONS);
        private final List<Runnable> changeListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
        private boolean includeUnsupported = false;
        private boolean initialized = false;

        public static Config getInstance() {
            if (!INSTANCE.initialized) {
                INSTANCE.load();
                INSTANCE.initialized = true;
            }
            return INSTANCE;
        }

        public void addChangeListener(Runnable listener) {
            if (listener != null && !changeListeners.contains(listener)) changeListeners.add(listener);
        }

        private void changed() {
            for (Runnable listener : changeListeners) {
                try {
                    listener.run();
                } catch (Throwable ignored) {}
            }
            save();
        }

        public boolean isIncludeUnsupported() {
            return includeUnsupported;
        }

        void setIncludeUnsupported(boolean include) {
            includeUnsupported = include;
            changed();
        }

        public boolean isCategoryExcluded(String categoryId) {
            if (categoryId == null || categoryId.isEmpty()) return false;
            String lower = categoryId.toLowerCase(Locale.ROOT);
            if (excludedCategories.contains(lower)) return true;
            if (lower.contains(":")) return excludedCategories.contains(lower.substring(lower.indexOf(':') + 1));
            String suffix = ":" + lower;
            return excludedCategories.stream().anyMatch(exc -> exc.endsWith(suffix));
        }

        void setCategoryExcluded(String categoryId, boolean excluded) {
            if (categoryId == null || categoryId.isEmpty()) return;
            String lower = categoryId.toLowerCase(Locale.ROOT);
            if (excluded) {
                exclude(lower);
            } else {
                excludedCategories.remove(lower);
                if (lower.contains(":")) {
                    excludedCategories.remove(lower.substring(lower.indexOf(':') + 1));
                } else {
                    excludedCategories.removeIf(s -> s.endsWith(":" + lower));
                }
            }
            changed();
        }

        /** Adds the category and, for "mod:name", also the bare "name". */
        private void exclude(String lower) {
            excludedCategories.add(lower);
            if (lower.contains(":")) excludedCategories.add(lower.substring(lower.indexOf(':') + 1));
        }

        public Set<String> getExcludedCategories() {
            return Collections.unmodifiableSet(excludedCategories);
        }

        void resetDefaults() {
            excludedCategories.clear();
            excludedCategories.addAll(DEFAULT_EXCLUSIONS);
            includeUnsupported = false;
            changed();
        }

        void selectAll() {
            excludedCategories.clear();
            changed();
        }

        void deselectAll(Collection<String> categories) {
            for (String cat : categories) {
                if (cat != null) exclude(cat.toLowerCase(Locale.ROOT));
            }
            changed();
        }

        private static File configFile() {
            try {
                // Reflection, so this also works outside Forge (tests).
                Object configDir = Class.forName("net.minecraftforge.fml.loading.FMLPaths").getField("CONFIGDIR").get(null);
                if (configDir != null && configDir.getClass().getMethod("get").invoke(configDir) instanceof Path p) {
                    return p.resolve("gtcalcboard_filters.json").toFile();
                }
            } catch (Throwable ignored) {}
            return new File("config/gtcalcboard_filters.json");
        }

        private static class ConfigData {
            public Set<String> excludedCategories;
            public Boolean includeUnsupported;
        }

        private void load() {
            File file = configFile();
            if (!file.exists()) return;
            try (FileReader reader = new FileReader(file)) {
                JsonElement element = com.google.gson.JsonParser.parseReader(reader);
                Collection<String> loaded = null;
                if (element.isJsonObject()) {
                    ConfigData data = GSON.fromJson(element, ConfigData.class);
                    if (data != null) {
                        loaded = data.excludedCategories;
                        if (data.includeUnsupported != null) includeUnsupported = data.includeUnsupported;
                    }
                } else if (element.isJsonArray()) {
                    loaded = GSON.fromJson(element, new TypeToken<Set<String>>() {}.getType());
                }
                if (loaded != null) {
                    excludedCategories.clear();
                    for (String s : loaded) {
                        if (s != null) excludedCategories.add(s.toLowerCase(Locale.ROOT));
                    }
                }
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }

        private void save() {
            File file = configFile();
            try {
                if (file.getParentFile() != null && !file.getParentFile().exists()) file.getParentFile().mkdirs();
                try (FileWriter writer = new FileWriter(file)) {
                    ConfigData data = new ConfigData();
                    data.excludedCategories = new HashSet<>(excludedCategories);
                    data.includeUnsupported = includeUnsupported;
                    GSON.toJson(data, writer);
                }
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
    }
}
