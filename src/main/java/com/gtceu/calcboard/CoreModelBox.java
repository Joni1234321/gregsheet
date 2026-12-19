package com.gtceu.calcboard;

import java.util.*;
import net.minecraft.nbt.*;

/** A box on the board around machines: a plain group or a compound frame. */
public class CoreModelBox {

    public static final int COLOR_BLUE = 0xFF3B82F6;
    public static final int COLOR_EMERALD = 0xFF10B981;
    public static final int COLOR_PURPLE = 0xFF8B5CF6;

    // blue, emerald, purple, amber, rose, slate, cyan, lime
    public static final int[] PALETTE = {COLOR_BLUE, COLOR_EMERALD, COLOR_PURPLE, 0xFFF59E0B, 0xFFF43F5E, 0xFF64748B, 0xFF06B6D4, 0xFF84CC16};

    public static final double HEADER_HEIGHT = 24.0;
    public static final double MIN_WIDTH = 120.0;
    public static final double MIN_HEIGHT = 80.0;
    public static final double DEFAULT_PADDING = 24.0;

    public final String id;
    public String title;
    public int color;
    public double posX;
    public double posY;
    public double width;
    public double height;
    public String note = "";
    public final Set<String> containedNodeIds = new LinkedHashSet<>();
    public boolean isCompoundFrame = false;
    public String compoundGroupId = "";
    /** Read from old saves only: the page turns such a box into a shared group (see CoreModelGraph.deserializeNBT). */
    transient boolean legacySharedMachine = false;

    public CoreModelBox(String id, String title, int color, double posX, double posY, double width, double height) {
        this.id = id;
        this.title = title;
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
        for (int i = 0; i < palette.length; i++) { if (palette[i] == color) return palette[(i + 1) % palette.length]; }
        return palette[0];
    }

    public static CoreModelBox createFromNodes(String title, Collection<CoreModelNode> nodes, int color) {
        return createFromElements(title, nodes, Collections.emptyList(), color);
    }

    public static CoreModelBox createFromElements(String title, Collection<CoreModelNode> nodes, Collection<Note> notes, int color) {
        CoreModelBox frame = new CoreModelBox(UUID.randomUUID().toString(), title, color, 0, 0, MIN_WIDTH, MIN_HEIGHT);
        double[] bounds = emptyBounds();
        for (CoreModelNode n : nodes) {
            frame.addNode(n.id);
            grow(bounds, n.posX, n.posY, n.getCardWidth(), n.getDisplayHeight());
        }
        for (Note note : notes) grow(bounds, note.posX, note.posY, note.width, note.height);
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
        width = Math.max(MIN_WIDTH, (b[2] - b[0]) + padding * 2);
        height = Math.max(MIN_HEIGHT, (b[3] - b[1]) + padding * 2 + HEADER_HEIGHT);
    }

    public List<CoreModelNode> getEnclosedNodes(Collection<CoreModelNode> nodes) {
        List<CoreModelNode> result = new ArrayList<>();
        for (CoreModelNode n : nodes) { if (isPointInside(n.posX + n.getCardWidth() / 2.0, n.posY + n.getDisplayHeight() / 2.0)) result.add(n); }
        return result;
    }

    /** Whatever sits inside the box. */
    public List<CoreModelNode> getEnclosedNodes(CoreModelGraph graph) {
        return graph == null ? Collections.emptyList() : getEnclosedNodes(graph.getNodes());
    }

    public List<Note> getEnclosedNotes(CoreModelGraph graph) {
        List<Note> result = new ArrayList<>();
        for (Note note : graph.getStickyNotes()) { if (isPointInside(note.posX + note.width / 2.0, note.posY + note.height / 2.0)) result.add(note); }
        return result;
    }

    public void recomputeBounds(Collection<CoreModelNode> nodes, double padding) {
        double[] bounds = emptyBounds();
        for (CoreModelNode n : nodes) grow(bounds, n.posX, n.posY, n.getCardWidth(), n.getDisplayHeight());
        fitAround(bounds, padding);
    }

    public boolean autoFit(CoreModelGraph graph, double padding) {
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
            if (isPointInside(n.posX + w / 2.0, n.posY + h / 2.0)
                    || (n.posX < posX + width && n.posX + w > posX && n.posY < posY + height && n.posY + h > posY)) {
                targets.add(n);
            }
        }
        if (targets.isEmpty()) return false;
        recomputeBounds(targets, padding);
        for (CoreModelNode n : targets) containedNodeIds.add(n.id);
        return true;
    }

    public void moveBy(double dx, double dy) {
        posX += dx;
        posY += dy;
    }

    public boolean isPointInside(double canvasX, double canvasY) { return inside(canvasX, canvasY, posX, posY, width, height); }

    public boolean isPointInHeader(double canvasX, double canvasY) { return inside(canvasX, canvasY, posX, posY, width, HEADER_HEIGHT); }

    public boolean containsNode(String nodeId) { return containedNodeIds.contains(nodeId); }

    public void addNode(String nodeId) {
        containedNodeIds.add(nodeId);
    }

    public void removeNode(String nodeId) { containedNodeIds.remove(nodeId); }

    public void cycleColor() { color = nextColor(PALETTE, color); }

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
        ListTag nodesTag = new ListTag();
        for (String nid : containedNodeIds) nodesTag.add(StringTag.valueOf(nid));
        tag.put("nodes", nodesTag);
        return tag;
    }

    public static CoreModelBox deserializeNBT(CompoundTag tag) {
        CoreModelBox frame = new CoreModelBox(tag.getString("id"), tag.getString("title"), tag.getInt("color"),
                tag.getDouble("posX"), tag.getDouble("posY"), tag.getDouble("width"), tag.getDouble("height"));
        frame.setNote(tag.getString("note"));
        if (tag.getBoolean("isCompoundFrame")) {
            frame.isCompoundFrame = true;
            frame.setCompoundGroupId(tag.getString("compoundGroupId"));
        }
        frame.legacySharedMachine = tag.getBoolean("isSharedMachineFrame");
        if (tag.contains("nodes", Tag.TAG_LIST)) {
            ListTag list = tag.getList("nodes", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) frame.addNode(list.getString(i));
        }
        return frame;
    }

    public CoreModelBox copy() { return deserializeNBT(serializeNBT()); }

    // ---------------------------------------------------------------- getters and setters

    public void setTitle(String title) { this.title = title; }
    public void setPos(double posX, double posY) {
        this.posX = posX;
        this.posY = posY;
    }

    public void setWidth(double width) { this.width = Math.max(MIN_WIDTH, width); }
    public void setHeight(double height) { this.height = Math.max(MIN_HEIGHT, height); }
    public void setNote(String note) { this.note = note; }
    public void setCompoundGroupId(String compoundGroupId) { this.compoundGroupId = compoundGroupId; }

    /** A sticky note on the board. */
    public static class Note {

        public static final int COLOR_AMBER = 0xFFF59E0B;

        // amber, emerald, cyan, purple, rose, slate
        public static final int[] PALETTE = {COLOR_AMBER, 0xFF10B981, 0xFF06B6D4, 0xFF8B5CF6, 0xFFF43F5E, 0xFF64748B};

        public static final double MIN_WIDTH = 100.0;
        public static final double MIN_HEIGHT = 60.0;
        public static final double HEADER_HEIGHT = 18.0;

        public final String id;
        public String title;
        public String content;
        public int color;
        public double posX;
        public double posY;
        public double width;
        public double height;

        public Note(String id, String title, String content, int color, double posX, double posY, double width, double height) {
            this.id = id;
            this.title = title;
            this.content = content;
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

        public boolean isPointInside(double canvasX, double canvasY) { return inside(canvasX, canvasY, posX, posY, width, height); }

        public boolean isPointInHeader(double canvasX, double canvasY) { return inside(canvasX, canvasY, posX, posY, width, HEADER_HEIGHT); }

        public void cycleColor() { color = nextColor(PALETTE, color); }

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
            return new Note(tag.getString("id"), tag.getString("title"), tag.getString("content"), tag.getInt("color"),
                    tag.getDouble("posX"), tag.getDouble("posY"), tag.getDouble("width"), tag.getDouble("height"));
        }

        public Note copy() { return deserializeNBT(serializeNBT()); }

        public void setTitle(String title) { this.title = title; }
        public void setContent(String content) { this.content = content; }
        public void setPos(double posX, double posY) { this.posX = posX; this.posY = posY; }
        public void setWidth(double width) { this.width = Math.max(MIN_WIDTH, width); }
        public void setHeight(double height) { this.height = Math.max(MIN_HEIGHT, height); }
    }
}
