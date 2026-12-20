package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.text
import com.google.gson.*
import com.google.gson.reflect.TypeToken
import java.io.*
import java.nio.file.Path
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
/** Dialog for choosing which recipe categories the search shows, with a category search box. */
class ClientSearchFilter {
    data class CategoryEntry(val id: String, val displayName: String, val count: Int)

    /** Where everything in the dialog sits. The three preset buttons are All, None and Defaults. */
    class Layout(val x: Int, val y: Int, val w: Int, val h: Int, val btnX: IntArray, val btnW: IntArray, val listX: Int, val listY: Int, val listW: Int, val listH: Int) {
        val unsuppY get() = listY + listH + 4
        val doneX get() = x + (w - 60) / 2
        val doneY get() = y + h - 20
    }

    val searchBox = EditBox(Minecraft.getInstance().font, 0, 0, 100, 14, Component.translatable("gui.gtcalcboard.search")).apply {
        setMaxLength(256)
        setBordered(false)
        setTextColor(Theme.TEXT)
        setResponder { applyFilter(it) }
        setHint(Component.translatable("gui.gtcalcboard.filter.search_hint"))
    }
    val kit = ClientDialog.Kit()
    val allCategories = ArrayList<CategoryEntry>()
    val filteredCategories = ArrayList<CategoryEntry>()
    val scroll = ClientDialog.Scroll()
    var onFilterChanged: (() -> Unit)? = null
    var visible = Toggle.OFF
        set(v) {
            field = v
            if (v == Toggle.ON) {
                scroll.toTop()
                searchBox.value = ""
                searchBox.isFocused = true
                LAST_DISCOVERED?.let { updateCategories(it) }
                applyFilter("")
            }
        }

    fun updateCategories(discovered: Map<String, ClientSearch.CategoryInfo>?) {
        LAST_DISCOVERED = discovered
        allCategories.clear()
        discovered?.forEach { (id, info) -> allCategories.add(CategoryEntry(id, info.displayName, info.count)) }
        allCategories.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
        applyFilter(searchBox.value)
    }

    fun applyFilter(query: String?) {
        filteredCategories.clear()
        val lower = query?.trim()?.lowercase() ?: ""
        allCategories.filterTo(filteredCategories) { it.displayName.lowercase().contains(lower) || it.id.lowercase().contains(lower) }
        scroll.toTop()
    }

    fun layout(font: Font, screenW: Int, screenH: Int): Layout {
        val w = minOf(340, screenW - 20)
        val h = minOf(260, screenH - 20)
        val x = (screenW - w) / 2
        val y = (screenH - h) / 2
        val btnW = IntArray(3) { font.width(PRESETS[it].string) + 8 }
        return Layout(x, y, w, h, IntArray(3) { i -> x + 8 + (0 until i).sumOf { btnW[it] + 4 } }, btnW, x + 8, y + 44, w - 16, h - 90)
    }

    fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, screenW: Int, screenH: Int) {
        if (visible == Toggle.OFF) return
        val k = kit.begin(graphics, mouseX, mouseY)
        val font = k.font
        val l = layout(font, screenW, screenH)
        graphics.pose().pushPose()
        graphics.pose().translate(0f, 0f, 1000f)
        k.frame(l.x, l.y, l.w, l.h, text("gui.gtcalcboard.filter.title"))
        k.closeBox(l.x + l.w - 18, l.y + 3) { close() }
        /** All / None / Defaults, then the category search box */
        val btnY = l.y + 26
        for (i in 0 until 3) { k.button(PRESETS[i].string, l.btnX[i], btnY, l.btnW[i], 14) { applyPreset(i) } }
        val boxX = l.btnX[2] + l.btnW[2] + 6
        val boxW = l.x + l.w - 8 - boxX
        k.box(boxX, btnY, boxW, 14, Theme.BAR, if (searchBox.isFocused) Theme.HOVER_LINE else Theme.CARD_LINE)
        searchBox.x = boxX + 4
        searchBox.y = btnY + 3
        searchBox.width = boxW - 8
        searchBox.render(graphics, mouseX, mouseY, 0f)
        /** The categories, each a checkbox row with its recipe count */
        val config = Config.getInstance()
        k.list(scroll, filteredCategories, l.listX, l.listY, l.listW, l.listH, ROW_HEIGHT) { entry, _, rx, ry, rw ->
            val included = !config.isCategoryExcluded(entry.id)
            k.row(rx, ry, rw, ROW_HEIGHT, Toggle.OFF, null)
            k.checkbox(font.plainSubstrByWidth(entry.displayName, rw - 70), rx - 1, ry, rw, ROW_HEIGHT, if (included) Toggle.ON else Toggle.OFF) {
                config.setCategoryExcluded(entry.id, if (included) Toggle.ON else Toggle.OFF)
                changed()
            }
            k.textRight(entry.count.toString(), rx + rw - 6, ry + 5, Theme.FAINT)
        }
        if (filteredCategories.isEmpty()) { graphics.drawCenteredString(font, text("gui.gtcalcboard.no_matching_recipes"), l.listX + l.listW / 2, l.listY + l.listH / 2 - 4, Theme.MUTED) }
        val unsuppHover = k.checkbox(text("gui.gtcalcboard.filter.include_unsupported"), l.listX, l.unsuppY, l.listW, 14, config.includeUnsupported) {
            config.includeUnsupported = config.includeUnsupported.other()
            config.changed()
            changed()
        }
        k.button(text("gui.gtcalcboard.filter.done"), l.doneX, l.doneY, 60, 16, ClientDialog.Kit.Style.PRIMARY) { close() }
        if (unsuppHover) { ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.filter.include_unsupported.desc"), mouseX, mouseY, screenW, screenH) }
        graphics.pose().popPose()
    }

    /** All, None or Defaults; while searching, All and None only touch the categories shown. */
    fun applyPreset(i: Int) {
        val config = Config.getInstance()
        if (i == 2) { config.resetDefaults() }
        else if (searchBox.value.trim().isNotEmpty()) { filteredCategories.forEach { config.setCategoryExcluded(it.id, if (i == 1) Toggle.ON else Toggle.OFF) } }
        else if (i == 0) { config.selectAll() }
        else { config.deselectAll(allCategories.map { it.id }) }
        changed()
    }

    fun changed() { onFilterChanged?.invoke() }

    fun close(): Boolean {
        visible = Toggle.OFF
        changed()
        return true
    }

    /** Left clicks go to the parts drawn; a click outside closes. The category search box keeps the typing focus. */
    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int, screenW: Int, screenH: Int): Boolean {
        if (visible == Toggle.OFF) return false
        val l = layout(Minecraft.getInstance().font, screenW, screenH)
        if (!ClientDialog.inside(mouseX, mouseY, l.x, l.y, l.w, l.h)) return close()
        if (button == 0 && kit.click(mouseX, mouseY)) return true
        searchBox.mouseClicked(mouseX, mouseY, button)
        searchBox.isFocused = true
        return true
    }

    fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double, screenW: Int, screenH: Int): Boolean {
        if (visible == Toggle.OFF) return false
        val l = layout(Minecraft.getInstance().font, screenW, screenH)
        if (ClientDialog.inside(mouseX, mouseY, l.x, l.y, l.w, l.h)) kit.scroll(mouseX, mouseY, delta * 2)
        return true
    }

    fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (visible == Toggle.OFF) return false
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) return close()
        searchBox.keyPressed(keyCode, scanCode, modifiers)
        return true
    }

    fun charTyped(codePoint: Char, modifiers: Int) = visible == Toggle.ON && searchBox.charTyped(codePoint, modifiers)

    /** Which recipe categories are hidden, saved to a JSON file in the config folder. */
    class Config {
        val excluded = HashSet(DEFAULT_EXCLUSIONS)
        val changeListeners = CopyOnWriteArrayList<Runnable>()
        var includeUnsupported = Toggle.OFF
        var initialized = Toggle.OFF
        val excludedCategories: Set<String> get() = Collections.unmodifiableSet(excluded)
        fun addChangeListener(listener: Runnable?) { if (listener != null && !changeListeners.contains(listener)) changeListeners.add(listener) }

        fun changed() {
            for (listener in changeListeners) {
                try { listener.run() } catch (ignored: Throwable) {}
            }
            save()
        }

        fun isCategoryExcluded(categoryId: String?): Boolean {
            if (blank(categoryId)) return false
            val lower = categoryId!!.lowercase()
            if (lower in excluded) return true
            if (lower.contains(":")) return lower.substringAfter(':') in excluded
            return excluded.any { it.endsWith(":$lower") }
        }

        fun setCategoryExcluded(categoryId: String?, exclude: Toggle) {
            if (blank(categoryId)) return
            val lower = categoryId!!.lowercase()
            if (exclude == Toggle.ON) { exclude(lower) }
            else {
                excluded.remove(lower)
                if (lower.contains(":")) { excluded.remove(lower.substringAfter(':')) }
                else { excluded.removeIf { it.endsWith(":$lower") } }
            }
            changed()
        }

        /** Adds the category and, for "mod:name", also the bare "name". */
        fun exclude(lower: String) {
            excluded.add(lower)
            if (lower.contains(":")) excluded.add(lower.substringAfter(':'))
        }

        fun resetDefaults() {
            excluded.clear()
            excluded.addAll(DEFAULT_EXCLUSIONS)
            includeUnsupported = Toggle.OFF
            changed()
        }

        fun selectAll() {
            excluded.clear()
            changed()
        }

        fun deselectAll(categories: Collection<String?>) {
            for (cat in categories) { if (cat != null) exclude(cat.lowercase()) }
            changed()
        }

        class ConfigData {
            var excludedCategories: MutableSet<String>? = null
            var includeUnsupported: Boolean? = null
        }

        fun load() {
            val file = configFile()
            if (!file.exists()) return
            try {
                FileReader(file).use { reader ->
                    val element = JsonParser.parseReader(reader)
                    var loaded: Collection<String?>? = null
                    if (element.isJsonObject) {
                        GSON.fromJson(element, ConfigData::class.java)?.let { data ->
                            loaded = data.excludedCategories
                            data.includeUnsupported?.let { includeUnsupported = if (it) Toggle.ON else Toggle.OFF }
                        }
                    }
                    else if (element.isJsonArray) { loaded = GSON.fromJson<MutableSet<String?>>(element, object : TypeToken<MutableSet<String?>>() {}.type) }
                    loaded?.let { list ->
                        excluded.clear()
                        for (s in list) { if (s != null) excluded.add(s.lowercase()) }
                    }
                }
            } catch (t: Throwable) { t.printStackTrace() }
        }

        fun save() {
            val file = configFile()
            try {
                file.parentFile?.let { if (!it.exists()) it.mkdirs() }
                FileWriter(file).use { writer -> GSON.toJson(ConfigData().apply { excludedCategories = HashSet(excluded); includeUnsupported = this@Config.includeUnsupported == Toggle.ON }, writer) }
            } catch (t: Throwable) { t.printStackTrace() }
        }

        companion object {
            val DEFAULT_EXCLUSIONS = setOf("gtceu:world_interaction", "world_interaction", "gtceu:fluid_canning", "fluid_canning", "gtceu:fluid_encapsulation", "fluid_encapsulation")
            val GSON: Gson = GsonBuilder().setPrettyPrinting().create()
            val INSTANCE = Config()

            fun getInstance(): Config {
                if (INSTANCE.initialized == Toggle.OFF) {
                    INSTANCE.load()
                    INSTANCE.initialized = Toggle.ON
                }
                return INSTANCE
            }

            /** Reflection, so this also works outside Forge (tests). */
            fun configFile() = (CoreUtil.Reflect.call(CoreUtil.Reflect.getStatic(CoreUtil.Reflect.cls("net.minecraftforge.fml.loading.FMLPaths"), "CONFIGDIR"), "get") as? Path)?.resolve("gtcalcboard_filters.json")?.toFile() ?: File("config/gtcalcboard_filters.json")
        }
    }

    companion object {
        val PRESETS = arrayOf(Component.translatable("gui.gtcalcboard.filter.all"), Component.translatable("gui.gtcalcboard.filter.none"), Component.translatable("gui.gtcalcboard.filter.defaults"))
        const val ROW_HEIGHT = 18
        var LAST_DISCOVERED: Map<String, ClientSearch.CategoryInfo>? = null
    }
}
