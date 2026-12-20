package com.gtceu.calcboard.core;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelBox.BoxKind;
import java.util.*;
import java.util.function.Function;
import static com.gtceu.calcboard.core.CoreUtil.or;
/**
 * Arrange: lays a page out left to right along its wires.
 * <p>
 * Machines in a normal box are arranged inside it and the box is resized around them. Compound
 * boxes move as one piece. A note follows the machine beside it. Separate production lines are stacked, and
 * unwired things go in rows at the bottom. Nothing may overlap afterwards, because box membership is worked out
 * from position.
 */
public final class CoreLayout {
    /** Wide enough for the rate tags beside unwired slots. */
    private static final double COLUMN_GAP = 120;
    private static final double ROW_GAP = 30;
    private static final double GROUP_GAP = 60;
    private static final double NOTE_REACH = 120;
    private static final double LOOSE_ROW_WIDTH = 1400;
    private static final int SWEEPS = 8;
    private CoreLayout() {}

    /** A card's saved size, for when the screen has not measured it. */
    public static double[] savedSize(CoreModelNode node) {
        return new double[]{node.getCardWidth(), node.getDisplayHeight()};
    }

    /**
     * Arranges the page and returns the undo step.
     *
     * @param sizeOf a card's {width, height}
     * @param grid   grid size to round positions to, or 0 for none
     */
    public static CoreHistory.Command arrange(CoreModelGraph graph, Function<CoreModelNode, double[]> sizeOf, int grid) {
        Positions before = Positions.capture(graph);
        new Arranger(graph, sizeOf, grid).run(before);
        return new CoreHistory.ArrangeBoard(before, Positions.capture(graph));
    }

    /** Where every node, note and box sits, and how big each box is. */
    public static final class Positions {
        private final Map<String, double[]> nodes = new HashMap<>();
        private final Map<String, double[]> notes = new HashMap<>();
        private final Map<String, double[]> boxes = new HashMap<>();

        public static Positions capture(CoreModelGraph graph) {
            Positions p = new Positions();
            for (CoreModelNode n : graph.getNodes()) p.nodes.put(n.id, new double[]{n.posX, n.posY});
            for (CoreModelBox.Note n : graph.getStickyNotes()) p.notes.put(n.id, new double[]{n.posX, n.posY});
            for (CoreModelBox b : graph.getBoxes()) p.boxes.put(b.id, new double[]{b.posX, b.posY, b.width, b.height});
            return p;
        }

        public void restore(CoreModelGraph graph) {
            for (CoreModelNode n : graph.getNodes()) {
                double[] v = nodes.get(n.id);
                if (v != null) n.setPos(v[0], v[1]);
            }
            for (CoreModelBox.Note n : graph.getStickyNotes()) {
                double[] v = notes.get(n.id);
                if (v != null) n.setPos(v[0], v[1]);
            }
            for (CoreModelBox b : graph.getBoxes()) {
                double[] v = boxes.get(b.id);
                if (v == null) continue;
                b.setPos(v[0], v[1]);
                b.setWidth(v[2]);
                b.setHeight(v[3]);
            }
        }
    }

    // ---------------------------------------------------------------- things that get placed
    private abstract static class Item {
        double x, y, w, h;
        final Set<String> nodeIds = new HashSet<>();

        Item(double x, double y, double w, double h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        abstract void shift(double dx, double dy);

        final void moveTo(double nx, double ny) {
            double dx = nx - x, dy = ny - y;
            shift(dx, dy);
            x = nx;
            y = ny;
        }
    }

    private static final class NodeItem extends Item {
        final CoreModelNode node;

        NodeItem(CoreModelNode node, double[] size) {
            super(node.posX, node.posY, size[0], size[1]);
            this.node = node;
            nodeIds.add(node.id);
        }

        @Override void shift(double dx, double dy) { node.setPos(node.posX + dx, node.posY + dy); }
    }

    private static final class NoteItem extends Item {
        final CoreModelBox.Note note;

        NoteItem(CoreModelBox.Note note) {
            super(note.posX, note.posY, note.width, note.height);
            this.note = note;
        }

        @Override void shift(double dx, double dy) { note.setPos(note.posX + dx, note.posY + dy); }
    }

    /** A box that moves with everything in it: compound boxes, and empty ones. */
    private static final class RigidBox extends Item {
        final List<CoreModelBox> boxes = new ArrayList<>();
        final List<CoreModelNode> nodes = new ArrayList<>();
        RigidBox(CoreModelBox box) { super(box.posX, box.posY, box.width, box.height); }

        @Override void shift(double dx, double dy) {
            for (CoreModelBox b : boxes) b.setPos(b.posX + dx, b.posY + dy);
            for (CoreModelNode n : nodes) n.setPos(n.posX + dx, n.posY + dy);
        }
    }

    /** A normal box: what is inside gets arranged, then the box is fitted around it. */
    private static final class LayoutBox extends Item {
        final CoreModelBox box;
        final List<Item> children;

        LayoutBox(CoreModelBox box, List<Item> children) {
            super(box.posX, box.posY, box.width, box.height);
            this.box = box;
            this.children = children;
            for (Item c : children) nodeIds.addAll(c.nodeIds);
        }

        @Override void shift(double dx, double dy) {
            box.setPos(box.posX + dx, box.posY + dy);
            for (Item c : children) c.moveTo(c.x + dx, c.y + dy);
        }
    }

    // ---------------------------------------------------------------- the arranging
    private static final class Arranger {
        private final CoreModelGraph graph;
        private final Function<CoreModelNode, double[]> sizeOf;
        private final int grid;
        private final Map<CoreModelBox, CoreModelBox> parentOf = new HashMap<>();
        private final Map<CoreModelBox, CoreModelBox> movesWith = new HashMap<>();
        private final Map<CoreModelNode, CoreModelBox> ownerOf = new HashMap<>();

        Arranger(CoreModelGraph graph, Function<CoreModelNode, double[]> sizeOf, int grid) {
            this.graph = graph;
            this.sizeOf = sizeOf;
            this.grid = grid;
        }

        void run(Positions before) {
            if (graph.getNodes().isEmpty() && graph.getBoxes().isEmpty() && graph.getStickyNotes().isEmpty()) return;
            findBoxParents();
            findNodeOwners();
            var noteFollows = new HashMap<CoreModelBox.Note, Object>();
            List<Item> top = new ArrayList<>();
            for (CoreModelBox.Note note : graph.getStickyNotes()) {
                Object anchor = findNoteAnchor(note);
                if (anchor != null) noteFollows.put(note, anchor);
                else top.add(new NoteItem(note));
            }
            top.addAll(itemsInside(null));
            if (top.isEmpty()) return;
            double left = Double.MAX_VALUE, topY = Double.MAX_VALUE;
            for (Item i : top) {
                left = Math.min(left, i.x);
                topY = Math.min(topY, i.y);
            }
            place(top, snapDown(left), snapDown(topY));
            for (var e : noteFollows.entrySet()) {
                double[] d = movedBy(before, e.getValue());
                e.getKey().setPos(e.getKey().posX + d[0], e.getKey().posY + d[1]);
            }
        }

        // ------------------------------------------------ who belongs where
        private static boolean isRigid(CoreModelBox box) { return box.boxKind == BoxKind.COMPOUND; }

        /** The smallest box around a point, or null. */
        private CoreModelBox smallestBoxAt(double px, double py) {
            CoreModelBox best = null;
            for (CoreModelBox b : graph.getBoxes()) { if (b.isPointInside(px, py) && (best == null || area(b) < area(best))) best = b; }
            return best;
        }

        private static double area(CoreModelBox box) { return box.width * box.height; }

        /** The smallest larger box around each box's centre is its parent. */
        private void findBoxParents() {
            for (CoreModelBox b : graph.getBoxes()) {
                double cx = b.posX + b.width / 2, cy = b.posY + b.height / 2;
                CoreModelBox best = null;
                for (CoreModelBox c : graph.getBoxes()) {
                    if (c == b || area(c) <= area(b) || !c.isPointInside(cx, cy)) continue;
                    if (best == null || area(c) < area(best)) best = c;
                }
                if (best != null) parentOf.put(b, best);
            }
            for (CoreModelBox b : graph.getBoxes()) {
                CoreModelBox outerRigid = null;
                for (CoreModelBox a = b; a != null; a = parentOf.get(a)) { if (isRigid(a)) outerRigid = a; }
                movesWith.put(b, or(outerRigid, b));
            }
        }

        /** Rigid boxes keep their own members. Anything else belongs to the smallest box around its centre. */
        private void findNodeOwners() {
            for (CoreModelBox b : graph.getBoxes()) {
                if (movesWith.get(b) != b || !isRigid(b)) continue;
                for (CoreModelNode n : b.getEnclosedNodes(graph)) ownerOf.put(n, b);
            }
            for (CoreModelNode n : graph.getNodes()) {
                if (ownerOf.containsKey(n)) continue;
                double[] s = sizeOf.apply(n);
                CoreModelBox best = smallestBoxAt(n.posX + s[0] / 2, n.posY + s[1] / 2);
                if (best != null) ownerOf.put(n, movesWith.get(best));
            }
        }

        /** A note goes with the nearest card within reach, otherwise with the box it sits in. */
        private Object findNoteAnchor(CoreModelBox.Note note) {
            CoreModelNode nearest = null;
            double bestGap = NOTE_REACH;
            for (CoreModelNode n : graph.getNodes()) {
                double[] s = sizeOf.apply(n);
                double gx = Math.max(0, Math.max(n.posX - (note.posX + note.width), note.posX - (n.posX + s[0])));
                double gy = Math.max(0, Math.max(n.posY - (note.posY + note.height), note.posY - (n.posY + s[1])));
                double gap = Math.hypot(gx, gy);
                if (gap <= bestGap) {
                    bestGap = gap;
                    nearest = n;
                }
            }
            return nearest != null ? nearest : smallestBoxAt(note.posX + note.width / 2, note.posY + note.height / 2);
        }

        private double[] movedBy(Positions before, Object anchor) {
            if (anchor instanceof CoreModelNode n) {
                double[] old = before.nodes.get(n.id);
                return new double[]{n.posX - old[0], n.posY - old[1]};
            }
            CoreModelBox b = (CoreModelBox) anchor;
            double[] old = before.boxes.get(b.id);
            return new double[]{b.posX - old[0], b.posY - old[1]};
        }

        /** The direct contents of a box, or of the page when {@code box} is null. Inner boxes are laid out first. */
        private List<Item> itemsInside(CoreModelBox box) {
            List<Item> items = new ArrayList<>();
            for (CoreModelNode n : graph.getNodes()) { if (ownerOf.get(n) == box) items.add(new NodeItem(n, sizeOf.apply(n))); }
            for (CoreModelBox b : graph.getBoxes()) {
                if (parentOf.get(b) != box || movesWith.get(b) != b) continue;
                items.add(isRigid(b) ? rigidItem(b) : boxItem(b));
            }
            return items;
        }

        private Item rigidItem(CoreModelBox box) {
            RigidBox item = new RigidBox(box);
            for (CoreModelBox b : graph.getBoxes()) { if (movesWith.get(b) == box) item.boxes.add(b); }
            for (var e : ownerOf.entrySet()) {
                if (e.getValue() != box) continue;
                item.nodes.add(e.getKey());
                item.nodeIds.add(e.getKey().id);
            }
            return item;
        }

        private Item boxItem(CoreModelBox box) {
            List<Item> children = itemsInside(box);
            if (children.isEmpty()) {
                RigidBox empty = new RigidBox(box);
                empty.boxes.add(box);
                return empty;
            }
            double pad = CoreModelBox.DEFAULT_PADDING;
            double[] size = place(children, box.posX + pad, box.posY + pad + CoreModelBox.HEADER_HEIGHT);
            box.setWidth(size[0] + pad * 2);
            box.setHeight(size[1] + pad * 2 + CoreModelBox.HEADER_HEIGHT);
            return new LayoutBox(box, children);
        }

        // ------------------------------------------------ placing
        /** Places items from (left, top) and returns the {width, height} they take. */
        private double[] place(List<Item> items, double left, double top) {
            var indexOfNode = new HashMap<String, Integer>();
            for (int i = 0; i < items.size(); i++) { for (String id : items.get(i).nodeIds) indexOfNode.put(id, i); }
            List<Set<Integer>> out = new ArrayList<>(), in = new ArrayList<>();
            for (int i = 0; i < items.size(); i++) {
                out.add(new LinkedHashSet<>());
                in.add(new LinkedHashSet<>());
            }
            var onRail = new HashSet<Integer>();
            for (CoreModelGraph.ConnectionEdge e : graph.getConnections()) {
                Integer a = indexOfNode.get(e.fromNodeId()), b = indexOfNode.get(e.toNodeId());
                if (a == null || b == null || a.equals(b)) continue;
                // Power wires run on their rail, so they don't pull a boiler into the line of machines.
                if (graph.isPowerWire(e)) {
                    onRail.addAll(List.of(a, b));
                    continue;
                }
                out.get(a).add(b);
                in.get(b).add(a);
            }
            var groups = new ArrayList<List<Integer>>();
            var loose = new ArrayList<Integer>();
            boolean[] seen = new boolean[items.size()];
            for (int i = 0; i < items.size(); i++) {
                if (seen[i]) continue;
                var group = new ArrayList<Integer>();
                var todo = new ArrayDeque<Integer>(List.of(i));
                seen[i] = true;
                while (!todo.isEmpty()) {
                    int v = todo.pop();
                    group.add(v);
                    for (int u : out.get(v)) if (!seen[u]) { seen[u] = true; todo.push(u); }
                    for (int u : in.get(v)) if (!seen[u]) { seen[u] = true; todo.push(u); }
                }
                if (group.size() == 1) loose.add(i);
                else groups.add(group);
            }
            groups.sort(Comparator.comparingDouble(g -> g.stream().mapToDouble(v -> items.get(v).y).min().orElse(0)));
            loose.sort(Comparator.comparingDouble((Integer v) -> items.get(v).y).thenComparingDouble(v -> items.get(v).x));
            double width = 0, y = 0;
            // Boilers and turbines wired by power alone go in a row on top, the rail under them.
            double makerX = 0, makerHeight = 0;
            for (int v : loose) {
                if (!onRail.contains(v)) continue;
                items.get(v).moveTo(left + makerX, top);
                makerX = snapUp(makerX + items.get(v).w + ROW_GAP);
                makerHeight = Math.max(makerHeight, items.get(v).h);
            }
            loose.removeIf(onRail::contains);
            if (makerX > 0) {
                width = makerX - ROW_GAP;
                y = snapUp(makerHeight + GROUP_GAP);
            }
            for (var group : groups) {
                double[] size = placeGroup(items, group, out, in, left, top + y);
                width = Math.max(width, size[0]);
                y = snapUp(y + size[1] + GROUP_GAP);
            }
            double rowWidth = Math.max(LOOSE_ROW_WIDTH, width);
            double x = 0, rowHeight = 0;
            for (int v : loose) {
                Item item = items.get(v);
                if (x > 0 && x + item.w > rowWidth) {
                    y = snapUp(y + rowHeight + ROW_GAP);
                    x = 0;
                    rowHeight = 0;
                }
                item.moveTo(left + x, top + y);
                x = snapUp(x + item.w + ROW_GAP);
                rowHeight = Math.max(rowHeight, item.h);
                width = Math.max(width, x - ROW_GAP);
            }
            double height = loose.isEmpty() ? Math.max(0, y - GROUP_GAP) : y + rowHeight;
            return new double[]{width, height};
        }

        /** Lays one wired group out in columns. Returns its {width, height}. */
        private double[] placeGroup(List<Item> items, List<Integer> group, List<Set<Integer>> out, List<Set<Integer>> in, double left, double top) {
            var members = new HashSet<Integer>(group);
            // Wires that close a loop are ignored for the columns. Start from what nothing feeds, then from the left.
            var byX = new ArrayList<Integer>(group);
            byX.sort(Comparator.comparing((Integer v) -> !in.get(v).isEmpty()).thenComparingDouble(v -> items.get(v).x));
            var forward = new HashMap<Integer, Set<Integer>>();
            var state = new HashMap<Integer, Integer>();
            var finished = new ArrayList<Integer>();
            for (int start : byX) {
                if (state.containsKey(start)) continue;
                var stack = new ArrayDeque<int[]>();
                stack.push(new int[]{start, 0});
                state.put(start, 1);
                while (!stack.isEmpty()) {
                    int[] top2 = stack.peek();
                    var next = new ArrayList<Integer>(out.get(top2[0]));
                    if (top2[1] < next.size()) {
                        int u = next.get(top2[1]++);
                        if (!members.contains(u)) continue;
                        Integer s = state.get(u);
                        if (s == null) {
                            forward.computeIfAbsent(top2[0], k -> new HashSet<>()).add(u);
                            state.put(u, 1);
                            stack.push(new int[]{u, 0});
                        }
                        else if (s == 2) { forward.computeIfAbsent(top2[0], k -> new HashSet<>()).add(u); }
                    } else {
                        state.put(top2[0], 2);
                        finished.add(top2[0]);
                        stack.pop();
                    }
                }
            }
            Collections.reverse(finished); // a topological order of the loop-free wires
            var backward = new HashMap<Integer, Set<Integer>>();
            forward.forEach((a, bs) -> bs.forEach(b -> backward.computeIfAbsent(b, k -> new HashSet<>()).add(a)));
            var column = new HashMap<Integer, Integer>();
            for (int v : finished) {
                int c = 0;
                for (int p : backward.getOrDefault(v, Set.of())) c = Math.max(c, column.get(p) + 1);
                column.put(v, c);
            }
            // Pull starting machines up next to what they feed.
            for (int i = finished.size() - 1; i >= 0; i--) {
                int v = finished.get(i);
                if (backward.containsKey(v)) continue;
                int c = Integer.MAX_VALUE;
                for (int s : forward.getOrDefault(v, Set.of())) c = Math.min(c, column.get(s) - 1);
                if (c != Integer.MAX_VALUE) column.put(v, Math.max(0, c));
            }
            int last = column.values().stream().mapToInt(Integer::intValue).max().orElse(0);
            var columns = new ArrayList<List<Integer>>();
            for (int c = 0; c <= last; c++) columns.add(new ArrayList<>());
            for (int v : group) columns.get(column.get(v)).add(v);
            for (var col : columns) col.sort(Comparator.comparingDouble(v -> items.get(v).y + items.get(v).h / 2));
            orderColumns(columns, column, out, in);
            double[] colX = new double[columns.size()];
            double x = 0;
            for (int c = 0; c < columns.size(); c++) {
                colX[c] = x;
                double widest = columns.get(c).stream().mapToDouble(v -> items.get(v).w).max().orElse(0);
                x = snapUp(x + widest + COLUMN_GAP);
            }
            // Cards line up by their top edge, so the first slots of a chain sit on one straight line.
            var topOf = new HashMap<Integer, Double>();
            for (int c = 0; c < columns.size(); c++) { stackColumn(items, columns.get(c), topOf, v -> neighbourTop(v, in.get(v), out.get(v), column, column.get(v), Toggle.ON, topOf)); }
            for (int c = columns.size() - 2; c >= 0; c--) {
                final int col = c;
                stackColumn(items, columns.get(c), topOf, v -> {
                    boolean fed = in.get(v).stream().anyMatch(p -> column.containsKey(p) && column.get(p) < col);
                    return fed ? topOf.get(v) : neighbourTop(v, in.get(v), out.get(v), column, col, Toggle.OFF, topOf);
                });
            }
            double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            for (int v : group) {
                double y = topOf.get(v);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y + items.get(v).h);
            }
            double width = 0;
            for (int v : group) {
                Item item = items.get(v);
                item.moveTo(left + colX[column.get(v)], top + (topOf.get(v) - minY));
                width = Math.max(width, colX[column.get(v)] + item.w);
            }
            return new double[]{width, maxY - minY};
        }

        /** Average-position sweeps that reorder each column to cut crossings. */
        private void orderColumns(List<List<Integer>> columns, Map<Integer, Integer> column, List<Set<Integer>> out, List<Set<Integer>> in) {
            for (int sweep = 0; sweep < SWEEPS; sweep++) {
                boolean down = sweep % 2 == 0;
                var rank = new HashMap<Integer, Double>();
                for (var col : columns) { for (int i = 0; i < col.size(); i++) rank.put(col.get(i), (i + 0.5) / col.size()); }
                int from = down ? 1 : columns.size() - 2, to = down ? columns.size() : -1, step = down ? 1 : -1;
                for (int c = from; c != to; c += step) {
                    final int here = c;
                    var key = new HashMap<Integer, Double>();
                    for (int v : columns.get(c)) {
                        double sum = 0;
                        int count = 0;
                        for (var side : List.of(in.get(v), out.get(v))) {
                            for (int u : side) {
                                Integer uc = column.get(u);
                                if (uc == null || (down ? uc >= here : uc <= here)) continue;
                                sum += rank.get(u);
                                count++;
                            }
                        }
                        key.put(v, count > 0 ? sum / count : rank.get(v));
                    }
                    columns.get(c).sort(Comparator.comparingDouble(key::get));
                    for (int i = 0; i < columns.get(c).size(); i++) rank.put(columns.get(c).get(i), (i + 0.5) / columns.get(c).size());
                }
            }
        }

        /** Where a card would like its top edge: level with the cards it is wired to on one side. Null if none are placed. */
        private Double neighbourTop(int v, Set<Integer> ins, Set<Integer> outs, Map<Integer, Integer> column, int col, Toggle earlier, Map<Integer, Double> topOf) {
            double sum = 0;
            int count = 0;
            for (var side : List.of(ins, outs)) {
                for (int u : side) {
                    Integer uc = column.get(u);
                    if (uc == null || !topOf.containsKey(u) || (earlier == Toggle.ON ? uc >= col : uc <= col)) continue;
                    sum += topOf.get(u);
                    count++;
                }
            }
            return count > 0 ? sum / count : null;
        }

        /** Stacks a column top to bottom in its order, each card as close to where it wants to be as the one above allows. */
        private void stackColumn(List<Item> items, List<Integer> col, Map<Integer, Double> topOf, Function<Integer, Double> wantedTop) {
            double floor = -Double.MAX_VALUE;
            for (int v : col) {
                Double wanted = wantedTop.apply(v);
                double y = wanted != null ? wanted : (floor == -Double.MAX_VALUE ? 0 : floor);
                if (floor != -Double.MAX_VALUE) y = Math.max(y, floor);
                y = snapUp(y);
                topOf.put(v, y);
                floor = y + items.get(v).h + ROW_GAP;
            }
        }

        private double snapUp(double v) { return grid > 0 ? Math.ceil(v / grid - 1e-9) * grid : v; }
        private double snapDown(double v) { return grid > 0 ? Math.floor(v / grid + 1e-9) * grid : v; }
    }

    /**
     * Finds a way round the cards for a wire whose plain shape runs through one: A* on a 10-unit grid from just outside one slot to just outside the other,
     * leaving and entering sideways. Cards, grown by MARGIN, are walls. A step costs its length, a turn costs more (in Circuit a 45 degree turn costs less than
     * a right angle), and a cell another output's wire runs through costs extra, so wires spread out. Pure, so it is tested without the game. Make one per
     * rebuild of the board's wires: it caps how much searching one frame does.
     */
    public static final class Router {
        static final int CELL = 10, PAD = 12, MAX_CELLS = 40_000, MAX_STEPS = 20_000;
        static final float MARGIN = 5, TURN_45 = 1.5f, TURN_90 = 4, TAKEN = 3, DIAGONAL = 1.4142f, RADIUS = 14;
        /** Headings: east, then clockwise in 45 degree steps (y grows down). Right Angles and Curved use the even ones. */
        private static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1}, DY = {0, 1, 1, 1, 0, -1, -1, -1};
        private final CoreModelTypes.WireStyle style;
        /** Search steps left for this frame. */
        private int steps = 4 * MAX_STEPS;
        public Router(CoreModelTypes.WireStyle style) { this.style = style; }
        /** Whether this frame's searching is used up: later wires keep their plain shape until the next frame. */
        public boolean tired() { return steps < MAX_STEPS; }
        private static int cell(float v) { return (int) Math.floor(v / CELL); }
        private static long key(int cx, int cy) { return ((long) cx << 32) | (cy & 0xFFFFFFFFL); }

        /** The cards (x, y, w, h) near a wire between these two points: the ones a search between them can meet. */
        public static List<float[]> near(float x1, float y1, float x2, float y2, List<float[]> cards) {
            float pad = PAD * CELL;
            return cards.stream().filter(r -> r[0] < Math.max(x1, x2) + pad && r[0] + r[2] > Math.min(x1, x2) - pad && r[1] < Math.max(y1, y2) + pad && r[1] + r[3] > Math.min(y1, y2) - pad).toList();
        }

        /** Whether the first n points of the path (x, y pairs) run through the inside of any of the cards. Slots on a card's edge do not count. */
        public static boolean hits(float[] p, int n, List<float[]> cards) {
            for (float[] r : cards) {
                for (int k = 1; k < n; k++) { if (crosses(p[2 * k - 2], p[2 * k - 1], p[2 * k], p[2 * k + 1], r[0] + 1, r[1] + 1, r[0] + r[2] - 1, r[1] + r[3] - 1)) return true; }
            }
            return false;
        }

        /** Whether the piece a-b runs through the box (x0, y0)-(x1, y1), by clipping it to the box. */
        private static boolean crosses(float ax, float ay, float bx, float by, float x0, float y0, float x1, float y1) {
            float t0 = 0, t1 = 1;
            float[] dir = {ax - bx, bx - ax, ay - by, by - ay}, room = {ax - x0, x1 - ax, ay - y0, y1 - ay};
            for (int i = 0; i < 4; i++) {
                if (dir[i] == 0) {
                    if (room[i] < 0) return false;
                    continue;
                }
                float t = room[i] / dir[i];
                if (dir[i] < 0) { t0 = Math.max(t0, t); }
                else { t1 = Math.min(t1, t); }
                if (t0 > t1) return false;
            }
            return true;
        }

        /** Notes the cells the path runs through as taken by its output, where no other output has them yet. */
        public static void mark(float[] p, String source, Map<Long, String> taken) {
            for (int k = 1; k < p.length / 2; k++) {
                float dx = p[2 * k] - p[2 * k - 2], dy = p[2 * k + 1] - p[2 * k - 1], len = (float) Math.hypot(dx, dy);
                for (float t = 0; t < len; t += CELL / 2f) taken.putIfAbsent(key(cell(p[2 * k - 2] + dx * t / len), cell(p[2 * k - 1] + dy * t / len)), source);
            }
        }

        /**
         * The corner points (x, y pairs) from the slot at (x1, y1) facing d1 (1 right, -1 left) to the slot at (x2, y2) facing d2, running straight out of
         * each slot for stub first, round the cards (x, y, w, h) from near, and off cells another output has in taken. Null when there is no way within the caps.
         */
        public float[] route(float x1, float y1, float d1, float x2, float y2, float d2, float stub, List<float[]> cards, Map<Long, String> taken, String source) {
            int sx = cell(x1 + stub * d1), sy = cell(y1), ex = cell(x2 + stub * d2), ey = cell(y2);
            int ox = Math.min(sx, ex) - PAD, oy = Math.min(sy, ey) - PAD, mx = Math.max(sx, ex) + PAD, my = Math.max(sy, ey) + PAD;
            for (float[] r : cards) {
                ox = Math.min(ox, cell(r[0]) - 2);
                oy = Math.min(oy, cell(r[1]) - 2);
                mx = Math.max(mx, cell(r[0] + r[2]) + 2);
                my = Math.max(my, cell(r[1] + r[3]) + 2);
            }
            int w = mx - ox + 1, h = my - oy + 1;
            if (w * h > MAX_CELLS) return null;
            // Per cell: 0 free, 1 another output's wire runs there, 2 inside a card.
            byte[] kind = new byte[w * h];
            for (int j = 0; j < h; j++) {
                for (int i = 0; i < w; i++) { if (!source.equals(or(taken.get(key(ox + i, oy + j)), source))) kind[j * w + i] = 1; }
            }
            for (float[] r : cards) {
                int i0 = (int) Math.ceil((r[0] - MARGIN) / CELL - 0.5f) - ox, i1 = (int) Math.floor((r[0] + r[2] + MARGIN) / CELL - 0.5f) - ox;
                int j0 = (int) Math.ceil((r[1] - MARGIN) / CELL - 0.5f) - oy, j1 = (int) Math.floor((r[1] + r[3] + MARGIN) / CELL - 0.5f) - oy;
                for (int j = Math.max(0, j0); j <= Math.min(h - 1, j1); j++) { for (int i = Math.max(0, i0); i <= Math.min(w - 1, i1); i++) kind[j * w + i] = 2; }
            }
            int start = (sy - oy) * w + sx - ox, goal = (ey - oy) * w + ex - ox, first = start * 8 + (d1 > 0 ? 0 : 4), last = d2 > 0 ? 4 : 0;
            kind[start] = kind[goal] = 0;
            // Per cell and heading: the cheapest cost found, the state it came from, and whether it is done. Queued as cost estimate bits, then state.
            float[] g = new float[w * h * 8];
            int[] from = new int[w * h * 8];
            byte[] done = new byte[w * h * 8];
            Arrays.fill(g, Float.MAX_VALUE);
            g[first] = 0;
            var open = new PriorityQueue<Long>();
            open.add((long) first);
            for (int left = MAX_STEPS; !open.isEmpty() && left > 0; left--, steps--) {
                int s = (int) (long) open.poll(), c = s / 8, hd = s % 8, cx = c % w, cy = c / w;
                if (c == goal && hd == last) {
                    var cells = new ArrayList<Integer>();
                    for (int t = s; t != first; t = from[t]) cells.add(t / 8);
                    cells.add(start);
                    Collections.reverse(cells);
                    float[] p = new float[2 * cells.size() + 4];
                    p[0] = x1;
                    p[1] = y1;
                    for (int k = 0; k < cells.size(); k++) {
                        p[2 * k + 2] = (cells.get(k) % w + ox + 0.5f) * CELL;
                        p[2 * k + 3] = (cells.get(k) / w + oy + 0.5f) * CELL;
                    }
                    p[p.length - 2] = x2;
                    p[p.length - 1] = y2;
                    return straighten(p, y1, y2);
                }
                if (done[s] == 1) continue;
                done[s] = 1;
                for (int nh = 0; nh < 8; nh += style == CoreModelTypes.WireStyle.CIRCUIT ? 1 : 2) {
                    int turn = Math.min(Math.abs(nh - hd), 8 - Math.abs(nh - hd)), nx = cx + DX[nh], ny = cy + DY[nh];
                    // No sharp turns, no cards, and no slant across a card's corner.
                    if (turn > 2 || nx < 0 || ny < 0 || nx >= w || ny >= h || kind[ny * w + nx] == 2 || nh % 2 == 1 && (kind[cy * w + nx] == 2 || kind[ny * w + cx] == 2)) continue;
                    int n = (ny * w + nx) * 8 + nh, dx = Math.abs(nx + ox - ex), dy = Math.abs(ny + oy - ey);
                    float cost = g[s] + (nh % 2 == 1 ? DIAGONAL : 1) + (kind[ny * w + nx] == 1 ? TAKEN : 0) + (turn == 1 ? TURN_45 : turn == 2 ? TURN_90 : 0);
                    if (cost >= g[n]) continue;
                    g[n] = cost;
                    from[n] = s;
                    float estimate = cost + (style == CoreModelTypes.WireStyle.CIRCUIT ? Math.max(dx, dy) + (DIAGONAL - 1) * Math.min(dx, dy) : dx + dy);
                    open.add(((long) Float.floatToIntBits(estimate) << 32) | n);
                }
            }
            return null;
        }

        /**
         * Puts the first and last straight runs of a path through cell middles on the slots' own heights, keeping slants at 45 degrees, and keeps only the corners.
         * Null when the whole path is one run, which only a jog at the slot could fit.
         */
        private static float[] straighten(float[] p, float y1, float y2) {
            int n = p.length / 2, a = 1, b = n - 2;
            while (a < n - 1 && p[2 * a + 1] == p[3]) a++;
            while (b > 0 && p[2 * b + 1] == p[2 * n - 3]) b--;
            if (a == n - 1) return null;
            for (int k = 1; k < a; k++) p[2 * k + 1] = y1;
            for (int k = b + 1; k < n - 1; k++) p[2 * k + 1] = y2;
            if (p[2 * a] != p[2 * a - 2]) { p[2 * a - 2] = p[2 * a] - Math.signum(p[2 * a] - p[2 * a - 2]) * Math.abs(p[2 * a + 1] - y1); }
            if (p[2 * b + 2] != p[2 * b]) { p[2 * b + 2] = p[2 * b] + Math.signum(p[2 * b + 2] - p[2 * b]) * Math.abs(p[2 * b + 1] - y2); }
            float[] q = new float[p.length];
            int m = 0;
            for (int k = 0; k < n; k++) {
                float x = p[2 * k], y = p[2 * k + 1];
                if (m > 0 && Math.abs(x - q[2 * m - 2]) < 0.01f && Math.abs(y - q[2 * m - 1]) < 0.01f) continue;
                // A point in line with the two before it replaces the middle one.
                if (m > 1 && Math.abs((q[2 * m - 2] - q[2 * m - 4]) * (y - q[2 * m - 1]) - (q[2 * m - 1] - q[2 * m - 3]) * (x - q[2 * m - 2])) < 0.5f) m--;
                q[2 * m] = x;
                q[2 * m + 1] = y;
                m++;
            }
            return Arrays.copyOf(q, 2 * m);
        }

        /** Rounds each corner of the path into a short curve, for the Curved style. */
        public static float[] smooth(float[] p) {
            int n = p.length / 2, m = 1;
            float[] q = new float[12 * n - 20];
            q[0] = p[0];
            q[1] = p[1];
            for (int k = 1; k < n - 1; k++) {
                float cx = p[2 * k], cy = p[2 * k + 1], la = (float) Math.hypot(p[2 * k - 2] - cx, p[2 * k - 1] - cy), lb = (float) Math.hypot(p[2 * k + 2] - cx, p[2 * k + 3] - cy), r = Math.min(RADIUS, Math.min(la, lb) / 2);
                float ax = cx + (p[2 * k - 2] - cx) / la * r, ay = cy + (p[2 * k - 1] - cy) / la * r, bx = cx + (p[2 * k + 2] - cx) / lb * r, by = cy + (p[2 * k + 3] - cy) / lb * r;
                for (int i = 0; i <= 5; i++) {
                    float t = i / 5f, u = 1 - t;
                    q[2 * m] = u * u * ax + 2 * u * t * cx + t * t * bx;
                    q[2 * m + 1] = u * u * ay + 2 * u * t * cy + t * t * by;
                    m++;
                }
            }
            q[2 * m] = p[2 * n - 2];
            q[2 * m + 1] = p[2 * n - 1];
            return q;
        }
    }
}
