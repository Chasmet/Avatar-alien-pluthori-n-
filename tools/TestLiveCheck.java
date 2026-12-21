package fr.chk.alienlive;

import java.util.Arrays;
import java.util.Random;

/** Contrôle JVM du signal, sans micro ni décodeur Android. */
public final class TestLiveCheck {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static LiveCheck.Detector analyze(short[] pcm, int rate) {
        LiveCheck.Detector detector = new LiveCheck.Detector(rate);
        for (short sample : pcm) detector.accept(sample);
        return detector;
    }

    private static short[] addNotes(short[] pcm, int rate, int start, int blockSize) {
        short[] output = pcm.clone();
        int offset = 0;
        for (int i = start; i < pcm.length; i += blockSize) {
            int count = Math.min(blockSize, pcm.length - i);
            short[] block = Arrays.copyOfRange(pcm, i, i + count);
            offset = LiveCheck.mix(block, count, offset, rate);
            System.arraycopy(block, 0, output, i, count);
        }
        check(offset == -1, "Fin du signal");
        return output;
    }

    private static void test(int rate) {
        short[] quiet = new short[rate * 2];
        check(analyze(quiet, rate).result().contains("silencieuse"), "Silence");
        short[] notes = addNotes(quiet, rate, 0, 317);
        check(analyze(Arrays.copyOf(notes, rate * 875 / 1000), rate).found(), "Motif seul " + rate);
        check(!analyze(Arrays.copyOf(notes, rate / 2), rate).found(), "Motif tronqué");
        short[] reverse = new short[notes.length];
        for (int i = 0; i < notes.length; i++) reverse[i] = notes[notes.length - 1 - i];
        check(!analyze(reverse, rate).found(), "Ordre inversé");

        Random random = new Random(73);
        short[] noise = new short[rate * 2];
        for (int i = 0; i < noise.length; i++) {
            double t = 2 * Math.PI * i / rate;
            noise[i] = (short) (random.nextInt(8001) - 4000 + 5000 * Math.cos(176*t)
                + 4100 * Math.cos(528*t) + 3600 * Math.cos(880*t));
        }
        check(!analyze(noise, rate).found(), "Bruit et harmoniques");
        int start = rate / 3 + 17;
        short[] mixed = addNotes(noise, rate, start, 211);
        check(Arrays.equals(mixed, addNotes(noise, rate, start, 441)), "Blocs variables");
        check(analyze(mixed, rate).found(), "Signal dans le bruit " + rate);
        check(mixed[start - 1] == noise[start - 1] && mixed[start + rate] == noise[start + rate],
            "Hors test, le mix doit rester intact");
        for (int i = 0; i < mixed.length; i++) mixed[i] /= 32;
        check(analyze(mixed, rate).result().contains("Signal faible"), "Son atténué");
        short[] weak = new short[rate];
        for (int i = 0; i < rate; i++) weak[i] = (short) (150 * Math.sin(2 * Math.PI * 751 * i / rate));
        check(analyze(weak, rate).result().contains("très faible"), "Note isolée très faible");
    }

    public static void main(String[] args) {
        for (int rate : new int[]{8000, 16000, 22050, 32000, 44100, 48000, 96000}) test(rate);
        System.out.println("OK — 7 fréquences, blocs variables, bruit, niveaux, silence et faux motifs");
    }
}
