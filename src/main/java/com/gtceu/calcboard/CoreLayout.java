package com.gtceu.calcboard;

import java.util.*;
import java.util.function.Function;

/**
 * Arrange: lays a page out left to right along its wires.
 * <p>
 * Machines in a normal box are arranged inside it and the box is resized around them. Shared, folded and compound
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
        new Arranger(graph, sizeOf, grid).run();
        return new CoreHistoryCommands.ArrangeBoard(before, Positions.capture(graph));
    }

    /** Where every node, note and box sits, and how big each box is. */
    public static final class Positions {
        private final Map<String, double[]> nodes = new HashMap<>();
        private final Map<String, double[]> notes = new HashMap<>();
        private final Map<String, double[]> boxes = new HashMap<>();

        public static Positions capture(CoreModelGraph graph) {
            Positions p = new Positions();
            for (CoreModelNode n : graph.getNodes()) p.nodes.put(n.getId(), new double[]{n.getPosX(), n.getPosY()});
            for (CoreModelBox.Note n : graph.getStickyNotes()) p.notes.put(n.getId(), new double[]{n.getPosX(), n.getPosY()});
            for (CoreModelBox b : graph.getFrames()) p.boxes.put(b.getId(), new double[]{b.getPosX(), b.getPosY(), b.getWidth(), b.getHeight()});
            return p;
        }

        public void restore(CoreModelGraph graph) {
            for (CoreModelNode n : graph.getNodes()) {
                double[] v = nodes.get(n.getId());
                if (v != null) n.setPos(v[0], v[1]);
            }
            for (CoreModelBox.Note n : graph.getStickyNotes()) {
                double[] v = notes.get(n.getId());
                if (v != null) n.setPos(v[0], v[1]);
            }
            for (CoreModelBox b : graph.getFrames()) {
                double[] v = boxes.get(b.getId());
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

        abstract void shift(double dx, double dy);

        final void moveTo(double nx, double ny) {
            double dx = nx - x, dy = ny - y;
            shift(dx, dy);
            x = nx;
            y = ny;
        }

        boolean isInputPin() { return false; }

        boolean isOutputPin() { return false; }
    }

    private static final class NodeItem extends Item {
        final CoreModelNode node;

        NodeItem(CoreModelNode node, double[] size) {
            this.node = node;
            x = node.getPosX();
            y = node.getPosY();
            w = size[0];
            h = size[1];
            nodeIds.add(node.getId());
        }

        @Override void shift(double dx, double dy) { node.setPos(node.getPosX() + dx, node.getPosY() + dy); }

        @Override boolean isInputPin() { return node.isBoundaryPin() && node.getInputs().isEmpty(); }

        @Override boolean isOutputPin() { return node.isBoundaryPin() && node.getOutputs().isEmpty(); }
    }

    private static final class NoteItem extends Item {
        final CoreModelBox.Note note;

        NoteItem(CoreModelBox.Note note) {
            this.note = note;
            x = note.getPosX();
            y = note.getPosY();
            w = note.getWidth();
            h = note.getHeight();
        }

        @Override void shift(double dx, double dy) { note.setPos(note.getPosX() + dx, note.getPosY() + dy); }
    }

    /** A box that moves with everything in it: shared, folded and compound boxes, and empty ones. */
    private static final class RigidBox extends Item {
        final List<CoreModelBox> boxes = new ArrayList<>();
        final List<CoreModelNode> nodes = new ArrayList<>();

        RigidBox(CoreModelBox box) {
            x = box.getPosX();
            y = box.getPosY();
            w = box.getWidth();
            h = box.getHeight();
        }

        @Override void shift(double dx, double dy) {
            for (CoreModelBox b : boxes) b.setPos(b.getPosX() + dx, b.getPosY() + dy);
            for (CoreModelNode n : nodes) n.setPos(n.getPosX() + dx, n.getPosY() + dy);
        }
    }

    /** A normal box: what is inside gets arranged, then the box is fitted around it. */
    private static final class LayoutBox extends Item {
        final CoreModelBox box;
        final List<Item> children;

        LayoutBox(CoreModelBox box, List<Item> children) {
            this.box = box;
            this.children = children;
            for (Item c : children) nodeIds.addAll(c.nodeIds);
        }

        @Override void shift(double dx, double dy) {
            box.setPos(box.getPosX() + dx, box.getPosY() + dy);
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

        void run() {
            if (graph.getNodes().isEmpty() && graph.getFrames().isEmpty() && graph.getStickyNotes().isEmpty()) return;
            findBoxParents();
            findNodeOwners();

            Positions before = Positions.capture(graph);
            Map<CoreModelBox.Note, Object> noteFollows = new HashMap<>();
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

            for (Map.Entry<CoreModelBox.Note, Object> e : noteFollows.entrySet()) {
                double[] d = movedBy(before, e.getValue());
                e.getKey().setPos(e.getKey().getPosX() + d[0], e.getKey().getPosY() + d[1]);
            }
        }

        // ------------------------------------------------ who belongs where

        private static boolean isRigid(CoreModelBox box) {
            return box.isSharedMachineFrame() || box.isFolded() || box.isCompoundFrame()
                    || box.getViewMode() == CoreModelTypes.PoolView.EMBEDDED_PANEL;
        }

        private static boolean containsPoint(CoreModelBox box, double px, double py) {
            return box.isPointInside(px, py);
        }

        private static double area(CoreModelBox box) {
            return box.getWidth() * box.getHeight();
        }

        /** The smallest larger box around each box's centre is its parent. */
        private void findBoxParents() {
            for (CoreModelBox b : graph.getFrames()) {
                double cx = b.getPosX() + b.getWidth() / 2, cy = b.getPosY() + b.getHeight() / 2;
                CoreModelBox best = null;
                for (CoreModelBox c : graph.getFrames()) {
                    if (c == b || area(c) <= area(b) || !containsPoint(c, cx, cy)) continue;
                    if (best == null || area(c) < area(best)) best = c;
                }
                if (best != null) parentOf.put(b, best);
            }
            for (CoreModelBox b : graph.getFrames()) {
                CoreModelBox outerRigid = null;
                for (CoreModelBox a = b; a != null; a = parentOf.get(a)) {
                    if (isRigid(a)) outerRigid = a;
                }
                movesWith.put(b, outerRigid != null ? outerRigid : b);
            }
        }

        /** Rigid boxes keep their own members. Anything else belongs to the smallest box around its centre. */
        private void findNodeOwners() {
            for (CoreModelBox b : graph.getFrames()) {
                if (movesWith.get(b) != b || !isRigid(b)) continue;
                for (CoreModelNode n : b.getEnclosedNodes(graph)) ownerOf.put(n, b);
            }
            for (CoreModelNode n : graph.getNodes()) {
                if (ownerOf.containsKey(n)) continue;
                double[] s = sizeOf.apply(n);
                double cx = n.getPosX() + s[0] / 2, cy = n.getPosY() + s[1] / 2;
                CoreModelBox best = null;
                for (CoreModelBox b : graph.getFrames()) {
                    if (!containsPoint(b, cx, cy)) continue;
                    if (best == null || area(b) < area(best)) best = b;
                }
                if (best != null) ownerOf.put(n, movesWith.get(best));
            }
        }

        /** A note goes with the nearest card within reach, otherwise with the box it sits in. */
        private Object findNoteAnchor(CoreModelBox.Note note) {
            CoreModelNode nearest = null;
            double bestGap = NOTE_REACH;
            for (CoreModelNode n : graph.getNodes()) {
                double[] s = sizeOf.apply(n);
                double gx = Math.max(0, Math.max(n.getPosX() - (note.getPosX() + note.getWidth()), note.getPosX() - (n.getPosX() + s[0])));
                double gy = Math.max(0, Math.max(n.getPosY() - (note.getPosY() + note.getHeight()), note.getPosY() - (n.getPosY() + s[1])));
                double gap = Math.hypot(gx, gy);
                if (gap <= bestGap) {
                    bestGap = gap;
                    nearest = n;
                }
            }
            if (nearest != null) return nearest;
            double cx = note.getPosX() + note.getWidth() / 2, cy = note.getPosY() + note.getHeight() / 2;
            CoreModelBox best = null;
            for (CoreModelBox b : graph.getFrames()) {
                if (containsPoint(b, cx, cy) && (best == null || area(b) < area(best))) best = b;
            }
            return best;
        }

        private double[] movedBy(Positions before, Object anchor) {
            if (anchor instanceof CoreModelNode n) {
                double[] old = before.nodes.get(n.getId());
                return new double[]{n.getPosX() - old[0], n.getPosY() - old[1]};
            }
            CoreModelBox b = (CoreModelBox) anchor;
            double[] old = before.boxes.get(b.getId());
            return new double[]{b.getPosX() - old[0], b.getPosY() - old[1]};
        }

        /** The direct contents of a box, or of the page when {@code box} is null. Inner boxes are laid out first. */
        private List<Item> itemsInside(CoreModelBox box) {
            List<Item> items = new ArrayList<>();
            for (CoreModelNode n : graph.getNodes()) {
                if (ownerOf.get(n) == box) items.add(new NodeItem(n, sizeOf.apply(n)));
            }
            for (CoreModelBox b : graph.getFrames()) {
                if (parentOf.get(b) != box || movesWith.get(b) != b) continue;
                items.add(isRigid(b) ? rigidItem(b) : boxItem(b));
            }
            return items;
        }

        private Item rigidItem(CoreModelBox box) {
            RigidBox item = new RigidBox(box);
            for (CoreModelBox b : graph.getFrames()) {
                if (movesWith.get(b) == box) item.boxes.add(b);
            }
            for (Map.Entry<CoreModelNode, CoreModelBox> e : ownerOf.entrySet()) {
                if (e.getValue() == box) {
                    item.nodes.add(e.getKey());
                    item.nodeIds.add(e.getKey().getId());
                }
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
            double[] size = place(children, box.getPosX() + pad, box.getPosY() + pad + CoreModelBox.HEADER_HEIGHT);
            box.setWidth(size[0] + pad * 2);
            box.setHeight(size[1] + pad * 2 + CoreModelBox.HEADER_HEIGHT);
            LayoutBox item = new LayoutBox(box, children);
            item.x = box.getPosX();
            item.y = box.getPosY();
            item.w = box.getWidth();
            item.h = box.getHeight();
            return item;
        }

        // ------------------------------------------------ placing

        /** Places items from (left, top) and returns the {width, height} they take. */
        private double[] place(List<Item> items, double left, double top) {
            Map<String, Integer> indexOfNode = new HashMap<>();
            for (int i = 0; i < items.size(); i++) {
                for (String id : items.get(i).nodeIds) indexOfNode.put(id, i);
            }
            List<Set<Integer>> out = new ArrayList<>(), in = new ArrayList<>();
            for (int i = 0; i < items.size(); i++) {
                out.add(new LinkedHashSet<>());
                in.add(new LinkedHashSet<>());
            }
            for (CoreModelGraph.ConnectionEdge e : graph.getConnections()) {
                Integer a = indexOfNode.get(e.fromNodeId()), b = indexOfNode.get(e.toNodeId());
                if (a == null || b == null || a.equals(b)) continue;
                out.get(a).add(b);
                in.get(b).add(a);
            }

            List<List<Integer>> groups = new ArrayList<>();
            List<Integer> loose = new ArrayList<>();
            boolean[] seen = new boolean[items.size()];
            for (int i = 0; i < items.size(); i++) {
                if (seen[i]) continue;
                List<Integer> group = new ArrayList<>();
                Deque<Integer> todo = new ArrayDeque<>(List.of(i));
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
            for (List<Integer> group : groups) {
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
            Set<Integer> members = new HashSet<>(group);
            // Wires that close a loop are ignored for the columns. Start from what nothing feeds, then from the left.
            List<Integer> byX = new ArrayList<>(group);
            byX.sort(Comparator.comparing((Integer v) -> !in.get(v).isEmpty()).thenComparingDouble(v -> items.get(v).x));
            Map<Integer, Set<Integer>> forward = new HashMap<>();
            Map<Integer, Integer> state = new HashMap<>();
            List<Integer> finished = new ArrayList<>();
            for (int start : byX) {
                if (state.containsKey(start)) continue;
                Deque<int[]> stack = new ArrayDeque<>();
                stack.push(new int[]{start, 0});
                state.put(start, 1);
                while (!stack.isEmpty()) {
                    int[] top2 = stack.peek();
                    List<Integer> next = new ArrayList<>(out.get(top2[0]));
                    if (top2[1] < next.size()) {
                        int u = next.get(top2[1]++);
                        if (!members.contains(u)) continue;
                        Integer s = state.get(u);
                        if (s == null) {
                            forward.computeIfAbsent(top2[0], k -> new HashSet<>()).add(u);
                            state.put(u, 1);
                            stack.push(new int[]{u, 0});
                        } else if (s == 2) {
                            forward.computeIfAbsent(top2[0], k -> new HashSet<>()).add(u);
                        }
                    } else {
                        state.put(top2[0], 2);
                        finished.add(top2[0]);
                        stack.pop();
                    }
                }
            }
            Collections.reverse(finished); // a topological order of the loop-free wires
            Map<Integer, Set<Integer>> backward = new HashMap<>();
            forward.forEach((a, bs) -> bs.forEach(b -> backward.computeIfAbsent(b, k -> new HashSet<>()).add(a)));

            Map<Integer, Integer> column = new HashMap<>();
            for (int v : finished) {
                int c = 0;
                for (int p : backward.getOrDefault(v, Set.of())) c = Math.max(c, column.get(p) + 1);
                column.put(v, c);
            }
            // Pull starting machines up next to what they feed.
            for (int i = finished.size() - 1; i >= 0; i--) {
                int v = finished.get(i);
                if (backward.containsKey(v) || items.get(v).isInputPin()) continue;
                int c = Integer.MAX_VALUE;
                for (int s : forward.getOrDefault(v, Set.of())) c = Math.min(c, column.get(s) - 1);
                if (c != Integer.MAX_VALUE) column.put(v, Math.max(0, c));
            }
            int last = column.values().stream().mapToInt(Integer::intValue).max().orElse(0);
            for (int v : group) {
                if (items.get(v).isInputPin()) column.put(v, 0);
                else if (items.get(v).isOutputPin()) column.put(v, last);
            }

            List<List<Integer>> columns = new ArrayList<>();
            for (int c = 0; c <= last; c++) columns.add(new ArrayList<>());
            for (int v : group) columns.get(column.get(v)).add(v);
            for (List<Integer> col : columns) col.sort(Comparator.comparingDouble(v -> items.get(v).y + items.get(v).h / 2));
            orderColumns(columns, column, out, in);

            double[] colX = new double[columns.size()];
            double x = 0;
            for (int c = 0; c < columns.size(); c++) {
                colX[c] = x;
                double widest = columns.get(c).stream().mapToDouble(v -> items.get(v).w).max().orElse(0);
                x = snapUp(x + widest + COLUMN_GAP);
            }

            Map<Integer, Double> centre = new HashMap<>();
            for (int c = 0; c < columns.size(); c++) {
                stackColumn(items, columns.get(c), centre, v -> neighbourCentre(v, in.get(v), out.get(v), column, column.get(v), true, centre, items));
            }
            for (int c = columns.size() - 2; c >= 0; c--) {
                final int col = c;
                stackColumn(items, columns.get(c), centre, v -> {
                    boolean fed = in.get(v).stream().anyMatch(p -> column.containsKey(p) && column.get(p) < col);
                    return fed ? (Double) (centre.get(v) - items.get(v).h / 2) : neighbourCentre(v, in.get(v), out.get(v), column, col, false, centre, items);
                });
            }

            double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            for (int v : group) {
                double y = centre.get(v) - items.get(v).h / 2;
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y + items.get(v).h);
            }
            double width = 0;
            for (int v : group) {
                Item item = items.get(v);
                item.moveTo(left + colX[column.get(v)], top + (centre.get(v) - item.h / 2 - minY));
                width = Math.max(width, colX[column.get(v)] + item.w);
            }
            return new double[]{width, maxY - minY};
        }

        /** Average-position sweeps that reorder each column to cut crossings. */
        private void orderColumns(List<List<Integer>> columns, Map<Integer, Integer> column, List<Set<Integer>> out, List<Set<Integer>> in) {
            for (int sweep = 0; sweep < SWEEPS; sweep++) {
                boolean down = sweep % 2 == 0;
                Map<Integer, Double> rank = new HashMap<>();
                for (List<Integer> col : columns) {
                    for (int i = 0; i < col.size(); i++) rank.put(col.get(i), (i + 0.5) / col.size());
                }
                int from = down ? 1 : columns.size() - 2, to = down ? columns.size() : -1, step = down ? 1 : -1;
                for (int c = from; c != to; c += step) {
                    final int here = c;
                    Map<Integer, Double> key = new HashMap<>();
                    for (int v : columns.get(c)) {
                        double sum = 0;
                        int count = 0;
                        for (Set<Integer> side : List.of(in.get(v), out.get(v))) {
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
        private Double neighbourCentre(int v, Set<Integer> ins, Set<Integer> outs, Map<Integer, Integer> column, int col, boolean earlier,
                                       Map<Integer, Double> centre, List<Item> items) {
            double sum = 0;
            int count = 0;
            for (Set<Integer> side : List.of(ins, outs)) {
                for (int u : side) {
                    Integer uc = column.get(u);
                    if (uc == null || !centre.containsKey(u) || (earlier ? uc >= col : uc <= col)) continue;
                    sum += centre.get(u);
                    count++;
                }
            }
            return count > 0 ? sum / count - items.get(v).h / 2 : null;
        }

        /** Stacks a column top to bottom in its order, each card as close to where it wants to be as the one above allows. */
        private void stackColumn(List<Item> items, List<Integer> col, Map<Integer, Double> centre, Function<Integer, Double> wantedTop) {
            double floor = -Double.MAX_VALUE;
            for (int v : col) {
                Double wanted = wantedTop.apply(v);
                double y = wanted != null ? wanted : (floor == -Double.MAX_VALUE ? 0 : floor);
                if (floor != -Double.MAX_VALUE) y = Math.max(y, floor);
                y = snapUp(y);
                centre.put(v, y + items.get(v).h / 2);
                floor = y + items.get(v).h + ROW_GAP;
            }
        }

        private double snapUp(double v) {
            return grid > 0 ? Math.ceil(v / grid - 1e-9) * grid : v;
        }

        private double snapDown(double v) {
            return grid > 0 ? Math.floor(v / grid + 1e-9) * grid : v;
        }
    }
}
