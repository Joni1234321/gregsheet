package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
/** Saving writes a temporary file and moves it into place, leaving no .tmp behind, and the file loads back. */
class AtomicFileSaveTest {
    @Test
    fun atomicSaveToFile(@TempDir tempDir: Path) {
        val saveFile = tempDir.resolve("calcboard_save.nbt").toFile()
        val tmpFile = tempDir.resolve("calcboard_save.nbt.tmp").toFile()
        val testPage = CoreStoragePages.Page("page_atomic", "Atomic Test", CoreModelGraph())
        val node = CoreModelNode.create("Centrifuge", 10.0, 30.0, CoreModelTypes.Voltage.LV)
        node.machineCount = 4.0
        testPage.graph.addNode(node)
        val manager = CoreStorage.getInstance()
        manager.pageManager.pageList.clear()
        manager.pageManager.pageList.add(testPage)
        assertTrue(manager.saveToFile(saveFile), "saveToFile must return true on valid write")
        assertTrue(saveFile.exists(), "Target save file must exist after atomic move")
        assertTrue(saveFile.length() > 0, "Target save file must not be 0 bytes")
        assertFalse(tmpFile.exists(), "Temporary .tmp file must not remain after successful atomic move")
        manager.pageManager.pageList.clear()
        assertTrue(manager.loadFromFile(saveFile), "loadFromFile must succeed on atomically saved file")
        assertEquals(1, manager.pageManager.pages.size)
        assertEquals("Atomic Test", manager.pageManager.pages[0].name)
        assertEquals(1, manager.pageManager.pages[0].graph.nodes.size)
    }
}
