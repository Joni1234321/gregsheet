package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class OrphanSubPageCleanupTest {

    @BeforeEach
    public void setup() {
        ApiStorage.getInstance().resetToDefault();
    }

    @Test
    public void testParentPageDeletionCascadesToChildSubPage() {
        ApiStoragePages.Page main1 = ApiStorage.getInstance().getActivePage();
        main1.setName("Main 1");

        ApiStoragePages.Page sub1 = ApiStorage.getInstance().addPage("Sub 1");
        sub1.setPageType(ApiStorage.PageType.MODULE);
        sub1.setParentPageId(main1.getId());

        ApiStoragePages.Page main2 = ApiStorage.getInstance().addPage("Main 2");

        Assertions.assertEquals(3, ApiStorage.getInstance().getPages().size());

        ApiStorage.getInstance().removePage(main1.getId());

        Assertions.assertEquals(1, ApiStorage.getInstance().getPages().size());
        Assertions.assertEquals(main2.getId(), ApiStorage.getInstance().getPages().get(0).getId());
        Assertions.assertTrue(ApiStorage.getInstance().getPage(sub1.getId()).isEmpty());
    }

    @Test
    public void testSoleParentPageDeletionReplacesWithDefaultPageAndCleansSubPage() {
        ApiStoragePages.Page mainPage = ApiStorage.getInstance().getActivePage();
        mainPage.setName("Tutorial Chapter");

        ApiStoragePages.Page subPage = ApiStorage.getInstance().addPage("Sub Module Page");
        subPage.setPageType(ApiStorage.PageType.MODULE);
        subPage.setParentPageId(mainPage.getId());

        Assertions.assertEquals(2, ApiStorage.getInstance().getPages().size());

        ApiStorage.getInstance().removePage(mainPage.getId());

        Assertions.assertEquals(1, ApiStorage.getInstance().getPages().size());
        ApiStoragePages.Page remaining = ApiStorage.getInstance().getPages().get(0);
        Assertions.assertFalse(remaining.isModuleSubPage());
        Assertions.assertNotEquals(subPage.getId(), remaining.getId());
        Assertions.assertTrue(ApiStorage.getInstance().getPage(subPage.getId()).isEmpty());
    }

    @Test
    public void testCleanupOrphanSubpagesWithBrokenParent() {
        ApiStoragePages.Page brokenSub = ApiStorage.getInstance().addPage("Broken Sub");
        brokenSub.setPageType(ApiStorage.PageType.MODULE);
        brokenSub.setParentPageId("non-existent-parent-id");

        ApiStorage.getInstance().cleanupOrphanSubpages();

        Assertions.assertTrue(ApiStorage.getInstance().getPage(brokenSub.getId()).isEmpty());
        Assertions.assertFalse(ApiStorage.getInstance().getPages().stream().anyMatch(ApiStoragePages.Page::isModuleSubPage));
    }

    @Test
    public void testDeserializeNBTPrunesOrphanSubpages() {
        ApiStoragePages.Page main = ApiStorage.getInstance().getActivePage();
        main.setName("Root");

        ApiStoragePages.Page orphanSub = ApiStorage.getInstance().addPage("Orphan Sub");
        orphanSub.setPageType(ApiStorage.PageType.MODULE);
        orphanSub.setParentPageId("deleted-parent");

        CompoundTag tag = new CompoundTag();
        ApiStorage.getInstance().getPageManager().serializeNBT(tag);

        ApiStorage.getInstance().getPageManager().deserializeNBT(tag);

        Assertions.assertTrue(ApiStorage.getInstance().getPage(orphanSub.getId()).isEmpty());
    }

    @Test
    public void testChapter3ScenarioParentDeletion() {
        ApiStoragePages.Page defaultPage = ApiStorage.getInstance().getActivePage();
        defaultPage.setName("My Factory");

        ApiStoragePages.Page chapter3Page = ApiStorage.getInstance().addPage("Academy Chapter 3");
        ApiStoragePages.Page subPage = ApiStorage.getInstance().addPage("Sub Module Page");
        subPage.setPageType(ApiStorage.PageType.MODULE);
        subPage.setParentPageId(chapter3Page.getId());

        ApiStorage.getInstance().removePage(chapter3Page.getId());

        Assertions.assertEquals(1, ApiStorage.getInstance().getPages().size());
        Assertions.assertEquals("My Factory", ApiStorage.getInstance().getActivePage().getName());
        Assertions.assertFalse(ApiStorage.getInstance().getActivePage().isModuleSubPage());
        Assertions.assertTrue(ApiStorage.getInstance().getPage(subPage.getId()).isEmpty());
    }
}
