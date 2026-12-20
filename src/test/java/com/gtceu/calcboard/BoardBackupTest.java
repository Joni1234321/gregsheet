package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;
import java.io.File;
import java.nio.file.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static com.gtceu.calcboard.core.CoreUtil.fmt;
import static org.junit.jupiter.api.Assertions.*;
/** A save that drops pages backs the old file up first, and only the newest KEEP backups stay. */
public class BoardBackupTest {
    @Test void backsUpBeforeDroppingPagesAndPrunes(@TempDir Path dir) throws Exception {
        File board = dir.resolve("board.nbt").toFile();
        CoreStorage storage = CoreStorage.getInstance();
        List<CoreStoragePages.Page> pages = storage.pageManager.getPages();
        pages.clear();
        for (int i = 0; i < 3; i++) pages.add(new CoreStoragePages.Page("p" + i, "Page " + i, new CoreModelGraph()));
        storage.saveToFile(board);
        storage.saveToFile(board);
        assertEquals(List.of(), CoreStorage.Backups.list(board), "no file before the first save, and the second keeps every page");
        Path backups = Files.createDirectories(dir.resolve("backups"));
        for (int i = 0; i < 25; i++) Files.writeString(backups.resolve(fmt("2000-01-01_00-00-00-%03d.nbt", i)), "");
        pages.remove(2);
        storage.saveToFile(board);
        List<File> kept = CoreStorage.Backups.list(board);
        assertEquals(CoreStorage.Backups.KEEP, kept.size());
        assertEquals(3, CoreStorage.Backups.pages(kept.get(0)));
        assertEquals("2000-01-01_00-00-00-006.nbt", kept.get(kept.size() - 1).getName());
    }
}
