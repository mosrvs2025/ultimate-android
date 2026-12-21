package app.ultimate.drive;

import java.util.ArrayList;
import java.util.List;

/** Single-threaded detector. All input times are elapsed realtime milliseconds. */
public final class AmbientFusion {
    public final List<String> events = new ArrayList<>();
    public int stops, repeats;
    public String activity = "Learning motion";
    public double cadence, spread;
    private long lastFix = -1, moving = -1, slow = -1, previousPeak = -1, lastSample = -1;
    private int slowCount, peaks, samples, quiet, votes;
    private double sum, squares, fastest;
    private boolean armed, high, covered, wasDark;
    private String candidate = "";
    private final List<double[]> places = new ArrayList<>();

    public void gps(long t, double speed, double lat, double lon) {
        if (t <= lastFix || !Double.isFinite(speed) || speed < 0) return;
        if (lastFix >= 0 && t-lastFix > 4000) {
            armed = false;
            fastest = 0;
            slow = -1;
        }
        lastFix = t;
        if (speed >= 5) {
            armed = true;
            moving = t;
            fastest = Math.max(speed, fastest);
        }
        if (!armed || t-moving > 45000 || speed > 0.8) {
            slow = -1;
            if (t-moving > 45000) { armed = false; fastest = 0; }
            return;
        }
        if (slow < 0) { slow = t; slowCount = 0; }
        if (++slowCount < 3 || t-slow < 3000) return;
        armed = false;
        stops++;
        boolean repeat = false;
        for (double[] point : places) {
            if (111195 * Math.hypot(lat-point[0], (lon-point[1])*Math.cos(Math.toRadians(lat))) < 25) {
                repeat = true;
                break;
            }
        }
        if (repeat) repeats++;
        else places.add(new double[]{lat,lon});
        events.add((repeat ? "Return stop" : "Stop") + " · " + Math.round(fastest*3.6)
                + " km/h to under 3 for 3s · " + Math.round(lat*100000)/100000.0
                + ", " + Math.round(lon*100000)/100000.0);
        fastest = 0;
    }

    public void acceleration(long t, double magnitude) {
        if (t <= lastSample || !Double.isFinite(magnitude)) return;
        lastSample = t;
        samples++;
        sum += magnitude;
        squares += magnitude*magnitude;
        if (magnitude < 10) high = false;
        if (!high && magnitude > 11 && t-previousPeak >= 230) {
            high = true;
            previousPeak = t;
            peaks++;
        }
    }

    /** Five-second windows. Unknown source values stay unknown. */
    public void finish(double lux, Boolean near, boolean screenOn, long durationMs) {
        boolean valid = durationMs >= 4000 && durationMs <= 6500 && samples >= 60;
        spread = valid ? Math.sqrt(Math.max(0, squares/samples - Math.pow(sum/samples,2))) : -1;
        cadence = valid ? peaks*60000.0/durationMs : -1;
        String next = !valid ? "Motion unavailable" : spread < .12 ? "Still phone"
                : lastFix >= 0 && lastSample-lastFix < 4000 && armed ? "In transit"
                : cadence >= 145 && cadence <= 225 && spread >= 2 ? "Possible run"
                : cadence >= 70 && cadence < 145 && spread >= .45 ? "Possible walk" : "Moving";
        if (!candidate.equals(next)) { candidate = next; votes = 0; }
        if (++votes >= 2 && !activity.equals(next)) {
            activity = next;
            events.add(next + (valid ? " · " + Math.round(cadence) + " peaks/min" : ""));
        }
        boolean dark = lux >= 0 && lux < 5;
        boolean occluded = dark && Boolean.TRUE.equals(near);
        if (!covered && occluded && wasDark && spread > .35) {
            covered = true;
            events.add("Possible pocket · dark, covered and moving");
        } else if (covered && (Boolean.FALSE.equals(near) || lux > 15)) {
            covered = false;
            events.add("Uncovered · proximity or light changed");
        }
        wasDark = occluded;
        quiet = valid && spread < .12 && dark && !screenOn ? quiet+1 : 0;
        if (quiet == 240) events.add("Rest candidate · phone still, dark and screen off for ~20 min");
        samples = peaks = 0;
        sum = squares = 0;
    }
}
