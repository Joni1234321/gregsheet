package com.gtceu.calcboard;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

public final class CoreStorageBlueprints {
    private CoreStorageBlueprints() {}

    /** Writes "PREFIX[title:]base64", where base64 holds the compressed NBT. Returns "" on failure. */
    private static String encode(String prefix, String title, Supplier<CompoundTag> tag) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            NbtIo.writeCompressed(tag.get(), out);
            String b64 = Base64.getEncoder().encodeToString(out.toByteArray());
            return title.isEmpty() ? prefix + b64 : prefix + title.replace(":", "-") + ":" + b64;
        } catch (Exception e) {
            e.printStackTrace();
            return "";
        }
    }

    /**
     * Reads "[title:]base64" (prefix already removed) and hands the NBT and title to {@code read}.
     * If the part after the last colon is not base64, the whole text is tried without a title.
     * Returns null for anything that does not parse.
     */
    private static <T> T decode(String body, BiFunction<CompoundTag, String, T> read) {
        String title = null;
        String payload = body;
        int lastColon = body.lastIndexOf(':');
        if (lastColon != -1) {
            title = body.substring(0, lastColon).trim();
            payload = body.substring(lastColon + 1).trim();
        }
        byte[] bytes = null;
        try {
            bytes = Base64.getDecoder().decode(payload);
        } catch (Exception e) {
            if (lastColon != -1) {
                try {
                    bytes = Base64.getDecoder().decode(body);
                    title = null;
                } catch (Exception ignored) {}
            }
        }
        if (bytes == null || bytes.length == 0) return null;
        try {
            return read.apply(NbtIo.readCompressed(new ByteArrayInputStream(bytes)), title);
        } catch (Exception e) {
            return null;
        }
    }

    private static List<CoreModelRecipe.Stack> readStacks(CompoundTag tag, String key) {
        List<CoreModelRecipe.Stack> out = new ArrayList<>();
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) out.add(CoreModelRecipe.Stack.deserializeNBT(list.getCompound(i)));
        return out;
    }

    public static class Codec {
        private static final String PREFIX = "GTBOARD:";

        public static String exportToString(CoreModelGraph graph, String title, String description, String author, double panX, double panY, double zoom) {
            if (graph == null) return "";
            String cleanTitle = title != null ? title.replace("\r", "").replace("\n", " ").trim() : "";
            return encode(PREFIX, cleanTitle, () -> new Bundle(
                    Metadata.fromGraph(graph, cleanTitle.isEmpty() ? "Factory Blueprint" : cleanTitle, description, author),
                    graph, panX, panY, zoom).serializeNBT());
        }

        public static String exportToString(CoreModelGraph graph, double panX, double panY, double zoom) {
            return exportToString(graph, "Factory Blueprint", "", "", panX, panY, zoom);
        }

        /** The "GTBOARD:" prefix is optional. A title in the code fills in a missing or generic title. */
        public static Bundle importPackageFromString(String code) {
            if (code == null) return null;
            String body = code.trim();
            if (body.startsWith(PREFIX)) body = body.substring(PREFIX.length()).trim();
            return decode(body, (tag, prefixTitle) -> {
                Bundle pkg = Bundle.deserializeNBT(tag);
                String t = pkg.metadata.title;
                if (prefixTitle != null && !prefixTitle.isEmpty() && (t == null || t.isEmpty() || "Imported Factory".equals(t))) {
                    pkg.metadata.title = prefixTitle;
                }
                return pkg;
            });
        }

        public static CoreModelGraph importFromString(String code, double[] outViewport) {
            Bundle pkg = importPackageFromString(code);
            if (pkg == null) return null;
            if (outViewport != null && outViewport.length >= 3) {
                outViewport[0] = pkg.panX;
                outViewport[1] = pkg.panY;
                outViewport[2] = pkg.zoom;
            }
            return pkg.graph;
        }
    }

    /** Blueprint files (*.gtcb) in the blueprints folder. */
    public static class Disk {

        public static final String DEFAULT_EXTENSION = ".gtcb";

        public record SavedBlueprintEntry(File file, String fileName, long lastModified, long fileSize, Metadata metadata) {}

        public static File getBlueprintsDirectory() {
            File bpDir = new File(CoreStorage.getInstance().getSaveDirectory(), "blueprints");
            if (!bpDir.exists()) bpDir.mkdirs();
            return bpDir;
        }

        private static String sanitizeFilename(String name) {
            if (name == null) return "blueprint";
            String sanitized = name.trim()
                    .replaceAll("[\\\\/:*?\"<>|]+", "_")
                    .replaceAll("\\s+", " ")
                    .replaceAll("^[_\\s]+|[_\\s]+$", "")
                    .trim();
            return sanitized.isEmpty() ? "blueprint" : sanitized;
        }

        public static File saveBlueprint(String title, Bundle pkg) {
            return pkg == null ? null : save(title, pkg::serializeNBT);
        }

        public static File saveFolderBlueprint(String title, FolderBundle pkg) {
            return pkg == null ? null : save(title, pkg::serializeNBT);
        }

        /** Writes a temp file first, so a failed save never leaves a broken blueprint. Returns null on failure. */
        private static File save(String title, Supplier<CompoundTag> tag) {
            File file = new File(getBlueprintsDirectory(), sanitizeFilename(title) + DEFAULT_EXTENSION);
            try {
                File tempFile = new File(file.getParentFile(), file.getName() + ".tmp");
                NbtIo.writeCompressed(tag.get(), tempFile);
                try {
                    Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception e) {
                    Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                return file;
            } catch (Exception e) {
                e.printStackTrace();
                return null;
            }
        }

        public static FolderBundle loadFolderBlueprint(File file) {
            return load(file, FolderBundle::deserializeNBT, FolderCodec::importPackageFromString);
        }

        public static Bundle loadBlueprint(File file) {
            return load(file, Bundle::deserializeNBT, Codec::importPackageFromString);
        }

        /** Reads compressed NBT; a file that is not NBT may hold a pasted code as text. */
        private static <T> T load(File file, Function<CompoundTag, T> fromTag, Function<String, T> fromText) {
            if (file == null || !file.isFile()) return null;
            try {
                return fromTag.apply(NbtIo.readCompressed(file));
            } catch (Exception notNbt) {
                try {
                    String text = Files.readString(file.toPath()).trim();
                    return text.isEmpty() ? null : fromText.apply(text);
                } catch (Exception ignored) {
                    return null;
                }
            }
        }

        public static List<SavedBlueprintEntry> listSavedBlueprints() {
            File[] files = getBlueprintsDirectory().listFiles((d, name) -> {
                String lower = name.toLowerCase(java.util.Locale.ROOT);
                return lower.endsWith(".gtcb") || lower.endsWith(".gtboard") || lower.endsWith(".nbt") || lower.endsWith(".txt");
            });
            if (files == null) return Collections.emptyList();

            List<SavedBlueprintEntry> entries = new ArrayList<>();
            for (File file : files) {
                try {
                    Metadata meta;
                    FolderBundle folderPkg = loadFolderBlueprint(file);
                    if (folderPkg != null) {
                        meta = new Metadata();
                        meta.title = "≡ " + folderPkg.getRootFolderName() + " (" + folderPkg.getPages().size() + " pages)";
                        meta.description = folderPkg.getDescription();
                        meta.author = folderPkg.getAuthor();
                        meta.nodeCount = meta.machineCount = folderPkg.getPages().stream().mapToInt(p -> p.graph() != null ? p.graph().getNodes().size() : 0).sum();
                    } else {
                        Bundle pkg = loadBlueprint(file);
                        meta = pkg != null ? pkg.getMetadata() : new Metadata();
                        if (meta.title == null || meta.title.isEmpty() || "Factory Blueprint".equals(meta.title)) {
                            String baseName = file.getName();
                            int dot = baseName.lastIndexOf('.');
                            meta.title = dot > 0 ? baseName.substring(0, dot) : baseName;
                        }
                    }
                    entries.add(new SavedBlueprintEntry(file, file.getName(), file.lastModified(), file.length(), meta));
                } catch (Exception ignored) {}
            }
            entries.sort(Comparator.comparingLong(SavedBlueprintEntry::lastModified).reversed());
            return entries;
        }

        public static boolean deleteBlueprint(File file) {
            return file != null && file.exists() && file.delete();
        }

        public static void openBlueprintsFolder() {
            try {
                Util.getPlatform().openFile(getBlueprintsDirectory());
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
    }

    /** Title, author and summary numbers shown for a blueprint. */
    public static class Metadata {
        private String title = "Factory Blueprint";
        private String description = "";
        private String author = "";
        private long createdAt = System.currentTimeMillis();
        private int nodeCount;
        private int machineCount;
        private int connectionCount;
        private double netEuPerTick;
        private double netFePerTick;
        private double netSuPerTick;
        private final List<CoreModelRecipe.Stack> primaryInputs = new ArrayList<>();
        private final List<CoreModelRecipe.Stack> primaryOutputs = new ArrayList<>();

        public static Metadata fromGraph(CoreModelGraph graph, String title, String description, String author) {
            Metadata meta = new Metadata();
            meta.title = title != null && !title.trim().isEmpty() ? title.trim() : "Factory Blueprint";
            meta.description = description != null ? description.trim() : "";
            meta.author = author != null ? author.trim() : "";
            if (graph != null) {
                meta.nodeCount = graph.getNodes().size();
                meta.connectionCount = graph.getConnections().size();
                CoreSolverSummary.Balance summary = CoreSolver.computeSummary(graph);
                meta.machineCount = summary.totalMachineCount();
                meta.netEuPerTick = summary.totalEUt();
                meta.netFePerTick = summary.totalFE();
                meta.netSuPerTick = summary.totalSU();
                addTopSix(summary.rawInputs(), meta.primaryInputs);
                addTopSix(summary.netOutputs(), meta.primaryOutputs);
            }
            return meta;
        }

        /** The six largest amounts, as stacks carrying that amount. */
        private static void addTopSix(Map<CoreModelRecipe.Stack, Double> amounts, List<CoreModelRecipe.Stack> into) {
            amounts.entrySet().stream()
                    .sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                    .limit(6)
                    .forEach(e -> {
                        CoreModelRecipe.Stack base = e.getKey();
                        into.add(base.isFluid()
                                ? CoreModelRecipe.Stack.fluid(base.getId(), base.getDisplayName(), e.getValue())
                                : CoreModelRecipe.Stack.item(base.getId(), base.getDisplayName(), e.getValue()));
                    });
        }

        public String getTitle() { return title; }
        public String getDescription() { return description; }
        public String getAuthor() { return author; }
        public int getNodeCount() { return nodeCount; }
        public int getMachineCount() { return machineCount > 0 ? machineCount : nodeCount; }
        public int getConnectionCount() { return connectionCount; }
        public double getNetEuPerTick() { return netEuPerTick; }
        public double getNetFePerTick() { return netFePerTick; }
        public double getNetSuPerTick() { return netSuPerTick; }
        public List<CoreModelRecipe.Stack> getPrimaryInputs() { return Collections.unmodifiableList(primaryInputs); }
        public List<CoreModelRecipe.Stack> getPrimaryOutputs() { return Collections.unmodifiableList(primaryOutputs); }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("title", title != null ? title : "");
            tag.putString("description", description != null ? description : "");
            tag.putString("author", author != null ? author : "");
            tag.putLong("createdAt", createdAt);
            tag.putInt("nodeCount", nodeCount);
            tag.putInt("machineCount", machineCount);
            tag.putInt("connectionCount", connectionCount);
            tag.putDouble("netEuPerTick", netEuPerTick);
            tag.putDouble("netFePerTick", netFePerTick);
            tag.putDouble("netSuPerTick", netSuPerTick);
            if (!primaryInputs.isEmpty()) tag.put("primaryInputs", CoreStorageNodes.listOf(primaryInputs, CoreModelRecipe.Stack::serializeNBT));
            if (!primaryOutputs.isEmpty()) tag.put("primaryOutputs", CoreStorageNodes.listOf(primaryOutputs, CoreModelRecipe.Stack::serializeNBT));
            return tag;
        }

        public static Metadata deserializeNBT(CompoundTag tag) {
            Metadata meta = new Metadata();
            if (tag.contains("title")) meta.title = tag.getString("title");
            if (tag.contains("description")) meta.description = tag.getString("description");
            if (tag.contains("author")) meta.author = tag.getString("author");
            if (tag.contains("createdAt")) meta.createdAt = tag.getLong("createdAt");
            if (tag.contains("nodeCount")) meta.nodeCount = tag.getInt("nodeCount");
            if (tag.contains("machineCount")) meta.machineCount = tag.getInt("machineCount");
            else if (tag.contains("nodeCount")) meta.machineCount = tag.getInt("nodeCount");
            if (tag.contains("connectionCount")) meta.connectionCount = tag.getInt("connectionCount");
            if (tag.contains("netEuPerTick")) meta.netEuPerTick = tag.getDouble("netEuPerTick");
            if (tag.contains("netFePerTick")) meta.netFePerTick = tag.getDouble("netFePerTick");
            if (tag.contains("netSuPerTick")) meta.netSuPerTick = tag.getDouble("netSuPerTick");
            meta.primaryInputs.addAll(readStacks(tag, "primaryInputs"));
            meta.primaryOutputs.addAll(readStacks(tag, "primaryOutputs"));
            return meta;
        }
    }

    /** One blueprint: metadata, graph and view position. */
    public static class Bundle {

        public static final int CURRENT_VERSION = 2;

        private final Metadata metadata;
        private final CoreModelGraph graph;
        private final double panX;
        private final double panY;
        private final double zoom;

        public Bundle(Metadata metadata, CoreModelGraph graph, double panX, double panY, double zoom) {
            this.metadata = metadata != null ? metadata : new Metadata();
            this.graph = graph != null ? graph : new CoreModelGraph();
            this.panX = panX;
            this.panY = panY;
            this.zoom = zoom;
        }

        public Metadata getMetadata() { return metadata; }
        public CoreModelGraph getGraph() { return graph; }
        public double getPanX() { return panX; }
        public double getPanY() { return panY; }
        public double getZoom() { return zoom; }

        public CompoundTag serializeNBT() {
            CompoundTag root = new CompoundTag();
            root.putInt("version", CURRENT_VERSION);
            root.put("meta", metadata.serializeNBT());
            root.putDouble("panX", panX);
            root.putDouble("panY", panY);
            root.putDouble("zoom", zoom);
            root.put("graph", graph.serializeNBT(panX, panY, zoom));
            return root;
        }

        public static Bundle deserializeNBT(CompoundTag root) {
            if (root == null) return new Bundle(new Metadata(), new CoreModelGraph(), 40.0, 40.0, 1.0);
            double panX = root.contains("panX") ? root.getDouble("panX") : 40.0;
            double panY = root.contains("panY") ? root.getDouble("panY") : 40.0;
            double zoom = root.contains("zoom") ? root.getDouble("zoom") : 1.0;
            if (root.contains("version") && root.contains("graph")) {
                Metadata meta = root.contains("meta") ? Metadata.deserializeNBT(root.getCompound("meta")) : new Metadata();
                return new Bundle(meta, CoreModelGraph.deserializeNBT(root.getCompound("graph")), panX, panY, zoom);
            }
            // Version 1: the root tag is the graph itself.
            CoreModelGraph graph = CoreModelGraph.deserializeNBT(root);
            return new Bundle(Metadata.fromGraph(graph, "Imported Factory", "", ""), graph, panX, panY, zoom);
        }
    }

    public static class FolderCodec {
        public static final String PREFIX = "GTFOLDER:";

        /** Packs every page in the folder and its subfolders; an empty path packs the whole board. */
        public static FolderBundle createFolderPackage(String folderPath, String title, String description, String author) {
            String targetFolder = folderPath != null ? folderPath.trim() : "";
            String displayTitle = title != null && !title.trim().isEmpty() ? title.trim() : targetFolder.isEmpty() ? "Root" : targetFolder;
            FolderBundle pkg = new FolderBundle(displayTitle, description, author, System.currentTimeMillis());

            for (CoreStoragePages.Page page : CoreStorage.getInstance().getPages()) {
                String pFolder = page.getFolderPath().trim();
                String relativePath;
                if (targetFolder.isEmpty()) {
                    relativePath = pFolder;
                } else if (pFolder.equalsIgnoreCase(targetFolder)) {
                    relativePath = "";
                } else if (pFolder.toLowerCase().startsWith(targetFolder.toLowerCase() + "/")) {
                    relativePath = pFolder.substring(targetFolder.length() + 1);
                } else {
                    continue;
                }
                pkg.pages.add(new FolderBundle.FolderPageEntry(page.getName(), relativePath, page.getRepresentativeIcon(),
                        page.getPanX(), page.getPanY(), page.getZoom(), page.getGraph()));
            }

            for (String f : CoreStorage.getInstance().getAllFolders()) {
                if (targetFolder.isEmpty()) {
                    pkg.addSubFolder(f);
                } else if (f.startsWith(targetFolder + "/")) {
                    pkg.addSubFolder(f.substring(targetFolder.length() + 1));
                }
            }
            return pkg;
        }

        public static String exportToString(FolderBundle pkg) {
            return pkg == null ? "" : encode(PREFIX, pkg.getRootFolderName().replace(":", "-").trim(), pkg::serializeNBT);
        }

        /** Needs the "GTFOLDER:" prefix. A title in the code fills in a missing or generic folder name. */
        public static FolderBundle importPackageFromString(String code) {
            if (code == null) return null;
            String body = code.trim();
            if (!body.startsWith(PREFIX)) return null;
            return decode(body.substring(PREFIX.length()).trim(), (tag, prefixTitle) -> {
                FolderBundle pkg = FolderBundle.deserializeNBT(tag);
                if (pkg != null && prefixTitle != null && !prefixTitle.isEmpty()
                        && (pkg.getRootFolderName().isEmpty() || "Folder".equals(pkg.getRootFolderName()))) {
                    pkg.setRootFolderName(prefixTitle);
                }
                return pkg;
            });
        }

        /** Adds the pages under a new folder (renamed if taken). Returns the index of the first page, or -1. */
        public static int importFolderToBoardManager(FolderBundle pkg, String targetParentFolder) {
            if (pkg == null || pkg.getPages().isEmpty()) return -1;
            CoreStorage bm = CoreStorage.getInstance();
            String baseFolder = targetParentFolder != null && !targetParentFolder.trim().isEmpty()
                    ? targetParentFolder.trim() + "/" + pkg.getRootFolderName()
                    : pkg.getRootFolderName();
            List<String> existing = bm.getAllFolders();
            if (existing.contains(baseFolder)) {
                int counter = 1;
                while (existing.contains(baseFolder + " (" + counter + ")")) counter++;
                baseFolder = baseFolder + " (" + counter + ")";
            }

            int firstPageIndex = -1;
            for (FolderBundle.FolderPageEntry entry : pkg.getPages()) {
                CoreStoragePages.Page page = new CoreStoragePages.Page(java.util.UUID.randomUUID().toString(), entry.name(), entry.graph());
                page.setFolderPath(entry.relativeFolderPath().isEmpty() ? baseFolder : baseFolder + "/" + entry.relativeFolderPath());
                page.setRepresentativeIcon(entry.icon());
                page.setPanX(entry.panX());
                page.setPanY(entry.panY());
                page.setZoom(entry.zoom());
                bm.addPage(page);
                if (firstPageIndex == -1) firstPageIndex = bm.getPages().indexOf(page);
            }
            return firstPageIndex;
        }
    }

    public static class FolderBundle {
        public static final String FORMAT = "gtcalcboard_folder_blueprint";
        public static final int CURRENT_VERSION = 1;

        private String rootFolderName;
        private String description;
        private final String author;
        private final long createdAt;
        private final List<FolderPageEntry> pages = new ArrayList<>();
        private final List<String> subFolders = new ArrayList<>();

        public record FolderPageEntry(String name, String relativeFolderPath, ItemStack icon, double panX, double panY, double zoom, CoreModelGraph graph) {}

        public FolderBundle(String rootFolderName, String description, String author, long createdAt) {
            this.rootFolderName = rootFolderName != null ? rootFolderName : "Folder";
            this.description = description != null ? description : "";
            this.author = author != null ? author : "";
            this.createdAt = createdAt > 0 ? createdAt : System.currentTimeMillis();
        }

        public String getRootFolderName() { return rootFolderName; }
        public void setRootFolderName(String name) { this.rootFolderName = name != null ? name : "Folder"; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description != null ? description : ""; }
        public String getAuthor() { return author; }
        public List<FolderPageEntry> getPages() { return pages; }

        private void addSubFolder(String relPath) {
            if (relPath != null && !relPath.trim().isEmpty() && !subFolders.contains(relPath.trim())) subFolders.add(relPath.trim());
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("format", FORMAT);
            tag.putInt("version", CURRENT_VERSION);
            tag.putString("rootFolder", rootFolderName);
            tag.putString("desc", description);
            tag.putString("author", author);
            tag.putLong("created", createdAt);
            tag.put("pages", CoreStorageNodes.listOf(pages, page -> {
                CompoundTag pTag = new CompoundTag();
                pTag.putString("name", page.name());
                pTag.putString("relPath", page.relativeFolderPath());
                if (!page.icon().isEmpty()) pTag.put("icon", page.icon().save(new CompoundTag()));
                pTag.putDouble("panX", page.panX());
                pTag.putDouble("panY", page.panY());
                pTag.putDouble("zoom", page.zoom());
                pTag.put("graph", page.graph().serializeNBT(page.panX(), page.panY(), page.zoom()));
                return pTag;
            }));
            tag.put("subFolders", CoreStorageNodes.listOf(subFolders, sub -> {
                CompoundTag sTag = new CompoundTag();
                sTag.putString("path", sub);
                return sTag;
            }));
            return tag;
        }

        /** @return null unless the tag is a folder blueprint */
        public static FolderBundle deserializeNBT(CompoundTag tag) {
            if (tag == null || !FORMAT.equals(tag.getString("format"))) return null;
            FolderBundle pkg = new FolderBundle(tag.getString("rootFolder"), tag.getString("desc"), tag.getString("author"), tag.getLong("created"));
            ListTag pagesList = tag.getList("pages", Tag.TAG_COMPOUND);
            for (int i = 0; i < pagesList.size(); i++) {
                CompoundTag pTag = pagesList.getCompound(i);
                ItemStack icon = pTag.contains("icon") ? ItemStack.of(pTag.getCompound("icon")) : ItemStack.EMPTY;
                CoreModelGraph graph = pTag.contains("graph") ? CoreModelGraph.deserializeNBT(pTag.getCompound("graph")) : new CoreModelGraph();
                pkg.pages.add(new FolderPageEntry(pTag.getString("name"), pTag.getString("relPath"), icon,
                        pTag.getDouble("panX"), pTag.getDouble("panY"), pTag.contains("zoom") ? pTag.getDouble("zoom") : 1.0, graph));
            }
            ListTag subsList = tag.getList("subFolders", Tag.TAG_COMPOUND);
            for (int i = 0; i < subsList.size(); i++) pkg.addSubFolder(subsList.getCompound(i).getString("path"));
            return pkg;
        }
    }
}
