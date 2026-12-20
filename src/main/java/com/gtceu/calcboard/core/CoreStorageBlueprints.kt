package com.gtceu.calcboard.core
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.zip.CRC32
import net.minecraft.Util
import net.minecraft.nbt.*
import net.minecraft.world.item.ItemStack
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.listTag
import com.gtceu.calcboard.core.CoreUtil.or
object CoreStorageBlueprints {
    /** Writes "PREFIX[title:]base64", where base64 holds the compressed NBT. Returns "" on failure. */
    fun encode(prefix: String, title: String, tag: () -> CompoundTag): String {
        try {
            val out = ByteArrayOutputStream()
            NbtIo.writeCompressed(tag(), out)
            val b64 = Base64.getEncoder().encodeToString(out.toByteArray())
            return if (title.isEmpty()) prefix + b64 else prefix + title.replace(":", "-") + ":" + b64
        } catch (e: Exception) {
            e.printStackTrace()
            return ""
        }
    }

    /**
     * Reads "[title:]base64" (prefix already removed) and hands the NBT and title to [read].
     * If the part after the last colon is not base64, the whole text is tried without a title.
     * Returns null for anything that does not parse.
     */
    fun <T> decode(body: String, read: (CompoundTag, String?) -> T?): T? {
        var title: String? = null
        var payload = body
        val lastColon = body.lastIndexOf(':')
        if (lastColon != -1) {
            title = body.substring(0, lastColon).trim()
            payload = body.substring(lastColon + 1).trim()
        }
        var bytes: ByteArray? = null
        try { bytes = Base64.getDecoder().decode(payload) } catch (e: Exception) {
            if (lastColon != -1) {
                try {
                    bytes = Base64.getDecoder().decode(body)
                    title = null
                } catch (ignored: Exception) {}
            }
        }
        if (bytes == null || bytes.isEmpty()) return null
        return try { read(NbtIo.readCompressed(ByteArrayInputStream(bytes)), title) } catch (e: Exception) { null }
    }

    fun readStacks(tag: CompoundTag, key: String): List<CoreModelRecipe.Stack> {
        val list = tag.getList(key, Tag.TAG_COMPOUND.toInt())
        return list.indices.map { CoreModelRecipe.Stack.deserializeNBT(list.getCompound(it)) }
    }

    object Codec {
        const val PREFIX = "GTBOARD:"

        @JvmStatic fun exportToString(graph: CoreModelGraph?, title: String?, description: String?, author: String?, panX: Double, panY: Double, zoom: Double): String {
            if (graph == null) return ""
            val cleanTitle = title?.replace("\r", "")?.replace("\n", " ")?.trim() ?: ""
            return CoreStorageBlueprints.encode(PREFIX, cleanTitle) { Bundle(Metadata.fromGraph(graph, if (cleanTitle.isEmpty()) "Factory Blueprint" else cleanTitle, description, author), graph, panX, panY, zoom).serializeNBT() }
        }

        @JvmStatic fun exportToString(graph: CoreModelGraph?, panX: Double, panY: Double, zoom: Double) = exportToString(graph, "Factory Blueprint", "", "", panX, panY, zoom)

        /** The "GTBOARD:" prefix is optional. A title in the code fills in a missing or generic title. */
        @JvmStatic fun importPackageFromString(code: String?): Bundle? {
            if (code == null) return null
            var body = code.trim()
            if (body.startsWith(PREFIX)) body = body.substring(PREFIX.length).trim()
            return CoreStorageBlueprints.decode(body) { tag, prefixTitle ->
                val pkg = Bundle.deserializeNBT(tag)
                val t = pkg.metadata.title
                if (!prefixTitle.isNullOrEmpty() && (blank(t) || "Imported Factory" == t)) { pkg.metadata.title = prefixTitle }
                pkg
            }
        }

        @JvmStatic fun importFromString(code: String?, outViewport: DoubleArray?): CoreModelGraph? {
            val pkg = importPackageFromString(code) ?: return null
            if (outViewport != null && outViewport.size >= 3) {
                outViewport[0] = pkg.panX
                outViewport[1] = pkg.panY
                outViewport[2] = pkg.zoom
            }
            return pkg.graph
        }
    }

    /** A board picture carries its page: the blueprint code in an iTXt chunk (UTF-8, so any page name fits) just before IEND. */
    object Png {
        val SIGNATURE = byteArrayOf(137.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)
        /** The keyword, then no compression, no language and no translated keyword. */
        val HEADER = "gtcalcboard\u0000\u0000\u0000\u0000\u0000".toByteArray(StandardCharsets.ISO_8859_1)

        /** The picture with the code in it; unchanged when it does not end in IEND. */
        @JvmStatic fun embed(png: ByteArray, code: String): ByteArray {
            val iend = png.size - 12
            if (iend < SIGNATURE.size || "IEND" != String(png, iend + 4, 4, StandardCharsets.ISO_8859_1)) return png
            val text = code.toByteArray(StandardCharsets.UTF_8)
            val chunk = ByteBuffer.allocate(4 + HEADER.size + text.size).put("iTXt".toByteArray(StandardCharsets.ISO_8859_1)).put(HEADER).put(text)
            val crc = CRC32()
            crc.update(chunk.array())
            return ByteBuffer.allocate(png.size + chunk.capacity() + 8).put(png, 0, iend).putInt(chunk.capacity() - 4).put(chunk.array()).putInt(crc.value.toInt()).put(png, iend, 12).array()
        }

        /** The code a picture carries, or null for junk or a picture without one. Other chunks are skipped, not read, so big pictures are cheap. */
        @JvmStatic fun read(stream: InputStream): String? {
            try {
                DataInputStream(stream).use { input ->
                    if (!input.readNBytes(SIGNATURE.size).contentEquals(SIGNATURE)) return null
                    while (true) {
                        val length = input.readInt()
                        val type = String(input.readNBytes(4), StandardCharsets.ISO_8859_1)
                        if (length < 0 || type == "IEND") return null
                        if (type != "iTXt" || length <= HEADER.size) {
                            input.skipNBytes(length + 4L)
                            continue
                        }
                        val data = input.readNBytes(length)
                        if (data.size == length && java.util.Arrays.equals(data, 0, HEADER.size, HEADER, 0, HEADER.size)) return String(data, HEADER.size, length - HEADER.size, StandardCharsets.UTF_8)
                        input.skipNBytes(4)
                    }
                }
            } catch (e: Exception) { return null }
            return null
        }

        @JvmStatic fun read(file: File): String? = try { read(FileInputStream(file)) } catch (e: Exception) { null }
    }

    /** Blueprint files (*.gtcb) in the blueprints folder. */
    object Disk {
        const val DEFAULT_EXTENSION = ".gtcb"
        @JvmRecord data class SavedBlueprintEntry(val file: File, val fileName: String, val lastModified: Long, val fileSize: Long, val metadata: Metadata)
        /** Where board pictures are saved; the Files tab lists the ones that carry a page. */
        @JvmStatic fun getPicturesDirectory() = File(CoreStorage.getInstance().saveDirectory.parentFile, "screenshots/gtcalcboard")
        @JvmStatic fun getBlueprintsDirectory(): File = File(CoreStorage.getInstance().saveDirectory, "blueprints").also { if (!it.exists()) it.mkdirs() }

        fun sanitizeFilename(name: String?): String {
            if (name == null) return "blueprint"
            return name.trim().replace(Regex("[\\\\/:*?\"<>|]+"), "_").replace(Regex("\\s+"), " ").replace(Regex("^[_\\s]+|[_\\s]+$"), "").trim().ifEmpty { "blueprint" }
        }

        @JvmStatic fun saveBlueprint(title: String?, pkg: Bundle?): File? = if (pkg == null) null else save(title) { pkg.serializeNBT() }
        @JvmStatic fun saveFolderBlueprint(title: String?, pkg: FolderBundle?): File? = if (pkg == null) null else save(title) { pkg.serializeNBT() }

        /** Writes a temp file first, so a failed save never leaves a broken blueprint. Returns null on failure. */
        fun save(title: String?, tag: () -> CompoundTag): File? {
            val file = File(getBlueprintsDirectory(), sanitizeFilename(title) + DEFAULT_EXTENSION)
            try {
                val tempFile = File(file.parentFile, file.name + ".tmp")
                NbtIo.writeCompressed(tag(), tempFile)
                try { Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) } catch (e: Exception) { Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING) }
                return file
            } catch (e: Exception) {
                e.printStackTrace()
                return null
            }
        }

        @JvmStatic fun loadFolderBlueprint(file: File?): FolderBundle? = load(file, { FolderBundle.deserializeNBT(it) }, { FolderCodec.importPackageFromString(it) })
        @JvmStatic fun loadBlueprint(file: File?): Bundle? = load(file, { Bundle.deserializeNBT(it) }, { Codec.importPackageFromString(it) })

        /** Reads compressed NBT; a file that is not NBT may hold a pasted code as text, or a picture with the code in its chunk. */
        fun <T> load(file: File?, fromTag: (CompoundTag) -> T?, fromText: (String) -> T?): T? {
            if (file == null || !file.isFile) return null
            return try { fromTag(NbtIo.readCompressed(file)) } catch (notNbt: Exception) {
                try { (if (file.name.lowercase().endsWith(".png")) Png.read(file) else Files.readString(file.toPath()))?.takeIf { it.isNotEmpty() }?.let { fromText(it.trim()) } } catch (ignored: Exception) { null }
            }
        }

        @JvmStatic fun listSavedBlueprints(): List<SavedBlueprintEntry> {
            val files = (getBlueprintsDirectory().listFiles { _, name -> Regex(""".*\.(gtcb|gtboard|nbt|txt)""").matches(name.lowercase()) } ?: arrayOf()).toList() + (getPicturesDirectory().listFiles { _, name -> name.lowercase().endsWith(".png") } ?: arrayOf())
            return files.mapNotNull { file ->
                try {
                    val meta: Metadata
                    val folderPkg = loadFolderBlueprint(file)
                    if (folderPkg != null) {
                        meta = Metadata()
                        meta.title = folderPkg.rootFolderName + " (" + folderPkg.pages.size + " pages)"
                        meta.description = folderPkg.description
                        meta.author = folderPkg.author
                        meta.machineCount = folderPkg.pages.sumOf { it.graph?.nodes?.size ?: 0 }
                        meta.nodeCount = meta.machineCount
                    } else {
                        val pkg = loadBlueprint(file)
                        if (pkg == null && file.name.lowercase().endsWith(".png")) return@mapNotNull null
                        meta = pkg?.metadata ?: Metadata()
                        if (blank(meta.title) || "Factory Blueprint" == meta.title) {
                            val baseName = file.name
                            val dot = baseName.lastIndexOf('.')
                            meta.title = if (dot > 0) baseName.substring(0, dot) else baseName
                        }
                    }
                    SavedBlueprintEntry(file, file.name, file.lastModified(), file.length(), meta)
                } catch (ignored: Exception) { null }
            }.sortedByDescending { it.lastModified }
        }

        @JvmStatic fun deleteBlueprint(file: File?) = file != null && file.exists() && file.delete()

        @JvmStatic fun openBlueprintsFolder() {
            try { Util.getPlatform().openFile(getBlueprintsDirectory()) } catch (t: Throwable) { t.printStackTrace() }
        }
    }

    /** Title, author and summary numbers shown for a blueprint. */
    class Metadata {
        @JvmField var title = "Factory Blueprint"
        @JvmField var description = ""
        @JvmField var author = ""
        var createdAt = System.currentTimeMillis()
        @JvmField var nodeCount = 0
        @JvmField var machineCount = 0
        @JvmField var connectionCount = 0
        @JvmField var netEuPerTick = 0.0
        @JvmField var netFePerTick = 0.0
        @JvmField var netSuPerTick = 0.0
        @JvmField val primaryInputs = ArrayList<CoreModelRecipe.Stack>()
        @JvmField val primaryOutputs = ArrayList<CoreModelRecipe.Stack>()
        fun getMachineCount() = if (machineCount > 0) machineCount else nodeCount
        fun getPrimaryInputs(): List<CoreModelRecipe.Stack> = Collections.unmodifiableList(primaryInputs)
        fun getPrimaryOutputs(): List<CoreModelRecipe.Stack> = Collections.unmodifiableList(primaryOutputs)

        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            tag.putString("title", or(title, ""))
            tag.putString("description", or(description, ""))
            tag.putString("author", or(author, ""))
            tag.putLong("createdAt", createdAt)
            tag.putInt("nodeCount", nodeCount)
            tag.putInt("machineCount", machineCount)
            tag.putInt("connectionCount", connectionCount)
            tag.putDouble("netEuPerTick", netEuPerTick)
            tag.putDouble("netFePerTick", netFePerTick)
            tag.putDouble("netSuPerTick", netSuPerTick)
            if (!primaryInputs.isEmpty()) tag.put("primaryInputs", listTag(primaryInputs) { it.serializeNBT() })
            if (!primaryOutputs.isEmpty()) tag.put("primaryOutputs", listTag(primaryOutputs) { it.serializeNBT() })
            return tag
        }

        companion object {
            @JvmStatic fun fromGraph(graph: CoreModelGraph?, title: String?, description: String?, author: String?): Metadata {
                val meta = Metadata()
                meta.title = title?.trim()?.ifEmpty { null } ?: "Factory Blueprint"
                meta.description = description?.trim() ?: ""
                meta.author = author?.trim() ?: ""
                if (graph != null) {
                    meta.nodeCount = graph.nodes.size
                    meta.connectionCount = graph.connections.size
                    val summary = CoreSolverSummary.computeSummary(graph)
                    meta.machineCount = summary.totalMachineCount
                    meta.netEuPerTick = summary.totalEUt
                    meta.netFePerTick = summary.totalFE
                    meta.netSuPerTick = summary.totalSU
                    addTopSix(summary.rawInputs, meta.primaryInputs)
                    addTopSix(summary.netOutputs, meta.primaryOutputs)
                }
                return meta
            }

            /** The six largest amounts, as stacks carrying that amount. */
            fun addTopSix(amounts: Map<CoreModelRecipe.Stack, Double>, into: MutableList<CoreModelRecipe.Stack>) {
                amounts.entries.sortedByDescending { it.value }.take(6).forEach { (base, amount) -> into.add(if (base.isFluid) CoreModelRecipe.Stack.fluid(base.id, base.getDisplayName(), amount) else CoreModelRecipe.Stack.item(base.id, base.getDisplayName(), amount)) }
            }

            @JvmStatic fun deserializeNBT(tag: CompoundTag): Metadata {
                val meta = Metadata()
                if (tag.contains("title")) meta.title = tag.getString("title")
                meta.description = tag.getString("description")
                meta.author = tag.getString("author")
                if (tag.contains("createdAt")) meta.createdAt = tag.getLong("createdAt")
                meta.nodeCount = tag.getInt("nodeCount")
                if (tag.contains("machineCount")) { meta.machineCount = tag.getInt("machineCount") }
                else if (tag.contains("nodeCount")) { meta.machineCount = tag.getInt("nodeCount") }
                meta.connectionCount = tag.getInt("connectionCount")
                meta.netEuPerTick = tag.getDouble("netEuPerTick")
                meta.netFePerTick = tag.getDouble("netFePerTick")
                meta.netSuPerTick = tag.getDouble("netSuPerTick")
                meta.primaryInputs.addAll(CoreStorageBlueprints.readStacks(tag, "primaryInputs"))
                meta.primaryOutputs.addAll(CoreStorageBlueprints.readStacks(tag, "primaryOutputs"))
                return meta
            }
        }
    }

    /** One blueprint: metadata, graph and view position. */
    class Bundle(metadata: Metadata?, graph: CoreModelGraph?, @JvmField val panX: Double, @JvmField val panY: Double, @JvmField val zoom: Double) {
        @JvmField val metadata: Metadata = metadata ?: Metadata()
        @JvmField val graph: CoreModelGraph = graph ?: CoreModelGraph()

        fun serializeNBT(): CompoundTag {
            val root = CompoundTag()
            root.putInt("version", CURRENT_VERSION)
            root.put("meta", metadata.serializeNBT())
            root.putDouble("panX", panX)
            root.putDouble("panY", panY)
            root.putDouble("zoom", zoom)
            root.put("graph", graph.serializeNBT(panX, panY, zoom))
            return root
        }

        companion object {
            const val CURRENT_VERSION = 2

            @JvmStatic fun deserializeNBT(root: CompoundTag?): Bundle {
                if (root == null) return Bundle(Metadata(), CoreModelGraph(), 40.0, 40.0, 1.0)
                val panX = if (root.contains("panX")) root.getDouble("panX") else 40.0
                val panY = if (root.contains("panY")) root.getDouble("panY") else 40.0
                val zoom = if (root.contains("zoom")) root.getDouble("zoom") else 1.0
                if (root.contains("version") && root.contains("graph")) { return Bundle(Metadata.deserializeNBT(root.getCompound("meta")), CoreModelGraph.deserializeNBT(root.getCompound("graph")), panX, panY, zoom) }
                // Version 1: the root tag is the graph itself.
                val graph = CoreModelGraph.deserializeNBT(root)
                return Bundle(Metadata.fromGraph(graph, "Imported Factory", "", ""), graph, panX, panY, zoom)
            }
        }
    }

    object FolderCodec {
        const val PREFIX = "GTFOLDER:"

        /** Packs every page in the folder and its subfolders; an empty path packs the whole board. */
        @JvmStatic fun createFolderPackage(folderPath: String?, title: String?, description: String?, author: String?): FolderBundle {
            val targetFolder = folderPath?.trim() ?: ""
            val pkg = FolderBundle(title?.trim()?.ifEmpty { null } ?: targetFolder.ifEmpty { "Root" }, description, author, System.currentTimeMillis())
            for (page in CoreStorage.getInstance().pageManager.pages) {
                val pFolder = page.folderPath.trim()
                val relativePath = when {
                    targetFolder.isEmpty() -> pFolder
                    pFolder.equals(targetFolder, ignoreCase = true) -> ""
                    pFolder.lowercase(Locale.getDefault()).startsWith(targetFolder.lowercase(Locale.getDefault()) + "/") -> pFolder.substring(targetFolder.length + 1)
                    else -> continue
                }
                pkg.pages.add(FolderBundle.FolderPageEntry(page.name, relativePath, page.representativeIcon, page.panX, page.panY, page.zoom, page.graph))
            }
            for (f in CoreStorage.getInstance().pageManager.allFolders) {
                if (targetFolder.isEmpty()) { pkg.addSubFolder(f) }
                else if (f.startsWith("$targetFolder/")) { pkg.addSubFolder(f.substring(targetFolder.length + 1)) }
            }
            return pkg
        }

        @JvmStatic fun exportToString(pkg: FolderBundle?): String = if (pkg == null) "" else CoreStorageBlueprints.encode(PREFIX, pkg.rootFolderName.replace(":", "-").trim()) { pkg.serializeNBT() }

        /** Needs the "GTFOLDER:" prefix. A title in the code fills in a missing or generic folder name. */
        @JvmStatic fun importPackageFromString(code: String?): FolderBundle? {
            if (code == null) return null
            val body = code.trim()
            if (!body.startsWith(PREFIX)) return null
            return CoreStorageBlueprints.decode(body.substring(PREFIX.length).trim()) { tag, prefixTitle ->
                val pkg = FolderBundle.deserializeNBT(tag)
                if (pkg != null && !prefixTitle.isNullOrEmpty() && (pkg.rootFolderName.isEmpty() || "Folder" == pkg.rootFolderName)) { pkg.setRootFolderName(prefixTitle) }
                pkg
            }
        }

        /** Adds the pages under a new folder (renamed if taken). Returns the index of the first page, or -1. */
        @JvmStatic fun importFolderToBoardManager(pkg: FolderBundle?, targetParentFolder: String?): Int {
            if (pkg == null || pkg.pages.isEmpty()) return -1
            val bm = CoreStorage.getInstance()
            var baseFolder = targetParentFolder?.trim()?.ifEmpty { null }?.let { "$it/${pkg.rootFolderName}" } ?: pkg.rootFolderName
            val existing = bm.pageManager.allFolders
            if (existing.contains(baseFolder)) {
                var counter = 1
                while (existing.contains("$baseFolder ($counter)")) counter++
                baseFolder = "$baseFolder ($counter)"
            }
            var firstPageIndex = -1
            for (entry in pkg.pages) {
                val page = CoreStoragePages.Page(UUID.randomUUID().toString(), entry.name, entry.graph).apply {
                    setFolderPath(if (entry.relativeFolderPath.isEmpty()) baseFolder else baseFolder + "/" + entry.relativeFolderPath)
                    setRepresentativeIcon(entry.icon)
                    panX = entry.panX
                    panY = entry.panY
                    setZoom(entry.zoom)
                }
                bm.pageManager.addPage(page)
                if (firstPageIndex == -1) firstPageIndex = bm.pageManager.pages.indexOf(page)
            }
            return firstPageIndex
        }
    }

    class FolderBundle(rootFolderName: String?, description: String?, author: String?, createdAt: Long) {
        @JvmField var rootFolderName: String = or(rootFolderName, "Folder")
        @JvmField var description: String = or(description, "")
        @JvmField val author: String = or(author, "")
        val createdAt = if (createdAt > 0) createdAt else System.currentTimeMillis()
        @JvmField val pages = ArrayList<FolderPageEntry>()
        val subFolders = ArrayList<String>()
        @JvmRecord data class FolderPageEntry(val name: String, val relativeFolderPath: String, val icon: ItemStack, val panX: Double, val panY: Double, val zoom: Double, val graph: CoreModelGraph)
        fun setRootFolderName(name: String?) { this.rootFolderName = or(name, "Folder") }
        fun setDescription(description: String?) { this.description = or(description, "") }
        fun addSubFolder(relPath: String?) { if (relPath != null && !relPath.trim().isEmpty() && !subFolders.contains(relPath.trim())) subFolders.add(relPath.trim()) }

        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            tag.putString("format", FORMAT)
            tag.putInt("version", CURRENT_VERSION)
            tag.putString("rootFolder", rootFolderName)
            tag.putString("desc", description)
            tag.putString("author", author)
            tag.putLong("created", createdAt)
            tag.put("pages", listTag(pages) { page ->
                val pTag = CompoundTag()
                pTag.putString("name", page.name)
                pTag.putString("relPath", page.relativeFolderPath)
                if (!page.icon.isEmpty()) pTag.put("icon", page.icon.save(CompoundTag()))
                pTag.putDouble("panX", page.panX)
                pTag.putDouble("panY", page.panY)
                pTag.putDouble("zoom", page.zoom)
                pTag.put("graph", page.graph.serializeNBT(page.panX, page.panY, page.zoom))
                pTag
            })
            tag.put("subFolders", listTag(subFolders) { sub -> CompoundTag().apply { putString("path", sub) } })
            return tag
        }

        companion object {
            const val FORMAT = "gtcalcboard_folder_blueprint"
            const val CURRENT_VERSION = 1

            /** @return null unless the tag is a folder blueprint */
            @JvmStatic fun deserializeNBT(tag: CompoundTag?): FolderBundle? {
                if (tag == null || FORMAT != tag.getString("format")) return null
                val pkg = FolderBundle(tag.getString("rootFolder"), tag.getString("desc"), tag.getString("author"), tag.getLong("created"))
                val pagesList = tag.getList("pages", Tag.TAG_COMPOUND.toInt())
                for (i in pagesList.indices) {
                    val pTag = pagesList.getCompound(i)
                    val icon = if (pTag.contains("icon")) ItemStack.of(pTag.getCompound("icon")) else ItemStack.EMPTY
                    val graph = if (pTag.contains("graph")) CoreModelGraph.deserializeNBT(pTag.getCompound("graph")) else CoreModelGraph()
                    pkg.pages.add(FolderPageEntry(pTag.getString("name"), pTag.getString("relPath"), icon, pTag.getDouble("panX"), pTag.getDouble("panY"), if (pTag.contains("zoom")) pTag.getDouble("zoom") else 1.0, graph))
                }
                val subsList = tag.getList("subFolders", Tag.TAG_COMPOUND.toInt())
                for (i in subsList.indices) pkg.addSubFolder(subsList.getCompound(i).getString("path"))
                return pkg
            }
        }
    }
}
