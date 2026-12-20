package com.gtceu.calcboard.core;
import java.util.*;
import static com.gtceu.calcboard.core.CoreUtil.or;
/**
 * Finds a way round the cards for a wire whose plain shape runs through one: A* on a 10-unit grid from just outside one slot to just outside the other,
 * leaving and entering sideways. Cards, grown by MARGIN, are walls. A step costs its length, a turn costs more (in Circuit a 45 degree turn costs less than
 * a right angle), and a cell another output's wire runs through costs extra, so wires spread out. Pure, so it is tested without the game. Make one per
 * rebuild of the board's wires: it caps how much searching one frame does.
 */
public final class CoreLayoutRouter {
    static final int CELL = 10, PAD = 12, MAX_CELLS = 40_000, MAX_STEPS = 20_000;
    static final float MARGIN = 5, TURN_45 = 1.5f, TURN_90 = 4, TAKEN = 3, DIAGONAL = 1.4142f, RADIUS = 14;
    /** Headings: east, then clockwise in 45 degree steps (y grows down). Right Angles and Curved use the even ones. */
    private static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1}, DY = {0, 1, 1, 1, 0, -1, -1, -1};
    private final CoreModelTypes.WireStyle style;
    /** Search steps left for this frame. */
    private int steps = 4 * MAX_STEPS;
    public CoreLayoutRouter(CoreModelTypes.WireStyle style) { this.style = style; }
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
