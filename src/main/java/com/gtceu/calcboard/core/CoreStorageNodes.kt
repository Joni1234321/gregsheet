package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelBox.BoxKind
import com.gtceu.calcboard.core.CoreModelNode.Naming
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelNode.Facing
import java.util.Collections
import java.util.IdentityHashMap
import java.util.UUID
import net.minecraft.nbt.*
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.readEnum
import com.gtceu.calcboard.core.CoreUtil.listTag
object CoreStorageNodes {
    @JvmStatic fun serialize(node: CoreModelNode?): CompoundTag = serialize(node, Collections.newSetFromMap(IdentityHashMap<CoreModelGraph, Boolean>()), 0)

    @JvmStatic fun serialize(node: CoreModelNode?, visitedGraphs: MutableSet<CoreModelGraph>, depth: Int): CompoundTag {
        val tag = CompoundTag()
        if (node == null) return tag
        tag.putString("id", node.id)
        if (!blank(node.name)) tag.putString("name", node.name)
        if (node.naming == Naming.CUSTOM) tag.putBoolean("hasCustomName", true)
        tag.putDouble("posX", node.posX)
        tag.putDouble("posY", node.posY)
        if (node.getCardWidth() != CoreModelNode.DEFAULT_CARD_WIDTH) tag.putInt("cardWidth", node.getCardWidth())
        if (node.getCardHeight() > 0) tag.putInt("cardHeight", node.getCardHeight())
        if (node.facing == Facing.FLIPPED) tag.putBoolean("isFlipped", true)
        if (node.anchoring == Anchoring.ANCHOR) tag.putBoolean("isBaseNode", true)
        val propTag = node.properties.serializeNBT()
        if (!propTag.isEmpty()) tag.put("properties", propTag)
        if (!node.isJunction) node.getBaseSpec()?.let { tag.put("baseSpec", it.serializeNBT()) }
        if (!node.inputs.isEmpty()) tag.put("inputs", listTag(node.inputs) { it.serializeNBT() })
        if (!node.outputs.isEmpty()) tag.put("outputs", listTag(node.outputs) { it.serializeNBT() })
        putIndices(tag, "hiddenInputs", node.portVisibility.getHiddenInputIndices())
        putIndices(tag, "hiddenOutputs", node.portVisibility.getHiddenOutputIndices())
        putIndices(tag, "voidedOutputs", node.portVisibility.getVoidedOutputIndices())
        val role = node.role
        if (role != null) {
            tag.putString("roleType", role.roleType.name)
            // Written flat on the node tag. Older saves also have a "roleData" copy, still read on load.
            role.serializeRoleNBT(tag, visitedGraphs, depth)
        }
        node.steamMode?.let { if (it != CoreModelTypes.SteamMode.NONE) { tag.putString("steamMode", it.name) } }
        return tag
    }

    fun putIndices(tag: CompoundTag, key: String, indices: Set<Int>) { if (!indices.isEmpty()) tag.putIntArray(key, indices.toIntArray()) }

    @JvmStatic fun deserialize(tag: CompoundTag?): CoreModelNode? {
        if (tag == null) return null
        val baseDuration = tag.getDouble("baseDuration")
        val baseEUt = tag.getDouble("baseEUt")
        val recipeTier = (if (tag.contains("recipeTier")) readEnum(tag, "recipeTier", CoreModelTypes.Voltage::class.java, null as CoreModelTypes.Voltage?) else null) ?: CoreModelTypes.Voltage.getTierForVoltage(baseEUt.toLong())
        val node = createNode(tag.getString("id"), tag.getString("name"), baseDuration, baseEUt, recipeTier, tag) ?: return null
        node.naming = if (tag.getBoolean("hasCustomName")) Naming.CUSTOM else Naming.AUTO
        if (tag.contains("properties", Tag.TAG_COMPOUND.toInt())) { node.properties.deserializeNBT(tag.getCompound("properties")) }
        else if (tag.contains("threadingJson")) { node.properties.deserializeNBT(CompoundTag().apply { putString("threadingJson", tag.getString("threadingJson")) }) }
        // Old saves kept these machine settings as loose tags; properties saved since then win.
        val props = node.properties
        if (tag.contains("recipeTemperature") && !props.hasById("ebf_temperature")) node.recipeTemperature = tag.getInt("recipeTemperature")
        if (tag.contains("rpm") && !props.hasById("kinetic_rpm")) node.rpm = tag.getInt("rpm")
        if (tag.contains("rotorEfficiency") && !props.hasById("rotor_efficiency")) node.rotorEfficiency = tag.getInt("rotorEfficiency")
        if (tag.contains("rotorPower") && !props.hasById("rotor_power")) node.rotorPower = tag.getInt("rotorPower")
        if (tag.contains("rotorName") && !props.hasById("rotor_name")) node.rotorName = tag.getString("rotorName")
        if (!props.hasById("fusion_start_eu")) {
            if (tag.contains("fusionStartEU")) { node.euToStart = tag.getLong("fusionStartEU") }
            else if (tag.contains("euToStart")) { node.euToStart = tag.getLong("euToStart") }
        }
        node.anchoring = if (tag.getBoolean("isBaseNode")) Anchoring.ANCHOR else Anchoring.FREE
        if (tag.contains("cardWidth")) node.setCardWidth(tag.getInt("cardWidth"))
        if (tag.contains("cardHeight")) node.setCardHeight(tag.getInt("cardHeight"))
        node.facing = if (tag.getBoolean("isFlipped")) Facing.FLIPPED else Facing.NORMAL
        node.posX = tag.getDouble("posX")
        node.posY = tag.getDouble("posY")
        readStacks(tag, "inputs", node.inputs)
        readStacks(tag, "outputs", node.outputs)
        if (tag.contains("steamMode")) {
            try { node.steamMode = CoreModelTypes.SteamMode.valueOf(tag.getString("steamMode")) } catch (ignored: Throwable) {}
        }
        if (node.isJunction) {
            val bound = node.asJunction()?.boundIngredient
            if (bound != null) { CoreModelNodeLogic.Junction.bindJunctionIngredient(node, bound) }
            else if (!node.inputs.isEmpty()) { node.bindJunctionIngredient(node.inputs[0]) }
            else if (!node.outputs.isEmpty()) { node.bindJunctionIngredient(node.outputs[0]) }
        } else {
            if (tag.contains("baseSpec", Tag.TAG_COMPOUND.toInt())) { node.setBaseSpecOnly(CoreModelRecipe.Spec.deserializeNBT(tag.getCompound("baseSpec"))) }
            else {
                val provider: CoreMods.PortProjection? = CoreMods.findExtension(node, CoreMods.PortProjection::class.java).orElse(null) ?: CoreMods.getAdapterForNode(node)
                node.setBaseSpecOnly(CoreModelRecipe.Spec(node.id, node.recipeCategoryId, node.baseDurationTicks, node.baseEUt, provider?.sanitizeLegacyCoreInputs(node, node.inputs) ?: ArrayList(node.inputs), node.outputs.map { it.copy() }))
            }
            node.syncProjectedPorts()
        }
        for (idx in tag.getIntArray("hiddenInputs")) node.hideInputPort(idx)
        for (idx in tag.getIntArray("hiddenOutputs")) node.hideOutputPort(idx)
        for (idx in tag.getIntArray("voidedOutputs")) node.setOutputPortVoided(idx, Toggle.ON)
        return node
    }

    fun createNode(id: String, name: String, baseDuration: Double, baseEUt: Double, recipeTier: CoreModelTypes.Voltage, tag: CompoundTag): CoreModelNode? {
        // Modules used to have pin cards on their page; their slots are worked out now, so old pins are dropped.
        if (tag.contains("pinType") || "BOUNDARY_PIN" == tag.getString("roleType")) return null
        var type = if (tag.contains("roleType")) readEnum(tag, "roleType", CoreModelRoles.Type::class.java, null as CoreModelRoles.Type?) else null
        val roleData = if (type != null && tag.contains("roleData", Tag.TAG_COMPOUND.toInt())) tag.getCompound("roleData") else null
        // Saves from before roles mark the node kind with flags.
        if (type == null && tag.getBoolean("isReroute")) { type = CoreModelRoles.Type.JUNCTION }
        else if (type == null && tag.getBoolean("isModule")) { type = CoreModelRoles.Type.MODULE }
        return when (type) {
            null -> CoreModelNode(id, name, baseDuration, baseEUt, recipeTier).also { if (it.isMachine) it.asMachine()?.deserializeRoleNBT(tag) }
            CoreModelRoles.Type.JUNCTION -> withRole(CoreModelNode(id, name, 0.0, 0.0, CoreModelTypes.Voltage.ULV), CoreModelRoles.Junction(), tag, roleData).also {
                it.setCardWidth(32)
                it.setCardHeight(32)
            }
            CoreModelRoles.Type.MODULE -> withRole(CoreModelNode(id, name, baseDuration, baseEUt, recipeTier), CoreModelRoles.SubPage(), tag, roleData)
            CoreModelRoles.Type.MACHINE -> withRole(CoreModelNode(id, name, baseDuration, baseEUt, recipeTier), CoreModelRoles.Machine(baseDuration, baseEUt, recipeTier), tag, roleData)
        }
    }

    fun withRole(node: CoreModelNode, role: CoreModelRoles.Role, tag: CompoundTag, roleData: CompoundTag?): CoreModelNode {
        role.deserializeRoleNBT(tag)
        if (roleData != null) role.deserializeRoleNBT(roleData)
        node.setRole(role)
        return node
    }

    fun readStacks(tag: CompoundTag, key: String, into: MutableList<CoreModelRecipe.Stack>) {
        if (!tag.contains(key, Tag.TAG_LIST.toInt())) return
        into.clear()
        val list = tag.getList(key, Tag.TAG_COMPOUND.toInt())
        for (i in list.indices) into.add(CoreModelRecipe.Stack.deserializeNBT(list.getCompound(i)))
    }

    object Clipboard {
        @JvmRecord data class PasteResult(val nodes: List<CoreModelNode>, val notes: List<CoreModelBox.Note>, val boxes: List<CoreModelBox>, val edges: List<CoreModelGraph.ConnectionEdge>) {
            val isEmpty get() = size() == 0
            fun size() = nodes.size + notes.size + boxes.size
        }

        var clipboardData: CompoundTag? = null

        fun hasContent(): Boolean {
            val data = clipboardData ?: return false
            return listOf("nodes", "notes", "frames").any { !data.getList(it, Tag.TAG_COMPOUND.toInt()).isEmpty() }
        }

        /** Selecting one layer of a compound machine copies all its layers and their Box. */
        fun copy(graph: CoreModelGraph, selectedNodeIds: Set<String>, selectedNoteIds: Set<String>, selectedBoxIds: Set<String>) {
            val nodeIds = HashSet(selectedNodeIds)
            for (n in graph.nodes) {
                if (selectedNodeIds.contains(n.id) && n.isCompoundNode) graph.findCompoundSiblingNodes(n.compoundGroupId).mapTo(nodeIds) { it.id }
            }
            val nodes = graph.nodes.filter { nodeIds.contains(it.id) }
            val notes = graph.stickyNotes.filter { selectedNoteIds.contains(it.id) }
            val boxIds = HashSet(selectedBoxIds)
            for (n in nodes) { if (n.isCompoundNode) graph.findCompoundBox(n.compoundGroupId)?.let { boxIds.add(it.id) } }
            val boxes = graph.boxes.filter { boxIds.contains(it.id) }
            val count = nodes.size + notes.size + boxes.size
            if (count == 0) {
                clipboardData = null
                return
            }
            var sumX = 0.0
            var sumY = 0.0
            for (n in nodes) { sumX += n.posX; sumY += n.posY }
            for (n in notes) { sumX += n.posX; sumY += n.posY }
            for (f in boxes) { sumX += f.posX; sumY += f.posY }
            val tag = CompoundTag()
            tag.putDouble("centerX", sumX / count)
            tag.putDouble("centerY", sumY / count)
            tag.put("nodes", listTag(nodes) { it.serializeNBT() })
            tag.put("notes", listTag(notes) { it.serializeNBT() })
            tag.put("frames", listTag(boxes) { it.serializeNBT() })
            tag.put("connections", listTag(graph.connections.filter { nodeIds.contains(it.fromNodeId) && nodeIds.contains(it.toNodeId) }) { it.serializeNBT() })
            clipboardData = tag
        }

        fun paste(graph: CoreModelGraph?, targetCanvasX: Double, targetCanvasY: Double): PasteResult {
            if (graph == null || !hasContent()) return PasteResult(listOf(), listOf(), listOf(), listOf())
            val data = clipboardData!!
            val offsetX = targetCanvasX - data.getDouble("centerX")
            val offsetY = targetCanvasY - data.getDouble("centerY")
            val nodeList = data.getList("nodes", Tag.TAG_COMPOUND.toInt())
            val noteList = data.getList("notes", Tag.TAG_COMPOUND.toInt())
            val boxList = data.getList("frames", Tag.TAG_COMPOUND.toInt())
            val edgeList = data.getList("connections", Tag.TAG_COMPOUND.toInt())
            val idMap = HashMap<String, CoreModelNode>()
            val newNodes = ArrayList<CoreModelNode>()
            val newNotes = ArrayList<CoreModelBox.Note>()
            val newBoxes = ArrayList<CoreModelBox>()
            // Pasted compound machines get a new group, keeping their master layer.
            val compoundGroupRemap = HashMap<String, String>()
            val compoundMasterRemap = HashMap<String, String>()
            // Pasted shared machines share a new machine of their own.
            val sharedGroupRemap = HashMap<String, String>()
            for (i in nodeList.indices) {
                val origNode = CoreModelNode.deserializeNBT(nodeList.getCompound(i)) ?: continue
                val newId = UUID.randomUUID().toString()
                val newNode = origNode.copy(newId)
                newNode.setPos(origNode.posX + offsetX, origNode.posY + offsetY)
                if (origNode.isCompoundNode) {
                    val newGroupId = compoundGroupRemap.getOrPut(origNode.compoundGroupId) { UUID.randomUUID().toString() }
                    if (origNode.isCompoundMaster) compoundMasterRemap[newGroupId] = newId
                }
                val shared = origNode.properties.get(CoreModelProps.SHARED_GROUP)
                if (!shared.isEmpty()) { newNode.properties.set(CoreModelProps.SHARED_GROUP, sharedGroupRemap.getOrPut(shared) { UUID.randomUUID().toString() }) }
                idMap[origNode.id] = newNode
                newNodes.add(newNode)
            }
            for (newNode in newNodes) {
                if (newNode.isCompoundNode) {
                    val newGroupId = compoundGroupRemap[newNode.compoundGroupId]!!
                    newNode.setCompoundMetadata(newGroupId, newNode.compoundLayerIndex, newNode.compoundTotalLayers, compoundMasterRemap[newGroupId] ?: newNode.id)
                }
                graph.addNode(newNode)
            }
            for (i in noteList.indices) {
                val orig = CoreModelBox.Note.deserializeNBT(noteList.getCompound(i))
                val newNote = CoreModelBox.Note(UUID.randomUUID().toString(), orig.title, orig.content, orig.color, orig.posX + offsetX, orig.posY + offsetY, orig.width, orig.height)
                newNotes.add(newNote)
                graph.addStickyNote(newNote)
            }
            for (i in boxList.indices) {
                val orig = CoreModelBox.deserializeNBT(boxList.getCompound(i))
                val newBox = CoreModelBox(UUID.randomUUID().toString(), orig.title, orig.color, orig.posX + offsetX, orig.posY + offsetY, orig.width, orig.height)
                newBox.setNote(orig.note)
                if (orig.boxKind == BoxKind.COMPOUND) {
                    newBox.boxKind = BoxKind.COMPOUND
                    newBox.setCompoundGroupId(compoundGroupRemap[orig.compoundGroupId] ?: orig.compoundGroupId)
                }
                for (oldNid in orig.containedNodeIds) { idMap[oldNid]?.let { newBox.addNode(it.id) } }
                newBoxes.add(newBox)
                graph.addBox(newBox)
            }
            val newEdges = ArrayList<CoreModelGraph.ConnectionEdge>()
            for (i in edgeList.indices) {
                val orig = CoreModelGraph.ConnectionEdge.deserializeNBT(edgeList.getCompound(i))
                val newFrom = idMap[orig.fromNodeId]
                val newTo = idMap[orig.toNodeId]
                if (newFrom == null || newTo == null) continue
                val edge = CoreModelGraph.ConnectionEdge(newFrom.id, orig.outputIndex, newTo.id, orig.inputIndex, orig.fixedFlowLimit, orig.priority, orig.weight)
                graph.addConnection(edge)
                newEdges.add(edge)
            }
            return PasteResult(newNodes, newNotes, newBoxes, newEdges)
        }
    }
}
