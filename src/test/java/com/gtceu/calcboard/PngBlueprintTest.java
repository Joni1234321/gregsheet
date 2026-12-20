package com.gtceu.calcboard;
import com.gtceu.calcboard.core.CoreStorageBlueprints.Png;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
/** A board picture carries its page's blueprint code, and still opens as a picture. */
public class PngBlueprintTest {
    @Test void codeRoundTripsThroughPicture() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB), "png", out);
        byte[] plain = out.toByteArray();
        String code = "GTBOARD:Iron → Dust:H4sIAAAAAAAA/w==";
        byte[] png = Png.embed(plain, code);
        assertEquals(code, Png.read(new ByteArrayInputStream(png)));
        assertEquals(3, ImageIO.read(new ByteArrayInputStream(png)).getWidth());
        assertNull(Png.read(new ByteArrayInputStream(plain)));
        assertNull(Png.read(new ByteArrayInputStream(new byte[] { (byte) 137, 'P', 'N', 'G', 13, 10, 26, 10, 0x7F, 0, 0, 0, 'i', 'T', 'X', 't' })));
    }
}
