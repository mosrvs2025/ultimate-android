package app.ultimate.drive;

import org.junit.Test;
import static org.junit.Assert.*;

public class AmbientFusionTest {
    @Test public void stopsRequireFreshMovementAndDwell() {
        AmbientFusion f = new AmbientFusion();
        for (int i=0;i<8;i++) f.gps(i*1000,0,34,-118);
        assertEquals(0,f.stops);
        f.gps(8000,10,34,-118);
        for (int i=9;i<=11;i++) f.gps(i*1000,0,34,-118);
        assertEquals(0,f.stops);
        for (int i=12;i<=30;i++) f.gps(i*1000,0,34,-118);
        assertEquals(1,f.stops);
        f.gps(31000,9,34,-118);
        for (int i=32;i<=36;i++) f.gps(i*1000,.2,34.0001,-118);
        assertEquals(2,f.stops);
        assertEquals(1,f.repeats);
        f.gps(37000,11,34,-118);
        for (int i=44;i<=49;i++) f.gps(i*1000,0,34,-118);
        assertEquals(2,f.stops);
    }

    @Test public void cadenceCoverAndRest() {
        AmbientFusion f = new AmbientFusion();
        for (int w=0;w<244;w++) {
            for (int j=0;j<125;j++) {
                double wave = Math.sin(2*Math.PI*j*(w<2?2:3)/25);
                f.acceleration(w*5000+j*40,9.81+(w<2?2:w<4?4:0)*wave);
            }
            f.finish(1,w<2,false,5000);
            if (w==1) assertEquals("Possible walk",f.activity);
            if (w==3) assertEquals("Possible run",f.activity);
        }
        assertTrue(f.events.toString().contains("Possible pocket"));
        assertTrue(f.events.toString().contains("Uncovered"));
        assertTrue(f.events.toString().contains("Rest candidate"));
        f.finish(-1,null,false,5000);
        f.finish(-1,null,false,5000);
        assertEquals("Motion unavailable",f.activity);
    }
}
