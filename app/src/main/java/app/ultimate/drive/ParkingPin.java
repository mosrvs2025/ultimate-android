package app.ultimate.drive;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** One user-confirmed spot in private no-backup storage. No location history. */
public final class ParkingPin {
    public final double latitude, longitude;
    public final long savedAt;
    public final int accuracy;
    public ParkingPin(double lat, double lon, long time, int meters) {
        if (!(Math.abs(lat) <= 90 && Math.abs(lon) <= 180 && time > 0 && meters >= 0 && meters <= 25))
            throw new IllegalArgumentException("Invalid parking fix");
        latitude=lat; longitude=lon; savedAt=time; accuracy=meters;
    }

    public static synchronized ParkingPin read(File dir) throws IOException {
        File file = new File(dir,"parking-v1");
        if (!file.exists()) return null;
        try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
            return new ParkingPin(in.readDouble(), in.readDouble(), in.readLong(), in.readInt());
        }
    }

    public static synchronized void write(File dir, ParkingPin pin) throws IOException {
        File file = new File(dir,"parking-v1"), tmp = new File(dir,"parking-next");
        Files.deleteIfExists(tmp.toPath());
        if (pin == null) { Files.deleteIfExists(file.toPath()); return; }
        try {
            try (DataOutputStream out = new DataOutputStream(new FileOutputStream(tmp))) {
                out.writeDouble(pin.latitude); out.writeDouble(pin.longitude);
                out.writeLong(pin.savedAt); out.writeInt(pin.accuracy);
            }
            Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp.toPath()); }
    }
}
