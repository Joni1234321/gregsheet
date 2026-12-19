package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

/**
 * Manages pages, open tabs, folders, and page lifecycle events for the Calculator Board.
 */
public class CoreStoragePages {

    private final List<Page> pages = new ArrayList<>();
    private int activePageIndex = 0;
    private final List<String> openPageIds = new ArrayList<>();

    private final List<CoreStorage.FolderListener> folderChangeListeners = new CopyOnWriteArrayList<>();
    private final List<CoreStorage.PageListener> pageLifecycleListeners = new CopyOnWriteArrayList<>();
    private Consumer<Page> pageRemovalListener = null;

    public CoreStoragePages() {
        resetToDefault();
    }

    public void resetToDefault() {
        this.pages.clear();
        this.pages.add(Page.createDefault("Page 1"));
        this.activePageIndex = 0;
        this.openPageIds.clear();
        this.openPageIds.add(this.pages.get(0).getId());
    }

    public List<Page> getPages() {
        if (pages.isEmpty()) {
            pages.add(Page.createDefault("Page 1"));
        }
        if (hasAnyModuleSubPage()) {
            cleanupOrphanSubpages();
        }
        return pages;
    }

    private boolean hasAnyModuleSubPage() {
        for (Page p : pages) {
            if (p.isModuleSubPage()) {
                return true;
            }
        }
        return false;
    }

    public int getActivePageIndex() {
        if (activePageIndex < 0 || activePageIndex >= pages.size()) {
            activePageIndex = 0;
        }
        return activePageIndex;
    }

    public Page getActivePage() {
        if (pages.isEmpty()) {
            pages.add(Page.createDefault("Page 1"));
            activePageIndex = 0;
        }
        if (activePageIndex < 0 || activePageIndex >= pages.size()) {
            activePageIndex = 0;
        }
        return pages.get(activePageIndex);
    }

    public CoreModelGraph getActiveGraph() {
        return getActivePage().getGraph();
    }

    public Page addPage(String name) {
        return addPage(name, "");
    }

    public Page addPage(String name, String folderPath) {
        String finalName = (name != null && !name.trim().isEmpty()) ? name.trim() : "Page " + (pages.size() + 1);
        Page newPage = Page.createDefault(finalName);
        if (folderPath != null) {
            newPage.setFolderPath(folderPath);
        }
        addPage(newPage);
        return newPage;
    }

    public void addPage(Page page) {
        if (page == null) return;
        pages.add(page);
        int idx = pages.size() - 1;
        if (!page.isModuleSubPage()) {
            activePageIndex = idx;
            if (!openPageIds.contains(page.getId())) {
                openPageIds.add(page.getId());
                notifyTabOpened(page, page.getId());
            }
        }
        for (CoreStorage.PageListener l : pageLifecycleListeners) {
            try {
                l.onPageAdded(page, idx);
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
    }

    public void setActivePageIndex(int index) {
        switchPage(index);
    }

    public void setPageRemovalListener(Consumer<Page> listener) {
        this.pageRemovalListener = listener;
    }

    public boolean removePage(int index) {
        if (index < 0 || index >= pages.size()) {
            return false;
        }
        if (pages.size() <= 1) {
            if (pages.get(0).isModuleSubPage()) {
                cleanupOrphanSubpages();
                return true;
            }
            pages.get(0).getGraph().clear();
            return false;
        }

        Page removed = pages.remove(index);
        openPageIds.remove(removed.getId());
        if (activePageIndex >= pages.size()) {
            activePageIndex = pages.size() - 1;
        }
        if (removed.isModuleSubPage() && removed.getParentPageId() != null) {
            getPage(removed.getParentPageId()).ifPresent(parent -> {
                int pIdx = pages.indexOf(parent);
                if (pIdx >= 0) {
                    activePageIndex = pIdx;
                }
            });
        }
        if (openPageIds.isEmpty() && !pages.isEmpty()) {
            openPageIds.add(getActivePage().getId());
        }
        if (pageRemovalListener != null) {
            pageRemovalListener.accept(removed);
        }
        for (CoreStorage.PageListener l : pageLifecycleListeners) {
            dispatchPageRemoved(l, removed, index);
        }

        cleanupOrphanSubpages();
        return true;
    }

    public void cleanupOrphanSubpages() {
        if (pages.isEmpty()) {
            resetToDefault();
            return;
        }
        Set<String> validPageIds = collectValidPageIds();
        pruneOrphanSubpages(validPageIds);
        ensureMainPageInvariant();
        sanitizeActivePageAndTabs();
    }

    private Set<String> collectValidPageIds() {
        Set<String> validPageIds = new HashSet<>();
        for (Page p : pages) {
            if (!p.isModuleSubPage()) {
                validPageIds.add(p.getId());
            }
        }
        boolean changed = true;
        while (changed) {
            changed = expandValidSubPageIds(validPageIds);
        }
        return validPageIds;
    }

    private boolean expandValidSubPageIds(Set<String> validPageIds) {
        boolean expanded = false;
        for (Page p : pages) {
            if (!p.isModuleSubPage() || validPageIds.contains(p.getId())) {
                continue;
            }
            String parentId = p.getParentPageId();
            if (parentId != null && !parentId.isEmpty() && validPageIds.contains(parentId)) {
                validPageIds.add(p.getId());
                expanded = true;
            }
        }
        return expanded;
    }

    private void pruneOrphanSubpages(Set<String> validPageIds) {
        List<Page> orphans = new ArrayList<>();
        for (Page p : pages) {
            if (p.isModuleSubPage() && !validPageIds.contains(p.getId())) {
                orphans.add(p);
            }
        }
        for (Page orphan : orphans) {
            removeOrphanPage(orphan);
        }
    }

    private void removeOrphanPage(Page orphan) {
        int idx = pages.indexOf(orphan);
        pages.remove(orphan);
        openPageIds.remove(orphan.getId());
        if (pageRemovalListener != null) {
            pageRemovalListener.accept(orphan);
        }
        for (CoreStorage.PageListener l : pageLifecycleListeners) {
            dispatchPageRemoved(l, orphan, idx);
        }
    }

    private void dispatchPageRemoved(CoreStorage.PageListener listener, Page removed, int index) {
        try {
            listener.onPageRemoved(removed, index);
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    private void ensureMainPageInvariant() {
        boolean hasMainPage = false;
        for (Page p : pages) {
            if (!p.isModuleSubPage()) {
                hasMainPage = true;
                break;
            }
        }
        if (hasMainPage) return;

        for (Page sub : new ArrayList<>(pages)) {
            openPageIds.remove(sub.getId());
            if (pageRemovalListener != null) {
                pageRemovalListener.accept(sub);
            }
        }
        pages.clear();
        Page defaultPage = Page.createDefault("Page 1");
        pages.add(defaultPage);
        activePageIndex = 0;
        openPageIds.clear();
        openPageIds.add(defaultPage.getId());
    }

    private void sanitizeActivePageAndTabs() {
        if (activePageIndex < 0 || activePageIndex >= pages.size()) {
            activePageIndex = 0;
        }
        openPageIds.removeIf(id -> getPage(id).isEmpty());
        if (openPageIds.isEmpty() && !pages.isEmpty()) {
            openPageIds.add(getActivePage().getId());
        }
    }

    public boolean removePage(String pageId) {
        if (pageId == null || pageId.isEmpty()) return false;
        for (int i = 0; i < pages.size(); i++) {
            if (pages.get(i).getId().equals(pageId)) {
                return removePage(i);
            }
        }
        return false;
    }

    public boolean removePage(Page page) {
        if (page == null) return false;
        int idx = pages.indexOf(page);
        if (idx >= 0) {
            return removePage(idx);
        }
        return false;
    }

    public void switchPage(int index) {
        if (index >= 0 && index < pages.size() && index != activePageIndex) {
            Page prev = getActivePage();
            this.activePageIndex = index;
            Page cur = getActivePage();
            if (!openPageIds.contains(cur.getId())) {
                openPageIds.add(cur.getId());
                notifyTabOpened(cur, cur.getId());
            }
            for (CoreStorage.PageListener l : pageLifecycleListeners) {
                try {
                    l.onPageSwitched(prev, cur, index);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        }
    }

    public void renamePage(int index, String newName) {
        if (index >= 0 && index < pages.size()) {
            pages.get(index).setName(newName);
        }
    }

    public void setFolderPath(int index, String folderPath) {
        if (index >= 0 && index < pages.size()) {
            pages.get(index).setFolderPath(folderPath);
        }
    }

    public Optional<Page> getPage(String pageId) {
        if (pageId == null || pageId.isEmpty()) return Optional.empty();
        for (Page page : pages) {
            if (page.getId().equals(pageId)) {
                return Optional.of(page);
            }
        }
        return Optional.empty();
    }

    public List<String> getOpenPageIds() {
        if (openPageIds.isEmpty()) {
            openPageIds.add(getActivePage().getId());
        }
        return Collections.unmodifiableList(openPageIds);
    }

    public List<Page> getOpenPages() {
        List<Page> list = new ArrayList<>();
        for (String id : getOpenPageIds()) {
            getPage(id).ifPresent(list::add);
        }
        if (list.isEmpty()) {
            Page active = getActivePage();
            list.add(active);
            if (!openPageIds.contains(active.getId())) {
                openPageIds.add(active.getId());
            }
        }
        return list;
    }

    public boolean openPage(String pageId) {
        if (pageId == null || pageId.isEmpty()) return false;
        Optional<Page> opt = getPage(pageId);
        if (opt.isEmpty()) return false;

        Page page = opt.get();
        if (!page.isModuleSubPage() && !openPageIds.contains(pageId)) {
            openPageIds.add(pageId);
            notifyTabOpened(page, pageId);
        }

        int index = pages.indexOf(page);
        if (index >= 0) {
            switchPage(index);
        }
        return true;
    }

    public boolean openPage(Page page) {
        if (page == null) return false;
        return openPage(page.getId());
    }

    public void closeTab(String pageId) {
        if (pageId == null || pageId.isEmpty()) return;
        int idx = openPageIds.indexOf(pageId);
        if (idx < 0) return;

        openPageIds.remove(idx);
        Optional<Page> closedOpt = getPage(pageId);
        closedOpt.ifPresent(p -> notifyTabClosed(p, pageId));

        if (openPageIds.isEmpty()) {
            if (!pages.isEmpty()) {
                openPage(pages.get(0).getId());
            }
            return;
        }

        if (getActivePage().getId().equals(pageId)) {
            int nextIdx = Math.min(idx, openPageIds.size() - 1);
            String nextId = openPageIds.get(nextIdx);
            openPage(nextId);
        }
    }

    public void closeOtherTabs(String keepPageId) {
        if (keepPageId == null || keepPageId.isEmpty()) return;
        List<String> toClose = new ArrayList<>(openPageIds);
        for (String id : toClose) {
            if (!id.equals(keepPageId)) {
                closeTab(id);
            }
        }
    }

    public void closeAllTabs() {
        openPageIds.clear();
        if (!pages.isEmpty()) {
            openPage(pages.get(0).getId());
        }
    }

    public boolean isTabOpen(String pageId) {
        return openPageIds.contains(pageId);
    }

    public List<String> getAllFolders() {
        Set<String> folders = new TreeSet<>();
        for (Page page : pages) {
            String fp = page.getFolderPath();
            if (fp != null && !fp.trim().isEmpty()) {
                folders.add(fp.trim());
            }
        }
        return new ArrayList<>(folders);
    }

    public List<Page> getPagesInFolder(String folderPath) {
        String target = folderPath != null ? folderPath.trim() : "";
        List<Page> list = new ArrayList<>();
        for (Page page : pages) {
            if (target.equalsIgnoreCase(page.getFolderPath().trim())) {
                list.add(page);
            }
        }
        return list;
    }

    public void movePageToFolder(int pageIndex, String newFolderPath) {
        if (pageIndex >= 0 && pageIndex < pages.size()) {
            Page page = pages.get(pageIndex);
            String oldFolder = page.getFolderPath();
            String newFolder = newFolderPath != null ? newFolderPath.trim() : "";
            page.setFolderPath(newFolder);
            for (CoreStorage.PageListener l : pageLifecycleListeners) {
                try {
                    l.onPageFolderChanged(page, oldFolder, newFolder);
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }
        }
    }

    public void renameFolder(String oldFolderPath, String newFolderPath) {
        if (oldFolderPath == null || oldFolderPath.trim().isEmpty()) return;
        String oldP = oldFolderPath.trim();
        String newP = newFolderPath != null ? newFolderPath.trim() : "";
        for (Page page : pages) {
            String curP = page.getFolderPath().trim();
            if (curP.equals(oldP)) {
                page.setFolderPath(newP);
            } else if (curP.startsWith(oldP + "/")) {
                page.setFolderPath(newP + curP.substring(oldP.length()));
            }
        }
        notifyFolderChanged(CoreStorage.FolderListener.FolderChangeEvent.renamed(oldP, newP));
    }

    public boolean moveFolder(String sourceFolderPath, String targetParentFolderPath) {
        if (sourceFolderPath == null || sourceFolderPath.trim().isEmpty()) return false;
        String src = sourceFolderPath.trim();
        String tgt = targetParentFolderPath != null ? targetParentFolderPath.trim() : "";

        if (tgt.equals(src) || tgt.startsWith(src + "/")) {
            return false;
        }

        int lastSlash = src.lastIndexOf('/');
        String simpleName = (lastSlash >= 0) ? src.substring(lastSlash + 1) : src;
        String newFolderPath = tgt.isEmpty() ? simpleName : (tgt + "/" + simpleName);

        if (newFolderPath.equals(src)) {
            return true;
        }

        renameFolder(src, newFolderPath);
        notifyFolderChanged(CoreStorage.FolderListener.FolderChangeEvent.moved(src, tgt));
        return true;
    }

    public void deleteFolder(String folderPath) {
        if (folderPath == null || folderPath.trim().isEmpty()) return;
        String target = folderPath.trim();
        for (Page page : pages) {
            String curP = page.getFolderPath().trim();
            if (curP.equals(target) || curP.startsWith(target + "/")) {
                page.setFolderPath("");
            }
        }
        notifyFolderChanged(CoreStorage.FolderListener.FolderChangeEvent.deleted(target));
    }

    public void addFolderChangeListener(CoreStorage.FolderListener listener) {
        if (listener != null) this.folderChangeListeners.add(listener);
    }

    public void removeFolderChangeListener(CoreStorage.FolderListener listener) {
        if (listener != null) this.folderChangeListeners.remove(listener);
    }

    public void addPageLifecycleListener(CoreStorage.PageListener listener) {
        if (listener != null) this.pageLifecycleListeners.add(listener);
    }

    public void removePageLifecycleListener(CoreStorage.PageListener listener) {
        if (listener != null) this.pageLifecycleListeners.remove(listener);
    }

    public void notifyFolderCreated(String folderPath) {
        if (folderPath != null && !folderPath.trim().isEmpty()) {
            notifyFolderChanged(CoreStorage.FolderListener.FolderChangeEvent.created(folderPath.trim()));
        }
    }

    private void notifyFolderChanged(CoreStorage.FolderListener.FolderChangeEvent event) {
        for (CoreStorage.FolderListener listener : folderChangeListeners) {
            try {
                listener.onFolderChanged(event);
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
    }

    private void notifyTabOpened(Page page, String pageId) {
        for (CoreStorage.PageListener listener : pageLifecycleListeners) {
            try {
                listener.onTabOpened(page, pageId);
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
    }

    private void notifyTabClosed(Page page, String pageId) {
        for (CoreStorage.PageListener listener : pageLifecycleListeners) {
            try {
                listener.onTabClosed(page, pageId);
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
    }

    public void serializeNBT(CompoundTag rootTag) {
        if (rootTag == null) return;
        ListTag pageList = new ListTag();
        for (Page page : pages) {
            pageList.add(page.serializeNBT());
        }
        rootTag.put("pages", pageList);
        rootTag.putInt("activePageIndex", getActivePageIndex());

        ListTag openTabsList = new ListTag();
        for (String id : getOpenPageIds()) {
            CompoundTag tabTag = new CompoundTag();
            tabTag.putString("id", id);
            openTabsList.add(tabTag);
        }
        rootTag.put("openTabs", openTabsList);
    }

    public void deserializeNBT(CompoundTag rootTag) {
        if (rootTag == null) return;
        if (rootTag.contains("pages", Tag.TAG_LIST)) {
            ListTag pageList = rootTag.getList("pages", Tag.TAG_COMPOUND);
            this.pages.clear();
            for (int i = 0; i < pageList.size(); i++) {
                this.pages.add(Page.deserializeNBT(pageList.getCompound(i)));
            }
            if (this.pages.isEmpty()) {
                this.pages.add(Page.createDefault("Page 1"));
            }
            this.activePageIndex = Math.max(0, Math.min(this.pages.size() - 1, rootTag.getInt("activePageIndex")));
        } else {
            CoreModelGraph loaded = CoreModelGraph.deserializeNBT(rootTag);
            this.pages.clear();
            Page p = Page.createDefault("Page 1");
            p.getGraph().copyFrom(loaded);
            if (rootTag.contains("panX")) p.setPanX(rootTag.getDouble("panX"));
            if (rootTag.contains("panY")) p.setPanY(rootTag.getDouble("panY"));
            if (rootTag.contains("zoom")) p.setZoom(rootTag.getDouble("zoom"));
            this.pages.add(p);
            this.activePageIndex = 0;
        }

        this.openPageIds.clear();
        if (rootTag.contains("openTabs", Tag.TAG_LIST)) {
            ListTag openTabsList = rootTag.getList("openTabs", Tag.TAG_COMPOUND);
            for (int i = 0; i < openTabsList.size(); i++) {
                String id = openTabsList.getCompound(i).getString("id");
                if (getPage(id).isPresent()) {
                    this.openPageIds.add(id);
                }
            }
        }
        cleanupOrphanSubpages();
        if (this.openPageIds.isEmpty() && !this.pages.isEmpty()) {
            this.openPageIds.add(getActivePage().getId());
        }
    }

    /**
     * Represents a single page / preset tab on the Calculator Board.
     * Each page holds its own CoreModelGraph, unique name, folder path, representative icon,
     * pinned state, and independent canvas viewport coordinates.
     */
    public static class Page {
        private final String id;
        private String name;
        private String folderPath = "";
        private ItemStack representativeIcon = ItemStack.EMPTY;
        private boolean isPinned = true;
        private boolean isFolderCollapsed = false;
        private CoreStorage.PageType pageType = CoreStorage.PageType.STANDARD;
        private String parentPageId = "";
        private String parentModuleNodeId = "";
        private CoreModelTypes.Voltage defaultVoltageTier = null;
        private boolean autoEquipEnergyHatches = true;

        private final CoreModelGraph graph;
        private double panX = 40.0;
        private double panY = 40.0;
        private double zoom = 1.0;
        private final com.gtceu.calcboard.CoreHistory historyManager = new com.gtceu.calcboard.CoreHistory();

        public Page(String id, String name, CoreModelGraph graph) {
            this.id = id != null ? id : UUID.randomUUID().toString();
            this.name = name != null && !name.isEmpty() ? name : "Page";
            this.graph = graph != null ? graph : new CoreModelGraph();
        }

        public Page(String name) {
            this(UUID.randomUUID().toString(), name, new CoreModelGraph());
        }

        public com.gtceu.calcboard.CoreHistory getHistoryManager() {
            return historyManager;
        }

        public static Page createDefault(String name) {
            return new Page(UUID.randomUUID().toString(), name, new CoreModelGraph());
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name != null && !name.isEmpty() ? name : "Page";
        }

        public String getFolderPath() {
            return folderPath != null ? folderPath : "";
        }

        public void setFolderPath(String folderPath) {
            this.folderPath = folderPath != null ? folderPath.trim() : "";
        }

        public ItemStack getRepresentativeIcon() {
            return representativeIcon != null ? representativeIcon : ItemStack.EMPTY;
        }

        public void setRepresentativeIcon(ItemStack representativeIcon) {
            this.representativeIcon = representativeIcon != null ? representativeIcon : ItemStack.EMPTY;
        }

        public boolean isPinned() {
            return isPinned;
        }

        public void setPinned(boolean pinned) {
            this.isPinned = pinned;
        }

        public boolean isFolderCollapsed() {
            return isFolderCollapsed;
        }

        public void setFolderCollapsed(boolean folderCollapsed) {
            this.isFolderCollapsed = folderCollapsed;
        }

        public CoreStorage.PageType getPageType() {
            return pageType != null ? pageType : CoreStorage.PageType.STANDARD;
        }

        public void setPageType(CoreStorage.PageType pageType) {
            this.pageType = pageType != null ? pageType : CoreStorage.PageType.STANDARD;
        }

        public boolean isModuleSubPage() {
            return pageType == CoreStorage.PageType.MODULE;
        }

        public String getParentPageId() {
            return parentPageId != null ? parentPageId : "";
        }

        public void setParentPageId(String parentPageId) {
            this.parentPageId = parentPageId != null ? parentPageId : "";
        }

        public String getParentModuleNodeId() {
            return parentModuleNodeId != null ? parentModuleNodeId : "";
        }

        public void setParentModuleNodeId(String parentModuleNodeId) {
            this.parentModuleNodeId = parentModuleNodeId != null ? parentModuleNodeId : "";
        }

        public ItemStack getEffectiveRepresentativeIcon() {
            if (representativeIcon != null && !representativeIcon.isEmpty()) {
                return representativeIcon;
            }
            if (graph == null) {
                return ItemStack.EMPTY;
            }

            CoreModelNode baseNode = graph.findBaseNode();
            ItemStack baseIcon = extractFirstOutputItem(baseNode);
            if (!baseIcon.isEmpty()) {
                return baseIcon;
            }

            if (!graph.getNodes().isEmpty()) {
                return extractFirstOutputItem(graph.getNodes().get(0));
            }

            return ItemStack.EMPTY;
        }

        private static ItemStack extractFirstOutputItem(CoreModelNode node) {
            if (node == null || node.getOutputs().isEmpty()) {
                return ItemStack.EMPTY;
            }
            CoreModelRecipe.Stack firstOut = node.getOutputs().get(0);
            if (firstOut == null || !firstOut.isItem() || firstOut.getId() == null) {
                return ItemStack.EMPTY;
            }
            var item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(firstOut.getId());
            if (item == null || item == net.minecraft.world.item.Items.AIR) {
                return ItemStack.EMPTY;
            }
            return new ItemStack(item);
        }

        public CoreModelGraph getGraph() {
            return graph;
        }

        public double getPanX() {
            return panX;
        }

        public void setPanX(double panX) {
            this.panX = panX;
        }

        public double getPanY() {
            return panY;
        }

        public void setPanY(double panY) {
            this.panY = panY;
        }

        public double getZoom() {
            return zoom;
        }

        public void setZoom(double zoom) {
            this.zoom = Math.max(0.2, Math.min(3.0, zoom));
        }

        public CoreModelTypes.Voltage getDefaultVoltageTier() {
            return defaultVoltageTier;
        }

        public void setDefaultVoltageTier(CoreModelTypes.Voltage defaultVoltageTier) {
            this.defaultVoltageTier = defaultVoltageTier;
        }

        public void cycleVoltageTier(boolean forward) {
            CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values();
            if (forward) {
                if (defaultVoltageTier == null) {
                    defaultVoltageTier = CoreModelTypes.Voltage.ULV;
                } else {
                    int nextOrdinal = defaultVoltageTier.ordinal() + 1;
                    defaultVoltageTier = (nextOrdinal < tiers.length) ? tiers[nextOrdinal] : null;
                }
            } else {
                if (defaultVoltageTier == null) {
                    defaultVoltageTier = tiers[tiers.length - 1];
                } else {
                    int prevOrdinal = defaultVoltageTier.ordinal() - 1;
                    defaultVoltageTier = (prevOrdinal >= 0) ? tiers[prevOrdinal] : null;
                }
            }
        }

        public boolean isAutoEquipEnergyHatches() {
            return autoEquipEnergyHatches;
        }

        public void setAutoEquipEnergyHatches(boolean autoEquipEnergyHatches) {
            this.autoEquipEnergyHatches = autoEquipEnergyHatches;
        }

        public Page copy() {
            Page clone = new Page(UUID.randomUUID().toString(), this.name, this.graph.copy());
            clone.folderPath = this.folderPath;
            clone.representativeIcon = this.representativeIcon.copy();
            clone.isPinned = this.isPinned;
            clone.isFolderCollapsed = this.isFolderCollapsed;
            clone.pageType = this.pageType;
            clone.parentPageId = this.parentPageId;
            clone.parentModuleNodeId = this.parentModuleNodeId;
            clone.panX = this.panX;
            clone.panY = this.panY;
            clone.zoom = this.zoom;
            clone.defaultVoltageTier = this.defaultVoltageTier;
            clone.autoEquipEnergyHatches = this.autoEquipEnergyHatches;
            return clone;
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", id);
            tag.putString("name", name);
            tag.putString("folderPath", getFolderPath());
            tag.putBoolean("isPinned", isPinned);
            tag.putBoolean("isFolderCollapsed", isFolderCollapsed);
            tag.putString("pageType", pageType.name());
            if (pageType == CoreStorage.PageType.MODULE) {
                tag.putString("parentPageId", parentPageId != null ? parentPageId : "");
                tag.putString("parentModuleNodeId", parentModuleNodeId != null ? parentModuleNodeId : "");
            }
            if (representativeIcon != null && !representativeIcon.isEmpty()) {
                tag.put("icon", representativeIcon.save(new CompoundTag()));
            }
            if (defaultVoltageTier != null) {
                tag.putString("defaultVoltageTier", defaultVoltageTier.name());
            }
            tag.putBoolean("autoEquipEnergyHatches", autoEquipEnergyHatches);
            tag.putDouble("panX", panX);
            tag.putDouble("panY", panY);
            tag.putDouble("zoom", zoom);
            tag.put("graph", graph.serializeNBT(panX, panY, zoom));
            return tag;
        }

        public static Page deserializeNBT(CompoundTag tag) {
            String id = tag.getString("id");
            String name = tag.getString("name");
            CoreModelGraph graph = tag.contains("graph") ? CoreModelGraph.deserializeNBT(tag.getCompound("graph")) : new CoreModelGraph();

            Page page = new Page(id, name, graph);
            if (tag.contains("pageType")) {
                try {
                    page.pageType = CoreStorage.PageType.valueOf(tag.getString("pageType"));
                } catch (Throwable ignored) {}
            }
            if (tag.contains("parentPageId")) page.parentPageId = tag.getString("parentPageId");
            if (tag.contains("parentModuleNodeId")) page.parentModuleNodeId = tag.getString("parentModuleNodeId");
            if (tag.contains("folderPath")) page.folderPath = tag.getString("folderPath");
            if (tag.contains("isPinned")) page.isPinned = tag.getBoolean("isPinned");
            if (tag.contains("isFolderCollapsed")) page.isFolderCollapsed = tag.getBoolean("isFolderCollapsed");
            if (tag.contains("icon", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                page.representativeIcon = ItemStack.of(tag.getCompound("icon"));
            }
            if (tag.contains("defaultVoltageTier")) {
                try {
                    page.defaultVoltageTier = CoreModelTypes.Voltage.valueOf(tag.getString("defaultVoltageTier"));
                } catch (Throwable ignored) {}
            }
            if (tag.contains("autoEquipEnergyHatches")) {
                page.autoEquipEnergyHatches = tag.getBoolean("autoEquipEnergyHatches");
            }
            if (tag.contains("panX")) page.panX = tag.getDouble("panX");
            if (tag.contains("panY")) page.panY = tag.getDouble("panY");
            if (tag.contains("zoom")) page.zoom = Math.max(0.2, Math.min(3.0, tag.getDouble("zoom")));
            return page;
        }
    }
}
