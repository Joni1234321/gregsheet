package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreUtil.fmt
import java.nio.file.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
/** A save that drops pages backs the old file up first, and only the newest KEEP backups stay. */
class BoardBackupTest {
    @Test
    fun backsUpBeforeDroppingPagesAndPrunes(@TempDir dir: Path) {
        val board = dir.resolve("board.nbt").toFile()
        val storage = CoreStorage.getInstance()
        val pages = storage.pageManager.pageList
        pages.clear()
        for (i in 0 until 3) pages.add(CoreStoragePages.Page("p$i", "Page $i", CoreModelGraph()))
        storage.saveToFile(board)
        storage.saveToFile(board)
        assertEquals(listOf<Any>(), CoreStorage.Backups.list(board), "no file before the first save, and the second keeps every page")
        val backups = Files.createDirectories(dir.resolve("backups"))
        for (i in 0 until 25) Files.writeString(backups.resolve(fmt("2000-01-01_00-00-00-%03d.nbt", i)), "")
        pages.removeAt(2)
        storage.saveToFile(board)
        val kept = CoreStorage.Backups.list(board)
        assertEquals(CoreStorage.Backups.KEEP, kept.size)
        assertEquals(3, CoreStorage.Backups.pages(kept[0]))
        assertEquals("2000-01-01_00-00-00-006.nbt", kept[kept.size - 1].name)
    }
}
