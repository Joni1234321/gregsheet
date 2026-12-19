package com.gtceu.calcboard;

import java.util.*;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** A box on the board around machines: a plain group, a shared machine pool, a folded card or a compound frame. */
public class CoreModelBox {

    public static final int COLOR_BLUE = 0xFF3B82F6;
    public static final int COLOR_EMERALD = 0xFF10B981;
    public static final int COLOR_PURPLE = 0xFF8B5CF6;

    // blue, emerald, purple, amber, rose, slate, cyan, lime
    public static final int[] PALETTE = {COLOR_BLUE, COLOR_EMERALD, COLOR_PURPLE, 0xFFF59E0B, 0xFFF43F5E, 0xFF64748B, 0xFF06B6D4, 0xFF84CC16};

    public static final double HEADER_HEIGHT = 24.0;
    public static final double MIN_WIDTH = 120.0;
    public static final double MIN_SHARED_FRAME_WIDTH = 280.0;
    public static final double MIN_HEIGHT = 80.0;
    public static final double DEFAULT_PADDING = 24.0;

    private final String id;
    private String title;
    private int color;
    private double posX;
    private double posY;
    private double width;
    private double height;
    private String note = "";
    private final Set<String> containedNodeIds = new LinkedHashSet<>();
    private boolean isCompoundFrame = false;
    private String compoundGroupId = "";
    private boolean isSharedMachineFrame = false;
    private double targetPoolCapacity = 1.0;
    private boolean isFolded = false;
    private boolean isFlipped = false;
    private CoreModelTypes.PoolView poolViewMode = CoreModelTypes.PoolView.EXPANDED_FRAME;
    private ResourceLocation sharedMachineId = null;
    private ResourceLocation sharedRecipeCategoryId = null;
    private CoreModelTypes.Voltage sharedTier = null;
    private double savedUnfoldedWidth = 0.0;
    private double savedUnfoldedHeight = 0.0;
    private transient CoreSolverTopology.FoldedPortSummary cachedFoldedPortSummary = null;

    public CoreModelBox(String id, String title, int color, double posX, double posY, double width, double height) {
        this.id = id != null ? id : UUID.randomUUID().toString();
        this.title = title != null ? title : "Group Frame";
        this.color = color != 0 ? color : COLOR_BLUE;
        this.posX = posX;
        this.posY = posY;
        this.width = Math.max(MIN_WIDTH, width);
        this.height = Math.max(MIN_HEIGHT, height);
    }

    private static boolean inside(double x, double y, double left, double top, double w, double h) {
        return x >= left && x <= left + w && y >= top && y <= top + h;
    }

    private static int nextColor(int[] palette, int color) {
        for (int i = 0; i < palette.length; i++) {
            if (palette[i] == color) return palette[(i + 1) % palette.length];
        }
        return palette[0];
    }

    public static CoreModelBox createFromNodes(String title, Collection<CoreModelNode> nodes, int color) {
        return createFromElements(title, nodes, Collections.emptyList(), color);
    }

    public static CoreModelBox createFromElements(String title, Collection<CoreModelNode> nodes, Collection<Note> notes, int color) {
        CoreModelBox frame = new CoreModelBox(UUID.randomUUID().toString(), title, color, 0, 0, MIN_WIDTH, MIN_HEIGHT);
        double[] bounds = emptyBounds();
        if (nodes != null) {
            for (CoreModelNode n : nodes) {
                frame.addNode(n.getId());
                frame.initSharedMetadataFromNode(n);
                grow(bounds, n.getPosX(), n.getPosY(), n.getCardWidth(), n.getDisplayHeight());
            }
        }
        if (notes != null) {
            for (Note note : notes) grow(bounds, note.getPosX(), note.getPosY(), note.getWidth(), note.getHeight());
        }
        frame.fitAround(bounds, DEFAULT_PADDING);
        return frame;
    }

    /** {minX, minY, maxX, maxY}; minX stays at MAX_VALUE while nothing was added. */
    private static double[] emptyBounds() {
        return new double[]{Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
    }

    private static void grow(double[] b, double x, double y, double w, double h) {
        b[0] = Math.min(b[0], x);
        b[1] = Math.min(b[1], y);
        b[2] = Math.max(b[2], x + w);
        b[3] = Math.max(b[3], y + h);
    }

    private void fitAround(double[] b, double padding) {
        if (b[0] == Double.MAX_VALUE) return;
        posX = b[0] - padding;
        posY = b[1] - padding - HEADER_HEIGHT;
        width = Math.max(isSharedMachineFrame ? MIN_SHARED_FRAME_WIDTH : MIN_WIDTH, (b[2] - b[0]) + padding * 2);
        height = Math.max(MIN_HEIGHT, (b[3] - b[1]) + padding * 2 + HEADER_HEIGHT);
    }

    private void initSharedMetadataFromNode(CoreModelNode node) {
        if (node == null || node.isReroute()) return;
        if (sharedRecipeCategoryId == null) sharedRecipeCategoryId = node.getRecipeCategoryId();
        if (sharedMachineId == null) sharedMachineId = node.getMachineIcon();
        if (sharedTier == null) sharedTier = node.getTargetTier();
    }

    public List<CoreModelNode> getEnclosedNodes(Collection<CoreModelNode> nodes) {
        List<CoreModelNode> result = new ArrayList<>();
        if (nodes == null) return result;
        for (CoreModelNode n : nodes) {
            if (n != null && isPointInside(n.getPosX() + n.getCardWidth() / 2.0, n.getPosY() + n.getDisplayHeight() / 2.0)) result.add(n);
        }
        return result;
    }

    /** Folded and panel boxes own their members; other boxes hold whatever sits inside them. */
    public List<CoreModelNode> getEnclosedNodes(CoreModelGraph graph) {
        if (graph == null) return Collections.emptyList();
        if ((isFolded() || poolViewMode == CoreModelTypes.PoolView.EMBEDDED_PANEL) && !containedNodeIds.isEmpty()) {
            List<CoreModelNode> result = new ArrayList<>();
            for (String nodeId : containedNodeIds) {
                CoreModelNode n = graph.findNodeById(nodeId);
                if (n != null) result.add(n);
            }
            return result;
        }
        return getEnclosedNodes(graph.getNodes());
    }

    public List<Note> getEnclosedNotes(CoreModelGraph graph) {
        List<Note> result = new ArrayList<>();
        if (graph == null) return result;
        for (Note note : graph.getStickyNotes()) {
            if (isPointInside(note.getPosX() + note.getWidth() / 2.0, note.getPosY() + note.getHeight() / 2.0)) result.add(note);
        }
        return result;
    }

    public void recomputeBounds(Collection<CoreModelNode> nodes, double padding) {
        invalidateFoldedPortCache();
        if (nodes == null) return;
        double[] bounds = emptyBounds();
        for (CoreModelNode n : nodes) {
            if (n != null) grow(bounds, n.getPosX(), n.getPosY(), n.getCardWidth(), n.getDisplayHeight());
        }
        fitAround(bounds, padding);
    }

    public boolean autoFit(CoreModelGraph graph, double padding) {
        if (graph == null) return false;
        if (poolViewMode == CoreModelTypes.PoolView.EMBEDDED_PANEL) {
            height = computeMinEmbeddedHeight(graph);
            width = Math.max(MIN_SHARED_FRAME_WIDTH, width);
            relayoutEmbeddedCards(graph);
            return true;
        }
        List<CoreModelNode> targets = new ArrayList<>();
        for (String nid : containedNodeIds) {
            CoreModelNode n = graph.findNodeById(nid);
            if (n != null && !targets.contains(n)) targets.add(n);
        }
        for (CoreModelNode n : graph.getNodes()) {
            if (targets.contains(n)) continue;
            int w = n.getCardWidth();
            int h = n.getDisplayHeight();
            // Its centre is inside, or it overlaps the box at all.
            if (isPointInside(n.getPosX() + w / 2.0, n.getPosY() + h / 2.0)
                    || (n.getPosX() < posX + width && n.getPosX() + w > posX && n.getPosY() < posY + height && n.getPosY() + h > posY)) {
                targets.add(n);
            }
        }
        if (targets.isEmpty()) return false;
        recomputeBounds(targets, padding);
        for (CoreModelNode n : targets) containedNodeIds.add(n.getId());
        return true;
    }

    public void moveBy(double dx, double dy) {
        posX += dx;
        posY += dy;
    }

    public boolean isPointInside(double canvasX, double canvasY) {
        return inside(canvasX, canvasY, posX, posY, width, height);
    }

    public boolean isPointInHeader(double canvasX, double canvasY) {
        return inside(canvasX, canvasY, posX, posY, width, HEADER_HEIGHT);
    }

    public boolean containsNode(String nodeId) {
        return containedNodeIds.contains(nodeId);
    }

    public void addNode(String nodeId) {
        if (nodeId == null) return;
        containedNodeIds.add(nodeId);
        invalidateFoldedPortCache();
    }

    public void removeNode(String nodeId) {
        if (containedNodeIds.remove(nodeId)) invalidateFoldedPortCache();
    }

    public CoreSolverTopology.FoldedPortSummary getCachedFoldedPortSummary() {
        return cachedFoldedPortSummary;
    }

    public void setCachedFoldedPortSummary(CoreSolverTopology.FoldedPortSummary summary) {
        cachedFoldedPortSummary = summary;
    }

    public void invalidateFoldedPortCache() {
        cachedFoldedPortSummary = null;
    }

    public void cycleColor() {
        color = nextColor(PALETTE, color);
    }

    // ---------------------------------------------------------------- saving

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        tag.putString("title", title);
        tag.putInt("color", color);
        tag.putDouble("posX", posX);
        tag.putDouble("posY", posY);
        tag.putDouble("width", width);
        tag.putDouble("height", height);
        tag.putString("note", note);
        if (isCompoundFrame) {
            tag.putBoolean("isCompoundFrame", true);
            if (!compoundGroupId.isEmpty()) tag.putString("compoundGroupId", compoundGroupId);
        }
        if (isSharedMachineFrame) {
            tag.putBoolean("isSharedMachineFrame", true);
            tag.putDouble("targetPoolCapacity", targetPoolCapacity);
        }
        if (isFolded) {
            tag.putBoolean("isFolded", true);
            tag.putDouble("savedUnfoldedWidth", savedUnfoldedWidth);
            tag.putDouble("savedUnfoldedHeight", savedUnfoldedHeight);
        }
        if (isFlipped) tag.putBoolean("isFlipped", true);
        tag.putString("poolViewMode", poolViewMode.name());
        if (sharedMachineId != null) tag.putString("sharedMachineId", sharedMachineId.toString());
        if (sharedRecipeCategoryId != null) tag.putString("sharedRecipeCategoryId", sharedRecipeCategoryId.toString());
        if (sharedTier != null) tag.putString("sharedTier", sharedTier.name());

        ListTag nodesTag = new ListTag();
        for (String nid : containedNodeIds) nodesTag.add(StringTag.valueOf(nid));
        tag.put("nodes", nodesTag);
        return tag;
    }

    /** The view-mode calls resize the box, so their order matters for how an old save comes back. */
    public static CoreModelBox deserializeNBT(CompoundTag tag) {
        CoreModelBox frame = new CoreModelBox(tag.getString("id"), tag.getString("title"), tag.getInt("color"),
                tag.getDouble("posX"), tag.getDouble("posY"), tag.getDouble("width"), tag.getDouble("height"));
        frame.setNote(tag.getString("note"));
        if (tag.getBoolean("isCompoundFrame")) {
            frame.isCompoundFrame = true;
            frame.setCompoundGroupId(tag.getString("compoundGroupId"));
        }
        if (tag.getBoolean("isSharedMachineFrame")) {
            frame.setSharedMachineFrame(true);
            if (tag.contains("targetPoolCapacity")) frame.setTargetPoolCapacity(tag.getDouble("targetPoolCapacity"));
        }
        if (tag.getBoolean("isFlipped")) frame.isFlipped = true;
        if (tag.getBoolean("isFolded")) {
            frame.setViewMode(CoreModelTypes.PoolView.FOLDED_CARD);
            if (tag.contains("savedUnfoldedWidth")) frame.savedUnfoldedWidth = tag.getDouble("savedUnfoldedWidth");
            if (tag.contains("savedUnfoldedHeight")) frame.savedUnfoldedHeight = tag.getDouble("savedUnfoldedHeight");
        }
        if (tag.contains("poolViewMode")) {
            try {
                frame.setViewMode(CoreModelTypes.PoolView.valueOf(tag.getString("poolViewMode")));
            } catch (Exception ignored) {
                frame.setViewMode(CoreModelTypes.PoolView.EXPANDED_FRAME);
            }
        } else {
            frame.setViewMode(tag.getBoolean("isFolded") ? CoreModelTypes.PoolView.FOLDED_CARD : CoreModelTypes.PoolView.EXPANDED_FRAME);
        }
        if (tag.contains("sharedMachineId")) frame.sharedMachineId = ResourceLocation.tryParse(tag.getString("sharedMachineId"));
        if (tag.contains("sharedRecipeCategoryId")) frame.sharedRecipeCategoryId = ResourceLocation.tryParse(tag.getString("sharedRecipeCategoryId"));
        if (tag.contains("sharedTier")) {
            try {
                frame.sharedTier = CoreModelTypes.Voltage.valueOf(tag.getString("sharedTier"));
            } catch (Exception ignored) {}
        }
        if (tag.contains("nodes", Tag.TAG_LIST)) {
            ListTag list = tag.getList("nodes", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) frame.addNode(list.getString(i));
        }
        return frame;
    }

    public CoreModelBox copy() {
        return deserializeNBT(serializeNBT());
    }

    // ---------------------------------------------------------------- getters and setters

    public String getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title != null ? title : "Group Frame"; }
    public int getColor() { return color; }
    public void setColor(int color) { this.color = color; }
    public double getPosX() { return posX; }
    public void setPosX(double posX) { this.posX = posX; }
    public double getPosY() { return posY; }
    public void setPosY(double posY) { this.posY = posY; }
    public void setPos(double posX, double posY) {
        this.posX = posX;
        this.posY = posY;
    }

    public double getWidth() { return width; }
    public void setWidth(double width) { this.width = Math.max(isSharedMachineFrame ? MIN_SHARED_FRAME_WIDTH : MIN_WIDTH, width); }
    public double getHeight() { return height; }
    public void setHeight(double height) { this.height = Math.max(MIN_HEIGHT, height); }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note != null ? note : ""; }
    public Set<String> getContainedNodeIds() { return containedNodeIds; }
    public boolean isCompoundFrame() { return isCompoundFrame; }
    public void setCompoundFrame(boolean compoundFrame) { isCompoundFrame = compoundFrame; }
    public String getCompoundGroupId() { return compoundGroupId; }
    public void setCompoundGroupId(String compoundGroupId) { this.compoundGroupId = compoundGroupId != null ? compoundGroupId : ""; }
    public boolean isSharedMachineFrame() { return isSharedMachineFrame; }

    public void setSharedMachineFrame(boolean sharedMachineFrame) {
        isSharedMachineFrame = sharedMachineFrame;
        if (!sharedMachineFrame) return;
        width = Math.max(width, MIN_SHARED_FRAME_WIDTH);
        if (poolViewMode == CoreModelTypes.PoolView.EXPANDED_FRAME) poolViewMode = CoreModelTypes.PoolView.EMBEDDED_PANEL;
    }

    public double getTargetPoolCapacity() {
        return targetPoolCapacity;
    }

    public void setTargetPoolCapacity(double targetPoolCapacity) {
        this.targetPoolCapacity = Math.max(0.01, targetPoolCapacity);
    }

    // ---------------------------------------------------------------- shared machine pool

    /** Sums a value over the working recipe nodes; with no graph every recipe node counts. */
    private static double sumWorking(Collection<CoreModelNode> nodes, CoreModelGraph graph, ToDoubleFunction<CoreModelNode> value) {
        if (nodes == null) return 0.0;
        double total = 0.0;
        for (CoreModelNode node : nodes) {
            if (node != null && !node.isReroute() && (graph == null || node.isOperational(graph))) total += value.applyAsDouble(node);
        }
        return total;
    }

    /** The first non-null value among the recipe nodes. */
    private static <T> T firstOf(Collection<CoreModelNode> nodes, Function<CoreModelNode, T> value, T fallback) {
        if (nodes == null) return fallback;
        for (CoreModelNode node : nodes) {
            if (node == null || node.isReroute()) continue;
            T v = value.apply(node);
            if (v != null) return v;
        }
        return fallback;
    }

    /** Total machine load of the working recipes in this shared machine frame. */
    public double computeTotalMachineDuty(CoreModelGraph graph) {
        return graph == null ? 0.0 : computeTotalMachineDuty(getEnclosedNodes(graph), graph);
    }

    public double computeTotalMachineDuty(Collection<CoreModelNode> nodes, CoreModelGraph graph) {
        return sumWorking(nodes, graph, CoreModelNode::getMachineCount);
    }

    /** Whole machines needed to carry that load. */
    public int computeRequiredMachines(CoreModelGraph graph) {
        return Math.max(1, (int) Math.ceil(computeTotalMachineDuty(graph) - 0.00001));
    }

    /** Whether every recipe in this frame uses the same machine and the same voltage tier. */
    public boolean isMachineCompatible(CoreModelGraph graph) {
        if (graph == null) return true;
        List<CoreModelNode> nodes = getEnclosedNodes(graph);
        if (nodes.size() <= 1) return true;

        ResourceLocation firstIcon = null;
        CoreModelTypes.Voltage firstTier = null;
        for (CoreModelNode node : nodes) {
            if (node.isReroute()) continue;
            ResourceLocation icon = iconOrWorkstation(node);
            CoreModelTypes.Voltage tier = node.getTargetTier();
            if (firstIcon == null) {
                firstIcon = icon;
                firstTier = tier;
            } else if ((icon != null && !firstIcon.equals(icon)) || (firstTier != null && tier != null && !firstTier.equals(tier))) {
                return false;
            }
        }
        return true;
    }

    private static ResourceLocation iconOrWorkstation(CoreModelNode node) {
        if (node.getMachineIcon() != null) return node.getMachineIcon();
        return node.getAvailableWorkstations().isEmpty() ? null : node.getAvailableWorkstations().get(0);
    }

    public CoreModelNode getFirstOperationalNode(CoreModelGraph graph) {
        if (graph == null) return null;
        for (CoreModelNode node : getEnclosedNodes(graph)) {
            if (!node.isReroute()) return node;
        }
        return null;
    }

    public void syncHardwareConfig(CoreModelNode sourceNode, CoreModelGraph graph) {
        if (sourceNode == null || graph == null) return;
        if (sourceNode.getRecipeCategoryId() != null) sharedRecipeCategoryId = sourceNode.getRecipeCategoryId();
        if (sourceNode.getMachineIcon() != null) sharedMachineId = sourceNode.getMachineIcon();
        if (sourceNode.getTargetTier() != null) sharedTier = sourceNode.getTargetTier();
        for (CoreModelNode target : getEnclosedNodes(graph)) {
            if (target.isReroute() || target == sourceNode) continue;
            if (sourceNode.getMachineIcon() != null) target.setMachineIcon(sourceNode.getMachineIcon());
            target.setMultiblock(sourceNode.isMultiblock());
            target.getAddons().clear();
            for (CoreCatalogAddon addon : sourceNode.getAddons()) {
                if (addon != null) target.getAddons().add(addon.copy());
            }
            target.getProperties().copyFrom(sourceNode.getProperties());
            target.setTargetTier(sourceNode.getTargetTier());
            target.setSteamMode(sourceNode.getSteamMode());
            target.setOverclockMode(sourceNode.getOverclockMode());
            target.setParallel(sourceNode.getParallel());
            target.setRotorName(sourceNode.getRotorName());
            target.setRotorEfficiency(sourceNode.getRotorEfficiency());
            target.setRotorPower(sourceNode.getRotorPower());
            target.setBoilerThrottle(sourceNode.getBoilerThrottle());
            target.markOverclockDirty();
            target.markOperationalDirty();
        }
    }

    public ResourceLocation getSharedMachineIcon(CoreModelGraph graph) {
        if (sharedMachineId != null || graph == null) return sharedMachineId;
        return getSharedMachineIcon(getEnclosedNodes(graph));
    }

    public ResourceLocation getSharedMachineIcon(Collection<CoreModelNode> nodes) {
        return sharedMachineId != null ? sharedMachineId : firstOf(nodes, CoreModelBox::iconOrWorkstation, null);
    }

    public String getSharedMachineName(CoreModelGraph graph) {
        return graph == null ? "" : getSharedMachineName(getEnclosedNodes(graph));
    }

    public String getSharedMachineName(Collection<CoreModelNode> nodes) {
        if (nodes == null) return "";
        for (CoreModelNode node : nodes) {
            if (node != null && !node.isReroute()) return node.getMachineDisplayName();
        }
        return "";
    }

    public CoreModelTypes.PoolView getViewMode() {
        return poolViewMode;
    }

    public void setViewMode(CoreModelTypes.PoolView mode) {
        setViewMode(mode, null);
    }

    public void setViewMode(CoreModelTypes.PoolView mode, CoreModelGraph graph) {
        if (mode == null) mode = CoreModelTypes.PoolView.EXPANDED_FRAME;
        CoreModelTypes.PoolView oldMode = poolViewMode;
        poolViewMode = mode;
        isFolded = mode == CoreModelTypes.PoolView.FOLDED_CARD;
        invalidateFoldedPortCache();

        if (mode == CoreModelTypes.PoolView.FOLDED_CARD) {
            if (oldMode != CoreModelTypes.PoolView.FOLDED_CARD) {
                savedUnfoldedWidth = width;
                savedUnfoldedHeight = height;
            }
            adoptEnclosed(graph);
            width = MIN_SHARED_FRAME_WIDTH;
            int portRows = graph != null ? Math.max(CoreSolverTopology.aggregateFoldedPorts(graph, this).maxPortCount(), 1) : 1;
            height = 64.0 + portRows * 18.0 + 6.0;
        } else if (mode == CoreModelTypes.PoolView.EMBEDDED_PANEL) {
            width = Math.max(MIN_SHARED_FRAME_WIDTH, savedUnfoldedWidth > 0 ? savedUnfoldedWidth : 320.0);
            if (savedUnfoldedHeight > 0) height = Math.max(MIN_HEIGHT, savedUnfoldedHeight);
            adoptEnclosed(graph);
            relayoutEmbeddedCards(graph);
        } else {
            if (savedUnfoldedWidth > 0) width = Math.max(MIN_SHARED_FRAME_WIDTH, savedUnfoldedWidth);
            if (savedUnfoldedHeight > 0) height = Math.max(MIN_HEIGHT, savedUnfoldedHeight);
            if (graph != null && !containedNodeIds.isEmpty()) recomputeBounds(getEnclosedNodes(graph), DEFAULT_PADDING);
        }
    }

    /** Makes everything sitting inside the box a member, before it stops being placed by position. */
    private void adoptEnclosed(CoreModelGraph graph) {
        if (graph == null) return;
        for (CoreModelNode n : getEnclosedNodes(graph.getNodes())) containedNodeIds.add(n.getId());
    }

    public ResourceLocation getSharedMachineId() {
        return sharedMachineId;
    }

    public ResourceLocation getSharedRecipeCategoryId() {
        return sharedRecipeCategoryId;
    }

    /** The stored category, else the first recipe's, else the one its machine runs; whatever is found is remembered. */
    public ResourceLocation getSharedRecipeCategoryId(CoreModelGraph graph) {
        if (sharedRecipeCategoryId != null) return sharedRecipeCategoryId;
        if (graph != null) {
            for (CoreModelNode node : getEnclosedNodes(graph)) {
                if (!node.isReroute() && node.getRecipeCategoryId() != null) return sharedRecipeCategoryId = node.getRecipeCategoryId();
            }
        }
        if (sharedMachineId != null) {
            ResourceLocation deduced = CoreMods.getRecipeCategoryIdForMachine(sharedMachineId);
            if (deduced != null) return sharedRecipeCategoryId = deduced;
        }
        return null;
    }

    public CoreModelTypes.Voltage getSharedTier() {
        return sharedTier;
    }

    public List<CoreModelNode> getSubNodes(CoreModelGraph graph) {
        return getEnclosedNodes(graph);
    }

    private static double embeddedCardHeight(CoreModelNode node) {
        int portRows = Math.max(node.getInputs().size(), node.getOutputs().size());
        double portRowsH = portRows > 0 ? portRows * 16.0 + 4.0 : 16.0;
        return Math.max(40.0, 16.0 + portRowsH + 4.0);
    }

    public double computeMinEmbeddedHeight(CoreModelGraph graph) {
        double currentY = posY + HEADER_HEIGHT + 20.0 + 6.0;
        for (CoreModelNode node : getEnclosedNodes(graph)) {
            if (!node.isReroute()) currentY += embeddedCardHeight(node) + 6.0;
        }
        double addButtonHeight = 22.0;
        return Math.max(MIN_HEIGHT, (currentY + addButtonHeight + 6.0) - posY);
    }

    /** Stacks the recipe cards of a shared machine panel under its header. */
    public void relayoutEmbeddedCards(CoreModelGraph graph) {
        if (poolViewMode != CoreModelTypes.PoolView.EMBEDDED_PANEL) return;
        width = Math.max(width, MIN_SHARED_FRAME_WIDTH);
        List<CoreModelNode> nodes = getEnclosedNodes(graph);
        if (nodes.isEmpty()) {
            if (savedUnfoldedHeight > 0) height = Math.max(MIN_HEIGHT, savedUnfoldedHeight);
            return;
        }
        double cardW = Math.max(200.0, width - 12.0);
        double currentY = posY + HEADER_HEIGHT + 20.0 + 6.0;
        for (CoreModelNode node : nodes) {
            if (node.isReroute()) continue;
            double cardH = embeddedCardHeight(node);
            node.setPosX(posX + 6.0);
            node.setPosY(currentY);
            node.setCardWidth((int) cardW);
            node.setCardHeight((int) cardH);
            currentY += cardH + 6.0;
        }
        height = Math.max(computeMinEmbeddedHeight(graph), height);
    }

    /** Adds a recipe to the pool, gives it what is left of the pool's capacity and the pool's machine. */
    public void addRecipeInline(CoreModelNode node, CoreModelGraph graph) {
        if (node == null) return;
        double currentDuty = computeTotalMachineDuty(graph);
        containedNodeIds.add(node.getId());
        node.setMachineCount(currentDuty < targetPoolCapacity
                ? Math.max(0.1, Math.min(1.0, Math.round((targetPoolCapacity - currentDuty) * 100.0) / 100.0))
                : 0.1);

        if (node.getRecipeCategoryId() != null) {
            if (sharedRecipeCategoryId == null) sharedRecipeCategoryId = node.getRecipeCategoryId();
        } else if (sharedRecipeCategoryId != null) {
            node.setRecipeCategoryId(sharedRecipeCategoryId);
        }
        if (sharedMachineId != null) node.setMachineIcon(sharedMachineId);
        else if (node.getMachineIcon() != null) sharedMachineId = node.getMachineIcon();
        if (sharedTier != null) node.setTargetTier(sharedTier);
        else if (node.getTargetTier() != null) sharedTier = node.getTargetTier();

        CoreModelNode master = getFirstOperationalNode(graph);
        if (master != null && master != node) syncHardwareConfig(master, graph);
        relayoutEmbeddedCards(graph);
    }

    public void removeRecipe(String nodeId, CoreModelGraph graph) {
        if (nodeId == null) return;
        containedNodeIds.remove(nodeId);
        if (graph != null) graph.removeNode(graph.findNodeById(nodeId));
        relayoutEmbeddedCards(graph);
    }

    public boolean isFlipped() {
        return isFlipped;
    }

    public void setFlipped(boolean flipped) {
        isFlipped = flipped;
    }

    public boolean isFolded() {
        return poolViewMode == CoreModelTypes.PoolView.FOLDED_CARD;
    }

    public double getSavedUnfoldedWidth() {
        return savedUnfoldedWidth;
    }

    public void setSavedUnfoldedWidth(double savedUnfoldedWidth) {
        this.savedUnfoldedWidth = savedUnfoldedWidth;
    }

    public double getSavedUnfoldedHeight() {
        return savedUnfoldedHeight;
    }

    public void setSavedUnfoldedHeight(double savedUnfoldedHeight) {
        this.savedUnfoldedHeight = savedUnfoldedHeight;
    }

    public void scaleEnclosedNodes(CoreModelGraph graph, double factor) {
        if (graph == null || factor <= 0.0) return;
        for (CoreModelNode node : getEnclosedNodes(graph)) {
            if (node.isReroute() || !node.isOperational(graph)) continue;
            node.setMachineCount(Math.max(0.0001, Math.round(node.getMachineCount() * factor * 10000.0) / 10000.0));
        }
    }

    public CoreModelTypes.Voltage getSharedVoltageTier(CoreModelGraph graph) {
        if (sharedTier != null) return sharedTier;
        return graph == null ? CoreModelTypes.Voltage.LV : getSharedVoltageTier(getEnclosedNodes(graph));
    }

    public CoreModelTypes.Voltage getSharedVoltageTier(Collection<CoreModelNode> nodes) {
        return sharedTier != null ? sharedTier : firstOf(nodes, CoreModelNode::getTargetTier, CoreModelTypes.Voltage.LV);
    }

    public CoreModelTypes.Overclock getSharedOverclockMode(CoreModelGraph graph) {
        return graph == null ? CoreModelTypes.Overclock.STANDARD : getSharedOverclockMode(getEnclosedNodes(graph));
    }

    public CoreModelTypes.Overclock getSharedOverclockMode(Collection<CoreModelNode> nodes) {
        return firstOf(nodes, CoreModelNode::getOverclockMode, CoreModelTypes.Overclock.STANDARD);
    }

    public double computeSharedTotalEUt(CoreModelGraph graph) {
        return graph == null ? 0.0 : computeSharedTotalEUt(getEnclosedNodes(graph), graph);
    }

    public double computeSharedTotalEUt(Collection<CoreModelNode> nodes, CoreModelGraph graph) {
        return sumWorking(nodes, graph, n -> n.getBaseEUt() * n.getMachineCount());
    }

    public boolean hasOperationalWarnings(CoreModelGraph graph) {
        if (graph == null) return false;
        for (CoreModelNode n : getEnclosedNodes(graph)) {
            if (!n.isReroute() && (!n.isOperational(graph) || !n.getOperationalWarnings(graph).isEmpty())) return true;
        }
        return false;
    }

    /** Each different warning of the recipes once. */
    public List<Component> getOperationalWarnings(CoreModelGraph graph) {
        if (graph == null) return Collections.emptyList();
        List<Component> allWarnings = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (CoreModelNode n : getEnclosedNodes(graph)) {
            if (n.isReroute()) continue;
            for (Component w : n.getOperationalWarnings(graph)) {
                if (w != null && seen.add(w.getString())) allWarnings.add(w);
            }
        }
        return allWarnings;
    }

    public List<CoreModelProps.Badge> getSharedBadges(CoreModelGraph graph) {
        CoreModelNode master = getFirstOperationalNode(graph);
        return master == null ? Collections.emptyList() : CoreModelProps.Badges.getBadgesForNode(master, graph);
    }

    /** A sticky note on the board. */
    public static class Note {

        public static final int COLOR_AMBER = 0xFFF59E0B;

        // amber, emerald, cyan, purple, rose, slate
        public static final int[] PALETTE = {COLOR_AMBER, 0xFF10B981, 0xFF06B6D4, 0xFF8B5CF6, 0xFFF43F5E, 0xFF64748B};

        public static final double MIN_WIDTH = 100.0;
        public static final double MIN_HEIGHT = 60.0;
        public static final double HEADER_HEIGHT = 18.0;

        private final String id;
        private String title;
        private String content;
        private int color;
        private double posX;
        private double posY;
        private double width;
        private double height;

        public Note(String id, String title, String content, int color, double posX, double posY, double width, double height) {
            this.id = id != null ? id : UUID.randomUUID().toString();
            this.title = title != null ? title : "Note";
            this.content = content != null ? content : "";
            this.color = color != 0 ? color : COLOR_AMBER;
            this.posX = posX;
            this.posY = posY;
            this.width = Math.max(MIN_WIDTH, width);
            this.height = Math.max(MIN_HEIGHT, height);
        }

        public static Note create(String title, String content, int color, double posX, double posY) {
            return new Note(UUID.randomUUID().toString(), title, content, color, posX, posY, 160, 100);
        }

        public void moveBy(double dx, double dy) {
            posX += dx;
            posY += dy;
        }

        public boolean isPointInside(double canvasX, double canvasY) {
            return inside(canvasX, canvasY, posX, posY, width, height);
        }

        public boolean isPointInHeader(double canvasX, double canvasY) {
            return inside(canvasX, canvasY, posX, posY, width, HEADER_HEIGHT);
        }

        public void cycleColor() {
            color = nextColor(PALETTE, color);
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("id", id);
            tag.putString("title", title);
            tag.putString("content", content);
            tag.putInt("color", color);
            tag.putDouble("posX", posX);
            tag.putDouble("posY", posY);
            tag.putDouble("width", width);
            tag.putDouble("height", height);
            return tag;
        }

        public static Note deserializeNBT(CompoundTag tag) {
            if (tag == null) return null;
            return new Note(tag.getString("id"), tag.getString("title"), tag.getString("content"), tag.getInt("color"),
                    tag.getDouble("posX"), tag.getDouble("posY"), tag.getDouble("width"), tag.getDouble("height"));
        }

        public Note copy() {
            return deserializeNBT(serializeNBT());
        }

        public String getId() { return id; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title != null ? title : "Note"; }
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content != null ? content : ""; }
        public int getColor() { return color; }
        public void setColor(int color) { this.color = color; }
        public double getPosX() { return posX; }
        public void setPosX(double posX) { this.posX = posX; }
        public double getPosY() { return posY; }
        public void setPosY(double posY) { this.posY = posY; }
        public void setPos(double posX, double posY) { this.posX = posX; this.posY = posY; }
        public double getWidth() { return width; }
        public void setWidth(double width) { this.width = Math.max(MIN_WIDTH, width); }
        public double getHeight() { return height; }
        public void setHeight(double height) { this.height = Math.max(MIN_HEIGHT, height); }
    }
}
