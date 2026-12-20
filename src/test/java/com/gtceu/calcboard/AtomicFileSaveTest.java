package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;

/**
 * Verifies RFC-003: Atomic File Replacement saving pattern in CoreStorage.
 */
public class AtomicFileSaveTest {

    @Test
    @DisplayName("RFC-003: CoreStorage atomic saveToFile creates clean file without leaving orphan tmp files")
    void testAtomicSaveToFile(@TempDir Path tempDir) {
        File saveFile = tempDir.resolve("calcboard_save.nbt").toFile();
        File tmpFile = tempDir.resolve("calcboard_save.nbt.tmp").toFile();

        CoreStoragePages.Page testPage = new CoreStoragePages.Page("page_atomic", "Atomic Test", new CoreModelGraph());
        CoreModelNode node = CoreModelNode.create("Centrifuge", 10.0, 30.0, CoreModelTypes.Voltage.LV);
        node.setMachineCount(4.0);
        testPage.graph.addNode(node);

        CoreStorage manager = CoreStorage.getInstance();
        manager.pageManager.getPages().clear();
        manager.pageManager.getPages().set(0, testPage);

        boolean success = manager.saveToFile(saveFile);
        Assertions.assertTrue(success, "saveToFile must return true on valid write");
        Assertions.assertTrue(saveFile.exists(), "Target save file must exist after atomic move");
        Assertions.assertTrue(saveFile.length() > 0, "Target save file must not be 0 bytes");
        Assertions.assertFalse(tmpFile.exists(), "Temporary .tmp file must not remain after successful atomic move");

        // Verify loaded data integrity
        manager.pageManager.getPages().clear();
        boolean loadSuccess = manager.loadFromFile(saveFile);
        System.out.println("Loaded pages count: " + manager.pageManager.getPages().size());
        for (CoreStoragePages.Page p : manager.pageManager.getPages()) {
            System.out.println("Page name: " + p.name + " id: " + p.id);
        }
        Assertions.assertTrue(loadSuccess, "loadFromFile must succeed on atomically saved file");
        Assertions.assertEquals(1, manager.pageManager.getPages().size());
        Assertions.assertEquals("Atomic Test", manager.pageManager.getPages().get(0).name);
        Assertions.assertEquals(1, manager.pageManager.getPages().get(0).graph.getNodes().size());
    }
}
