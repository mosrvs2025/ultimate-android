package app.ultimate.drive;

import org.junit.Test;
import static org.junit.Assert.*;

public class DriveCuesTest {
    @Test public void requireDriveAndContinuousStop() {
        DriveCues c = new DriveCues();
        for (int i = 0; i < 150; i++) assertFalse(c.parking(i*1000L, 0, 5));
        for (int i = 150; i < 170; i++) assertFalse(c.parking(i*1000L, 8, 5));
        for (int i = 170; i < 290; i++) assertFalse(c.parking(i*1000L, 0, 5));
        assertTrue(c.parking(290000, 0, 5));
        assertFalse(c.parking(291000, 2, 5));
        assertFalse(c.parking(292000, 0, 45));
        assertFalse(c.parking(420000, 0, 5));
    }
    @Test public void darknessNeedsMotionAndFreshFrames() {
        DriveCues c = new DriveCues();
        for (int i = 0; i < 20; i++) assertFalse(c.checkLights(i*1000L, true, 0));
        assertFalse(c.checkLights(20000, true, 9));
        for (int i = 40; i < 52; i++) assertFalse(c.checkLights(i*1000L, true, 9));
        assertTrue(c.checkLights(52000, true, 9));
        assertFalse(c.checkLights(53000, true, 9));
    }
    @Test public void boundRewards() {
        assertEquals(0, DriveCues.xp(119999, 900, 100));
        assertEquals(0, DriveCues.xp(200000, 100, 100));
        assertEquals(21, DriveCues.xp(120000, 500, 80));
        assertEquals(25, DriveCues.xp(120000, 500, 200));
    }
}
