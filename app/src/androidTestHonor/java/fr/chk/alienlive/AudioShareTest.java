package fr.chk.alienlive;

import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Aucun accès au micro ou à l'écran. La lecture locale ne prouve pas la réception du LIVE. */
@RunWith(AndroidJUnit4.class)
public final class AudioShareTest {
    private static Context app() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Test public void mediaAndGameAllowSharingAndConsumeTheTestSignal() {
        int rate = VoiceEngine.SAMPLE_RATE;
        short[] pattern = new short[rate];
        assertEquals(-1, LiveCheck.mix(pattern, pattern.length, 0, rate));
        for (boolean game : new boolean[]{false, true}) {
            AudioAttributes attrs = VoiceEngine.shareAttributes(game);
            assertEquals(game ? AudioAttributes.USAGE_GAME : AudioAttributes.USAGE_MEDIA, attrs.getUsage());
            assertEquals(AudioAttributes.CONTENT_TYPE_MUSIC, attrs.getContentType());
            if (Build.VERSION.SDK_INT >= 29) {
                assertEquals(AudioAttributes.ALLOW_CAPTURE_BY_ALL, attrs.getAllowedCapturePolicy());
                AudioManager audio = (AudioManager) app().getSystemService(Context.AUDIO_SERVICE);
                assertEquals(AudioAttributes.ALLOW_CAPTURE_BY_ALL, audio.getAllowedCapturePolicy());
            }
            if (!app().getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT)) continue;
            AudioFormat fmt = new AudioFormat.Builder().setSampleRate(rate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
            int minimum = AudioTrack.getMinBufferSize(rate, fmt.getChannelMask(), fmt.getEncoding());
            assertTrue(minimum > 0);
            AudioTrack track = new AudioTrack(attrs, fmt, Math.max(minimum, rate / 25),
                AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE);
            try {
                assertEquals(AudioTrack.STATE_INITIALIZED, track.getState());
                track.play();
                long deadline = SystemClock.elapsedRealtime() + 10_000;
                int sent = 0;
                while (sent < pattern.length || track.getPlaybackHeadPosition() < rate * 4 / 5) {
                    assertTrue("La piste Android est restée bloquée", SystemClock.elapsedRealtime() < deadline);
                    if (sent < pattern.length) {
                        int n = track.write(pattern, sent, pattern.length - sent, AudioTrack.WRITE_NON_BLOCKING);
                        assertTrue("Échec d’écriture audio", n >= 0);
                        sent += n;
                    }
                    SystemClock.sleep(4);
                }
            } finally {
                track.release();
            }
        }
    }

    @Test public void compressedCaptureDistinguishesSilenceAndThreeNotes() throws Exception {
        // Même taux et type de piste que la capture d'écran Honor. Le fichier ne quitte pas le cache.
        int rate = 48000;
        short[] pcm = new short[rate * 2];
        String quiet = inspectAac(pcm, rate);
        assertTrue(quiet, quiet.startsWith("Piste silencieuse"));
        short[] pattern = new short[rate];
        assertEquals(-1, LiveCheck.mix(pattern, pattern.length, 0, rate));
        System.arraycopy(pattern, 0, pcm, rate / 3, pattern.length);
        String heard = inspectAac(pcm, rate);
        assertTrue(heard, heard.startsWith("Les trois notes de Pluthor sont dans la capture"));
    }

    private static String inspectAac(short[] pcm, int rate) throws Exception {
        Context context = app();
        File directory = new File(context.getCacheDir(), "updates");
        assertTrue(directory.mkdirs() || directory.isDirectory());
        File audio = File.createTempFile("audio-test-", ".m4a", directory);
        try {
            encodeAac(audio, pcm, rate);
            Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", audio);
            return CaptureCheck.inspect(context, uri);
        } finally {
            audio.delete();
        }
    }

    private static void encodeAac(File audio, short[] pcm, int rate) throws Exception {
        MediaFormat format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1);
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        format.setInteger(MediaFormat.KEY_BIT_RATE, 96000);
        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            MediaMuxer muxer = new MediaMuxer(audio.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            try {
                int track = -1, pos = 0;
                boolean ended = false;
                long deadline = SystemClock.elapsedRealtime() + 20_000;
                long firstPts = Long.MIN_VALUE;
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                while (true) {
                    assertTrue("Délai AAC dépassé", SystemClock.elapsedRealtime() < deadline);
                    int slot = ended ? -1 : encoder.dequeueInputBuffer(5000);
                    if (slot >= 0) {
                        ByteBuffer in = encoder.getInputBuffer(slot);
                        in.clear();
                        int count = Math.min(1024, Math.min(in.remaining() / 2, pcm.length - pos));
                        ended = count == 0;
                        in.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, pos, count);
                        encoder.queueInputBuffer(slot, 0, count * 2, pos * 1_000_000L / rate,
                            ended ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                        pos += count;
                    }
                    int output = encoder.dequeueOutputBuffer(info, 5000);
                    if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = muxer.addTrack(encoder.getOutputFormat());
                        muxer.start();
                    } else if (output >= 0) {
                        if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            // Un encodeur AAC peut avancer sa première trame pour compenser son délai.
                            if (firstPts == Long.MIN_VALUE) firstPts = info.presentationTimeUs;
                            info.presentationTimeUs -= firstPts;
                            muxer.writeSampleData(track, encoder.getOutputBuffer(output), info);
                        }
                        encoder.releaseOutputBuffer(output, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                    }
                }
                muxer.stop();
            } finally {
                muxer.release();
            }
        } finally {
            encoder.release();
        }
    }
}
