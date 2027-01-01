package io.github.igorcv88.spotenhance.features.library;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.SystemClock;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Writes stereo audio to an M4A file with the platform encoder. */
final class AacFile implements AutoCloseable {
    private static final int BIT_RATE = 256_000;
    private static final int FRAME_BYTES = 4;
    private static final long STALL_MS = 5000;

    private final int sampleRate;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private final MediaCodec codec;
    private final MediaMuxer muxer;
    private int track = -1;
    private long written;
    private boolean finished;

    AacFile(File file, int sampleRate) throws IOException {
        this.sampleRate = sampleRate;
        MediaFormat format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 2);
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        format.setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE);
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            muxer = new MediaMuxer(file.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        } catch (IOException | RuntimeException failure) {
            codec.release();
            throw failure;
        }
    }

    void write(float[] stereo) throws IOException {
        for (int at = 0; at < stereo.length; ) {
            int index = input();
            ByteBuffer buffer = codec.getInputBuffer(index);
            if (buffer == null) throw new IOException("Encoder returned no buffer");
            buffer.clear();
            buffer.order(ByteOrder.nativeOrder());
            int frames = Math.min(buffer.remaining() / FRAME_BYTES, (stereo.length - at) / 2);
            for (int end = at + 2 * frames; at < end; at++) {
                buffer.putShort((short) Math.round(Math.max(-1f, Math.min(1f, stereo[at])) * 32767f));
            }
            codec.queueInputBuffer(index, 0, frames * FRAME_BYTES, time(), 0);
            written += frames;
            drain(false);
        }
    }

    void finish() throws IOException {
        codec.queueInputBuffer(input(), 0, 0, time(), MediaCodec.BUFFER_FLAG_END_OF_STREAM);
        drain(true);
        if (track < 0) throw new IOException("Nothing was encoded");
        muxer.stop();
        finished = true;
    }

    private long time() {
        return written * 1_000_000 / sampleRate;
    }

    private int input() throws IOException {
        long deadline = SystemClock.elapsedRealtime() + STALL_MS;
        while (SystemClock.elapsedRealtime() < deadline) {
            int index = codec.dequeueInputBuffer(10_000);
            if (index >= 0) return index;
            drain(false);
        }
        throw new IOException("Encoder stalled");
    }

    private void drain(boolean toTheEnd) throws IOException {
        long deadline = SystemClock.elapsedRealtime() + STALL_MS;
        while (true) {
            int index = codec.dequeueOutputBuffer(info, toTheEnd ? 10_000 : 0);
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
            } else if (index >= 0) {
                ByteBuffer buffer = codec.getOutputBuffer(index);
                boolean setup = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                if (buffer != null && info.size > 0 && !setup) muxer.writeSampleData(track, buffer, info);
                codec.releaseOutputBuffer(index, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
                deadline = SystemClock.elapsedRealtime() + STALL_MS;
            } else if (!toTheEnd) {
                return;
            } else if (SystemClock.elapsedRealtime() > deadline) {
                throw new IOException("Encoder stalled");
            }
        }
    }

    @Override
    public void close() {
        codec.release();
        try {
            muxer.release();
        } catch (IllegalStateException incomplete) {
            // Releasing an unfinished file complains; the caller already has the reason.
            if (finished) throw incomplete;
        }
    }
}
