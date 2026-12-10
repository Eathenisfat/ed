package app.tether;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class TouchMapperTest {
    @Test
    public void centreOfViewIsCentreOfPicture() {
        float[] f = TouchMapper.toFraction(1000, 2000, 1280, 720, 500, 1000);
        assertEquals(0.5f, f[0], 0.001f);
        assertEquals(0.5f, f[1], 0.001f);
    }

    @Test
    public void wideScreenOnTallPhoneHasBordersAboveAndBelow() {
        // 1280x720 scaled to a 1000 wide view is 562.5 tall, centred in 2000.
        float top = (2000 - 562.5f) / 2f;
        float[] f = TouchMapper.toFraction(1000, 2000, 1280, 720, 0, top);
        assertEquals(0f, f[0], 0.001f);
        assertEquals(0f, f[1], 0.001f);
        assertNull(TouchMapper.toFraction(1000, 2000, 1280, 720, 500, 10));
    }

    @Test
    public void noPictureYetGivesNull() {
        assertNull(TouchMapper.toFraction(1000, 2000, 0, 0, 500, 500));
    }
}
