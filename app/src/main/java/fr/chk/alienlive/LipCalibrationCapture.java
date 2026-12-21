package fr.chk.alienlive;

import java.util.Arrays;

/** Une calibration complète comporte deux mesures stables du même visage.
 * Seuls les scores d'ouverture restent en mémoire, jamais les images. */
final class LipCalibrationCapture {
    static final long TIMEOUT_MS = 2200;
    private static final long MAX_GAP_MS = 400, WINDOW_MS = 350;
    private static final int MIN_FRAMES = 5;
    enum Result { WAITING, REST, OPEN, UNSTABLE, NOT_CLOSED, NOT_OPEN, LOST }

    private final float[] samples = new float[32];
    private long started, first, last;
    private int count;
    private boolean running, opening;
    private float rest = -1f, open = -1f;

    boolean running() { return running; }
    boolean needsOpen() { return rest >= 0f && open < 0f; }
    float rest() { return rest; }
    float open() { return open; }

    void reset() {
        running=false;
        count=0;
        rest=open=-1f;
    }

    void begin(boolean opening, long now) {
        if (opening && !needsOpen()) throw new IllegalStateException("Mesurer le repos d’abord");
        if (!opening) reset();
        this.opening=opening;
        running=true;
        started=now;
        last=now-1;
        count=0;
    }

    Result timeout() {
        running=false;
        count=0;
        return Result.LOST;
    }

    Result add(long now, float value, boolean valid) {
        if (!running || now < started || now <= last) return Result.WAITING;
        if (now-started >= TIMEOUT_MS) return timeout();
        if (!valid || !(value >= 0f && value <= 1f)) {
            count=0;
            return Result.WAITING;
        }
        if (now-last > MAX_GAP_MS) count=0;
        if (count==0) first=now;
        // Échantillons espacés de 16 ms au moins, même après une rafale de rappels UI.
        if (count>0 && now-last < 16) return Result.WAITING;
        last=now;
        samples[count++]=value;
        if (count<MIN_FRAMES || now-first < WINDOW_MS) return Result.WAITING;

        running=false;
        Arrays.sort(samples,0,count);
        int trim=Math.max(1,count/5);
        if (samples[count-1-trim]-samples[trim] > (opening?.14f:.065f)) return Result.UNSTABLE;
        float median=(samples[count/2]+samples[(count-1)/2])*.5f;
        if (!opening) {
            if (median>.24f) return Result.NOT_CLOSED;
            rest=median;
            return Result.REST;
        }
        if (median-rest < .18f) return Result.NOT_OPEN;
        open=median;
        return Result.OPEN;
    }
}
