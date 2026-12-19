package com.gtceu.calcboard;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import com.gtceu.calcboard.ClientGui.Theme;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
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
    public static Map<String, ClientSearch.CategoryInfo> LAST_DISCOVERED = null;

    public boolean visible = false;
    public final EditBox searchBox;
    private final ClientDialog.Kit kit = new ClientDialog.Kit();
    private final List<CategoryEntry> allCategories = new ArrayList<>();
    private final List<CategoryEntry> filteredCategories = new ArrayList<>();
    private int scrollOffset = 0;
    public Runnable onFilterChanged;

    public ClientSearchFilter() {
        searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 100, 14, Component.translatable("gui.gtcalcboard.search"));
        searchBox.setMaxLength(256);
        searchBox.setBordered(false);
        searchBox.setTextColor(Theme.TEXT);
        searchBox.setResponder(this::applyFilter);
        searchBox.setHint(Component.translatable("gui.gtcalcboard.filter.search_hint"));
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

        ClientDialog.Kit k = kit.begin(graphics, mouseX, mouseY);
        Font font = k.font;
        Layout l = layout(font, screenW, screenH);
        int x = l.x(), y = l.y(), w = l.w();

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 1000);

        k.frame(x, y, w, l.h(), Component.translatable("gui.gtcalcboard.filter.title").getString());
        k.closeBox(x + w - 18, y + 3, this::close);

        // All / None / Defaults, then the category search box
        int btnY = y + 26;
        for (int i = 0; i < 3; i++) {
            int preset = i;
            k.button(PRESETS[i].getString(), l.btnX()[i], btnY, l.btnW()[i], 14, () -> applyPreset(preset));
        }
        int boxX = l.btnX()[2] + l.btnW()[2] + 6;
        int boxW = x + w - 8 - boxX;
        k.box(boxX, btnY, boxW, 14, Theme.BAR, searchBox.isFocused() ? Theme.HOVER_LINE : Theme.CARD_LINE);
        searchBox.setX(boxX + 4);
        searchBox.setY(btnY + 3);
        searchBox.setWidth(boxW - 8);
        searchBox.render(graphics, mouseX, mouseY, 0);

        // The categories, each a checkbox row with its recipe count
        int listX = l.listX(), listY = l.listY(), listW = l.listW(), listH = l.listH();
        k.box(listX, listY, listW, listH, Theme.BAR, Theme.LINE);
        int rows = visibleRows(l);
        int maxScroll = Math.max(0, filteredCategories.size() - rows);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));
        Config config = Config.getInstance();
        if (filteredCategories.isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.no_matching_recipes").getString(), listX + listW / 2, listY + listH / 2 - 4, Theme.MUTED);
        }
        for (int i = 0; i < rows && scrollOffset + i < filteredCategories.size(); i++) {
            CategoryEntry entry = filteredCategories.get(scrollOffset + i);
            int rowY = listY + i * ROW_HEIGHT;
            boolean included = !config.isCategoryExcluded(entry.id());
            k.row(listX + 1, rowY + 1, listW - 2, ROW_HEIGHT - 1, false, null);
            k.checkbox(font.plainSubstrByWidth(entry.displayName(), listW - 70), listX, rowY, listW, ROW_HEIGHT, included, () -> {
                config.setCategoryExcluded(entry.id(), included);
                changed();
            });
            k.textRight(String.valueOf(entry.count()), listX + listW - 8, rowY + 5, Theme.FAINT);
        }
        if (maxScroll > 0) {
            int trackH = listH - 4;
            int barH = Math.max(12, rows * trackH / filteredCategories.size());
            int barY = listY + 2 + scrollOffset * (trackH - barH) / maxScroll;
            int barX = listX + listW - 4;
            graphics.fill(barX, listY + 2, barX + 3, listY + 2 + trackH, Theme.LINE);
            graphics.fill(barX, barY, barX + 3, barY + barH, Theme.HOVER_LINE);
        }

        boolean incUnsupp = config.includeUnsupported;
        boolean unsuppHover = k.checkbox(Component.translatable("gui.gtcalcboard.filter.include_unsupported").getString(),
                listX, l.unsuppY(), listW, 14, incUnsupp, () -> {
                    config.setIncludeUnsupported(!incUnsupp);
                    changed();
                });
        k.button(Component.translatable("gui.gtcalcboard.filter.done").getString(), l.doneX(), l.doneY(), 60, 16, ClientDialog.Kit.Style.PRIMARY, this::close);
        if (unsuppHover) {
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.filter.include_unsupported.desc"), mouseX, mouseY, screenW, screenH);
        }

        graphics.pose().popPose();
    }

    /** All, None or Defaults; while searching, All and None only touch the categories shown. */
    private void applyPreset(int i) {
        Config config = Config.getInstance();
        if (i == 2) {
            config.resetDefaults();
        } else if (!searchBox.getValue().trim().isEmpty()) {
            filteredCategories.forEach(c -> config.setCategoryExcluded(c.id(), i == 1));
        } else if (i == 0) {
            config.selectAll();
        } else {
            config.deselectAll(allCategories.stream().map(CategoryEntry::id).toList());
        }
        changed();
    }

    private void changed() {
        if (onFilterChanged != null) onFilterChanged.run();
    }

    private boolean close() {
        setVisible(false);
        changed();
        return true;
    }

    /** Left clicks go to the parts drawn; a click outside closes. The category search box keeps the typing focus. */
    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
        if (!visible) return false;
        Layout l = layout(Minecraft.getInstance().font, screenW, screenH);
        if (!in(mouseX, mouseY, l.x(), l.y(), l.w(), l.h())) return close();
        if (button == 0 && kit.click(mouseX, mouseY)) return true;
        searchBox.mouseClicked(mouseX, mouseY, button);
        searchBox.setFocused(true);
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
        public boolean includeUnsupported = false;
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
