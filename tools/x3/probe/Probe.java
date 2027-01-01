package io.github.igorcv88.localmixlab.probe;

import android.content.res.AssetFileDescriptor;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import io.github.igorcv88.localmixlab.analysis.BeatGrid;
import io.github.igorcv88.localmixlab.analysis.TrackAnalysis;
import io.github.igorcv88.localmixlab.analysis.TrackAnalyzer;
import io.github.igorcv88.localmixlab.audio.PcmDecoder;
import io.github.igorcv88.localmixlab.audio.PcmStream;
import io.github.igorcv88.localmixlab.mix.MixPlan;
import io.github.igorcv88.localmixlab.mix.MixRenderer;
import io.github.igorcv88.localmixlab.mix.TransitionPlanner;

/** Silent check of decoding, analysis, seeking and rendering with the device's own codecs. */
public final class Probe {
    private static final int RATE = 44100;
    private static final int SECONDS = 60;
    private static int failures;

    public static void main(String[] args) throws Exception {
        File directory = new File(args[0]);
        File wavA = track(directory, "a.wav", 127.3, 211, false);
        File wavB = track(directory, "b.wav", 124, 90, false);
        File aacA = track(directory, "a.m4a", 127.3, 211, true);
        File aacB = track(directory, "b.m4a", 124, 90, true);
        mix(analyse(wavA, 127.3, 211), analyse(wavB, 124, 90), wavA, wavB);
        mix(analyse(aacA, 127.3, 211), analyse(aacB, 124, 90), aacA, aacB);
        seek(wavA);
        seek(aacA);
        System.out.println(failures == 0 ? "PROBE PASS" : "PROBE FAIL " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(boolean ok, String what) {
        if (!ok) failures++;
        System.out.println((ok ? "ok    " : "FAIL  ") + what);
    }

    private static PcmStream open(File file, double ms) throws java.io.IOException {
        return PcmDecoder.open(new AssetFileDescriptor(
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0,
                AssetFileDescriptor.UNKNOWN_LENGTH), ms);
    }

    private static short[] clicks(double bpm, double firstMs) {
        short[] mono = new short[RATE * SECONDS];
        for (int k = 0; ; k++) {
            int start = (int) Math.round(firstMs * RATE / 1000 + k * RATE * 60 / bpm);
            if (start >= mono.length) return mono;
            for (int i = 0; i < 441 && start + i < mono.length; i++) {
                mono[start + i] = (short) ((441 - i) * 54 * (i / 44 % 2 == 0 ? 1 : -1));
            }
        }
    }

    private static File track(File directory, String name, double bpm, double first, boolean aac)
            throws Exception {
        short[] mono = clicks(bpm, first);
        ByteBuffer pcm = ByteBuffer.allocate(mono.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (short s : mono) pcm.putShort(s).putShort(s);
        pcm.flip();
        File file = new File(directory, name);
        if (aac) encode(pcm, file);
        else try (FileOutputStream out = new FileOutputStream(file)) {
            ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
            header.put("RIFF".getBytes()).putInt(36 + pcm.limit()).put("WAVEfmt ".getBytes()).putInt(16)
                    .putShort((short) 1).putShort((short) 2).putInt(RATE).putInt(RATE * 4)
                    .putShort((short) 4).putShort((short) 16).put("data".getBytes()).putInt(pcm.limit());
            out.write(header.array());
            out.write(pcm.array());
        }
        return file;
    }

    private static void encode(ByteBuffer pcm, File file) throws Exception {
        MediaFormat format = MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 2);
        format.setInteger(MediaFormat.KEY_BIT_RATE, 192_000);
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        MediaCodec codec = MediaCodec.createEncoderByType("audio/mp4a-latm");
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        codec.start();
        MediaMuxer muxer = new MediaMuxer(file.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        int track = -1;
        boolean sent = false;
        while ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0) {
            int in = sent ? -1 : codec.dequeueInputBuffer(1000);
            if (in >= 0) {
                ByteBuffer buffer = codec.getInputBuffer(in);
                long us = pcm.position() / 4 * 1_000_000L / RATE;
                ByteBuffer part = pcm.slice();
                part.limit(Math.min(buffer.remaining() / 4 * 4, pcm.remaining()));
                int size = part.remaining();
                buffer.put(part);
                pcm.position(pcm.position() + size);
                sent = !pcm.hasRemaining();
                codec.queueInputBuffer(in, 0, size, us, sent ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
            }
            int out = codec.dequeueOutputBuffer(info, 1000);
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
            } else if (out >= 0) {
                if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    muxer.writeSampleData(track, codec.getOutputBuffer(out), info);
                }
                codec.releaseOutputBuffer(out, false);
            }
        }
        codec.release();
        muxer.stop();
        muxer.release();
    }

    private static TrackAnalysis analyse(File file, double bpm, double first) throws Exception {
        long started = SystemClock.elapsedRealtime();
        try (PcmStream audio = open(file, 0)) {
            TrackAnalyzer analyzer = new TrackAnalyzer(audio.sampleRate());
            float[] stereo = new float[8192];
            for (int n; (n = audio.read(stereo, 4096)) >= 0; ) {
                for (int i = 0; i < n; i++) stereo[i] = stereo[2 * i];
                analyzer.add(stereo, n);
            }
            TrackAnalysis result = analyzer.finish();
            BeatGrid grid = result.grid();
            check(grid != null && Math.abs(grid.bpm() - bpm) < 0.05,
                    file.getName() + " BPM " + bpm + " -> " + (grid == null ? "none" : grid.bpm()));
            // An AAC encoder may put padding before the audio. The mix plays the same decoded
            // stream, so the beat must match the click found there, not the one encoded.
            double heard = firstClickMs(file);
            System.out.printf("      %s first click encoded at %.1f ms, decoded at %.1f ms, signalled padding %s%n",
                    file.getName(), first, heard, padding(file));
            check(grid != null && Math.abs(grid.firstBeatMs() - heard) < 5,
                    file.getName() + " first beat " + heard + " -> " + (grid == null ? "none" : grid.firstBeatMs()));
            System.out.println("      " + SECONDS + " s analysed in "
                    + (SystemClock.elapsedRealtime() - started) + " ms, duration " + result.durationMs());
            return result;
        }
    }

    /** First sample above a quarter of full scale; the clicks start at 0.73. */
    private static double firstClickMs(File file) throws Exception {
        float[] mono = decode(file, 0, 2);
        for (int i = 0; i < mono.length; i++) {
            if (Math.abs(mono[i]) > 0.25f) return i * 1000.0 / RATE;
        }
        return Double.NaN;
    }

    private static String padding(File file) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(file.getPath());
            MediaFormat format = extractor.getTrackFormat(0);
            return format.containsKey(MediaFormat.KEY_ENCODER_DELAY)
                    ? format.getInteger(MediaFormat.KEY_ENCODER_DELAY) + " frames" : "none";
        } finally {
            extractor.release();
        }
    }

    /** Opening in the middle must give the same audio as decoding up to there. */
    private static void seek(File file) throws Exception {
        float[] whole = decode(file, 0, 40);
        for (double ms : new double[]{1234.5, 20_000, 31_337}) {
            float[] part = decode(file, ms, 3);
            int expected = (int) Math.round(ms * RATE / 1000);
            int best = 0;
            double bestError = Double.MAX_VALUE;
            for (int shift = -2500; shift <= 2500; shift++) {
                if (expected + shift < 0) continue;
                double error = 0;
                for (int i = 4410; i < 48510; i += 3) {
                    double d = part[i] - whole[expected + shift + i];
                    error += d * d;
                }
                if (error < bestError) {
                    bestError = error;
                    best = shift;
                }
            }
            check(Math.abs(best) <= 44, file.getName() + " seek to " + ms + " ms is off by " + best + " frames");
        }
    }

    private static float[] decode(File file, double ms, int seconds) throws Exception {
        float[] mono = new float[RATE * seconds];
        float[] stereo = new float[4096];
        try (PcmStream audio = open(file, ms)) {
            int at = 0;
            for (int n; at < mono.length && (n = audio.read(stereo, 2048)) >= 0; ) {
                for (int i = 0; i < n && at < mono.length; i++) mono[at++] = stereo[2 * i];
            }
        }
        return mono;
    }

    private static void mix(TrackAnalysis a, TrackAnalysis b, File fileA, File fileB) throws Exception {
        MixPlan plan = TransitionPlanner.propose(
                new TransitionPlanner.Side(new MixPlan.Track("a", "a", "a".repeat(64)), a.durationMs(), a.grid()),
                new TransitionPlanner.Side(new MixPlan.Track("b", "b", "b".repeat(64)), b.durationMs(), b.grid()), 16);
        long started = SystemClock.elapsedRealtimeNanos();
        long slowest = 0;
        long frames = 0;
        try (MixRenderer renderer = new MixRenderer(plan, 0,
                (track, ms) -> open(track.uri().equals("a") ? fileA : fileB, ms))) {
            short[] block = new short[2048];
            while (true) {
                long before = SystemClock.elapsedRealtimeNanos();
                int n = renderer.render(block, 1024);
                slowest = Math.max(slowest, SystemClock.elapsedRealtimeNanos() - before);
                if (n == 0) break;
                frames += n;
            }
        }
        double audioMs = frames / 48.0;
        double tookMs = (SystemClock.elapsedRealtimeNanos() - started) / 1e6;
        System.out.printf("      %s + %s: %.0f ms of audio in %.0f ms (%.0fx), slowest 21 ms block %.1f ms%n",
                fileA.getName(), fileB.getName(), audioMs, tookMs, audioMs / tookMs, slowest / 1e6);
        check(Math.abs(audioMs - (plan.fadeStartMs() + b.durationMs() - plan.cueMs())) < 1000, "mix length");
        check(slowest < 450e6, "every block fits the 500 ms output buffer");
    }
}
