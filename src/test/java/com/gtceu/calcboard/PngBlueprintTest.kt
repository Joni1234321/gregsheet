package com.gtceu.calcboard
import com.gtceu.calcboard.core.CoreStorageBlueprints.Png
import java.awt.image.BufferedImage
import java.io.*
import javax.imageio.ImageIO
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** A board picture carries its page's blueprint code, and still opens as a picture. */
class PngBlueprintTest {
    @Test
    fun codeRoundTripsThroughPicture() {
        val out = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB), "png", out)
        val plain = out.toByteArray()
        val code = "GTBOARD:Iron → Dust:H4sIAAAAAAAA/w=="
        val png = Png.embed(plain, code)
        assertEquals(code, Png.read(ByteArrayInputStream(png)))
        assertEquals(3, ImageIO.read(ByteArrayInputStream(png)).width)
        assertNull(Png.read(ByteArrayInputStream(plain)))
        assertNull(Png.read(ByteArrayInputStream(byteArrayOf(137.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10, 0x7F, 0, 0, 0, 'i'.code.toByte(), 'T'.code.toByte(), 'X'.code.toByte(), 't'.code.toByte()))))
    }
}
