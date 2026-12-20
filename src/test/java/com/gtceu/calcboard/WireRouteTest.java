package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;
import java.util.*;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
/** A wire between two cards with a third card in the way goes round it, in every Wire Style. */
public class WireRouteTest {
    @Test
    void wireGoesRoundCardInTheWay() {
        float[] left = {0, 0, 120, 80}, middle = {200, -20, 120, 120}, right = {400, 0, 120, 80};
        List<float[]> cards = List.of(left, middle, right);
        for (CoreModelTypes.WireStyle style : CoreModelTypes.WireStyle.values()) {
            // From the left card's output on its right edge to the right card's input on its left edge, level with each other.
            float[] p = new CoreLayout.Router(style).route(120, 40, 1, 400, 40, -1, 12, CoreLayout.Router.near(120, 40, 400, 40, cards), new HashMap<>(), "a");
            Assertions.assertNotNull(p, style + ": a way round");
            if (style == CoreModelTypes.WireStyle.CURVED) p = CoreLayout.Router.smooth(p);
            Assertions.assertTrue(CoreLayout.Router.hits(new float[]{120, 40, 400, 40}, 2, List.of(middle)), "the straight wire runs through the middle card");
            Assertions.assertFalse(CoreLayout.Router.hits(p, p.length / 2, cards), style + ": route " + Arrays.toString(p) + " crosses no card");
            Assertions.assertArrayEquals(new float[]{120, 40, 400, 40}, new float[]{p[0], p[1], p[p.length - 2], p[p.length - 1]}, style + ": starts and ends on the slots");
            Assertions.assertEquals(40, p[3], 0.01, style + ": leaves the slot sideways");
            Assertions.assertEquals(40, p[p.length - 3], 0.01, style + ": enters the slot sideways");
        }
    }
}
