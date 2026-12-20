package com.gtceu.calcboard;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
/** Manages pages, open tabs, folders, and page lifecycle events for the Calculator Board. */
public class CoreStoragePages {
    /** Where deleted pages go. Deleting a page in here removes it for good. */
    public static final String ARCHIVE = "Archive";
    /** Where a page goes when nothing gives it a folder: no page sits at the top level. */
    public static final String UNSORTED = "Unsorted";
    private final List<Page> pages = new ArrayList<>();
    private int activePageIndex = 0;
    private final List<String> openPageIds = new ArrayList<>();
    private final List<CoreStorage.FolderListener> folderChangeListeners = new CopyOnWriteArrayList<>();
    private final List<CoreStorage.PageListener> pageLifecycleListeners = new CopyOnWriteArrayList<>();
    public Consumer<Page> pageRemovalListener = null;
    public CoreStoragePages() { resetToDefault(); }

    public void resetToDefault() {
        pages.clear();
        pages.add(Page.createDefault("Page 1"));
        activePageIndex = 0;
        openPageIds.clear();
        openPageIds.add(pages.get(0).id);
    }

    public List<Page> getPages() {
        if (pages.isEmpty()) pages.add(Page.createDefault("Page 1"));
        if (pages.stream().anyMatch(Page::isModuleSubPage)) cleanupOrphanSubpages();
        return pages;
    }

    public int getActivePageIndex() {
        if (activePageIndex < 0 || activePageIndex >= pages.size()) activePageIndex = 0;
        return activePageIndex;
    }

    public Page getActivePage() {
        if (pages.isEmpty()) pages.add(Page.createDefault("Page 1"));
        return pages.get(getActivePageIndex());
    }

    public CoreModelGraph getActiveGraph() { return getActivePage().graph; }
    public Page addPage(String name) { return addPage(name, ""); }

    public Page addPage(String name, String folderPath) {
        Page newPage = Page.createDefault(name != null && !name.trim().isEmpty() ? name.trim() : "Page " + (pages.size() + 1));
        newPage.setFolderPath(folderPath);
        addPage(newPage);
        return newPage;
    }

    public void addPage(Page page) {
        if (page == null) return;
        if (!page.isModuleSubPage() && page.folderPath.isEmpty()) page.setFolderPath(UNSORTED);
        pages.add(page);
        int idx = pages.size() - 1;
        if (!page.isModuleSubPage()) {
            activePageIndex = idx;
            openTab(page);
        }
        firePage(l -> l.onPageAdded(page, idx));
    }

    private void openTab(Page page) {
        if (openPageIds.contains(page.id)) return;
        openPageIds.add(page.id);
        firePage(l -> l.onTabOpened(page, page.id));
    }

    public boolean removePage(int index) {
        if (index < 0 || index >= pages.size()) return false;
        if (pages.size() == 1) {
            if (pages.get(0).isModuleSubPage()) {
                cleanupOrphanSubpages();
                return true;
            }
            pages.get(0).graph.clear();
            return false;
        }
        Page removed = pages.remove(index);
        openPageIds.remove(removed.id);
        if (activePageIndex >= pages.size()) activePageIndex = pages.size() - 1;
        if (removed.isModuleSubPage()) { getPage(removed.parentPageId).ifPresent(parent -> activePageIndex = pages.indexOf(parent)); }
        if (openPageIds.isEmpty()) openPageIds.add(rootOf(getActivePage()).id);
        notifyRemoved(removed, index);
        cleanupOrphanSubpages();
        return true;
    }

    private void notifyRemoved(Page removed, int index) {
        if (pageRemovalListener != null) pageRemovalListener.accept(removed);
        firePage(l -> l.onPageRemoved(removed, index));
    }

    /** Drops module subpages whose parent chain no longer reaches a normal page, then repairs the active page and tabs. */
    public void cleanupOrphanSubpages() {
        Set<String> valid = new HashSet<>();
        for (Page p : pages) { if (!p.isModuleSubPage()) valid.add(p.id); }
        for (boolean grew = true; grew; ) {
            grew = false;
            for (Page p : pages) {
                String parentId = p.parentPageId;
                if (p.isModuleSubPage() && !parentId.isEmpty() && valid.contains(parentId)) grew |= valid.add(p.id);
            }
        }
        for (Page orphan : new ArrayList<>(pages)) {
            if (valid.contains(orphan.id)) continue;
            int idx = pages.indexOf(orphan);
            pages.remove(idx);
            openPageIds.remove(orphan.id);
            notifyRemoved(orphan, idx);
        }
        // Without a normal page every subpage is an orphan, so the list is empty here.
        if (pages.isEmpty()) {
            resetToDefault();
            return;
        }
        if (activePageIndex < 0 || activePageIndex >= pages.size()) activePageIndex = 0;
        // Module pages are never tabs; older saves could have them open as one.
        openPageIds.removeIf(id -> getPage(id).map(Page::isModuleSubPage).orElse(true));
        if (openPageIds.isEmpty()) openPageIds.add(rootOf(getActivePage()).id);
    }

    /** The normal page a module page sits in, through any modules in between; a normal page is its own. */
    public Page rootOf(Page page) {
        for (int i = 0; i < 16 && page.isModuleSubPage(); i++) {
            Page parent = getPage(page.parentPageId).orElse(null);
            if (parent == null) break;
            page = parent;
        }
        return page;
    }

    public boolean removePage(String pageId) { return getPage(pageId).map(p -> removePage(pages.indexOf(p))).orElse(false); }
    public boolean removePage(Page page) { return removePage(pages.indexOf(page)); }

    public void switchPage(int index) {
        if (index < 0 || index >= pages.size() || index == activePageIndex) return;
        Page prev = getActivePage();
        activePageIndex = index;
        Page cur = pages.get(index);
        if (!cur.isModuleSubPage()) openTab(cur);
        firePage(l -> l.onPageSwitched(prev, cur, index));
    }

    public void renamePage(int index, String newName) { if (index >= 0 && index < pages.size()) pages.get(index).setName(newName); }
    public void setFolderPath(int index, String folderPath) { if (index >= 0 && index < pages.size()) pages.get(index).setFolderPath(folderPath); }

    public Optional<Page> getPage(String pageId) {
        if (pageId == null || pageId.isEmpty()) return Optional.empty();
        return pages.stream().filter(p -> p.id.equals(pageId)).findFirst();
    }

    public List<Page> getOpenPages() {
        List<Page> list = new ArrayList<>();
        for (String id : openPageIds) getPage(id).ifPresent(list::add);
        if (list.isEmpty()) {
            Page active = rootOf(getActivePage());
            list.add(active);
            if (!openPageIds.contains(active.id)) openPageIds.add(active.id);
        }
        return list;
    }

    public boolean openPage(String pageId) {
        Optional<Page> opt = getPage(pageId);
        if (opt.isEmpty()) return false;
        Page page = opt.get();
        if (!page.isModuleSubPage()) openTab(page);
        switchPage(pages.indexOf(page));
        return true;
    }

    public boolean openPage(Page page) { return page != null && openPage(page.id); }

    public void closeTab(String pageId) {
        int idx = openPageIds.indexOf(pageId);
        if (idx < 0) return;
        openPageIds.remove(idx);
        getPage(pageId).ifPresent(p -> firePage(l -> l.onTabClosed(p, pageId)));
        if (openPageIds.isEmpty()) { if (!pages.isEmpty()) openPage(pages.stream().filter(p -> !p.isModuleSubPage() && !isArchived(p)).findFirst().orElse(pages.get(0))); }
        else if (getActivePage().id.equals(pageId)) { openPage(openPageIds.get(Math.min(idx, openPageIds.size() - 1))); }
    }

    public List<String> getAllFolders() { return pages.stream().map(p -> p.folderPath.trim()).filter(s -> !s.isEmpty()).distinct().sorted().collect(Collectors.toCollection(ArrayList::new)); }

    public void renameFolder(String oldFolderPath, String newFolderPath) {
        if (oldFolderPath == null || oldFolderPath.trim().isEmpty()) return;
        String oldP = oldFolderPath.trim();
        String newP = newFolderPath != null ? newFolderPath.trim() : "";
        for (Page page : pages) {
            String cur = page.folderPath.trim();
            if (cur.equals(oldP) || cur.startsWith(oldP + "/")) page.setFolderPath(newP + cur.substring(oldP.length()));
        }
        fireFolder(CoreStorage.FolderListener.FolderAction.RENAMED, oldP, newP);
    }

    public boolean moveFolder(String sourceFolderPath, String targetParentFolderPath) {
        if (sourceFolderPath == null || sourceFolderPath.trim().isEmpty()) return false;
        String src = sourceFolderPath.trim();
        String tgt = targetParentFolderPath != null ? targetParentFolderPath.trim() : "";
        if (tgt.equals(src) || tgt.startsWith(src + "/")) return false;
        String simpleName = src.substring(src.lastIndexOf('/') + 1);
        String newFolderPath = tgt.isEmpty() ? simpleName : tgt + "/" + simpleName;
        if (newFolderPath.equals(src)) return true;
        renameFolder(src, newFolderPath);
        fireFolder(CoreStorage.FolderListener.FolderAction.MOVED, src, tgt);
        return true;
    }

    public static boolean isArchived(Page page) { return page.folderPath.equals(ARCHIVE) || page.folderPath.startsWith(ARCHIVE + "/"); }

    /** Moves pages into the Archive folder and closes their tabs. */
    public void archive(Collection<String> pageIds) {
        for (String id : List.copyOf(pageIds)) {
            getPage(id).filter(p -> !p.isModuleSubPage()).ifPresent(p -> {
                p.setFolderPath(ARCHIVE);
                closeTab(p.id);
            });
        }
    }

    public void addFolderChangeListener(CoreStorage.FolderListener listener) { if (listener != null) folderChangeListeners.add(listener); }
    public void addPageLifecycleListener(CoreStorage.PageListener listener) { if (listener != null) pageLifecycleListeners.add(listener); }

    public void notifyFolderCreated(String folderPath) {
        if (folderPath != null && !folderPath.trim().isEmpty()) { fireFolder(CoreStorage.FolderListener.FolderAction.CREATED, "", folderPath.trim()); }
    }

    private void fireFolder(CoreStorage.FolderListener.FolderAction action, String oldPath, String newPath) {
        var event = new CoreStorage.FolderListener.FolderChangeEvent(action, oldPath, newPath);
        for (CoreStorage.FolderListener listener : folderChangeListeners) {
            try { listener.onFolderChanged(event); } catch (Throwable t) { t.printStackTrace(); }
        }
    }

    private void firePage(Consumer<CoreStorage.PageListener> call) {
        for (CoreStorage.PageListener listener : pageLifecycleListeners) {
            try { call.accept(listener); } catch (Throwable t) { t.printStackTrace(); }
        }
    }

    public void serializeNBT(CompoundTag rootTag) {
        ListTag pageList = new ListTag();
        for (Page page : pages) pageList.add(page.serializeNBT());
        rootTag.put("pages", pageList);
        rootTag.putInt("activePageIndex", getActivePageIndex());
        if (openPageIds.isEmpty()) openPageIds.add(getActivePage().id);
        ListTag openTabsList = new ListTag();
        for (String id : openPageIds) {
            CompoundTag tabTag = new CompoundTag();
            tabTag.putString("id", id);
            openTabsList.add(tabTag);
        }
        rootTag.put("openTabs", openTabsList);
    }

    public void deserializeNBT(CompoundTag rootTag) {
        if (rootTag.contains("pages", Tag.TAG_LIST)) {
            ListTag pageList = rootTag.getList("pages", Tag.TAG_COMPOUND);
            pages.clear();
            for (int i = 0; i < pageList.size(); i++) pages.add(Page.deserializeNBT(pageList.getCompound(i)));
            if (pages.isEmpty()) pages.add(Page.createDefault("Page 1"));
            activePageIndex = Math.max(0, Math.min(pages.size() - 1, rootTag.getInt("activePageIndex")));
        } else {
            // Old single-board save: the graph sits in the root tag.
            CoreModelGraph loaded = CoreModelGraph.deserializeNBT(rootTag);
            pages.clear();
            Page p = Page.createDefault("Page 1");
            p.graph.copyFrom(loaded);
            if (rootTag.contains("panX")) p.panX = rootTag.getDouble("panX");
            if (rootTag.contains("panY")) p.panY = rootTag.getDouble("panY");
            if (rootTag.contains("zoom")) p.setZoom(rootTag.getDouble("zoom"));
            pages.add(p);
            activePageIndex = 0;
        }
        openPageIds.clear();
        ListTag openTabsList = rootTag.getList("openTabs", Tag.TAG_COMPOUND);
        for (int i = 0; i < openTabsList.size(); i++) {
            String id = openTabsList.getCompound(i).getString("id");
            if (getPage(id).isPresent()) openPageIds.add(id);
        }
        cleanupOrphanSubpages();
        upgradePinModules();
        for (Page sub : pages) {
            if (!sub.isModuleSubPage()) continue;
            CoreModelNode module = getPage(sub.parentPageId).map(p -> p.graph.findNodeById(sub.parentModuleNodeId)).orElse(null);
            if (module == null) continue;
            // The card and its page share one graph, as when the module was made; the card's saved copy is dropped.
            module.setSubGraph(sub.graph);
            CoreSolverModules.applyAutoName(module, sub);
        }
        // Pages no longer sit at the top level: the ones saved there go to the Archive.
        archive(pages.stream().filter(p -> !p.isModuleSubPage() && p.folderPath.isEmpty()).map(p -> p.id).toList());
    }

    /** Modules saved with pin cards get their slots worked out again, innermost first. */
    private void upgradePinModules() {
        Map<String, Page> byId = new HashMap<>();
        pages.forEach(p -> byId.put(p.id, p));
        List<Page> subPages = new ArrayList<>(pages.stream().filter(Page::isModuleSubPage).toList());
        subPages.sort(Comparator.comparingInt((Page p) -> {
            int depth = 0;
            for (Page q = p; q != null && q.isModuleSubPage() && depth < 16; q = byId.get(q.parentPageId)) depth++;
            return depth;
        }).reversed());
        for (Page sub : subPages) {
            Page parent = byId.get(sub.parentPageId);
            CoreModelNode module = parent != null ? parent.graph.findNodeById(sub.parentModuleNodeId) : null;
            if (module != null && CoreSolverModules.pointsAtMissingNodes(module, sub.graph)) { CoreSolverModules.syncModule(parent.graph, module, sub.graph); }
        }
    }

    /** One page on the board: its graph, name, folder, icon and its own view position. */
    public static class Page {
        public final String id;
        public String name;
        public String folderPath = "";
        public ItemStack representativeIcon = ItemStack.EMPTY;
        private boolean isFolderCollapsed = false;
        private CoreStorage.PageType pageType = CoreStorage.PageType.STANDARD;
        public String parentPageId = "";
        public String parentModuleNodeId = "";
        public CoreModelTypes.Voltage defaultVoltageTier = null;
        public boolean autoEquipEnergyHatches = true;
        public final CoreModelGraph graph;
        public double panX = 40.0;
        public double panY = 40.0;
        public double zoom = 1.0;
        public final CoreHistory historyManager = new CoreHistory();

        public Page(String id, String name, CoreModelGraph graph) {
            this.id = id != null ? id : UUID.randomUUID().toString();
            setName(name);
            this.graph = graph != null ? graph : new CoreModelGraph();
        }

        public Page(String name) { this(UUID.randomUUID().toString(), name, new CoreModelGraph()); }

        public static Page createDefault(String name) {
            Page page = new Page(name);
            page.folderPath = UNSORTED;
            return page;
        }

        public void setName(String name) { this.name = name != null && !name.isEmpty() ? name : "Page"; }
        public void setFolderPath(String folderPath) { this.folderPath = folderPath != null ? folderPath.trim() : ""; }
        public void setRepresentativeIcon(ItemStack icon) { this.representativeIcon = icon != null ? icon : ItemStack.EMPTY; }
        public void setPageType(CoreStorage.PageType pageType) { this.pageType = pageType != null ? pageType : CoreStorage.PageType.STANDARD; }
        public boolean isModuleSubPage() { return pageType == CoreStorage.PageType.MODULE; }
        public void setParentPageId(String parentPageId) { this.parentPageId = parentPageId != null ? parentPageId : ""; }
        public void setParentModuleNodeId(String id) { this.parentModuleNodeId = id != null ? id : ""; }
        public void setZoom(double zoom) { this.zoom = Math.max(0.2, Math.min(3.0, zoom)); }

        /** The chosen icon, else the first output of the base machine, else of the first machine. */
        public ItemStack getEffectiveRepresentativeIcon() {
            if (!representativeIcon.isEmpty()) return representativeIcon;
            ItemStack base = firstOutputItem(graph.findBaseNode());
            if (!base.isEmpty() || graph.getNodes().isEmpty()) return base;
            return firstOutputItem(graph.getNodes().get(0));
        }

        private static ItemStack firstOutputItem(CoreModelNode node) {
            if (node == null || node.outputs.isEmpty()) return ItemStack.EMPTY;
            CoreModelRecipe.Stack out = node.outputs.get(0);
            if (out == null || !out.isItem() || out.id == null) return ItemStack.EMPTY;
            var item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(out.id);
            return item == null || item == net.minecraft.world.item.Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
        }

        /** Steps through the tiers, with "none" (null) between the last and the first. */
        public void cycleVoltageTier(boolean forward) {
            CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values();
            int from = defaultVoltageTier != null ? defaultVoltageTier.ordinal() : forward ? -1 : tiers.length;
            int next = from + (forward ? 1 : -1);
            defaultVoltageTier = next >= 0 && next < tiers.length ? tiers[next] : null;
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", id);
            tag.putString("name", name);
            tag.putString("folderPath", folderPath);
            tag.putBoolean("isFolderCollapsed", isFolderCollapsed);
            tag.putString("pageType", pageType.name());
            if (isModuleSubPage()) {
                tag.putString("parentPageId", parentPageId);
                tag.putString("parentModuleNodeId", parentModuleNodeId);
            }
            if (!representativeIcon.isEmpty()) tag.put("icon", representativeIcon.save(new CompoundTag()));
            if (defaultVoltageTier != null) tag.putString("defaultVoltageTier", defaultVoltageTier.name());
            tag.putBoolean("autoEquipEnergyHatches", autoEquipEnergyHatches);
            tag.putDouble("panX", panX);
            tag.putDouble("panY", panY);
            tag.putDouble("zoom", zoom);
            tag.put("graph", graph.serializeNBT(panX, panY, zoom));
            return tag;
        }

        public static Page deserializeNBT(CompoundTag tag) {
            CoreModelGraph graph = tag.contains("graph") ? CoreModelGraph.deserializeNBT(tag.getCompound("graph")) : new CoreModelGraph();
            Page page = new Page(tag.getString("id"), tag.getString("name"), graph);
            if (tag.contains("pageType")) {
                try { page.pageType = CoreStorage.PageType.valueOf(tag.getString("pageType")); } catch (Throwable ignored) {}
            }
            if (tag.contains("parentPageId")) page.parentPageId = tag.getString("parentPageId");
            if (tag.contains("parentModuleNodeId")) page.parentModuleNodeId = tag.getString("parentModuleNodeId");
            if (tag.contains("folderPath")) page.folderPath = tag.getString("folderPath");
            if (tag.contains("isFolderCollapsed")) page.isFolderCollapsed = tag.getBoolean("isFolderCollapsed");
            if (tag.contains("icon", Tag.TAG_COMPOUND)) page.representativeIcon = ItemStack.of(tag.getCompound("icon"));
            if (tag.contains("defaultVoltageTier")) {
                try { page.defaultVoltageTier = CoreModelTypes.Voltage.valueOf(tag.getString("defaultVoltageTier")); } catch (Throwable ignored) {}
            }
            if (tag.contains("autoEquipEnergyHatches")) page.autoEquipEnergyHatches = tag.getBoolean("autoEquipEnergyHatches");
            if (tag.contains("panX")) page.panX = tag.getDouble("panX");
            if (tag.contains("panY")) page.panY = tag.getDouble("panY");
            if (tag.contains("zoom")) page.setZoom(tag.getDouble("zoom"));
            return page;
        }
    }
}
