package com.gregsheet.compat
import com.google.gson.JsonParser
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientDialogAddons
import com.gregsheet.client.ClientDialogMachine.ChipRow.Chip
import com.gregsheet.client.ClientDialogMachine.Companion.line
import com.gregsheet.client.ClientFormulas
import com.gregsheet.client.ClientGui
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.at
import com.gregsheet.client.font
import com.gregsheet.compat.CompatGregtechMultiblocks.Reports
import com.gregsheet.compat.CompatGui.Header
import com.gregsheet.compat.CompatStarTech.HellForge
import com.gregsheet.core.*
import com.gregsheet.core.CoreCatalogAddon.Category
import com.gregtechceu.gtceu.api.GTCEuAPI
import com.gregtechceu.gtceu.api.data.chemical.material.Material
import com.gregtechceu.gtceu.api.gui.GuiTextures
import com.gregtechceu.gtceu.api.gui.factory.MachineUIFactory
import com.gregtechceu.gtceu.api.gui.widget.TankWidget
import com.gregtechceu.gtceu.api.machine.*
import com.gregtechceu.gtceu.api.machine.feature.ITieredMachine
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiController
import com.gregtechceu.gtceu.api.machine.property.GTMachineModelProperties
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic
import com.gregtechceu.gtceu.api.recipe.GTRecipeType
import com.gregtechceu.gtceu.api.registry.GTRegistries
import com.gregtechceu.gtceu.client.model.machine.*
import com.lowdragmc.lowdraglib.gui.modular.ModularUIGuiContainer
import com.lowdragmc.lowdraglib.gui.texture.*
import com.lowdragmc.lowdraglib.gui.widget.*
import com.lowdragmc.lowdraglib.jei.IngredientIO
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.*
import java.util.function.*
import java.util.regex.Pattern
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.renderer.*
import net.minecraft.client.renderer.block.model.BakedQuad
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.client.resources.model.BakedModel
import net.minecraft.core.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.RandomSource
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.*
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.api.distmarker.*
import net.minecraftforge.client.model.*
import net.minecraftforge.client.model.data.ModelData
/** GTCEu (and Star Technology) machine header in the machine settings dialog. */
@OnlyIn(Dist.CLIENT)
class CompatGregtechGui : CompatGui.Handler {
    val ROMAN = arrayOf("", "I", "II", "III", "IV", "V", "VI")
    override fun getModId() = "gtceu"

    /** Chemical formulas on the tanks and item slots of a machine's window (Formulas under Inventory in Settings), over the amount. The mixins call it. */
    object Formulas {
        fun onTank(graphics: GuiGraphics, tank: TankWidget) {
            if (!tank.fluid.isEmpty && inWindow(tank)) {
                ClientFormulas.onScreen(graphics, StackType.FLUID, keyOf(tank.fluid.fluid), tank.position.x + 1, tank.position.y + 1, 1f, 10.5f)
            }
        }

        /** The machine's and the player's own below. */
        fun onSlot(graphics: GuiGraphics, slot: SlotWidget) {
            Windows.corners(graphics, slot)
            if (!slot.item.isEmpty && inWindow(slot)) {
                ClientFormulas.InInventories.inSlot(graphics, slot.item, slot.position.x + 1, slot.position.y + 1, 200f, OFF)
            }
        }

        /** Only in a window: on a recipe page EMI's own slots, which lie over GregTech's, have them. */
        fun inWindow(slot: Widget) = Minecraft.getInstance().screen is ModularUIGuiContainer && slot.size.width == 18 && slot.size.height == 18

        /** The fluid in the tank of a machine's window at this point. */
        fun tankAt(screen: Screen?, x: Double, y: Double) =
            ((screen as? ModularUIGuiContainer)?.modularUI?.mainGroup?.getHoverElement(x, y) as? TankWidget)?.fluid?.takeIf { !it.isEmpty }?.let { keyOf(it.fluid) }
    }

    /** Machines as they look while they work, for the board's cards: the picture on the front moves, and what glows in the world is fully lit. */
    object Working {
        val models = HashMap<Item, BakedModel?>()
        /** Null for what is no machine of GregTech's, or looks the same while it works. */
        fun of(stack: ItemStack): BakedModel? {
            if (stack.item !in models) {
                models[stack.item] = attempt {
                    (Minecraft.getInstance().itemRenderer.getModel(stack, null, null, 0) as? MachineModel)?.let { machine ->
                        state(machine.definition).takeIf { it != machine.definition.defaultRenderState() }?.let { Model(machine, it) }
                    }
                }
            }
            return models[stack.item]
        }
        fun state(machine: MachineDefinition): MachineRenderState {
            var state = machine.defaultRenderState()
            for (on in listOf(GTMachineModelProperties.IS_FORMED, GTMachineModelProperties.IS_ACTIVE)) { if (state.hasProperty(on)) { state = state.setValue(on, true) } }
            val status = GTMachineModelProperties.RECIPE_LOGIC_STATUS
            return if (state.hasProperty(status)) state.setValue(status, RecipeLogic.Status.WORKING) else state
        }

        /** GregTech's own model draws an item only as an idle machine. */
        class Model(machine: MachineModel, state: MachineRenderState) : BakedModelWrapper<MachineModel>(machine) {
            val faces = (Direction.values().toList<Direction?>() + null).associateWith { side ->
                ArrayList<BakedQuad>().also { machine.renderBaseModel(it, state, null, side, RandomSource.create(42), ModelData.EMPTY, null) }.map(::lit)
            }
            /** A glowing face counts as one that looks up, as a slot's lamp gives only the top all its light and the front 40%. */
            fun lit(face: BakedQuad): BakedQuad {
                if (face.vertices[IQuadTransformer.UV2] == 0) return face
                val corners = face.vertices.clone()
                for (i in IQuadTransformer.NORMAL until corners.size step IQuadTransformer.STRIDE) { corners[i] = 127 shl 8 }
                return BakedQuad(corners, face.tintIndex, Direction.UP, face.sprite, false)
            }
            override fun getQuads(state: BlockState?, side: Direction?, random: RandomSource) = faces[side]!!
            override fun getQuads(state: BlockState?, side: Direction?, random: RandomSource, data: ModelData, layer: RenderType?) = faces[side]!!
            override fun isCustomRenderer() = false
            override fun getRenderPasses(stack: ItemStack, fabulous: Boolean) = listOf<BakedModel>(this)
            override fun applyTransform(place: ItemDisplayContext, pose: PoseStack, leftHand: Boolean) = also { super.applyTransform(place, pose, leftHand) }
        }
    }

    /** The colours Greg Pictures has for metals that look too much alike, for all that is made of them. GregTech's own are kept, and come back without the pack. */
    object Metals {
        val plain = HashMap<Material, Int>()

        fun paint() {
            plain.forEach { (metal, color) -> metal.setMaterialARGB(color) }
            attempt {
                Minecraft.getInstance().resourceManager.getResource(id("gregsheet:look/metals.json")!!).orElse(null)?.openAsReader()?.use { file ->
                    for ((name, color) in JsonParser.parseReader(file).asJsonObject.entrySet()) {
                        val metal = GTCEuAPI.materialManager.getMaterial(name) ?: continue
                        plain.putIfAbsent(metal, metal.materialARGB)
                        metal.setMaterialARGB(Integer.decode(color.asString))
                    }
                }
            }
        }
    }

    /** GregTech's own windows in the look of Greg Pictures, which has their panels, slots and buttons. */
    object Windows {
        const val TAKES = 0xFFFF9632.toInt()
        const val GIVES = 0xFF5CE26E.toInt()
        const val FRONT = 0xFFFFECAA.toInt()
        /** In half pixels: along the top and left, and along the bottom and right. */
        val CORNERS = listOf(intArrayOf(1, 1, 8, 2), intArrayOf(1, 1, 2, 8), intArrayOf(28, 34, 35, 35), intArrayOf(34, 28, 35, 35))
        val pictures = HashMap<GTRecipeType, Pair<List<TextureAtlasSprite>, List<TextureAtlasSprite>>?>()

        /** Orange on a slot that takes items, green on one that gives them. The blue of a tank is in the pack. */
        fun corners(graphics: GuiGraphics, slot: SlotWidget) {
            val color = when (slot.ingredientIO) { IngredientIO.INPUT -> TAKES; IngredientIO.OUTPUT -> GIVES; else -> return }
            graphics.at(slot.position.x, slot.position.y, 0.5f) { for ((x, y, right, bottom) in CORNERS) { graphics.fill(x, y, right, bottom, color) } }
        }

        /** The panel of a window in the metal of its machine's tier. GregTech has one for all, which is dark in the pack and stays where there is no tier. */
        fun paint(screen: Screen?) {
            val ui = (screen as? ModularUIGuiContainer)?.modularUI ?: return
            val machine = ui.holder as? MetaMachine ?: return
            for (part in listOf<Widget>(ui.mainGroup) + ui.mainGroup.widgets) {
                val plain = part.backgroundTexture as? ResourceTexture ?: continue
                if (plain.imageLocation == GuiTextures.BACKGROUND.imageLocation) { part.setBackground(Panel(machine, plain)) }
            }
        }

        /** By tier; null when the pack has none. */
        val panels = HashMap<Voltage, ResourceLocation?>()
        class Panel(val machine: MetaMachine, val plain: IGuiTexture) : IGuiTexture {
            /** A multiblock's tier is that of its energy hatches, which only the server knows. */
            val controller = if (machine is IMultiController) GlobalPos.of(machine.level!!.dimension(), machine.pos).also { Reports.of(it) } else null
            override fun draw(graphics: GuiGraphics, mouseX: Int, mouseY: Int, x: Float, y: Float, width: Int, height: Int) {
                val tier = if (controller != null) Reports.latest[controller]?.tier else (machine as? ITieredMachine)?.tier?.let { Voltage.getByIndex(it) }
                val picture = tier?.let {
                    panels.getOrPut(it) { id("gtceu:textures/gui/base/tier_${lower(it.name)}.png")!!.takeIf { file -> Minecraft.getInstance().resourceManager.getResource(file).isPresent } }
                } ?: return plain.draw(graphics, mouseX, mouseY, x, y, width, height)
                /** Twice as sharp as the screen: a rim of 5 pixels around a middle of 40 that repeats. */
                fun parts(size: Int) = listOf(Triple(0, 5, 0)) + (5 until size - 5 step 40).map { Triple(it, minOf(40, size - 5 - it), 5) } + Triple(size - 5, 5, 45)
                graphics.at(x, y, 0.5f) {
                    for ((left, wide, u) in parts(2 * width)) {
                        for ((top, high, v) in parts(2 * height)) { graphics.blit(picture, left, top, wide, high, u.toFloat(), v.toFloat(), wide, high, 50, 50) }
                    }
                }
            }
        }

        /** Gives every kind of recipe the progress bar of its own machine; GregTech has one arrow for many. A steam machine then has the same one. */
        fun dress() {
            pictures.clear()
            panels.clear()
            for (type in GTRegistries.RECIPE_TYPES) {
                val ui = type.recipeUI
                if (ui.progressBarTexture is Inside) continue
                ui.progressBarTexture = Inside(type, ui.progressBarTexture)
                ui.setSteamProgressBarTexture(null)
            }
        }

        /** For the check "windows": opens the window of that many different machines near the player, one after the other, and tells what they are. */
        fun open(number: Int): String? {
            val server = Minecraft.getInstance().singleplayerServer ?: return null
            val player = server.playerList.getPlayer(Minecraft.getInstance().player!!.uuid) ?: return null
            return server.submit(Supplier {
                val machines = ChunkPos.rangeClosed(player.chunkPosition(), 6).toList().flatMap { player.serverLevel().getChunk(it.x, it.z).blockEntities.values }
                    .mapNotNull { (it as? IMachineBlockEntity)?.metaMachine as? WorkableTieredMachine }.sortedBy { !it.recipeLogic.isWorking }.distinctBy { it.recipeType }
                machines.getOrNull(number)?.let {
                    MachineUIFactory.INSTANCE.openUI(it, player)
                    "${it.definition.id} at ${it.pos.toShortString()}, ${it.recipeLogic.status}"
                }
            }).get()
        }

        /**
         * What the front of its machine shows at rest and at work, or its side for a generator, whose front is the socket. Of the placed block, as the pack has a
         * model of its own for the item. Null without Greg Pictures, whose fronts are 64 pixels wide.
         */
        fun fronts(type: GTRecipeType): Pair<List<TextureAtlasSprite>, List<TextureAtlasSprite>>? {
            val machines = GTRegistries.MACHINES.filter { it.recipeTypes?.contains(type) == true }
            val machine = machines.firstOrNull { it !is MultiblockMachineDefinition } ?: machines.firstOrNull() ?: return null
            val model = Minecraft.getInstance().blockRenderer.getBlockModel(machine.block.defaultBlockState()) as? MachineModel ?: return null
            fun window(side: Direction): Pair<List<TextureAtlasSprite>, List<TextureAtlasSprite>>? {
                val (rest, work) = listOf(machine.defaultRenderState(), Working.state(machine)).map { state ->
                    listOf(side, null).flatMap { cull ->
                        ArrayList<BakedQuad>().also { model.renderBaseModel(it, state, null, cull, RandomSource.create(42), ModelData.EMPTY, null) }
                    }.filter { it.direction == side }.map { it.sprite }.filter { it.contents().width() == 64 && has(it.contents().name().path, "/overlay_", "/projectors/") }.distinct()
                }
                return if (work.isEmpty()) null else rest to work
            }
            return window(Direction.NORTH) ?: window(Direction.WEST)
        }

        /** For the check "windows": the kinds of recipes that keep GregTech's bar. */
        fun plain() = GTRegistries.RECIPE_TYPES.filter { attempt { fronts(it) } == null }.map { it.registryName.path }.sorted()

        /** A progress bar that is the inside of the machine: dark, and at work up to where the recipe is. */
        class Inside(val type: GTRecipeType, plain: ProgressTexture) : ProgressTexture(plain.emptyBarArea, plain.filledBarArea) {
            init { fillDirection = plain.fillDirection }
            override fun drawInternal(graphics: GuiGraphics, mouseX: Int, mouseY: Int, x: Float, y: Float, width: Int, height: Int) {
                if (type !in pictures) { pictures[type] = attempt { fronts(type) } }
                val (rest, work) = pictures[type] ?: return super.drawInternal(graphics, mouseX, mouseY, x, y, width, height)
                val left = fillDirection.getDrawnU(progress).toFloat()
                val top = fillDirection.getDrawnV(progress).toFloat()
                val right = left + fillDirection.getDrawnWidth(progress).toFloat()
                val bottom = top + fillDirection.getDrawnHeight(progress).toFloat()
                RenderSystem.enableBlend()
                /** Not getPositionTexColorShader, which Dark Mode Everywhere swaps for one that draws half as bright. */
                RenderSystem.setShader(GameRenderer::getPositionColorTexShader)
                RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS)
                val quads = Tesselator.getInstance().builder
                quads.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX)
                /** The window is the middle 40 of the picture's 64 pixels, and a sprite is 16 long whatever its size. */
                fun corner(sprite: TextureAtlasSprite, u: Float, v: Float, light: Float) = quads.vertex(graphics.pose().last().pose(), x + u * width, y + v * height, 0f)
                    .color(light, light, light, 1f).uv(sprite.getU(3.0 + 10 * u), sprite.getV(3.0 + 10 * v)).endVertex()
                fun draw(sprites: List<TextureAtlasSprite>, u: Float, v: Float, r: Float, b: Float, light: Float) {
                    for (sprite in sprites) { corner(sprite, u, v, light); corner(sprite, u, b, light); corner(sprite, r, b, light); corner(sprite, r, v, light) }
                }
                draw(rest, 0f, 0f, 1f, 1f, 0.5f)
                draw(work, left, top, right, bottom, 1f)
                BufferUploader.drawWithShader(quads.end())
                if (progress <= 0.0 || progress >= 1.0) return
                when (fillDirection) {
                    FillDirection.LEFT_TO_RIGHT -> graphics.at(x + right * width, y, 0.5f) { graphics.fill(0, 2, 1, 2 * height - 2, FRONT) }
                    FillDirection.UP_TO_DOWN -> graphics.at(x, y + bottom * height, 0.5f) { graphics.fill(2, 0, 2 * width - 2, 1, FRONT) }
                    else -> {}
                }
            }
        }
    }

    override fun Header.draw() {
        when {
            CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock -> turbineHeader()
            CompatGregtechCombustion.isCombustionEngine(node) -> combustionHeader()
            node.isLiquidBoilerRecipe || node.adapter.isBoilerRecipe(node) -> boilerHeader()
            !node.isMultiblock -> tierRow()
            node.isFusion || CompatGregtechHardware.Fusion.isFusion(node) -> fusionHeader()
            HellForge.isHellForge(node) -> hellForgeHeader()
            CoreCatalogMultiblocks.isSteamMultiblock(node) -> labeledRow(0, tr("config.row.steam"),
                listOf(SteamMode.LOW_PRESSURE, SteamMode.HIGH_PRESSURE).map { m -> Chip(m.displayName, toggle(node.steamMode == m), OFF, { node.steamMode = m }, null) })
        }
    }

    // ---- controllers ----
    /** One chip per controller. lock tells why a controller is too weak for the recipe, or gives null. */
    fun controllerChips(node: CoreModelNode, lock: (ResourceLocation) -> String?, pick: (ResourceLocation) -> Unit) =
        CoreModelNodeLogic.Workstations.getMultiblockWorkstations(node)
        .ifEmpty { if (node.isMultiblock) listOfNotNull(node.machineIcon) else listOf() }.map { id ->
        val locked = lock(id)
        val current = toggle(id == node.machineIcon)
        Chip(shortLabel(id), current, toggle(locked != null), { pick(id) }) {
            val item = item(id)
            listOfNotNull(line(Theme.TEXT, if (item != null && item !== Items.AIR) item.description.string else id.path), line(Theme.FAINT, id.toString()),
                chipState(locked, current, tr("config.active_controller")))
        }
    }

    /** Last line of a chip's tooltip: why it can't run the recipe, or that it is in use. */
    fun chipState(problem: String?, current: Toggle, currentText: String): Component? = when {
        problem != null -> line(Theme.PROBLEM, problem)
        current == ON -> line(Theme.POWER, currentText)
        else -> null
    }
    fun chipTooltip(name: String, description: String, state: Component?) =
        listOf<Component>(line(Theme.TEXT, name)) + Pattern.compile("\n").split(description).map { line(Theme.MUTED, it) } + listOfNotNull(state)

    fun shortLabel(id: ResourceLocation): String {
        val path = lower(id.path)
        if (has(path, "auxiliary_booster_fusion", "auxiliary_fusion",
            "aux_booster")) return when { has(path, "mk2", "mk_2", "ii", "aux2", "aux_2", "uiv") -> "Aux Mk2"; has(path, "mk3", "mk_3", "iii", "aux3", "aux_3", "opv") -> "Aux Mk3"; else -> "Aux Mk1" }
        if (path.contains("reflector_fusion")) return "Reflector"
        val fusionTiers = arrayOf("luv", "zpm", "uv", "uev", "uxv", "max")
        for (mk in 1..6) { if (has(path, fusionTiers[mk - 1] + "_fusion", "mk_$mk", "mk$mk", "mk" + lower(ROMAN[mk]))) return "Fusion Mk$mk" }
        val known = when {
            path.contains("extreme_chemical_reactor") || path == "ecr" -> "ECR"
            path.contains("incomprehensible_chemical_reactor") || path == "icr" -> "ICR"
            path.contains("large_chemical_reactor") || path == "lcr" -> "LCR"
            has(path, "super_cracker", "sdf") -> "SDF Cracker"
            path.contains("cracker") -> "Cracker"
            path.contains("supreme") -> "Supreme"
            path.contains("nyinsane") -> "Nyinsane"
            has(path, "large_fluid_distillation", "large_distillation") -> "Large DT"
            path.contains("distillation_tower") -> "Distillation"
            has(path, "yielding_exhaustor", "yeast") -> "Yeast"
            else -> null
        }
        if (known != null) return known
        val item = item(id)
        if (item == null || item === Items.AIR) return id.path
        val name = net.minecraft.ChatFormatting.stripFormatting(item.description.string).orEmpty().replace(Regex("\\[.*?\\]"), "").trim()
        if (name.contains("Fusion Reactor")) {
            for (mk in 6 downTo 1) { if (has(name, ROMAN[mk], "Mk $mk", "Mk.$mk", "MK $mk")) return "Fusion Mk$mk" }
            return "Fusion"
        }
        if (has(name, "Auxiliary Booster", "Auxiliary Fusion")) return if (has(name, "III", "3")) "Aux Mk3"
            else if (has(name, "II", "2")) "Aux Mk2" else "Aux Mk1"
        if (name.contains("Reflector Fusion")) return "Reflector"
        return when {
            name.startsWith("Advanced ") -> "Adv. " + name.substring(9)
            name.startsWith("Ultimate ") -> "Ult. " + name.substring(9)
            name.startsWith("Material Processing ") -> "Mat. Proc. " + name.substring(20)
            else -> name
        }
    }

    // ---- fusion ----
    fun Header.fusionHeader() {
        val startEU = node.properties.get(CompatGregtech.Properties.FUSION_START_EU)
        val minTier = node.minFusionVoltageTier
        labeledRow(0, tr("config.row.reactor"), controllerChips(node,
            { id -> CompatGregtechMachines.Workstations.extractVoltageTierFromIcon(id).let { tier -> if (minTier == null || tier == null || tier >= minTier) null else tr("config.fusion_req_tooltip", minTier.name) } }) { id ->
            node.machineIcon = id
            CompatGregtechMachines.Workstations.extractVoltageTierFromIcon(id)?.let { node.targetTier = it }
        }, "", 68)
        val installed = node.installedReflectorTier
        val required = node.properties.get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER)
        labeledRow(1, tr("config.row.reflector"), CompatGregtechHardware.Reflectors.availableReflectorTiers.map { t ->
            val weak = required > 0 && t < required
            Chip(if (t == 0) tr("reflector.none") else "T$t", toggle(t == installed), toggle(weak),
                { CompatGregtechHardware.Reflectors.installReflector(node, t) }) {
                val refl = if (t == 0) null else CompatGregtechHardware.Reflectors.getReflectorForTier(t)
                val name = if (t == 0) tr("reflector.none") else refl?.name ?: tr("addon.reflector_tier_name", t)
                val desc = if (t == 0) tr("reflector.none_desc") else refl?.description ?: tr("addon.reflector_desc", t)
                chipTooltip(name, desc,
                    chipState(if (weak) tr("config.reflector_req_tooltip", required) else null, toggle(t == installed), tr("reflector_met")))
            }
        }, if (startEU > 0) tr("config.fusion_start", compact(startEU)) else "")
    }

    // ---- Star Technology Hellforge: heating fluids ----
    fun Header.hellForgeHeader() {
        HellForge.ensureDefaultHeat(node)
        val current = HellForge.getOperatingTemperature(node)
        val required = HellForge.getRequiredTemperature(node)
        labeledRow(0, tr("config.row.heat"), HellForge.ALL_FLUIDS.map { fluid ->
            val temp = fluid.maxTempMK
            val weak = required > 0 && temp < required
            Chip(fmt("%,d MK", temp), toggle(temp == current), toggle(weak), { HellForge.setOperatingTemperature(node, temp) }) {
                val tt = mutableListOf<Component>(line(Theme.TEXT, fluid.displayName),
                    line(Theme.MUTED, tr("hellforge.fluid_max_temp", fmt("%,d", temp), fluid.heatPerBucketMK)))
                if (required > 0 && !weak) {
                    tt.add(line(Theme.MUTED,
                        tr("hellforge.infernal_parallel_tooltip", HellForge.computeInfernalParallelForTemp(required, temp), HellForge.computeExcessTiers(required, temp))))
                }
                chipState(if (weak) tr("node_warning.hellforge_temp_deficit", temp, required) else null, toggle(temp == current),
                    tr("hellforge.active_fluid"))?.let { tt.add(it) }
                tt
            }
        }, tr("hellforge.parallel_summary", node.totalParallel, HellForge.computeInfernalParallel(node)))
    }

    // ---- combustion engines ----
    fun Header.combustionHeader() {
        resetButton(x + w, 1) { clearCombustionBoosts(node) }
        labeledRow(0, tr("config.row.tier"),
            CompatGregtechCombustion.availableCombustionTiers.map { t -> Chip(t.name, toggle(node.targetTier == t), OFF,
                {
                    CompatGregtechCombustion.syncCombustionMachine(node, t)
                    d.machinesView.refresh(node)
                }, null).apply { this.tier = t } })
        if (CompatGregtechCombustion.isLargeCombustionEngine(node)) {
            oxygenBoost("gui.gregsheet.addon.oxygen_boost", "gtceu:oxygen_boost", CompatGregtech.Properties.OXYGEN_BOOST,
                toggle(CompatGregtechCombustion.isOxygenBoosted(node)))
        }
        else if (CompatGregtechCombustion.isExtremeCombustionEngine(node)) {
            oxygenBoost("gui.gregsheet.addon.liquid_oxygen_boost", "gtceu:liquid_oxygen_boost", CompatGregtech.Properties.LIQUID_OXYGEN_BOOST,
                toggle(CompatGregtechCombustion.isLiquidOxygenBoosted(node)))
        }
        else {
            var bx = x
            if (CompatGregtechCombustion.isStarTModule(node)) {
                val oxidizer = node.properties.get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE)
                val on = !blank(oxidizer) && !oxidizer.equals("none", ignoreCase = true)
                k.checkbox(tr(if (on) "config.oxidizer_on" else "config.oxidizer", CompatGregtechCombustion.getOxidizerDisplayName(oxidizer)), x - 4,
                    rowY(1) + 1, 230, 16, toggle(on)) { toggleStarTOxidizer(node) }
                bx += 234
            }
            if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
                val coolant = CompatGregtechCombustion.getMCFCoolantType(node)
                if (k.choice(tr("config.coolant", coolant.label), bx, rowY(1) + 1, 150, 16,
                    toggle(coolant != CompatGregtechCombustion.Coolant.NONE)) { cycleStarTCoolant(node) }) {
                    d.deferredTooltip = listOf(line(Theme.TEXT, tr("tooltip.coolant_boost")), line(Theme.MUTED, tr("tooltip.click_next_coolant")))
                }
            }
        }
    }

    /** The oxygen toggle of a Large or Extreme Combustion Engine. */
    fun Header.oxygenBoost(key: String, addonId: String, prop: CoreModelProps.Key<Boolean>, on: Toggle) {
        val hov = k.checkbox(text(key), x - 4, rowY(1) + 1, 260, 16, on) {
            val addon = if (on == ON) null else CoreCatalogAddon.Catalog.getAddon(addonId)
            if (on == ON || addon != null) node.addons.removeIf { addonId == it.id }
            if (addon != null) node.addons.add(addon)
            node.properties.set(prop, on == OFF)
            CompatGregtechCombustion.syncCombustionInputs(node)
        }
        if (hov) d.deferredTooltip = listOf(line(Theme.TEXT, text(key)), line(Theme.MUTED, text("$key.desc")))
    }

    /** A Reset button in that row that ends at right. Returns its left edge. */
    fun Header.resetButton(right: Int, row: Int, reset: Runnable): Int {
        val label = tr("rotor.reset_btn")
        val w = font.width(label) + 12
        k.button(label, right - w, rowY(row) + 1, w, 16, reset)
        return right - w
    }

    fun toggleStarTOxidizer(node: CoreModelNode) {
        if (CompatGregtechCombustion.isOxidizerBoosted(node)) {
            node.addons.removeIf { CompatGregtechCombustion.Addon.isOxidizerAddon(it) }
            node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none")
        }
        else {
            val addonId = CompatGregtechCombustion.getExpectedOxidizerAddonId(node)
            val oxType = CompatGregtechCombustion.getExpectedOxidizerPropertyType(node)
            if (addonId != null && oxType != null) {
                node.addons.removeIf { CompatGregtechCombustion.Addon.isOxidizerAddon(it) }
                CoreCatalogAddon.Catalog.getAddon(addonId)?.let { node.addons.add(it) }
                node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, oxType)
            }
        }
        CompatGregtechCombustion.syncCombustionInputs(node)
    }

    /** None, then distilled water, then deionized water, then none again. */
    fun cycleStarTCoolant(node: CoreModelNode) {
        val next = CompatGregtechCombustion.getMCFCoolantType(node).next()
        node.addons.removeIf { CompatGregtechCombustion.Addon.isCoolantAddon(it) }
        if (next != CompatGregtechCombustion.Coolant.NONE) CoreCatalogAddon.Catalog.getAddon(next.addonId())?.let { node.addons.add(it) }
        CompatGregtechCombustion.setMCFCoolantType(node, next)
    }

    fun clearCombustionBoosts(node: CoreModelNode) {
        node.addons.removeIf { it.category === Category.MULTIBLOCK_TRAIT }
        node.properties.set(CompatGregtech.Properties.OXYGEN_BOOST, false)
        node.properties.set(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, false)
        node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none")
        node.properties.set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, CompatGregtechCombustion.Coolant.NONE)
        node.parallel = 1
        node.customParallel = 0
        CompatGregtechCombustion.syncCombustionInputs(node)
    }

    // ---- boilers and steam ----
    fun Header.boilerHeader() {
        val current = BoilerTier.getBoilerTier(node)
        val throttle = node.boilerThrottle
        val liquid = toggle(node.isLiquidBoilerRecipe)
        labeledRow(0, tr("config.row.boiler"), BoilerTier.entries.map { tier ->
            Chip(tier.displayName, toggle(current == tier), OFF, {
                node.machineIcon = tier.getDefaultIcon(liquid)
                node.setMultiblock(tier.build)
            }) {
                val mult = if (tier.build == Build.MULTIBLOCK) throttle / 100.0 else 1.0
                val steam = tier.getSteamRatePerSec(liquid) * mult
                listOf(line(Theme.TEXT, tier.displayName),
                    line(Theme.MUTED,
                        tr("summary.fuel_burn_speed", fmt("%.2f", tier.getSpeedMultiplier(liquid) * mult), if (mult < 1) " (" + tr("boiler_throttle") + " " + throttle + "%)" else "")),
                    line(Theme.MUTED, tr("summary.steam_output", fmt("%,.0f", steam), fmt("%,.0f", steam / 20.0))))
            }
        })
        if (current.build != Build.MULTIBLOCK) return
        val by = rowY(1) + 1
        val bx = x + ClientDialogAddons.LABEL_W
        k.text(tr("boiler_throttle"), x, by + 4, Theme.MUTED)
        k.button("-", bx, by, 16, 16) { node.boilerThrottle = Math.max(25, throttle - 5) }
        k.textCenter("$throttle%", bx + 32, by + 4, Theme.TEXT)
        k.button("+", bx + 48, by, 16, 16) { node.boilerThrottle = Math.min(100, throttle + 5) }
        for (i in 1..4) k.choice("${i * 25}%", bx + 38 + i * 34, by, 32, 16, toggle(throttle == i * 25)) { node.boilerThrottle = i * 25 }
    }

    // ---- large turbines ----
    fun Header.turbineHeader() {
        val pmax = CompatGregtechPower.getMaxParallelCapacity(node)
        val bottleneck = CompatGregtechTurbines.isDynamoBottleneck(node)
        val pmaxText = tr("config.pmax", pmax) + (if (bottleneck) " ⚠" else "")
        val pmaxW = font.width(pmaxText) + 12
        if (k.button(pmaxText, x + w - pmaxW, rowY(0) + 1, pmaxW, 16, if (bottleneck) Kit.Style.DANGER else Kit.Style.NORMAL) { node.parallel = pmax }) {
            d.deferredTooltip = pmaxTooltip(node, pmax, toggle(bottleneck))
        }
        val resetX = resetButton(x + w - pmaxW - 4, 0) { resetRotor(node) }
        rotorSummary(resetX - 8 - x)
        val by = rowY(1) + 1
        stepper(tr("config.turbine_holder_tier"), CompatGregtechTurbines.getRotorHolderTier(node), x, by, 96, OFF) {
            CompatGregtechTurbines.cycleRotorHolderTier(node, it)
        }
        val dynamoHover = stepper(tr("config.turbine_dynamo_tier"), CompatGregtechTurbines.getDynamoTier(node), x + 100, by, 96, toggle(bottleneck)) { CompatGregtechTurbines.cycleDynamoTier(node, it) } or stepper(tr("config.turbine_dynamo_amps", CompatGregtechTurbines.getDynamoAmperage(node)),
            null, x + 200, by, 76, toggle(bottleneck)) {
            CompatGregtechTurbines.cycleDynamoAmperage(node, it)
        }
        if (dynamoHover && bottleneck) {
            d.deferredTooltip = listOf(line(Theme.PROBLEM,
                tr("tooltip.pmax_dynamo_bottleneck_hatch", compact(CompatGregtechTurbines.getDynamoMaxCapacity(node)), compact(CompatGregtechTurbines.getRotorHolderCapacity(node)))))
        }
        val adapter = node.adapter
        if (adapter.supportsBoosterControl(node)) {
            val boost = adapter.getBoosterDisplayComponent(node)!!.string
            if (stepper(boost, null, x + 280, by, font.width(boost) + 12,
                OFF) { adapter.cycleBooster(node, it) }) d.deferredTooltip = ArrayList<Component>().also {
                adapter.buildBoosterTooltip(node, it)
            }
        }
    }

    /** Rotor name, efficiency, power and lifespan on one line, with the full story in the tooltip. */
    fun Header.rotorSummary(w: Int) {
        val rotor = node.rotorName.let { if (blank(it) || it.startsWith("Standard")) tr("rotor.standard") else it }
        val eff = "${node.rotorEfficiency}%"
        val power = "${node.rotorPower}%"
        val bonus = CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node)
        val hasRotor = CompatGregtechTurbines.hasRotorAddon(node)
        val hours = if (hasRotor) CompatGregtechTurbines.calculateRotorLifespanHours(node) else 0.0
        val wears = hours > 0 && !hours.isInfinite()
        k.text(ClientDialogAddons.ellipsize(tr("config.rotor_summary", rotor, eff + (if (bonus > 0) " +$bonus%" else ""), power) + (if (wears) fmt(", %.1f h", hours) else ""), w),
            x, y + 5, Theme.TEXT)
        if (!k.hover(x, y + 2, w, 14)) return
        val tt = mutableListOf<Component>(line(Theme.TEXT, rotor), line(Theme.MUTED, tr("addon.rotor.efficiency", eff)),
            line(Theme.MUTED, tr("addon.rotor.power", power)))
        if (bonus > 0) tt.add(line(Theme.POWER, tr("config.holder_bonus_tooltip", "$bonus%", "${CompatGregtechTurbines.getTotalTurbineEfficiency(node)}%")))
        if (hasRotor) tt.add(line(Theme.MUTED, tr("tooltip.rotor_wear_rate") + fmt(": %,.2f dmg/s", CompatGregtechTurbines.calculateRotorWearPerSecond(node))))
        if (wears) {
            tt.add(line(Theme.MUTED, tr("tooltip.rotor_lifespan") + fmt(": %,.2f h", hours)))
            val replaced = CompatGregtechTurbines.calculateRotorReplacementRatePerHour(node)
            if (replaced > 0) tt.add(line(Theme.MUTED, tr("tooltip.rotor_replacement_rate") + fmt(": %,.4f /h", replaced)))
        }
        d.deferredTooltip = tt
    }

    /** A button that steps on click, back on right-click, and both ways with the wheel; it may end in a tier label. */
    fun Header.stepper(label: String, tier: Voltage?, x: Int, y: Int, w: Int, problem: Toggle, step: (Int) -> Unit): Boolean {
        val hov = k.button(if (tier == null) label else "", x, y, w, 16, if (problem == ON) Kit.Style.DANGER else Kit.Style.NORMAL) {
            step(if (d.button == 1) -1 else 1)
        }
        if (tier != null) {
            k.text(label, x + 6, y + 4, if (problem == ON && !hov) Theme.PROBLEM else Theme.TEXT)
            ClientGui.TierLabel.draw(k.g, tier, x + w - 5 - ClientGui.TierLabel.WIDTH, y + 3)
        }
        if (hov) {
            d.wheel = DoubleConsumer { delta ->
                step(if (delta > 0) 1 else -1)
                d.changed()
            }
        }
        return hov
    }

    fun compact(eut: Number) = Numbers.formatCompactNumber(eut.toDouble())

    fun pmaxTooltip(node: CoreModelNode, pmax: Int, bottleneck: Toggle): List<Component> {
        val title = line(Theme.TEXT, tr("config.pmax_title") + ": " + pmax + "x")
        if (bottleneck == OFF) {
            return listOf(title, line(Theme.POWER, tr("tooltip.pmax_fully_utilized")),
                line(Theme.MUTED, tr("tooltip.pmax_max_cap", compact(CompatGregtechTurbines.getGeneratorMaxEUt(node)))))
        }
        return listOf(title, line(Theme.PROBLEM, tr("tooltip.pmax_dynamo_limited")),
            line(Theme.MUTED,
                tr("tooltip.pmax_holder_cap", compact(CompatGregtechTurbines.getRotorHolderCapacity(node)), CompatGregtechTurbines.getRotorHolderMaxParallel(node))),
            line(Theme.MUTED, tr("tooltip.pmax_dynamo_cap", compact(CompatGregtechTurbines.getDynamoMaxCapacity(node)), pmax)),
            line(Theme.MUTED, tr("tooltip.pmax_dynamo_tip")))
    }

    fun resetRotor(node: CoreModelNode) {
        val adapter = node.adapter
        node.addons.filter { it.category === Category.ROTOR }.forEach { adapter.handleUninstallAddon(node, it) }
        node.rotorEfficiency = 100
        node.rotorPower = 100
        node.rotorName = CoreModelNode.STANDARD_ROTOR
    }
}
