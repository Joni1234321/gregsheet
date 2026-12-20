package com.gtceu.calcboard.core;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import java.util.zip.CRC32;
import net.minecraft.Util;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import static com.gtceu.calcboard.core.CoreUtil.*;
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
        try { bytes = Base64.getDecoder().decode(payload); } catch (Exception e) {
            if (lastColon != -1) {
                try {
                    bytes = Base64.getDecoder().decode(body);
                    title = null;
                } catch (Exception ignored) {}
            }
        }
        if (bytes == null || bytes.length == 0) return null;
        try { return read.apply(NbtIo.readCompressed(new ByteArrayInputStream(bytes)), title); } catch (Exception e) { return null; }
    }

    private static List<CoreModelRecipe.Stack> readStacks(CompoundTag tag, String key) {
        var out = new ArrayList<CoreModelRecipe.Stack>();
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) out.add(CoreModelRecipe.Stack.deserializeNBT(list.getCompound(i)));
        return out;
    }

    public static class Codec {
        private static final String PREFIX = "GTBOARD:";

        public static String exportToString(CoreModelGraph graph, String title, String description, String author, double panX, double panY, double zoom) {
            if (graph == null) return "";
            String cleanTitle = title != null ? title.replace("\r", "").replace("\n", " ").trim() : "";
            return encode(PREFIX, cleanTitle, () -> new Bundle(Metadata.fromGraph(graph, cleanTitle.isEmpty() ? "Factory Blueprint" : cleanTitle, description, author), graph, panX, panY, zoom).serializeNBT());
        }

        public static String exportToString(CoreModelGraph graph, double panX, double panY, double zoom) { return exportToString(graph, "Factory Blueprint", "", "", panX, panY, zoom); }

        /** The "GTBOARD:" prefix is optional. A title in the code fills in a missing or generic title. */
        public static Bundle importPackageFromString(String code) {
            if (code == null) return null;
            String body = code.trim();
            if (body.startsWith(PREFIX)) body = body.substring(PREFIX.length()).trim();
            return decode(body, (tag, prefixTitle) -> {
                Bundle pkg = Bundle.deserializeNBT(tag);
                String t = pkg.metadata.title;
                if (!blank(prefixTitle) && (blank(t) || "Imported Factory".equals(t))) { pkg.metadata.title = prefixTitle; }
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

    /** A board picture carries its page: the blueprint code in an iTXt chunk (UTF-8, so any page name fits) just before IEND. */
    public static class Png {
        private static final byte[] SIGNATURE = { (byte) 137, 'P', 'N', 'G', 13, 10, 26, 10 };
        /** The keyword, then no compression, no language and no translated keyword. */
        private static final byte[] HEADER = "gtcalcboard\0\0\0\0\0".getBytes(StandardCharsets.ISO_8859_1);

        /** The picture with the code in it; unchanged when it does not end in IEND. */
        public static byte[] embed(byte[] png, String code) {
            int iend = png.length - 12;
            if (iend < SIGNATURE.length || !"IEND".equals(new String(png, iend + 4, 4, StandardCharsets.ISO_8859_1))) return png;
            byte[] text = code.getBytes(StandardCharsets.UTF_8);
            ByteBuffer chunk = ByteBuffer.allocate(4 + HEADER.length + text.length).put("iTXt".getBytes(StandardCharsets.ISO_8859_1)).put(HEADER).put(text);
            CRC32 crc = new CRC32();
            crc.update(chunk.array());
            return ByteBuffer.allocate(png.length + chunk.capacity() + 8).put(png, 0, iend).putInt(chunk.capacity() - 4).put(chunk.array()).putInt((int) crc.getValue()).put(png, iend, 12).array();
        }

        /** The code a picture carries, or null for junk or a picture without one. Other chunks are skipped, not read, so big pictures are cheap. */
        public static String read(InputStream stream) {
            try (DataInputStream in = new DataInputStream(stream)) {
                if (!Arrays.equals(in.readNBytes(SIGNATURE.length), SIGNATURE)) return null;
                while (true) {
                    int length = in.readInt();
                    String type = new String(in.readNBytes(4), StandardCharsets.ISO_8859_1);
                    if (length < 0 || "IEND".equals(type)) return null;
                    if (!"iTXt".equals(type) || length <= HEADER.length) {
                        in.skipNBytes(length + 4L);
                        continue;
                    }
                    byte[] data = in.readNBytes(length);
                    if (data.length == length && Arrays.equals(data, 0, HEADER.length, HEADER, 0, HEADER.length)) return new String(data, HEADER.length, length - HEADER.length, StandardCharsets.UTF_8);
                    in.skipNBytes(4);
                }
            } catch (Exception e) { return null; }
        }

        public static String read(File file) { try { return read(new FileInputStream(file)); } catch (Exception e) { return null; } }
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

        /** Where board pictures are saved; the Files tab lists the ones that carry a page. */
        public static File getPicturesDirectory() { return new File(CoreStorage.getInstance().getSaveDirectory().getParentFile(), "screenshots/gtcalcboard"); }

        private static String sanitizeFilename(String name) {
            if (name == null) return "blueprint";
            String sanitized = name.trim().replaceAll("[\\\\/:*?\"<>|]+", "_").replaceAll("\\s+", " ").replaceAll("^[_\\s]+|[_\\s]+$", "").trim();
            return sanitized.isEmpty() ? "blueprint" : sanitized;
        }

        public static File saveBlueprint(String title, Bundle pkg) { return pkg == null ? null : save(title, pkg::serializeNBT); }
        public static File saveFolderBlueprint(String title, FolderBundle pkg) { return pkg == null ? null : save(title, pkg::serializeNBT); }

        /** Writes a temp file first, so a failed save never leaves a broken blueprint. Returns null on failure. */
        private static File save(String title, Supplier<CompoundTag> tag) {
            File file = new File(getBlueprintsDirectory(), sanitizeFilename(title) + DEFAULT_EXTENSION);
            try {
                File tempFile = new File(file.getParentFile(), file.getName() + ".tmp");
                NbtIo.writeCompressed(tag.get(), tempFile);
                try { Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); } catch (Exception e) { Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING); }
                return file;
            } catch (Exception e) {
                e.printStackTrace();
                return null;
            }
        }

        public static FolderBundle loadFolderBlueprint(File file) { return load(file, FolderBundle::deserializeNBT, FolderCodec::importPackageFromString); }
        public static Bundle loadBlueprint(File file) { return load(file, Bundle::deserializeNBT, Codec::importPackageFromString); }

        /** Reads compressed NBT; a file that is not NBT may hold a pasted code as text, or a picture with the code in its chunk. */
        private static <T> T load(File file, Function<CompoundTag, T> fromTag, Function<String, T> fromText) {
            if (file == null || !file.isFile()) return null;
            try { return fromTag.apply(NbtIo.readCompressed(file)); } catch (Exception notNbt) {
                try {
                    String text = lower(file.getName()).endsWith(".png") ? Png.read(file) : Files.readString(file.toPath());
                    return blank(text) ? null : fromText.apply(text.trim());
                } catch (Exception ignored) { return null; }
            }
        }

        public static List<SavedBlueprintEntry> listSavedBlueprints() {
            var files = new ArrayList<>(Arrays.asList(or(getBlueprintsDirectory().listFiles((d, name) -> lower(name).matches(".*\\.(gtcb|gtboard|nbt|txt)")), new File[0])));
            files.addAll(Arrays.asList(or(getPicturesDirectory().listFiles((d, name) -> lower(name).endsWith(".png")), new File[0])));
            var entries = new ArrayList<SavedBlueprintEntry>();
            for (File file : files) {
                try {
                    Metadata meta;
                    FolderBundle folderPkg = loadFolderBlueprint(file);
                    if (folderPkg != null) {
                        meta = new Metadata();
                        meta.title = folderPkg.rootFolderName + " (" + folderPkg.pages.size() + " pages)";
                        meta.description = folderPkg.description;
                        meta.author = folderPkg.author;
                        meta.nodeCount = meta.machineCount = folderPkg.pages.stream().mapToInt(p -> p.graph() != null ? p.graph().getNodes().size() : 0).sum();
                    } else {
                        Bundle pkg = loadBlueprint(file);
                        if (pkg == null && lower(file.getName()).endsWith(".png")) continue;
                        meta = pkg != null ? pkg.metadata : new Metadata();
                        if (blank(meta.title) || "Factory Blueprint".equals(meta.title)) {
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

        public static boolean deleteBlueprint(File file) { return file != null && file.exists() && file.delete(); }

        public static void openBlueprintsFolder() {
            try { Util.getPlatform().openFile(getBlueprintsDirectory()); } catch (Throwable t) { t.printStackTrace(); }
        }
    }

    /** Title, author and summary numbers shown for a blueprint. */
    public static class Metadata {
        public String title = "Factory Blueprint";
        public String description = "";
        public String author = "";
        private long createdAt = System.currentTimeMillis();
        public int nodeCount;
        private int machineCount;
        public int connectionCount;
        public double netEuPerTick;
        public double netFePerTick;
        public double netSuPerTick;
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
                CoreSolverSummary.Balance summary = CoreSolverSummary.computeSummary(graph);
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
                        into.add(base.isFluid() ? CoreModelRecipe.Stack.fluid(base.id, base.getDisplayName(), e.getValue()) : CoreModelRecipe.Stack.item(base.id, base.getDisplayName(), e.getValue()));
                    });
        }

        public int getMachineCount() { return machineCount > 0 ? machineCount : nodeCount; }
        public List<CoreModelRecipe.Stack> getPrimaryInputs() { return Collections.unmodifiableList(primaryInputs); }
        public List<CoreModelRecipe.Stack> getPrimaryOutputs() { return Collections.unmodifiableList(primaryOutputs); }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("title", or(title, ""));
            tag.putString("description", or(description, ""));
            tag.putString("author", or(author, ""));
            tag.putLong("createdAt", createdAt);
            tag.putInt("nodeCount", nodeCount);
            tag.putInt("machineCount", machineCount);
            tag.putInt("connectionCount", connectionCount);
            tag.putDouble("netEuPerTick", netEuPerTick);
            tag.putDouble("netFePerTick", netFePerTick);
            tag.putDouble("netSuPerTick", netSuPerTick);
            if (!primaryInputs.isEmpty()) tag.put("primaryInputs", listTag(primaryInputs, CoreModelRecipe.Stack::serializeNBT));
            if (!primaryOutputs.isEmpty()) tag.put("primaryOutputs", listTag(primaryOutputs, CoreModelRecipe.Stack::serializeNBT));
            return tag;
        }

        public static Metadata deserializeNBT(CompoundTag tag) {
            Metadata meta = new Metadata();
            if (tag.contains("title")) meta.title = tag.getString("title");
            meta.description = tag.getString("description");
            meta.author = tag.getString("author");
            if (tag.contains("createdAt")) meta.createdAt = tag.getLong("createdAt");
            meta.nodeCount = tag.getInt("nodeCount");
            if (tag.contains("machineCount")) meta.machineCount = tag.getInt("machineCount");
            else if (tag.contains("nodeCount")) meta.machineCount = tag.getInt("nodeCount");
            meta.connectionCount = tag.getInt("connectionCount");
            meta.netEuPerTick = tag.getDouble("netEuPerTick");
            meta.netFePerTick = tag.getDouble("netFePerTick");
            meta.netSuPerTick = tag.getDouble("netSuPerTick");
            meta.primaryInputs.addAll(readStacks(tag, "primaryInputs"));
            meta.primaryOutputs.addAll(readStacks(tag, "primaryOutputs"));
            return meta;
        }
    }

    /** One blueprint: metadata, graph and view position. */
    public static class Bundle {
        public static final int CURRENT_VERSION = 2;
        public final Metadata metadata;
        public final CoreModelGraph graph;
        public final double panX;
        public final double panY;
        public final double zoom;

        public Bundle(Metadata metadata, CoreModelGraph graph, double panX, double panY, double zoom) {
            this.metadata = metadata != null ? metadata : new Metadata();
            this.graph = graph != null ? graph : new CoreModelGraph();
            this.panX = panX;
            this.panY = panY;
            this.zoom = zoom;
        }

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
                Metadata meta = Metadata.deserializeNBT(root.getCompound("meta"));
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
            for (CoreStoragePages.Page page : CoreStorage.getInstance().pageManager.getPages()) {
                String pFolder = page.folderPath.trim();
                String relativePath;
                if (targetFolder.isEmpty()) { relativePath = pFolder; }
                else if (pFolder.equalsIgnoreCase(targetFolder)) { relativePath = ""; }
                else if (pFolder.toLowerCase().startsWith(targetFolder.toLowerCase() + "/")) { relativePath = pFolder.substring(targetFolder.length() + 1); }
                else { continue; }
                pkg.pages.add(new FolderBundle.FolderPageEntry(page.name, relativePath, page.representativeIcon, page.panX, page.panY, page.zoom, page.graph));
            }
            for (String f : CoreStorage.getInstance().pageManager.getAllFolders()) {
                if (targetFolder.isEmpty()) { pkg.addSubFolder(f); }
                else if (f.startsWith(targetFolder + "/")) { pkg.addSubFolder(f.substring(targetFolder.length() + 1)); }
            }
            return pkg;
        }

        public static String exportToString(FolderBundle pkg) { return pkg == null ? "" : encode(PREFIX, pkg.rootFolderName.replace(":", "-").trim(), pkg::serializeNBT); }

        /** Needs the "GTFOLDER:" prefix. A title in the code fills in a missing or generic folder name. */
        public static FolderBundle importPackageFromString(String code) {
            if (code == null) return null;
            String body = code.trim();
            if (!body.startsWith(PREFIX)) return null;
            return decode(body.substring(PREFIX.length()).trim(), (tag, prefixTitle) -> {
                FolderBundle pkg = FolderBundle.deserializeNBT(tag);
                if (pkg != null && !blank(prefixTitle) && (pkg.rootFolderName.isEmpty() || "Folder".equals(pkg.rootFolderName))) { pkg.setRootFolderName(prefixTitle); }
                return pkg;
            });
        }

        /** Adds the pages under a new folder (renamed if taken). Returns the index of the first page, or -1. */
        public static int importFolderToBoardManager(FolderBundle pkg, String targetParentFolder) {
            if (pkg == null || pkg.pages.isEmpty()) return -1;
            CoreStorage bm = CoreStorage.getInstance();
            String baseFolder = targetParentFolder != null && !targetParentFolder.trim().isEmpty() ? targetParentFolder.trim() + "/" + pkg.rootFolderName : pkg.rootFolderName;
            var existing = bm.pageManager.getAllFolders();
            if (existing.contains(baseFolder)) {
                int counter = 1;
                while (existing.contains(baseFolder + " (" + counter + ")")) counter++;
                baseFolder = baseFolder + " (" + counter + ")";
            }
            int firstPageIndex = -1;
            for (FolderBundle.FolderPageEntry entry : pkg.pages) {
                CoreStoragePages.Page page = new CoreStoragePages.Page(java.util.UUID.randomUUID().toString(), entry.name(), entry.graph());
                page.setFolderPath(entry.relativeFolderPath().isEmpty() ? baseFolder : baseFolder + "/" + entry.relativeFolderPath());
                page.setRepresentativeIcon(entry.icon());
                page.panX = entry.panX();
                page.panY = entry.panY();
                page.setZoom(entry.zoom());
                bm.pageManager.addPage(page);
                if (firstPageIndex == -1) firstPageIndex = bm.pageManager.getPages().indexOf(page);
            }
            return firstPageIndex;
        }
    }

    public static class FolderBundle {
        public static final String FORMAT = "gtcalcboard_folder_blueprint";
        public static final int CURRENT_VERSION = 1;
        public String rootFolderName;
        public String description;
        public final String author;
        private final long createdAt;
        public final List<FolderPageEntry> pages = new ArrayList<>();
        private final List<String> subFolders = new ArrayList<>();
        public record FolderPageEntry(String name, String relativeFolderPath, ItemStack icon, double panX, double panY, double zoom, CoreModelGraph graph) {}

        public FolderBundle(String rootFolderName, String description, String author, long createdAt) {
            this.rootFolderName = or(rootFolderName, "Folder");
            this.description = or(description, "");
            this.author = or(author, "");
            this.createdAt = createdAt > 0 ? createdAt : System.currentTimeMillis();
        }

        public void setRootFolderName(String name) { this.rootFolderName = or(name, "Folder"); }
        public void setDescription(String description) { this.description = or(description, ""); }
        private void addSubFolder(String relPath) { if (relPath != null && !relPath.trim().isEmpty() && !subFolders.contains(relPath.trim())) subFolders.add(relPath.trim()); }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("format", FORMAT);
            tag.putInt("version", CURRENT_VERSION);
            tag.putString("rootFolder", rootFolderName);
            tag.putString("desc", description);
            tag.putString("author", author);
            tag.putLong("created", createdAt);
            tag.put("pages", listTag(pages, page -> {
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
            tag.put("subFolders", listTag(subFolders, sub -> {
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
                pkg.pages.add(new FolderPageEntry(pTag.getString("name"), pTag.getString("relPath"), icon, pTag.getDouble("panX"), pTag.getDouble("panY"), pTag.contains("zoom") ? pTag.getDouble("zoom") : 1.0, graph));
            }
            ListTag subsList = tag.getList("subFolders", Tag.TAG_COMPOUND);
            for (int i = 0; i < subsList.size(); i++) pkg.addSubFolder(subsList.getCompound(i).getString("path"));
            return pkg;
        }
    }
}
