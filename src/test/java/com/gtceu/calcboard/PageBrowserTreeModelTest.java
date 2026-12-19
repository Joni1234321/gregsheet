package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class PageBrowserTreeModelTest {

    @BeforeEach
    public void setup() {
        ApiStorage.getInstance().getPageManager().resetToDefault();
        ApiStorage.getInstance().getPageManager().getPages().get(0).setName("Main Factory");
    }

    @Test
    public void testModuleSubPageIsolationInTree() {
        ApiStoragePages.Page modulePage = new ApiStoragePages.Page("sub_epoxy", "Epoxy Module", new com.gtceu.calcboard.ApiModelGraph());
        modulePage.setPageType(ApiStorage.PageType.MODULE);
        modulePage.setParentPageId(ApiStorage.getInstance().getActivePage().getId());
        ApiStorage.getInstance().getPageManager().addPage(modulePage);

        ClientGuiPages.Tree.FolderTreeNode tree = ClientGuiPages.Tree.buildFolderTree("");
        Assertions.assertEquals(1, tree.directPages.size());
        Assertions.assertEquals("Main Factory", tree.directPages.get(0).page().getName());

        Assertions.assertEquals(1, tree.subFolders.size());
        String moduleFolderName = tree.subFolders.keySet().iterator().next();
        Assertions.assertTrue(moduleFolderName.contains("Process Modules") || moduleFolderName.contains("공정 모듈") || moduleFolderName.contains("module_section"));

        ClientGuiPages.Tree.FolderTreeNode moduleFolder = tree.subFolders.get(moduleFolderName);
        Assertions.assertEquals(1, moduleFolder.directPages.size());
        Assertions.assertEquals("Epoxy Module", moduleFolder.directPages.get(0).page().getName());
    }

    @Test
    public void testNestedFolderHierarchy() {
        ClientGuiPages.Tree.FolderTreeNode tree = ClientGuiPages.Tree.buildFolderTree(java.util.List.of(
                pageInFolder("p1", "Ore Processing", "Metals"),
                pageInFolder("p2", "Titanium Line", "Metals/HighTier"),
                pageInFolder("p3", "Overview Hub", "")), "");
        Assertions.assertEquals(1, tree.directPages.size());
        Assertions.assertEquals("Overview Hub", tree.directPages.get(0).page().getName());

        Assertions.assertTrue(tree.subFolders.containsKey("Metals"));
        ClientGuiPages.Tree.FolderTreeNode metalsFolder = tree.subFolders.get("Metals");
        Assertions.assertEquals(1, metalsFolder.directPages.size());
        Assertions.assertEquals("Ore Processing", metalsFolder.directPages.get(0).page().getName());

        Assertions.assertTrue(metalsFolder.subFolders.containsKey("HighTier"));
        ClientGuiPages.Tree.FolderTreeNode highTierFolder = metalsFolder.subFolders.get("HighTier");
        Assertions.assertEquals("Metals/HighTier", highTierFolder.folderPath);
        Assertions.assertEquals(1, highTierFolder.directPages.size());
        Assertions.assertEquals("Titanium Line", highTierFolder.directPages.get(0).page().getName());
    }

    private static ApiStoragePages.Page pageInFolder(String id, String name, String folder) {
        ApiStoragePages.Page page = new ApiStoragePages.Page(id, name, new com.gtceu.calcboard.ApiModelGraph());
        page.setFolderPath(folder);
        return page;
    }
}
