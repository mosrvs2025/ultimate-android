package app.ultimate.sessions;
import org.junit.Test;
import static org.junit.Assert.*;

public class SessionWaveTest {
    @Test public void stereoAndTimer() {
        short[] data = new short[96000];
        SessionWave wave = new SessionWave(180, 6, 1);
        assertEquals(data.length, wave.fill(data, 0, false));
        assertEquals(0, wave.fill(data, 0, false));
        for (int side = 0; side < 2; side++) {
            int rises = 0;
            for (int i = side + 2; i < data.length; i += 2)
                if (data[i] > 0 && data[i-2] <= 0) rises++;
            assertEquals(side == 0 ? 180 : 186, rises);
            assertEquals(0, data[side]);
            assertEquals(0, data[data.length - 2 + side]);
        }
    }
    @Test public void pulseTiming() {
        SessionWave wave = new SessionWave(180, 6, 6);
        short[] block = new short[1920];
        while (wave.fill(block, 0, true) > 0) {}
        assertTrue(Math.abs(wave.pulseFrame - 240000) <= 1);
    }
    @Test public void adaptationAndBounds() {
        short[] a = new short[96000], b = a.clone();
        new SessionWave(400, 20, 1).fill(a, 110, true);
        new SessionWave(400, 20, 1).fill(b, 0, true);
        assertFalse(java.util.Arrays.equals(a,b));
        for (short sample : a) assertTrue(Math.abs(sample) <= 3270);
    }
}
