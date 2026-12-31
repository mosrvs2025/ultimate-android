package app.ultimate.sessions;

/** Stereo PCM, phase continuous even as the optional watch-controlled swell changes. */
public final class SessionWave {
    public static final int RATE = 48000;
    private static final double TAU = Math.PI * 2;
    private final double left, right;
    private final int frames;
    private int cursor;
    public int pulseFrame = -1;
    private double swell, pace = 0.1;

    public SessionWave(int hz, int difference, int seconds) {
        if (hz < 100 || hz > 400 || difference < 1 || difference > 20 ||
                seconds < 1 || seconds > 1800) throw new IllegalArgumentException();
        left = TAU * hz / RATE;
        right = TAU * (hz + difference) / RATE;
        frames = seconds * RATE;
    }

    /** How far the tone has swelled, 0 to 1. */
    public double full() { return (1 - Math.cos(swell)) / 2; }

    // One swell per ten beats, bounded to a slow range. Zero means no recent reading.
    public int fill(short[] pcm, int bpm, boolean tide) {
        double target = bpm >= 25 && bpm <= 240 ? Math.min(.16, Math.max(.08, bpm / 600.0)) : .1;
        int i = 0;
        while (i + 1 < pcm.length && cursor < frames) {
            pace += (target - pace) / RATE;
            swell += TAU * pace / RATE;
            if (swell >= TAU * .5 && swell - TAU * pace / RATE < TAU * .5) pulseFrame = cursor;
            if (swell >= TAU) swell -= TAU;
            double fade = Math.min(1, Math.min(cursor, frames - 1 - cursor) / 12000.0);
            double gain = fade * (2200 - 650 * Math.cos(swell));
            double wash = tide ? 420 * fade * Math.sin(2 * swell) * Math.sin(cursor * left * .5) : 0;
            pcm[i++] = (short)(gain * Math.sin(cursor * left) + wash);
            pcm[i++] = (short)(gain * Math.sin(cursor * right) + wash);
            cursor++;
        }
        return i;
    }
}
