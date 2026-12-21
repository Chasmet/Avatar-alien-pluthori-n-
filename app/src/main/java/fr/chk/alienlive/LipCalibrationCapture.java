package fr.chk.alienlive;

import java.util.Arrays;

/** Seuls les scores d'ouverture restent en mémoire, jamais les images.
 * Le guide valide le cycle fermé / ouvert / fermé avant de publier une paire.
 * Le mode manuel garde ses deux prises indépendantes. */
final class LipCalibrationCapture {
    static final long TIMEOUT_MS = 2200, GUIDE_STEP_MS = 8000, LOSS_MS = 1600;
    private static final long MAX_GAP_MS = 400, WINDOW_MS = 350;
    private static final int MIN_FRAMES = 5;
    enum Result { WAITING, REST, CHECK_RETURN, OPEN, UNSTABLE, NOT_CLOSED, NOT_OPEN, LOST }
    private enum Phase { REST, OPEN, RETURN }

    private final float[] samples = new float[32];
    private long started, first, last, lastValid;
    private int count;
    private boolean running, guided;
    private Phase phase=Phase.REST;
    private float rest=-1f, open=-1f, noise, candidate;

    boolean running() { return running; }
    boolean guiding() { return running && guided; }
    boolean needsOpen() { return rest >= 0f && open < 0f; }
    float rest() { return rest; }
    float open() { return open; }
    long lossDeadline() { return lastValid<0 ? 0 : lastValid+LOSS_MS; }
    int progress() {
        long fraction=count==0?0:Math.min(100L,Math.min(
                100L*(last-first)/WINDOW_MS,100L*count/MIN_FRAMES));
        return phase.ordinal()*100+(int)fraction;
    }

    void reset() {
        guided=running=false;
        count=0;
        rest=open=-1f;
        lastValid=-1;
        noise=candidate=0f;
    }

    void beginGuided(long now) {
        begin(false,now);
        guided=true;
    }

    void begin(boolean opening, long now) {
        if (opening && !needsOpen()) throw new IllegalStateException("Mesurer le repos d’abord");
        if (!opening) reset();
        guided=false;
        startStep(opening?Phase.OPEN:Phase.REST,now);
    }

    private void startStep(Phase next,long now){
        phase=next;
        running=true;
        started=now;
        last=now-1;
        count=0;
    }

    Result timeout() {
        reset();
        return Result.LOST;
    }

    private Result retry(Result error){
        count=0;
        if(guided)return Result.WAITING;
        running=false;
        return error;
    }

    Result add(long now, float value, boolean valid) {
        if (!running || now < started || now <= last) return Result.WAITING;
        if (now-started >= (guided?GUIDE_STEP_MS:TIMEOUT_MS)) return timeout();
        if (guided && lastValid>=0 && now>=lossDeadline()) return timeout();
        if (!valid || !(value >= 0f && value <= 1f)) {
            if (!guided || now-last>MAX_GAP_MS) count=0;
            return Result.WAITING;
        }
        if (now-last > MAX_GAP_MS) count=0;
        if (count==0) {
            first=now;
            lastValid=now;
            // Une phase ne commence à se remplir qu'à l'approche de sa cible.
            if(guided && (phase==Phase.REST && value>.24f
                || phase==Phase.OPEN && value-rest<Math.max(.12f,4f*noise)
                || phase==Phase.RETURN && Math.abs(value-rest)>.065f)) {
                last=now;
                return Result.WAITING;
            }
        }
        // Échantillons espacés de 16 ms au moins, même après une rafale de rappels UI.
        if (count>0 && now-last < 16) return Result.WAITING;
        last=lastValid=now;
        samples[count++]=value;
        if (count<MIN_FRAMES || now-first < WINDOW_MS) return Result.WAITING;

        Arrays.sort(samples,0,count);
        int trim=Math.max(1,count/5);
        float spread=samples[count-1-trim]-samples[trim];
        float median=(samples[count/2]+samples[(count-1)/2])*.5f;
        if (spread > (phase==Phase.OPEN?.14f:.065f)) return retry(Result.UNSTABLE);
        if (phase==Phase.REST) {
            if (median>.24f) return retry(Result.NOT_CLOSED);
            rest=median;
            noise=spread;
            if(guided)startStep(Phase.OPEN,now+1);
            else running=false;
            return Result.REST;
        }
        if(phase==Phase.OPEN){
            float range=median-rest;
            if (range<(guided?Math.max(.12f,4f*noise):.18f)) return retry(Result.NOT_OPEN);
            if(guided){
                // Écarter la transition pendant qu'on ouvre encore la bouche.
                if(spread>range*.26f)return retry(Result.UNSTABLE);
                candidate=median;
                startStep(Phase.RETURN,now+1);
                return Result.CHECK_RETURN;
            }
            open=median;
        }else{
            // Une deuxième fermeture contrôle la dérive. La marge de repos
            // absorbe les petits tremblements sans effacer les consonnes.
            if(Math.abs(median-rest)>.045f || spread>(candidate-rest)*.25f)
                return retry(Result.NOT_CLOSED);
            float margin=Math.max(.006f,Math.min(.025f,Math.max(noise,spread)*.65f));
            float neutral=Math.max(median,rest)+margin;
            if(candidate-neutral<.10f)return retry(Result.NOT_CLOSED);
            rest=neutral;
            open=candidate;
        }
        running=false;
        return Result.OPEN;
    }
}
