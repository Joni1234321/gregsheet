package com.gtceu.calcboard.api.storage;

import com.gtceu.calcboard.api.model.FlowGraph;

/**
 * Looks up board pages and manages the subpages that hold module contents.
 */
public final class WorkspacePageRegistry {

    private WorkspacePageRegistry() {}

    /**
     * @return the page with this ID, or null if there is none
     */
    public static BoardPage resolvePage(String pageId) {
        if (pageId == null || pageId.isEmpty()) return null;
        return BoardManager.getInstance().getPage(pageId).orElse(null);
    }

    /**
     * @return the page that owns the graph, or the active page if none does
     */
    public static BoardPage findPageForGraph(FlowGraph graph) {
        if (graph == null) return null;
        BoardManager bm = BoardManager.getInstance();
        for (BoardPage page : bm.getPages()) {
            if (page.getGraph() == graph) {
                return page;
            }
        }
        return bm.getActivePage();
    }

    public static void addModuleSubPage(String subPageId, String title, FlowGraph subGraph, String parentPageId, String parentModuleNodeId) {
        BoardPage subPage = new BoardPage(subPageId, title, subGraph);
        subPage.setPageType(PageType.MODULE);
        subPage.setParentPageId(parentPageId);
        subPage.setParentModuleNodeId(parentModuleNodeId);
        BoardManager.getInstance().getPageManager().addPage(subPage);
    }

    public static void removeModuleSubPage(String subPageId) {
        if (subPageId != null && !subPageId.isEmpty()) {
            BoardManager.getInstance().removePage(subPageId);
        }
    }

    /**
     * Puts a removed subpage back, for undo.
     */
    public static void restoreModuleSubPage(BoardPage page) {
        if (page == null) return;
        if (BoardManager.getInstance().getPage(page.getId()).isEmpty()) {
            BoardManager.getInstance().getPageManager().addPage(page);
        }
    }
}
