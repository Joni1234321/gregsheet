package com.gregsheet
import com.gregsheet.core.*
import java.io.File
import java.nio.file.*
import net.minecraft.nbt.TagParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
/** A save that drops pages backs the old file up first, and only the newest KEEP backups stay. */
class BoardBackupTest {
    @Test
    fun boardsFromBeforeTheRenameGetTheNewId() {
        val old = TagParser.parseTag("{a:[{key:\"gui.gtcalcboard.addon.x\",n:2.5d}],b:[[\"gtcalcboard:native/x\"],[]],c:\"Iron\"}")
        assertEquals(TagParser.parseTag("{a:[{key:\"gui.gregsheet.addon.x\",n:2.5d}],b:[[\"gregsheet:native/x\"],[]],c:\"Iron\"}"), CoreStorage.withNewId(old))
    }

    @Test
    fun backsUpBeforeDroppingPagesAndPrunes(@TempDir dir: Path) {
        val board = dir.resolve("board.nbt").toFile()
        val pages = CoreStorage.pageManager.pageList
        pages.clear()
        for (i in 0 until 3) pages.add(CoreStoragePages.Page("p$i", "Page $i", CoreModelGraph()))
        CoreStorage.saveToFile(board)
        CoreStorage.saveToFile(board)
        assertEquals(listOf<Any>(), CoreStorage.Backups.list(board), "no file before the first save, and the second keeps every page")
        val backups = Files.createDirectories(dir.resolve("backups"))
        for (i in 0 until 25) Files.writeString(backups.resolve(fmt("2000-01-01_00-00-00-%03d.nbt", i)), "")
        pages.removeAt(2)
        CoreStorage.saveToFile(board)
        val kept = CoreStorage.Backups.list(board)
        assertEquals(CoreStorage.Backups.KEEP, kept.size)
        assertEquals(3, CoreStorage.Backups.pages(kept[0]))
        assertEquals("2000-01-01_00-00-00-006.nbt", kept[kept.size - 1].name)
    }

    /** A board file that cannot be read stays as it is, however often the board is saved. */
    @Test
    fun unreadableBoardIsNotSavedOver(@TempDir dir: File) {
        val board = File(dir, "board.nbt")
        board.writeText("not a board")
        assertFalse(CoreStorage.loadFromFile(board))
        assertFalse(CoreStorage.saveToFile(board))
        assertEquals("not a board", board.readText())
        CoreStorage.unread = null
        assertTrue(CoreStorage.saveToFile(board))
        assertTrue(CoreStorage.loadFromFile(board))
    }

    /** A setting left null, as a live push leaves a new one, gets its default instead of stopping the load. */
    @Test
    fun nullSettingGetsItsDefault() {
        val field = CoreStorage.Settings::class.java.getDeclaredField("tierLabels")
        field.isAccessible = true
        field.set(CoreStorage.settings, null)
        CoreStorage.resetToDefault()
        assertEquals(TierDesign.WIKI, field.get(CoreStorage.settings))
    }
}
