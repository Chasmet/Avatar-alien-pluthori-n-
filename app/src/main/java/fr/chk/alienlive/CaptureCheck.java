package fr.chk.alienlive;

import android.content.ContentResolver;
import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Analyse locale sur un fil de travail. Ne sélectionne que la première piste audio. */
final class CaptureCheck {
    private static final long LIMIT_US = 60_000_000L;
    private static final String RETRY = "Lecture impossible. Choisis une courte capture MP4 avec son AAC.";
    private CaptureCheck() {}

    static String inspect(Context context, Uri uri) {
        if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) return RETRY;
        MediaExtractor source = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            source.setDataSource(context, uri, null);
            for (int i = 0; i < source.getTrackCount(); i++) {
                MediaFormat input = source.getTrackFormat(i);
                String mime = input.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                source.selectTrack(i);
                decoder = MediaCodec.createDecoderByType(mime);
                decoder.configure(input, null, null, 0);
                decoder.start();
                return decode(source, decoder);
            }
            return "Aucune piste audio dans cette vidéo. Enregistre avec le son interne activé et le micro de la capture coupé.";
        } catch (IOException | RuntimeException e) {
            return RETRY;
        } finally {
            if (decoder != null) {
                try { decoder.release(); } catch (RuntimeException ignored) {}
            }
            source.release();
        }
    }

    private static String decode(MediaExtractor source, MediaCodec decoder) {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean end = false;
        long start = source.getSampleTime();
        long deadline = SystemClock.elapsedRealtime() + 30_000L;
        Pcm pcm = null;
        while (true) {
            if (Thread.currentThread().isInterrupted()) return "Analyse annulée.";
            if (SystemClock.elapsedRealtime() > deadline) return "Analyse trop longue. Choisis une capture plus courte.";
            if (!end) {
                int slot = decoder.dequeueInputBuffer(5000);
                if (slot >= 0) {
                    long time = source.getSampleTime();
                    ByteBuffer packet = decoder.getInputBuffer(slot);
                    if (packet == null) return RETRY;
                    packet.clear();
                    // L'amorce AAC peut commencer avant zéro. Seul l'index indique la fin de piste.
                    int size = source.getSampleTrackIndex() < 0 || time - start >= LIMIT_US
                        ? -1 : source.readSampleData(packet, 0);
                    if (size < 0) {
                        decoder.queueInputBuffer(slot, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        end = true;
                    } else {
                        decoder.queueInputBuffer(slot, 0, size, Math.max(0L, time - start), 0);
                        source.advance();
                    }
                }
            }
            int slot = decoder.dequeueOutputBuffer(info, 5000);
            if (slot == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (pcm != null && pcm.frames > 0) return RETRY;
                pcm = new Pcm(decoder.getOutputFormat());
            }
            if (slot < 0) continue;
            try {
                if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (pcm == null) pcm = new Pcm(decoder.getOutputFormat(slot));
                    ByteBuffer bytes = decoder.getOutputBuffer(slot);
                    if (bytes == null) return RETRY;
                    bytes.limit(info.offset + info.size);
                    bytes.position(info.offset);
                    pcm.feed(bytes.order(ByteOrder.nativeOrder()));
                }
            } finally {
                decoder.releaseOutputBuffer(slot, false);
            }
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    || (pcm != null && (pcm.done() || pcm.detector.found()))) break;
        }
        if (pcm == null || pcm.frames == 0) return "Piste audio vide. Lance une nouvelle capture avec le son interne.";
        return pcm.detector.result() + (pcm.done() && !pcm.detector.found() ? " Analyse limitée à la première minute." : "");
    }

    private static final class Pcm {
        final LiveCheck.Detector detector;
        final int channels, bytesPerFrame, limit;
        final boolean floating;
        int frames;

        Pcm(MediaFormat format) {
            int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            detector = new LiveCheck.Detector(rate);
            limit = rate * 60;
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            int encoding = Build.VERSION.SDK_INT >= 24 && format.containsKey(MediaFormat.KEY_PCM_ENCODING)
                ? format.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
            floating = encoding == AudioFormat.ENCODING_PCM_FLOAT;
            if (channels < 1 || channels > 32 || (!floating && encoding != AudioFormat.ENCODING_PCM_16BIT))
                throw new IllegalArgumentException("Format audio");
            bytesPerFrame = channels * (floating ? 4 : 2);
        }

        boolean done() { return frames >= limit; }

        void feed(ByteBuffer bytes) {
            while (!done() && bytes.remaining() >= bytesPerFrame) {
                int sum = 0;
                for (int i = 0; i < channels; i++) {
                    sum += floating ? Math.round(Math.max(-1f, Math.min(1f, bytes.getFloat())) * 32767)
                        : bytes.getShort();
                }
                detector.accept((short) (sum / channels));
                frames++;
            }
        }
    }
}
