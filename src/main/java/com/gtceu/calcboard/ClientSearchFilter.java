package com.gtceu.calcboard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * Modal dialog for toggling recipe category filters & blacklists with real-time category search.
 */
public class ClientSearchFilter {
    public record CategoryEntry(String id, String displayName, int count) {}

    private boolean visible = false;
    private final EditBox searchBox;
    private final List<CategoryEntry> allCategories = new ArrayList<>();
    private final List<CategoryEntry> filteredCategories = new ArrayList<>();
    private int scrollOffset = 0;
    private static final int ROW_HEIGHT = 18;
    private Runnable onFilterChanged;

    public ClientSearchFilter() {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc != null ? mc.font : null;
        if (font != null) {
            this.searchBox = new EditBox(font, 0, 0, 100, 14, Component.translatable("gui.gtcalcboard.search"));
            this.searchBox.setMaxLength(256);
            this.searchBox.setResponder(this::onSearchQueryChanged);
            this.searchBox.setHint(Component.translatable("gui.gtcalcboard.filter.search_hint"));
        } else {
            this.searchBox = null;
        }
    }

    public boolean isVisible() {
        return visible;
    }

    private static Map<String, ClientSearch.CategoryInfo> LAST_DISCOVERED = null;

    public static void updateDiscoveredCategories(Map<String, ClientSearch.CategoryInfo> discovered) {
        LAST_DISCOVERED = discovered;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
        if (visible) {
            scrollOffset = 0;
            searchBox.setValue("");
            searchBox.setFocused(true);
            if (LAST_DISCOVERED != null) {
                updateCategories(LAST_DISCOVERED);
            }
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
            for (Map.Entry<String, ClientSearch.CategoryInfo> entry : discovered.entrySet()) {
                allCategories.add(new CategoryEntry(entry.getKey(), entry.getValue().displayName(), entry.getValue().count()));
            }
            allCategories.sort(Comparator.comparing(CategoryEntry::displayName, String.CASE_INSENSITIVE_ORDER));
        }
        applyFilter(searchBox.getValue());
    }

    private void onSearchQueryChanged(String query) {
        applyFilter(query);
    }

    private void applyFilter(String query) {
        filteredCategories.clear();
        if (query == null || query.trim().isEmpty()) {
            filteredCategories.addAll(allCategories);
        } else {
            String lower = query.trim().toLowerCase(Locale.ROOT);
            for (CategoryEntry entry : allCategories) {
                if (entry.displayName().toLowerCase(Locale.ROOT).contains(lower)
                        || entry.id().toLowerCase(Locale.ROOT).contains(lower)) {
                    filteredCategories.add(entry);
                }
            }
        }
        scrollOffset = 0;
    }

    public void render(GuiGraphics graphics, int mouseX, int mouseY, int screenW, int screenH) {
        if (!visible) return;

        Font font = Minecraft.getInstance().font;
        int dialogW = Math.min(340, screenW - 20);
        int dialogH = Math.min(260, screenH - 20);
        int x = (screenW - dialogW) / 2;
        int y = (screenH - dialogH) / 2;

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 1000);

        // Semi-transparent backdrop & window background
        graphics.fill(0, 0, screenW, screenH, 0x99000000);
        graphics.fill(x, y, x + dialogW, y + dialogH, 0xFF14171E);
        graphics.renderOutline(x, y, dialogW, dialogH, 0xFF38BDF8);

        // Header
        graphics.fill(x, y, x + dialogW, y + 22, 0xFF1E293B);
        String title = "§6⚙ " + Component.translatable("gui.gtcalcboard.filter.title").getString();
        graphics.drawString(font, title, x + 8, y + 7, 0xFFFFFFFF, false);

        // Close [X]
        int closeX = x + dialogW - 16;
        int closeY = y + 6;
        boolean closeHover = mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12;
        graphics.drawString(font, "✕", closeX, closeY, closeHover ? 0xFFFF5555 : 0xFF94A3B8, false);

        // Preset Toolbar + Search Input Box: [All] [None] [Defaults] [Search...]
        int btnY = y + 26;
        int btnH = 14;

        int allW = font.width(Component.translatable("gui.gtcalcboard.filter.all").getString()) + 8;
        int allX = x + 8;
        renderSmallButton(graphics, font, allX, btnY, allW, btnH, Component.translatable("gui.gtcalcboard.filter.all").getString(), mouseX, mouseY);

        int noneW = font.width(Component.translatable("gui.gtcalcboard.filter.none").getString()) + 8;
        int noneX = allX + allW + 4;
        renderSmallButton(graphics, font, noneX, btnY, noneW, btnH, Component.translatable("gui.gtcalcboard.filter.none").getString(), mouseX, mouseY);

        int defW = font.width(Component.translatable("gui.gtcalcboard.filter.defaults").getString()) + 8;
        int defX = noneX + noneW + 4;
        renderSmallButton(graphics, font, defX, btnY, defW, btnH, Component.translatable("gui.gtcalcboard.filter.defaults").getString(), mouseX, mouseY);

        // Search Input Box
        int searchBoxX = defX + defW + 6;
        int searchBoxW = (x + dialogW - 8) - searchBoxX;
        if (searchBoxW > 40) {
            searchBox.setX(searchBoxX);
            searchBox.setY(btnY);
            searchBox.setWidth(searchBoxW);
            searchBox.setHeight(14);
            searchBox.render(graphics, mouseX, mouseY, 0);
        }

        // Category List Area
        int listX = x + 8;
        int listY = y + 44;
        int listW = dialogW - 16;
        int listH = dialogH - 90;

        graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF0B0F17);
        graphics.renderOutline(listX, listY, listW, listH, 0xFF1E293B);

        int visibleRows = Math.max(1, listH / ROW_HEIGHT);
        int maxScroll = Math.max(0, filteredCategories.size() - visibleRows);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));

        Config config = Config.getInstance();

        if (filteredCategories.isEmpty()) {
            graphics.drawCenteredString(font, "§7" + Component.translatable("gui.gtcalcboard.no_matching_recipes").getString(), listX + listW / 2, listY + listH / 2 - 4, 0xFF888888);
        } else {
            for (int i = 0; i < visibleRows; i++) {
                int idx = scrollOffset + i;
                if (idx >= filteredCategories.size()) break;

                CategoryEntry entry = filteredCategories.get(idx);
                int rowY = listY + i * ROW_HEIGHT;
                boolean rowHover = mouseX >= listX && mouseX <= listX + listW && mouseY >= rowY && mouseY <= rowY + ROW_HEIGHT;

                graphics.fill(listX + 1, rowY + 1, listX + listW - 1, rowY + ROW_HEIGHT - 1, rowHover ? 0xFF1E293B : (i % 2 == 0 ? 0xFF0F141F : 0xFF0B0F17));

                boolean included = !config.isCategoryExcluded(entry.id());

                // Checkbox icon
                String chkStr = included ? "§a[✔]" : "§c[  ]";
                graphics.drawString(font, chkStr, listX + 4, rowY + 5, 0xFFFFFFFF, false);

                // Category Display Name
                String nameStr = entry.displayName();
                int maxNameW = listW - 70;
                graphics.drawString(font, font.plainSubstrByWidth(nameStr, maxNameW), listX + 26, rowY + 5, included ? 0xFFFFFFFF : 0xFF64748B, false);

                // Recipe Count
                String countStr = "§8(" + entry.count() + ")";
                int countW = font.width(countStr);
                graphics.drawString(font, countStr, listX + listW - countW - 6, rowY + 5, 0xFF888888, false);
            }

            // Scrollbar
            if (filteredCategories.size() > visibleRows) {
                int scrollTrackH = listH - 4;
                int barH = Math.max(12, (int) ((double) visibleRows / filteredCategories.size() * scrollTrackH));
                int barY = listY + 2 + (int) ((double) scrollOffset / maxScroll * (scrollTrackH - barH));
                int barX = listX + listW - 4;
                graphics.fill(barX, barY, barX + 3, barY + barH, 0xFF38BDF8);
            }
        }

        // Include Unsupported Recipes Toggle Checkbox
        int unsuppY = listY + listH + 4;
        int unsuppH = 14;
        boolean unsuppHover = mouseX >= listX && mouseX <= listX + listW && mouseY >= unsuppY && mouseY <= unsuppY + unsuppH;
        if (unsuppHover) {
            graphics.fill(listX, unsuppY, listX + listW, unsuppY + unsuppH, 0xFF1E293B);
            graphics.renderOutline(listX, unsuppY, listW, unsuppH, 0xFF38BDF8);
        }
        boolean incUnsupp = config.isIncludeUnsupported();
        String unsuppChk = incUnsupp ? "§e[✔]" : "§8[  ]";
        graphics.drawString(font, unsuppChk, listX + 4, unsuppY + 3, 0xFFFFFFFF, false);
        String unsuppLabel = (incUnsupp ? "§f" : "§7") + Component.translatable("gui.gtcalcboard.filter.include_unsupported").getString();
        graphics.drawString(font, unsuppLabel, listX + 26, unsuppY + 3, incUnsupp ? 0xFFFFFFFF : 0xFFAAAAAA, false);

        if (unsuppHover) {
            String desc = Component.translatable("gui.gtcalcboard.filter.include_unsupported.desc").getString();
            com.gtceu.calcboard.ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal(desc), mouseX, mouseY, screenW, screenH);
        }

        // Done Footer Button
        int doneW = 60;
        int doneH = 16;
        int doneX = x + (dialogW - doneW) / 2;
        int doneY = y + dialogH - 20;
        boolean doneHover = mouseX >= doneX && mouseX <= doneX + doneW && mouseY >= doneY && mouseY <= doneY + doneH;
        graphics.fill(doneX, doneY, doneX + doneW, doneY + doneH, doneHover ? 0xFF2563EB : 0xFF1D4ED8);
        graphics.renderOutline(doneX, doneY, doneW, doneH, 0xFF38BDF8);
        graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.filter.done").getString(), doneX + doneW / 2, doneY + 4, 0xFFFFFFFF);

        graphics.pose().popPose();
    }

    private void renderSmallButton(GuiGraphics graphics, Font font, int x, int y, int w, int h, String text, int mouseX, int mouseY) {
        boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        graphics.fill(x, y, x + w, y + h, hov ? 0xFF334155 : 0xFF1E293B);
        graphics.renderOutline(x, y, w, h, 0xFF475569);
        graphics.drawCenteredString(font, text, x + w / 2, y + 3, hov ? 0xFFFFFFFF : 0xFF94A3B8);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
        if (!visible) return false;

        Font font = Minecraft.getInstance().font;
        int dialogW = Math.min(340, screenW - 20);
        int dialogH = Math.min(260, screenH - 20);
        int x = (screenW - dialogW) / 2;
        int y = (screenH - dialogH) / 2;

        // Close [X]
        int closeX = x + dialogW - 16;
        int closeY = y + 6;
        if (mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12) {
            setVisible(false);
            if (onFilterChanged != null) onFilterChanged.run();
            return true;
        }

        // Preset Toolbar: [All] [None] [Defaults]
        int btnY = y + 26;
        int btnH = 14;

        int allW = font.width(Component.translatable("gui.gtcalcboard.filter.all").getString()) + 8;
        int allX = x + 8;
        if (mouseX >= allX && mouseX <= allX + allW && mouseY >= btnY && mouseY <= btnY + btnH) {
            if (!searchBox.getValue().trim().isEmpty()) {
                filteredCategories.forEach(c -> Config.getInstance().setCategoryExcluded(c.id(), false));
            } else {
                Config.getInstance().selectAll(null);
            }
            if (onFilterChanged != null) onFilterChanged.run();
            return true;
        }

        int noneW = font.width(Component.translatable("gui.gtcalcboard.filter.none").getString()) + 8;
        int noneX = allX + allW + 4;
        if (mouseX >= noneX && mouseX <= noneX + noneW && mouseY >= btnY && mouseY <= btnY + btnH) {
            if (!searchBox.getValue().trim().isEmpty()) {
                filteredCategories.forEach(c -> Config.getInstance().setCategoryExcluded(c.id(), true));
            } else {
                List<String> allIds = allCategories.stream().map(CategoryEntry::id).toList();
                Config.getInstance().deselectAll(allIds);
            }
            if (onFilterChanged != null) onFilterChanged.run();
            return true;
        }

        int defW = font.width(Component.translatable("gui.gtcalcboard.filter.defaults").getString()) + 8;
        int defX = noneX + noneW + 4;
        if (mouseX >= defX && mouseX <= defX + defW && mouseY >= btnY && mouseY <= btnY + btnH) {
            Config.getInstance().resetDefaults();
            if (onFilterChanged != null) onFilterChanged.run();
            return true;
        }

        // Search Input Box Click
        searchBox.mouseClicked(mouseX, mouseY, button);

        // Category List Items
        int listX = x + 8;
        int listY = y + 44;
        int listW = dialogW - 16;
        int listH = dialogH - 90;

        if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
            int clickedRow = (int) ((mouseY - listY) / ROW_HEIGHT);
            int idx = scrollOffset + clickedRow;
            if (idx >= 0 && idx < filteredCategories.size()) {
                CategoryEntry entry = filteredCategories.get(idx);
                boolean excluded = Config.getInstance().isCategoryExcluded(entry.id());
                Config.getInstance().setCategoryExcluded(entry.id(), !excluded);
                if (onFilterChanged != null) onFilterChanged.run();
                return true;
            }
        }

        // Include Unsupported Recipes Toggle Checkbox
        int unsuppY = listY + listH + 4;
        int unsuppH = 14;
        if (mouseX >= listX && mouseX <= listX + listW && mouseY >= unsuppY && mouseY <= unsuppY + unsuppH) {
            Config cfg = Config.getInstance();
            cfg.setIncludeUnsupported(!cfg.isIncludeUnsupported());
            if (onFilterChanged != null) onFilterChanged.run();
            return true;
        }

        // Done Footer Button
        int doneW = 60;
        int doneH = 16;
        int doneX = x + (dialogW - doneW) / 2;
        int doneY = y + dialogH - 20;
        if (mouseX >= doneX && mouseX <= doneX + doneW && mouseY >= doneY && mouseY <= doneY + doneH) {
            setVisible(false);
            if (onFilterChanged != null) onFilterChanged.run();
            return true;
        }

        // Click outside closes dialog
        if (mouseX < x || mouseX > x + dialogW || mouseY < y || mouseY > y + dialogH) {
            setVisible(false);
            if (onFilterChanged != null) onFilterChanged.run();
            return true;
        }

        // Consume all clicks inside dialog window
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta, int screenW, int screenH) {
        if (!visible) return false;

        int dialogW = Math.min(340, screenW - 20);
        int dialogH = Math.min(260, screenH - 20);
        int x = (screenW - dialogW) / 2;
        int y = (screenH - dialogH) / 2;

        if (mouseX >= x && mouseX <= x + dialogW && mouseY >= y && mouseY <= y + dialogH) {
            int listH = dialogH - 90;
            int visibleRows = Math.max(1, listH / ROW_HEIGHT);
            int maxScroll = Math.max(0, filteredCategories.size() - visibleRows);
            scrollOffset = Math.max(0, Math.min(maxScroll, (int) (scrollOffset - delta * 2)));
        }
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (keyCode == 256) { // Escape
            setVisible(false);
            if (onFilterChanged != null) onFilterChanged.run();
            return true;
        }
        if (searchBox != null) {
            searchBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return true;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!visible) return false;
        return searchBox != null && searchBox.charTyped(codePoint, modifiers);
    }

    public EditBox getSearchBox() {
        return searchBox;
    }

    /**
     * Manages client-side recipe category blacklists/filters and persists to JSON.
     */
    public static class Config {
        public static final Set<String> DEFAULT_EXCLUSIONS = Set.of(
                "gtceu:world_interaction",
                "world_interaction",
                "gtceu:fluid_canning",
                "fluid_canning",
                "gtceu:fluid_encapsulation",
                "fluid_encapsulation"
        );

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
            if (listener != null && !changeListeners.contains(listener)) {
                changeListeners.add(listener);
            }
        }

        public void removeChangeListener(Runnable listener) {
            changeListeners.remove(listener);
        }

        private void notifyListeners() {
            for (Runnable listener : changeListeners) {
                try {
                    listener.run();
                } catch (Throwable ignored) {}
            }
        }

        public boolean isIncludeUnsupported() {
            return includeUnsupported;
        }

        public void setIncludeUnsupported(boolean include) {
            this.includeUnsupported = include;
            notifyListeners();
            save();
        }

        public boolean isCategoryExcluded(String categoryId) {
            if (categoryId == null || categoryId.isEmpty()) return false;
            String lower = categoryId.toLowerCase(Locale.ROOT);
            if (excludedCategories.contains(lower)) return true;

            if (categoryId.contains(":")) {
                String path = lower.substring(lower.indexOf(':') + 1);
                return excludedCategories.contains(path);
            }

            String suffix = ":" + lower;
            for (String exc : excludedCategories) {
                if (exc.endsWith(suffix)) return true;
            }
            return false;
        }

        public void setCategoryExcluded(String categoryId, boolean excluded) {
            if (categoryId == null || categoryId.isEmpty()) return;
            String lower = categoryId.toLowerCase(Locale.ROOT);
            if (excluded) {
                excludedCategories.add(lower);
                if (lower.contains(":")) {
                    excludedCategories.add(lower.substring(lower.indexOf(':') + 1));
                }
            } else {
                excludedCategories.remove(lower);
                if (lower.contains(":")) {
                    excludedCategories.remove(lower.substring(lower.indexOf(':') + 1));
                } else {
                    String suffix = ":" + lower;
                    excludedCategories.removeIf(s -> s.endsWith(suffix));
                }
            }
            notifyListeners();
            save();
        }

        public Set<String> getExcludedCategories() {
            return Collections.unmodifiableSet(excludedCategories);
        }

        public void resetDefaults() {
            excludedCategories.clear();
            excludedCategories.addAll(DEFAULT_EXCLUSIONS);
            includeUnsupported = false;
            notifyListeners();
            save();
        }

        public void selectAll(Collection<String> allCategories) {
            excludedCategories.clear();
            notifyListeners();
            save();
        }

        public void deselectAll(Collection<String> allCategories) {
            if (allCategories != null) {
                for (String cat : allCategories) {
                    addCategoryToExclusions(cat);
                }
            }
            notifyListeners();
            save();
        }

        private void addCategoryToExclusions(String cat) {
            if (cat == null) return;
            String lower = cat.toLowerCase(Locale.ROOT);
            excludedCategories.add(lower);
            if (lower.contains(":")) {
                excludedCategories.add(lower.substring(lower.indexOf(':') + 1));
            }
        }

        private File getConfigFile() {
            try {
                Class<?> pathsClass = Class.forName("net.minecraftforge.fml.loading.FMLPaths");
                Object configDirEnum = pathsClass.getField("CONFIGDIR").get(null);
                if (configDirEnum != null) {
                    Method getMethod = configDirEnum.getClass().getMethod("get");
                    Object pathObj = getMethod.invoke(configDirEnum);
                    if (pathObj instanceof Path p) {
                        return p.resolve("gtcalcboard_filters.json").toFile();
                    }
                }
            } catch (Throwable ignored) {}
            return new File("config/gtcalcboard_filters.json");
        }

        private static class ConfigData {
            public Set<String> excludedCategories;
            public Boolean includeUnsupported;
        }

        public void load() {
            File file = getConfigFile();
            if (!file.exists()) {
                return;
            }
            try (FileReader reader = new FileReader(file)) {
                com.google.gson.JsonElement element = com.google.gson.JsonParser.parseReader(reader);
                if (element.isJsonObject()) {
                    loadFromJsonObject(element);
                } else if (element.isJsonArray()) {
                    loadFromJsonArray(element);
                }
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }

        private void loadFromJsonObject(com.google.gson.JsonElement element) {
            ConfigData data = GSON.fromJson(element, ConfigData.class);
            if (data == null) {
                return;
            }
            setExcludedCategories(data.excludedCategories);
            if (data.includeUnsupported != null) {
                this.includeUnsupported = data.includeUnsupported;
            }
        }

        private void loadFromJsonArray(com.google.gson.JsonElement element) {
            Type type = new TypeToken<Set<String>>() {}.getType();
            Set<String> loaded = GSON.fromJson(element, type);
            setExcludedCategories(loaded);
        }

        private void setExcludedCategories(java.util.Collection<String> categories) {
            if (categories == null) {
                return;
            }
            excludedCategories.clear();
            for (String s : categories) {
                if (s != null) {
                    excludedCategories.add(s.toLowerCase(Locale.ROOT));
                }
            }
        }

        public void save() {
            File file = getConfigFile();
            try {
                if (file.getParentFile() != null && !file.getParentFile().exists()) {
                    file.getParentFile().mkdirs();
                }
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
