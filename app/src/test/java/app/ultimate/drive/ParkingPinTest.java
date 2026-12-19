package app.ultimate.drive;

import java.io.File;
import java.nio.file.Files;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParkingPinTest {
    @Test public void replaceAndForget() throws Exception {
        File dir = Files.createTempDirectory("drive-test").toFile();
        try {
            assertNull(ParkingPin.read(dir));
            ParkingPin.write(dir,new ParkingPin(30,-100,123,9));
            assertEquals(-100.0,ParkingPin.read(dir).longitude,0.0);
            ParkingPin.write(dir,new ParkingPin(51,1,456,10));
            assertEquals(456L,ParkingPin.read(dir).savedAt);
            assertEquals(1,dir.list().length);
            ParkingPin.write(dir,null);
            assertNull(ParkingPin.read(dir));
            assertEquals(0,dir.list().length);
        } finally { Files.deleteIfExists(dir.toPath()); }
    }
    @Test public void rejectPoorFix() {
        try { new ParkingPin(0,0,1,26); fail(); } catch (IllegalArgumentException expected) { }
        try { new ParkingPin(Double.NaN,0,1,4); fail(); } catch (IllegalArgumentException expected) { }
    }
}
