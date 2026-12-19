package com.gtceu.calcboard;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

public final class CoreStorageBlueprints {
    private CoreStorageBlueprints() {}

    public static class Codec {
        private static final String PREFIX = "GTBOARD:";

        public static String exportToString(CoreModelGraph graph, String title, String description, String author, double panX, double panY, double zoom) {
            if (graph == null) return "";
            try {
                String cleanTitle = title != null ? title.replace("\r", "").replace("\n", " ").trim() : "";
                Metadata meta = Metadata.fromGraph(graph, cleanTitle.isEmpty() ? "Factory Blueprint" : cleanTitle, description, author);
                Bundle pkg = new Bundle(meta, graph, panX, panY, zoom);
                CompoundTag tag = pkg.serializeNBT();
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                NbtIo.writeCompressed(tag, baos);
                String b64 = Base64.getEncoder().encodeToString(baos.toByteArray());
                if (!cleanTitle.isEmpty()) {
                    String prefixTitle = cleanTitle.replace(":", "-");
                    return PREFIX + prefixTitle + ":" + b64;
                }
                return PREFIX + b64;
            } catch (Exception e) {
                e.printStackTrace();
                return "";
            }
        }

        public static String exportToString(CoreModelGraph graph, double panX, double panY, double zoom) {
            return exportToString(graph, "Factory Blueprint", "", "", panX, panY, zoom);
        }

        public static Bundle importPackageFromString(String code) {
            if (code == null) return null;
            String trimmed = code.trim();
            if (trimmed.startsWith(PREFIX)) {
                trimmed = trimmed.substring(PREFIX.length()).trim();
            }

            String prefixTitle = null;
            String payload = trimmed;
            int lastColon = trimmed.lastIndexOf(':');
            if (lastColon != -1) {
                prefixTitle = trimmed.substring(0, lastColon).trim();
                payload = trimmed.substring(lastColon + 1).trim();
            }

            byte[] bytes = null;
            try {
                bytes = Base64.getDecoder().decode(payload);
            } catch (Exception e) {
                if (lastColon != -1) {
                    try {
                        bytes = Base64.getDecoder().decode(trimmed);
                        prefixTitle = null;
                    } catch (Exception ignored) {}
                }
            }

            if (bytes == null || bytes.length == 0) {
                return null;
            }

            try {
                ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
                CompoundTag tag = NbtIo.readCompressed(bais);
                if (tag != null) {
                    Bundle pkg = Bundle.deserializeNBT(tag);
                    if (pkg != null && prefixTitle != null && !prefixTitle.isEmpty()) {
                        if (pkg.getMetadata() != null && (pkg.getMetadata().getTitle() == null || pkg.getMetadata().getTitle().isEmpty() || "Imported Factory".equals(pkg.getMetadata().getTitle()))) {
                            pkg.getMetadata().setTitle(prefixTitle);
                        }
                    }
                    return pkg;
                }
            } catch (Exception e) {
                // Silently return null for invalid code
            }
            return null;
        }

        public static CoreModelGraph importFromString(String code, double[] outViewport) {
            Bundle pkg = importPackageFromString(code);
            if (pkg != null) {
                if (outViewport != null && outViewport.length >= 3) {
                    outViewport[0] = pkg.getPanX();
                    outViewport[1] = pkg.getPanY();
                    outViewport[2] = pkg.getZoom();
                }
                return pkg.getGraph();
            }
            return null;
        }

        public static byte[] compressTag(CompoundTag tag) {
            if (tag == null) return new byte[0];
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                NbtIo.writeCompressed(tag, baos);
                return baos.toByteArray();
            } catch (Exception e) {
                e.printStackTrace();
                return new byte[0];
            }
        }
    }

    /**
     * Storage manager for saving, loading, listing, and organizing blueprint files (*.gtcb) on disk.
     */
    public static class Disk {

        public static final String DEFAULT_EXTENSION = ".gtcb";

        public record SavedBlueprintEntry(
                File file,
                String fileName,
                long lastModified,
                long fileSize,
                Metadata metadata
        ) {}

        public static File getBlueprintsDirectory() {
            File baseDir = CoreStorage.getInstance().getSaveDirectory();
            File bpDir = new File(baseDir, "blueprints");
            if (!bpDir.exists()) {
                bpDir.mkdirs();
            }
            return bpDir;
        }

        public static String sanitizeFilename(String name) {
            if (name == null || name.trim().isEmpty()) {
                return "blueprint";
            }
            String sanitized = name.trim()
                    .replaceAll("[\\\\/:*?\"<>|]+", "_")
                    .replaceAll("\\s+", " ")
                    .replaceAll("^[_\\s]+|[_\\s]+$", "")
                    .trim();
            if (sanitized.isEmpty()) {
                sanitized = "blueprint";
            }
            return sanitized;
        }

        public static File saveBlueprint(String title, Bundle pkg) {
            if (pkg == null) return null;
            String safeName = sanitizeFilename(title);
            File dir = getBlueprintsDirectory();
            File targetFile = new File(dir, safeName + DEFAULT_EXTENSION);
            boolean success = saveBlueprint(targetFile, pkg);
            return success ? targetFile : null;
        }

        public static boolean saveBlueprint(File file, Bundle pkg) {
            if (file == null || pkg == null) return false;
            try {
                File parent = file.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }

                CompoundTag tag = pkg.serializeNBT();
                File tempFile = new File(file.getParentFile(), file.getName() + ".tmp");
                NbtIo.writeCompressed(tag, tempFile);

                try {
                    Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception e) {
                    Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                return true;
            } catch (Exception e) {
                e.printStackTrace();
                return false;
            }
        }

        public static File saveFolderBlueprint(String title, FolderBundle pkg) {
            if (pkg == null) return null;
            String safeName = sanitizeFilename(title);
            File dir = getBlueprintsDirectory();
            File targetFile = new File(dir, safeName + DEFAULT_EXTENSION);
            boolean success = saveFolderBlueprint(targetFile, pkg);
            return success ? targetFile : null;
        }

        public static boolean saveFolderBlueprint(File file, FolderBundle pkg) {
            if (file == null || pkg == null) return false;
            try {
                File parent = file.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }

                CompoundTag tag = pkg.serializeNBT();
                File tempFile = new File(file.getParentFile(), file.getName() + ".tmp");
                NbtIo.writeCompressed(tag, tempFile);

                try {
                    Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception e) {
                    Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                return true;
            } catch (Exception e) {
                e.printStackTrace();
                return false;
            }
        }

        public static FolderBundle loadFolderBlueprint(File file) {
            if (file == null || !file.exists() || !file.isFile()) return null;
            try {
                CompoundTag tag = NbtIo.readCompressed(file);
                if (tag != null && FolderBundle.FORMAT.equals(tag.getString("format"))) {
                    return FolderBundle.deserializeNBT(tag);
                }
            } catch (Exception ignored) {
                try {
                    String text = Files.readString(file.toPath());
                    if (text != null && !text.trim().isEmpty()) {
                        return FolderCodec.importPackageFromString(text.trim());
                    }
                } catch (Exception ignored2) {}
            }
            return null;
        }

        public static Bundle loadBlueprint(File file) {
            if (file == null || !file.exists() || !file.isFile()) return null;
            try {
                CompoundTag tag = NbtIo.readCompressed(file);
                if (tag != null) {
                    return Bundle.deserializeNBT(tag);
                }
            } catch (Exception ignored) {
                // If NBT compressed read fails, try reading as raw text (GTBOARD:... string)
                try {
                    String text = Files.readString(file.toPath());
                    if (text != null && !text.trim().isEmpty()) {
                        return Codec.importPackageFromString(text.trim());
                    }
                } catch (Exception e) {
                    // Ignore parse failures
                }
            }
            return null;
        }

        public static List<SavedBlueprintEntry> listSavedBlueprints() {
            File dir = getBlueprintsDirectory();
            if (!dir.exists() || !dir.isDirectory()) {
                return Collections.emptyList();
            }

            File[] files = dir.listFiles((d, name) -> {
                String lower = name.toLowerCase(java.util.Locale.ROOT);
                return lower.endsWith(".gtcb") || lower.endsWith(".gtboard") || lower.endsWith(".nbt") || lower.endsWith(".txt");
            });

            if (files == null || files.length == 0) {
                return Collections.emptyList();
            }

            List<SavedBlueprintEntry> entries = new ArrayList<>();
            for (File file : files) {
                try {
                    FolderBundle folderPkg = loadFolderBlueprint(file);
                    if (folderPkg != null) {
                        Metadata meta = new Metadata();
                        meta.setTitle("≡ " + folderPkg.getRootFolderName() + " (" + folderPkg.getPages().size() + " pages)");
                        meta.setDescription(folderPkg.getDescription());
                        meta.setAuthor(folderPkg.getAuthor());
                        int totalNodes = folderPkg.getPages().stream().mapToInt(p -> p.graph() != null ? p.graph().getNodes().size() : 0).sum();
                        meta.setNodeCount(totalNodes);
                        meta.setMachineCount(totalNodes);
                        entries.add(new SavedBlueprintEntry(
                                file,
                                file.getName(),
                                file.lastModified(),
                                file.length(),
                                meta
                        ));
                        continue;
                    }

                    Bundle pkg = loadBlueprint(file);
                    Metadata meta = pkg != null ? pkg.getMetadata() : new Metadata();
                    if (meta.getTitle() == null || meta.getTitle().isEmpty() || "Factory Blueprint".equals(meta.getTitle())) {
                        String baseName = file.getName();
                        int dot = baseName.lastIndexOf('.');
                        if (dot > 0) baseName = baseName.substring(0, dot);
                        meta.setTitle(baseName);
                    }
                    entries.add(new SavedBlueprintEntry(
                            file,
                            file.getName(),
                            file.lastModified(),
                            file.length(),
                            meta
                    ));
                } catch (Exception ignored) {}
            }

            entries.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            return entries;
        }

        public static boolean deleteBlueprint(File file) {
            if (file != null && file.exists()) {
                return file.delete();
            }
            return false;
        }

        public static void openBlueprintsFolder() {
            try {
                File dir = getBlueprintsDirectory();
                Util.getPlatform().openFile(dir);
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }
    }

    /**
     * Metadata container for blueprint packages and shareable codes.
     */
    public static class Metadata {

        private String title;
        private String description;
        private String author;
        private long createdAt;
        private int nodeCount;
        private int machineCount;
        private int connectionCount;
        private double netEuPerTick;
        private double netFePerTick;
        private double netSuPerTick;
        private final List<CoreModelRecipe.Stack> primaryInputs = new ArrayList<>();
        private final List<CoreModelRecipe.Stack> primaryOutputs = new ArrayList<>();

        public Metadata() {
            this.title = "Factory Blueprint";
            this.description = "";
            this.author = "";
            this.createdAt = System.currentTimeMillis();
        }

        public static Metadata fromGraph(CoreModelGraph graph, String title, String description, String author) {
            Metadata meta = new Metadata();
            meta.setTitle(title != null && !title.trim().isEmpty() ? title.trim() : "Factory Blueprint");
            meta.setDescription(description != null ? description.trim() : "");
            meta.setAuthor(author != null ? author.trim() : "");
            meta.setCreatedAt(System.currentTimeMillis());

            if (graph != null) {
                meta.setNodeCount(graph.getNodes().size());
                meta.setConnectionCount(graph.getConnections().size());

                CoreSolverSummary.Balance summary = CoreSolver.computeSummary(graph);
                meta.setMachineCount(summary.totalMachineCount());
                meta.setNetEuPerTick(summary.totalEUt());
                meta.setNetFePerTick(summary.totalFE());
                meta.setNetSuPerTick(summary.totalSU());

                List<Map.Entry<CoreModelRecipe.Stack, Double>> sortedInputs = new ArrayList<>(summary.rawInputs().entrySet());
                sortedInputs.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
                for (int i = 0; i < Math.min(6, sortedInputs.size()); i++) {
                    CoreModelRecipe.Stack base = sortedInputs.get(i).getKey();
                    double amt = sortedInputs.get(i).getValue();
                    CoreModelRecipe.Stack stack = base.isFluid()
                            ? CoreModelRecipe.Stack.fluid(base.getId(), base.getDisplayName(), amt)
                            : CoreModelRecipe.Stack.item(base.getId(), base.getDisplayName(), amt);
                    meta.primaryInputs.add(stack);
                }

                List<Map.Entry<CoreModelRecipe.Stack, Double>> sortedOutputs = new ArrayList<>(summary.netOutputs().entrySet());
                sortedOutputs.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
                for (int i = 0; i < Math.min(6, sortedOutputs.size()); i++) {
                    CoreModelRecipe.Stack base = sortedOutputs.get(i).getKey();
                    double amt = sortedOutputs.get(i).getValue();
                    CoreModelRecipe.Stack stack = base.isFluid()
                            ? CoreModelRecipe.Stack.fluid(base.getId(), base.getDisplayName(), amt)
                            : CoreModelRecipe.Stack.item(base.getId(), base.getDisplayName(), amt);
                    meta.primaryOutputs.add(stack);
                }
            }

            return meta;
        }

        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public String getAuthor() {
            return author;
        }

        public void setAuthor(String author) {
            this.author = author;
        }

        public long getCreatedAt() {
            return createdAt;
        }

        public void setCreatedAt(long createdAt) {
            this.createdAt = createdAt;
        }

        public int getNodeCount() {
            return nodeCount;
        }

        public void setNodeCount(int nodeCount) {
            this.nodeCount = nodeCount;
        }

        public int getMachineCount() {
            return machineCount > 0 ? machineCount : nodeCount;
        }

        public void setMachineCount(int machineCount) {
            this.machineCount = machineCount;
        }

        public int getConnectionCount() {
            return connectionCount;
        }

        public void setConnectionCount(int connectionCount) {
            this.connectionCount = connectionCount;
        }

        public double getNetEuPerTick() {
            return netEuPerTick;
        }

        public void setNetEuPerTick(double netEuPerTick) {
            this.netEuPerTick = netEuPerTick;
        }

        public double getNetFePerTick() {
            return netFePerTick;
        }

        public void setNetFePerTick(double netFePerTick) {
            this.netFePerTick = netFePerTick;
        }

        public double getNetSuPerTick() {
            return netSuPerTick;
        }

        public void setNetSuPerTick(double netSuPerTick) {
            this.netSuPerTick = netSuPerTick;
        }

        public List<CoreModelRecipe.Stack> getPrimaryInputs() {
            return Collections.unmodifiableList(primaryInputs);
        }

        public List<CoreModelRecipe.Stack> getPrimaryOutputs() {
            return Collections.unmodifiableList(primaryOutputs);
        }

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

            if (!primaryInputs.isEmpty()) {
                ListTag inList = new ListTag();
                for (CoreModelRecipe.Stack in : primaryInputs) {
                    inList.add(in.serializeNBT());
                }
                tag.put("primaryInputs", inList);
            }

            if (!primaryOutputs.isEmpty()) {
                ListTag outList = new ListTag();
                for (CoreModelRecipe.Stack out : primaryOutputs) {
                    outList.add(out.serializeNBT());
                }
                tag.put("primaryOutputs", outList);
            }

            return tag;
        }

        public static Metadata deserializeNBT(CompoundTag tag) {
            Metadata meta = new Metadata();
            if (tag == null) return meta;

            if (tag.contains("title")) meta.setTitle(tag.getString("title"));
            if (tag.contains("description")) meta.setDescription(tag.getString("description"));
            if (tag.contains("author")) meta.setAuthor(tag.getString("author"));
            if (tag.contains("createdAt")) meta.setCreatedAt(tag.getLong("createdAt"));
            if (tag.contains("nodeCount")) meta.setNodeCount(tag.getInt("nodeCount"));
            if (tag.contains("machineCount")) meta.setMachineCount(tag.getInt("machineCount"));
            else if (tag.contains("nodeCount")) meta.setMachineCount(tag.getInt("nodeCount"));
            if (tag.contains("connectionCount")) meta.setConnectionCount(tag.getInt("connectionCount"));
            if (tag.contains("netEuPerTick")) meta.setNetEuPerTick(tag.getDouble("netEuPerTick"));
            if (tag.contains("netFePerTick")) meta.setNetFePerTick(tag.getDouble("netFePerTick"));
            if (tag.contains("netSuPerTick")) meta.setNetSuPerTick(tag.getDouble("netSuPerTick"));

            if (tag.contains("primaryInputs", Tag.TAG_LIST)) {
                ListTag inList = tag.getList("primaryInputs", Tag.TAG_COMPOUND);
                for (int i = 0; i < inList.size(); i++) {
                    meta.primaryInputs.add(CoreModelRecipe.Stack.deserializeNBT(inList.getCompound(i)));
                }
            }

            if (tag.contains("primaryOutputs", Tag.TAG_LIST)) {
                ListTag outList = tag.getList("primaryOutputs", Tag.TAG_COMPOUND);
                for (int i = 0; i < outList.size(); i++) {
                    meta.primaryOutputs.add(CoreModelRecipe.Stack.deserializeNBT(outList.getCompound(i)));
                }
            }

            return meta;
        }
    }

    /**
     * Encapsulates a complete blueprint package containing metadata, graph topology, and viewport settings.
     */
    public static class Bundle {

        public static final int CURRENT_VERSION = 2;

        private Metadata metadata;
        private CoreModelGraph graph;
        private double panX = 40.0;
        private double panY = 40.0;
        private double zoom = 1.0;

        public Bundle(Metadata metadata, CoreModelGraph graph, double panX, double panY, double zoom) {
            this.metadata = metadata != null ? metadata : new Metadata();
            this.graph = graph != null ? graph : new CoreModelGraph();
            this.panX = panX;
            this.panY = panY;
            this.zoom = zoom;
        }

        public Metadata getMetadata() {
            return metadata;
        }

        public CoreModelGraph getGraph() {
            return graph;
        }

        public double getPanX() {
            return panX;
        }

        public void setPanX(double panX) {
            this.panX = panX;
        }

        public double getPanY() {
            return panY;
        }

        public void setPanY(double panY) {
            this.panY = panY;
        }

        public double getZoom() {
            return zoom;
        }

        public void setZoom(double zoom) {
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

            if (root.contains("version") && root.contains("graph")) {
                Metadata meta = root.contains("meta")
                        ? Metadata.deserializeNBT(root.getCompound("meta"))
                        : new Metadata();
                CoreModelGraph graph = CoreModelGraph.deserializeNBT(root.getCompound("graph"));
                double panX = root.contains("panX") ? root.getDouble("panX") : 40.0;
                double panY = root.contains("panY") ? root.getDouble("panY") : 40.0;
                double zoom = root.contains("zoom") ? root.getDouble("zoom") : 1.0;
                return new Bundle(meta, graph, panX, panY, zoom);
            }

            // Legacy V1 format fallback (root tag is directly CoreModelGraph serialized data)
            CoreModelGraph graph = CoreModelGraph.deserializeNBT(root);
            double panX = root.contains("panX") ? root.getDouble("panX") : 40.0;
            double panY = root.contains("panY") ? root.getDouble("panY") : 40.0;
            double zoom = root.contains("zoom") ? root.getDouble("zoom") : 1.0;
            Metadata meta = Metadata.fromGraph(graph, "Imported Factory", "", "");
            return new Bundle(meta, graph, panX, panY, zoom);
        }
    }

    public static class FolderCodec {
        public static final String PREFIX = "GTFOLDER:";

        public static FolderBundle createFolderPackage(String folderPath, String title, String description, String author) {
            String targetFolder = folderPath != null ? folderPath.trim() : "";
            String displayTitle = (title != null && !title.trim().isEmpty()) ? title.trim() : (targetFolder.isEmpty() ? "Root" : targetFolder);

            FolderBundle pkg = new FolderBundle(displayTitle, description, author, System.currentTimeMillis());
            List<CoreStoragePages.Page> allPages = CoreStorage.getInstance().getPages();

            for (CoreStoragePages.Page page : allPages) {
                String pFolder = page.getFolderPath() != null ? page.getFolderPath().trim() : "";
                boolean matches = false;
                String relativePath = "";

                if (targetFolder.isEmpty()) {
                    matches = true;
                    relativePath = pFolder;
                } else if (pFolder.equalsIgnoreCase(targetFolder)) {
                    matches = true;
                    relativePath = "";
                } else if (pFolder.toLowerCase().startsWith(targetFolder.toLowerCase() + "/")) {
                    matches = true;
                    relativePath = pFolder.substring(targetFolder.length() + 1);
                }

                if (matches) {
                    pkg.addPage(new FolderBundle.FolderPageEntry(
                            page.getName(),
                            relativePath,
                            page.getRepresentativeIcon(),
                            page.getPanX(),
                            page.getPanY(),
                            page.getZoom(),
                            page.getGraph()
                    ));
                }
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
            if (pkg == null) return "";
            try {
                CompoundTag tag = pkg.serializeNBT();
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                NbtIo.writeCompressed(tag, baos);
                String b64 = Base64.getEncoder().encodeToString(baos.toByteArray());
                String safeTitle = pkg.getRootFolderName().replace(":", "-").trim();
                if (!safeTitle.isEmpty()) {
                    return PREFIX + safeTitle + ":" + b64;
                }
                return PREFIX + b64;
            } catch (Exception e) {
                e.printStackTrace();
                return "";
            }
        }

        public static FolderBundle importPackageFromString(String code) {
            if (code == null) return null;
            String trimmed = code.trim();
            if (trimmed.startsWith(PREFIX)) {
                trimmed = trimmed.substring(PREFIX.length()).trim();
            } else {
                return null;
            }

            String prefixTitle = null;
            String payload = trimmed;
            int lastColon = trimmed.lastIndexOf(':');
            if (lastColon != -1) {
                prefixTitle = trimmed.substring(0, lastColon).trim();
                payload = trimmed.substring(lastColon + 1).trim();
            }

            byte[] bytes = null;
            try {
                bytes = Base64.getDecoder().decode(payload);
            } catch (Exception e) {
                if (lastColon != -1) {
                    try {
                        bytes = Base64.getDecoder().decode(trimmed);
                        prefixTitle = null;
                    } catch (Exception ignored) {}
                }
            }

            if (bytes == null || bytes.length == 0) {
                return null;
            }

            try {
                ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
                CompoundTag tag = NbtIo.readCompressed(bais);
                if (tag != null) {
                    FolderBundle pkg = FolderBundle.deserializeNBT(tag);
                    if (pkg != null && prefixTitle != null && !prefixTitle.isEmpty()) {
                        if (pkg.getRootFolderName() == null || pkg.getRootFolderName().isEmpty() || "Folder".equals(pkg.getRootFolderName())) {
                            pkg.setRootFolderName(prefixTitle);
                        }
                    }
                    return pkg;
                }
            } catch (Exception ignored) {}
            return null;
        }

        public static int importFolderToBoardManager(FolderBundle pkg, String targetParentFolder) {
            if (pkg == null || pkg.getPages().isEmpty()) return -1;

            CoreStorage bm = CoreStorage.getInstance();
            String baseFolder = (targetParentFolder != null && !targetParentFolder.trim().isEmpty())
                    ? targetParentFolder.trim() + "/" + pkg.getRootFolderName()
                    : pkg.getRootFolderName();

            baseFolder = resolveUniqueFolderName(baseFolder);

            int firstPageIndex = -1;
            for (FolderBundle.FolderPageEntry entry : pkg.getPages()) {
                String fullFolder = entry.relativeFolderPath().isEmpty()
                        ? baseFolder
                        : (baseFolder + "/" + entry.relativeFolderPath());

                CoreModelGraph graphCopy = entry.graph() != null ? entry.graph() : new CoreModelGraph();
                CoreStoragePages.Page page = new CoreStoragePages.Page(java.util.UUID.randomUUID().toString(), entry.name(), graphCopy);
                page.setFolderPath(fullFolder);
                page.setRepresentativeIcon(entry.icon());
                page.setPanX(entry.panX());
                page.setPanY(entry.panY());
                page.setZoom(entry.zoom());

                bm.addPage(page);

                int idx = bm.getPages().indexOf(page);
                if (firstPageIndex == -1) {
                    firstPageIndex = idx;
                }
            }

            return firstPageIndex;
        }

        private static String resolveUniqueFolderName(String baseFolder) {
            List<String> existing = CoreStorage.getInstance().getAllFolders();
            if (!existing.contains(baseFolder)) {
                return baseFolder;
            }
            int counter = 1;
            while (existing.contains(baseFolder + " (" + counter + ")")) {
                counter++;
            }
            return baseFolder + " (" + counter + ")";
        }
    }

    public static class FolderBundle {
        public static final String FORMAT = "gtcalcboard_folder_blueprint";
        public static final int CURRENT_VERSION = 1;

        private String rootFolderName;
        private String description;
        private String author;
        private final long createdAt;
        private final List<FolderPageEntry> pages = new ArrayList<>();
        private final List<String> subFolders = new ArrayList<>();

        public record FolderPageEntry(
                String name,
                String relativeFolderPath,
                ItemStack icon,
                double panX,
                double panY,
                double zoom,
                CoreModelGraph graph
        ) {}

        public FolderBundle(String rootFolderName, String description, String author, long createdAt) {
            this.rootFolderName = rootFolderName != null ? rootFolderName : "Folder";
            this.description = description != null ? description : "";
            this.author = author != null ? author : "";
            this.createdAt = createdAt > 0 ? createdAt : System.currentTimeMillis();
        }

        public String getRootFolderName() {
            return rootFolderName;
        }

        public void setRootFolderName(String rootFolderName) {
            this.rootFolderName = rootFolderName != null ? rootFolderName : "Folder";
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description != null ? description : "";
        }

        public String getAuthor() {
            return author;
        }

        public void setAuthor(String author) {
            this.author = author != null ? author : "";
        }

        public long getCreatedAt() {
            return createdAt;
        }

        public List<FolderPageEntry> getPages() {
            return pages;
        }

        public List<String> getSubFolders() {
            return subFolders;
        }

        public void addPage(FolderPageEntry entry) {
            if (entry != null) {
                this.pages.add(entry);
            }
        }

        public void addSubFolder(String relPath) {
            if (relPath != null && !relPath.trim().isEmpty() && !subFolders.contains(relPath.trim())) {
                this.subFolders.add(relPath.trim());
            }
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("format", FORMAT);
            tag.putInt("version", CURRENT_VERSION);
            tag.putString("rootFolder", rootFolderName);
            tag.putString("desc", description);
            tag.putString("author", author);
            tag.putLong("created", createdAt);

            ListTag pagesList = new ListTag();
            for (FolderPageEntry page : pages) {
                CompoundTag pTag = new CompoundTag();
                pTag.putString("name", page.name());
                pTag.putString("relPath", page.relativeFolderPath() != null ? page.relativeFolderPath() : "");
                if (page.icon() != null && !page.icon().isEmpty()) {
                    pTag.put("icon", page.icon().save(new CompoundTag()));
                }
                pTag.putDouble("panX", page.panX());
                pTag.putDouble("panY", page.panY());
                pTag.putDouble("zoom", page.zoom());
                if (page.graph() != null) {
                    pTag.put("graph", page.graph().serializeNBT(page.panX(), page.panY(), page.zoom()));
                }
                pagesList.add(pTag);
            }
            tag.put("pages", pagesList);

            ListTag subsList = new ListTag();
            for (String sub : subFolders) {
                CompoundTag sTag = new CompoundTag();
                sTag.putString("path", sub);
                subsList.add(sTag);
            }
            tag.put("subFolders", subsList);

            return tag;
        }

        public static FolderBundle deserializeNBT(CompoundTag tag) {
            if (tag == null) return null;
            if (!FORMAT.equals(tag.getString("format"))) return null;

            String rootFolder = tag.getString("rootFolder");
            String desc = tag.getString("desc");
            String author = tag.getString("author");
            long created = tag.getLong("created");

            FolderBundle pkg = new FolderBundle(rootFolder, desc, author, created);

            if (tag.contains("pages", Tag.TAG_LIST)) {
                ListTag pagesList = tag.getList("pages", Tag.TAG_COMPOUND);
                for (int i = 0; i < pagesList.size(); i++) {
                    CompoundTag pTag = pagesList.getCompound(i);
                    String name = pTag.getString("name");
                    String relPath = pTag.getString("relPath");
                    ItemStack icon = pTag.contains("icon") ? ItemStack.of(pTag.getCompound("icon")) : ItemStack.EMPTY;
                    double panX = pTag.getDouble("panX");
                    double panY = pTag.getDouble("panY");
                    double zoom = pTag.contains("zoom") ? pTag.getDouble("zoom") : 1.0;
                    CoreModelGraph graph = pTag.contains("graph") ? CoreModelGraph.deserializeNBT(pTag.getCompound("graph")) : new CoreModelGraph();

                    pkg.addPage(new FolderPageEntry(name, relPath, icon, panX, panY, zoom, graph));
                }
            }

            if (tag.contains("subFolders", Tag.TAG_LIST)) {
                ListTag subsList = tag.getList("subFolders", Tag.TAG_COMPOUND);
                for (int i = 0; i < subsList.size(); i++) {
                    CompoundTag sTag = subsList.getCompound(i);
                    pkg.addSubFolder(sTag.getString("path"));
                }
            }

            return pkg;
        }
    }
}
