package com.gtceu.calcboard.client.gui;

import com.gtceu.calcboard.api.storage.BoardManager;
import com.gtceu.calcboard.api.storage.BoardPage;
import com.gtceu.calcboard.api.storage.PageType;
import com.gtceu.calcboard.client.gui.widget.PageBrowserTreeModel;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class PageBrowserTreeModelTest {

    @BeforeEach
    public void setup() {
        BoardManager.getInstance().getPageManager().resetToDefault();
        BoardManager.getInstance().getPageManager().getPages().get(0).setName("Main Factory");
    }

    @Test
    public void testModuleSubPageIsolationInTree() {
        BoardPage modulePage = new BoardPage("sub_epoxy", "Epoxy Module", new com.gtceu.calcboard.api.model.FlowGraph());
        modulePage.setPageType(PageType.MODULE);
        modulePage.setParentPageId(BoardManager.getInstance().getActivePage().getId());
        BoardManager.getInstance().getPageManager().addPage(modulePage);

        PageBrowserTreeModel.FolderTreeNode tree = PageBrowserTreeModel.buildFolderTree("");
        Assertions.assertEquals(1, tree.directPages.size());
        Assertions.assertEquals("Main Factory", tree.directPages.get(0).page().getName());

        Assertions.assertEquals(1, tree.subFolders.size());
        String moduleFolderName = tree.subFolders.keySet().iterator().next();
        Assertions.assertTrue(moduleFolderName.contains("Process Modules") || moduleFolderName.contains("공정 모듈") || moduleFolderName.contains("module_section"));

        PageBrowserTreeModel.FolderTreeNode moduleFolder = tree.subFolders.get(moduleFolderName);
        Assertions.assertEquals(1, moduleFolder.directPages.size());
        Assertions.assertEquals("Epoxy Module", moduleFolder.directPages.get(0).page().getName());
    }

    @Test
    public void testNestedFolderHierarchy() {
        PageBrowserTreeModel.FolderTreeNode tree = PageBrowserTreeModel.buildFolderTree(java.util.List.of(
                pageInFolder("p1", "Ore Processing", "Metals"),
                pageInFolder("p2", "Titanium Line", "Metals/HighTier"),
                pageInFolder("p3", "Overview Hub", "")), "");
        Assertions.assertEquals(1, tree.directPages.size());
        Assertions.assertEquals("Overview Hub", tree.directPages.get(0).page().getName());

        Assertions.assertTrue(tree.subFolders.containsKey("Metals"));
        PageBrowserTreeModel.FolderTreeNode metalsFolder = tree.subFolders.get("Metals");
        Assertions.assertEquals(1, metalsFolder.directPages.size());
        Assertions.assertEquals("Ore Processing", metalsFolder.directPages.get(0).page().getName());

        Assertions.assertTrue(metalsFolder.subFolders.containsKey("HighTier"));
        PageBrowserTreeModel.FolderTreeNode highTierFolder = metalsFolder.subFolders.get("HighTier");
        Assertions.assertEquals("Metals/HighTier", highTierFolder.folderPath);
        Assertions.assertEquals(1, highTierFolder.directPages.size());
        Assertions.assertEquals("Titanium Line", highTierFolder.directPages.get(0).page().getName());
    }

    private static BoardPage pageInFolder(String id, String name, String folder) {
        BoardPage page = new BoardPage(id, name, new com.gtceu.calcboard.api.model.FlowGraph());
        page.setFolderPath(folder);
        return page;
    }
}
