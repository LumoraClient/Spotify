package dev.lumora.spotify.media;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CoverTest {
    @Test
    void aPictureIsAveragedDownAndCroppedToTheCentre() throws IOException {
        // 300 x 200: the centre square (x 50..250) is red on the left half and blue on the right half
        BufferedImage image = new BufferedImage(300, 200, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 200; y++) {
            for (int x = 0; x < 300; x++) {
                image.setRGB(x, y, x < 50 || x >= 250 ? 0xFF00FF00 : x < 150 ? 0xFFFF0000 : 0xFF0000FF);
            }
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        Cover cover = Cover.decode(png.toByteArray(), 4);
        assertEquals(4, cover.size());
        assertEquals(0xFFFF0000, cover.pixel(0, 0), "the green edges were cropped away");
        assertEquals(0xFF0000FF, cover.pixel(3, 3));
        // one row = two runs: red (0, 2) and blue (2, 2)
        assertArrayEquals(new int[]{0, 2, 0xFFFF0000, 2, 2, 0xFF0000FF}, cover.row(1));
    }

    @Test
    void averagingMixesTheColoursOfACell() {
        int[] source = {0xFF000000, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF000000};
        assertArrayEquals(new int[]{0xFF7F7F7F}, Cover.average(source, 2, 1));
        assertEquals(4, Cover.average(source, 2, 2).length, "upscaling repeats pixels");
    }

    @Test
    void brokenDataGivesNoCover() {
        assertNull(Cover.decode(new byte[]{1, 2, 3}, 4));
        assertNull(Cover.decode(null, 4));
        assertNull(Cover.download("http://example.com/a.png"), "only https");
        assertNull(Cover.download("file:///etc/passwd"));
    }
}
