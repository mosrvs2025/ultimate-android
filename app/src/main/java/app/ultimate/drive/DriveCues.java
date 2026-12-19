package app.ultimate.drive;

/** Session-only, monotonic-time observations. No location history or vehicle control. */
public final class DriveCues {
    private long last = -1, movingSince = -1, stillSince = -1, darkSince = -1, lastFrame = -1;
    private boolean drove, shown;

    public boolean parking(long ms, float speed, float accuracy) {
        if (ms <= last) return false;
        if (last >= 0 && ms - last > 5000) {
            movingSince = stillSince = -1;
            if (ms - last > 30000) drove = false;
        }
        last = ms;
        if (!(accuracy >= 0 && accuracy <= 20 && speed >= 0 && speed < 100)) {
            stillSince = movingSince = -1;
            return false;
        }
        if (speed >= 5) {
            if (movingSince < 0) movingSince = ms;
            if (ms - movingSince >= 15000) drove = true;
        } else movingSince = -1;
        if (!drove || speed > 0.65f) {
            stillSince = -1;
            return false;
        }
        if (stillSince < 0) stillSince = ms;
        return ms - stillSince >= 120000;
    }

    /** One prompt per session, only with continuous fresh low-light observations. */
    public boolean checkLights(long ms, boolean dark, float speed) {
        if (shown || ms <= lastFrame) return false;
        if (ms - lastFrame > 2500) darkSince = -1;
        lastFrame = ms;
        if (!dark || !(speed >= 3)) {
            darkSince = -1;
            return false;
        }
        if (darkSince < 0) darkSince = ms;
        if (ms - darkSince < 12000) return false;
        shown = true;
        return true;
    }

    public static int xp(long durationMs, double meters, int smoothness) {
        if (durationMs < 120000 || !(meters >= 500)) return 0;
        return 5 + Math.max(0, Math.min(100, smoothness)) / 5;
    }
}
