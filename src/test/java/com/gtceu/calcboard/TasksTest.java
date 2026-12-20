package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreTasks.Status;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
/** Tasks come back from the board file as saved, and a board saved before tasks loads none. */
@ExtendWith(TestMinecraftBootstrap.class)
public class TasksTest {
    @Test void roundTrip(@TempDir Path dir) throws Exception {
        File board = dir.resolve("board.nbt").toFile();
        CoreStorage storage = CoreStorage.getInstance();
        CoreModelGraph graph = new CoreModelGraph();
        CoreModelNode a = CoreModelNode.create("Centrifuge", 10.0, 30.0, CoreModelTypes.Voltage.LV);
        a.setMachineCount(2.4);
        graph.addNode(a);
        CoreStoragePages.Page page = new CoreStoragePages.Page("p1", "Page 1", graph);
        storage.pageManager.getPages().clear();
        storage.pageManager.getPages().add(page);
        CoreTasks.tasks.clear();
        CoreTasks.Task built = CoreTasks.addMachines(page, a.getMachineDisplayName(), List.of(a.id));
        assertEquals(3, built.total, "2.4 Centrifuges round up to 3 to build");
        CoreTasks.setDone(built, 3);
        assertEquals(Status.DONE, built.status);
        CoreTasks.newTask(Status.BLOCKED, "Find ore");
        storage.saveToFile(board);
        CoreTasks.tasks.clear();
        storage.loadFromFile(board);
        assertEquals(2, CoreTasks.tasks.size());
        CoreTasks.Task t = CoreTasks.tasks.get(0);
        assertEquals(List.of(built.id, "", Status.DONE, "p1", a.getMachineDisplayName(), List.of(a.id), 3, 3), List.of(t.id, t.title, t.status, t.pageId, t.machine, t.nodeIds, t.done, t.total));
        assertEquals(List.of("Find ore", Status.BLOCKED, 0, 1), List.of(CoreTasks.tasks.get(1).title, CoreTasks.tasks.get(1).status, CoreTasks.tasks.get(1).done, CoreTasks.tasks.get(1).total));
        CompoundTag old = NbtIo.readCompressed(board);
        old.remove("tasks");
        NbtIo.writeCompressed(old, board);
        storage.loadFromFile(board);
        assertTrue(CoreTasks.tasks.isEmpty());
    }
}
