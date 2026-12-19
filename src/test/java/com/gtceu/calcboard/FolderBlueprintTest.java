package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class FolderBlueprintTest {

    @BeforeEach
    public void setUp() {
        ApiStorage.getInstance().getPages().clear();
    }

    @Test
    public void testFolderBlueprintPackageSerialization() {
        ApiStorageBlueprints.FolderBundle pkg = new ApiStorageBlueprints.FolderBundle("Factory", "Automated power line", "Skkub", 1000L);

        ApiModelGraph graph1 = new ApiModelGraph();
        ApiModelNode node1 = new ApiModelNode("r1", "Smelting", 10.0, 10.0, com.gtceu.calcboard.ApiModelTypes.Voltage.LV);
        graph1.addNode(node1);

        pkg.addPage(new ApiStorageBlueprints.FolderBundle.FolderPageEntry(
                "Page 1",
                "Sub1",
                ItemStack.EMPTY,
                100.0,
                200.0,
                1.5,
                graph1
        ));

        pkg.addPage(new ApiStorageBlueprints.FolderBundle.FolderPageEntry(
                "Page 2",
                "Sub1/Deep",
                ItemStack.EMPTY,
                40.0,
                40.0,
                1.0,
                new ApiModelGraph()
        ));

        pkg.addSubFolder("Sub1/EmptySub");

        CompoundTag tag = pkg.serializeNBT();
        assertNotNull(tag);
        assertEquals(ApiStorageBlueprints.FolderBundle.FORMAT, tag.getString("format"));

        ApiStorageBlueprints.FolderBundle deserialized = ApiStorageBlueprints.FolderBundle.deserializeNBT(tag);
        assertNotNull(deserialized);
        assertEquals("Factory", deserialized.getRootFolderName());
        assertEquals("Automated power line", deserialized.getDescription());
        assertEquals("Skkub", deserialized.getAuthor());
        assertEquals(2, deserialized.getPages().size());
        assertTrue(deserialized.getSubFolders().contains("Sub1/EmptySub"));

        ApiStorageBlueprints.FolderBundle.FolderPageEntry p1 = deserialized.getPages().get(0);
        assertEquals("Page 1", p1.name());
        assertEquals("Sub1", p1.relativeFolderPath());
        assertEquals(100.0, p1.panX(), 0.001);
        assertEquals(1.5, p1.zoom(), 0.001);
        assertNotNull(p1.graph());
        assertEquals(1, p1.graph().getNodes().size());

        ApiStorageBlueprints.FolderBundle.FolderPageEntry p2 = deserialized.getPages().get(1);
        assertEquals("Page 2", p2.name());
        assertEquals("Sub1/Deep", p2.relativeFolderPath());
    }

    @Test
    public void testFolderCodecRoundTripAndImport() {
        ApiStorage bm = ApiStorage.getInstance();

        ApiStoragePages.Page rootPage = bm.addPage("Root Page", "Metals");
        ApiStoragePages.Page subPage = bm.addPage("Sub Page", "Metals/Refining");
        ApiStoragePages.Page otherPage = bm.addPage("Other Page", "Unrelated");

        ApiModelGraph g1 = rootPage.getGraph();
        ApiModelNode n1 = new ApiModelNode("m1", "Macerating", 20.0, 20.0, com.gtceu.calcboard.ApiModelTypes.Voltage.LV);
        g1.addNode(n1);

        ApiStorageBlueprints.FolderBundle pkg = ApiStorageBlueprints.FolderCodec.createFolderPackage("Metals", "Metalworks", "Comprehensive metal refining", "Engineer");
        assertEquals("Metalworks", pkg.getRootFolderName());
        assertEquals(2, pkg.getPages().size());

        String encoded = ApiStorageBlueprints.FolderCodec.exportToString(pkg);
        assertNotNull(encoded);
        assertTrue(encoded.startsWith("GTFOLDER:Metalworks:"));

        ApiStorageBlueprints.FolderBundle importedPkg = ApiStorageBlueprints.FolderCodec.importPackageFromString(encoded);
        assertNotNull(importedPkg);
        assertEquals("Metalworks", importedPkg.getRootFolderName());
        assertEquals(2, importedPkg.getPages().size());

        int targetIdx = ApiStorageBlueprints.FolderCodec.importFolderToBoardManager(importedPkg, "Imported");
        assertTrue(targetIdx >= 0);

        List<ApiStoragePages.Page> pages = bm.getPages();
        assertTrue(pages.stream().anyMatch(p -> "Imported/Metalworks".equals(p.getFolderPath()) && "Root Page".equals(p.getName())));
        assertTrue(pages.stream().anyMatch(p -> "Imported/Metalworks/Refining".equals(p.getFolderPath()) && "Sub Page".equals(p.getName())));

        ApiStoragePages.Page importedRoot = pages.stream().filter(p -> "Imported/Metalworks".equals(p.getFolderPath())).findFirst().orElse(null);
        assertNotNull(importedRoot);
        assertEquals(1, importedRoot.getGraph().getNodes().size());
    }
}
