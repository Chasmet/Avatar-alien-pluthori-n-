package fr.chk.alienlive;

/** Un signal de test sur la sortie déjà transformée. Aucune entrée micro ici. */
final class LiveCheck {
    private LiveCheck() {}

    // Trois notes de 225 ms avec deux pauses de 100 ms. La durée totale vaut 875 ms.
    private static final int[] HZ = {751, 1263, 947};
    private static final int NOTE_MS = 225, STEP_MS = 325;

    /** offset est la position mono dans le motif, -1 signifie que le test est fini. */
    static int mix(short[] out, int count, int offset, int rate) {
        if (offset < 0 || rate <= 0) return -1;
        int length = (int) ((2 * STEP_MS + NOTE_MS) * (long) rate / 1000);
        for (int i = 0; i < count && offset < length; i++, offset++) {
            double ms = offset * 1000.0 / rate;
            int note = (int) (ms / STEP_MS);
            double at = ms - note * STEP_MS;
            if (at >= NOTE_MS) continue;
            double fade = Math.min(1, Math.min(at / 18, (NOTE_MS - at) / 35));
            double tone = 6500 * Math.sin(2 * Math.PI * HZ[note] * at / 1000);
            // Un fondu atténue brièvement le mix et conserve de la marge même à pleine échelle.
            out[i] = (short) Math.round(out[i] * (1 - 0.70 * fade) + tone * fade);
        }
        return offset >= length ? -1 : offset;
    }

    /** Goertzel sur fenêtres de 25 ms. On ne garde ni le son ni la vidéo. */
    static final class Detector {
        private final int window;
        private final double[] coeff = new double[3], prev = new double[3], prev2 = new double[3];
        private final int[] notes = new int[33];
        private final double[] levels = new double[33];
        private final double[] recent = new double[8];
        private int pos, index, filled, recentIndex;
        private double power, sustained, loudest, signature;

        Detector(int rate) {
            if (rate < 4000 || rate > 384000) throw new IllegalArgumentException("Fréquence audio");
            window = Math.round(rate / 40f);
            for (int k = 0; k < HZ.length; k++)
                coeff[k] = 2 * Math.cos(2 * Math.PI * HZ[k] / rate);
        }

        void accept(short sample) {
            power += (double) sample * sample;
            for (int k = 0; k < HZ.length; k++) {
                double v = sample + coeff[k] * prev[k] - prev2[k];
                prev2[k] = prev[k];
                prev[k] = v;
            }
            if (++pos != window) return;
            double best = 0, second = 0;
            int note = -1;
            for (int k = 0; k < HZ.length; k++) {
                double a = prev[k], b = prev2[k];
                double energy = 2 * (a*a + b*b - coeff[k]*a*b) / window;
                if (energy > best) {
                    second = best;
                    best = energy;
                    note = k;
                } else second = Math.max(second, energy);
                prev[k] = prev2[k] = 0;
            }
            // Exiger une note dominante et une puissance supérieure au bruit de quantification.
            notes[index] = best > power * .30 && best > second * 3 && best > 100.0 * window
                ? note : -1;
            levels[index] = best / window;
            // Un clic isolé ne doit pas faire passer une capture quasi muette pour audible.
            sustained += power / window - recent[recentIndex];
            recent[recentIndex] = power / window;
            recentIndex = (recentIndex + 1) % recent.length;
            loudest = Math.max(loudest, sustained / recent.length);
            index = (index + 1) % notes.length;
            if (filled < notes.length) filled++;
            if (filled == notes.length) match();
            pos = 0;
            power = 0;
        }

        private void match() {
            // Les 7 fenêtres centrales de chaque note doivent former le bon rythme.
            double total = 0;
            for (int k = 0; k < HZ.length; k++) {
                int votes = 0;
                double sum = 0;
                int start = index + 13 * k;
                for (int i = 0; i < 7; i++) {
                    int slot = (start + i) % notes.length;
                    if (notes[slot] == k) {
                        votes++;
                        sum += levels[slot];
                    }
                }
                if (votes < 5) return;
                if (k < 2 && notes[(start + 9) % notes.length] >= 0
                        && notes[(start + 10) % notes.length] >= 0) return;
                total += sum / votes;
            }
            signature = Math.max(signature, total / 3);
        }

        boolean found() { return signature > 0; }

        String result() {
            if (found()) {
                long db = Math.round(10 * Math.log10(signature / (32768.0 * 32768.0)));
                return "Les trois notes de Pluthor sont dans la capture (" + db + " dBFS). "
                    + (db < -36 ? "Signal faible. Vérifie le volume du son interne. " : "")
                    + "Écoute aussi ta phrase. Pour le LIVE, vérifie le son côté spectateur.";
            }
            if (loudest < 100) return "Piste silencieuse. Active le son interne de la capture et coupe son micro.";
            return (loudest < 170000 ? "Son très faible." : "Du son est présent.")
                + " Les trois notes n’ont pas été reconnues. Relance le test pendant la capture avec le son interne seul.";
        }
    }
}
