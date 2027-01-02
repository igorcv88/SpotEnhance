package io.github.igorcv88.spotenhance.features.mix;

import android.content.res.AssetFileDescriptor;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Decodes the first audio track of a file with the platform codecs, one buffer at a time. */
public final class PcmDecoder implements AutoCloseable {
    private static final long STALL_MS = 5000;

    private final AssetFileDescriptor file;
    private final MediaExtractor extractor = new MediaExtractor();
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private final long startUs;
    private MediaCodec codec;
    private int sampleRate;
    private int channels;
    private boolean floats;
    private ByteBuffer output;
    private int outputIndex = -1;
    private long framesToSkip = -1;
    private boolean inputDone;
    private boolean outputDone;

    private PcmDecoder(AssetFileDescriptor file, double startMs) {
        this.file = file;
        this.startUs = Math.round(startMs * 1000);
    }

    /** Takes ownership of {@code file}, also when opening fails. */
    public static PcmDecoder open(AssetFileDescriptor file, double startMs) throws IOException {
        PcmDecoder decoder = new PcmDecoder(file, startMs);
        try {
            decoder.prepare();
            return decoder;
        } catch (IOException | RuntimeException failure) {
            decoder.close();
            throw failure instanceof IOException io ? io : new IOException("Unsupported audio file", failure);
        }
    }

    private void prepare() throws IOException {
        extractor.setDataSource(file);
        MediaFormat format = null;
        for (int i = 0; i < extractor.getTrackCount() && format == null; i++) {
            MediaFormat candidate = extractor.getTrackFormat(i);
            String mime = candidate.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("audio/")) {
                extractor.selectTrack(i);
                format = candidate;
            }
        }
        if (format == null) throw new IOException("No audio track");
        if (startUs > 0) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
        codec.configure(format, null, null, 0);
        codec.start();
        // The decoder, not the container, knows the real rate (HE-AAC doubles it).
        nextOutput();
        if (sampleRate == 0) throw new IOException("No audio in the file");
    }

    public int sampleRate() {
        return sampleRate;
    }

    /** Fills {@code stereo} with up to {@code frames} frames; returns their number, or -1 at the end. */
    public int read(float[] stereo, int frames) throws IOException {
        try {
            while (output == null || !output.hasRemaining()) {
                if (outputDone) return -1;
                nextOutput();
            }
            int frameBytes = channels * (floats ? 4 : 2);
            int count = Math.min(frames, output.remaining() / frameBytes);
            int second = channels > 1 ? 1 : 0;
            int at = output.position();
            for (int i = 0; i < count; i++, at += frameBytes) {
                stereo[2 * i] = sample(at, 0);
                stereo[2 * i + 1] = sample(at, second);
            }
            output.position(count == 0 ? output.limit() : at);
            return count;
        } catch (IllegalStateException failure) {
            throw new IOException("Decoding failed", failure);
        }
    }

    private float sample(int frame, int channel) {
        return floats ? output.getFloat(frame + 4 * channel)
                : output.getShort(frame + 2 * channel) / 32768f;
    }

    /** Advances to the next output buffer with audio at or after the requested start. */
    private void nextOutput() throws IOException {
        releaseOutput();
        long deadline = SystemClock.elapsedRealtime() + STALL_MS;
        while (!outputDone) {
            feed();
            int index = codec.dequeueOutputBuffer(info, 10_000);
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                applyFormat(codec.getOutputFormat());
            } else if (index >= 0) {
                outputIndex = index;
                outputDone = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                if (sampleRate == 0) applyFormat(codec.getOutputFormat());
                output = codec.getOutputBuffer(index);
                if (output == null) throw new IOException("Decoder returned no buffer");
                output.order(ByteOrder.nativeOrder());
                output.limit(info.offset + info.size).position(info.offset);
                if (info.size > 0) skipToStart();
                if (output.hasRemaining()) return;
                releaseOutput();
                deadline = SystemClock.elapsedRealtime() + STALL_MS;
            } else if (SystemClock.elapsedRealtime() > deadline) {
                throw new IOException("Decoder stalled");
            }
        }
    }

    private void feed() {
        while (!inputDone) {
            int index = codec.dequeueInputBuffer(0);
            if (index < 0) return;
            ByteBuffer input = codec.getInputBuffer(index);
            int size = input == null ? -1 : extractor.readSampleData(input, 0);
            if (size < 0) {
                inputDone = true;
                codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            } else {
                codec.queueInputBuffer(index, 0, size, extractor.getSampleTime(), 0);
                extractor.advance();
            }
        }
    }

    private void applyFormat(MediaFormat format) throws IOException {
        int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        int count = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        int encoding = format.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
        if (sampleRate != 0 && rate != sampleRate) throw new IOException("Sample rate changes mid-file");
        if (encoding != AudioFormat.ENCODING_PCM_16BIT && encoding != AudioFormat.ENCODING_PCM_FLOAT) {
            throw new IOException("Unsupported PCM encoding " + encoding);
        }
        sampleRate = rate;
        channels = count;
        floats = encoding == AudioFormat.ENCODING_PCM_FLOAT;
    }

    /** Seeking lands on an earlier packet; its timestamp says how much to drop. */
    private void skipToStart() {
        if (framesToSkip < 0) {
            framesToSkip = startUs <= 0 ? 0
                    : Math.max(0, Math.round((startUs - info.presentationTimeUs) * (double) sampleRate / 1e6));
        }
        int frameBytes = channels * (floats ? 4 : 2);
        long skip = Math.min(framesToSkip, output.remaining() / frameBytes);
        output.position(output.position() + (int) skip * frameBytes);
        framesToSkip -= skip;
    }

    private void releaseOutput() {
        output = null;
        if (outputIndex >= 0) codec.releaseOutputBuffer(outputIndex, false);
        outputIndex = -1;
    }

    @Override
    public void close() {
        output = null;
        if (codec != null) codec.release();
        codec = null;
        outputDone = true;
        extractor.release();
        try {
            file.close();
        } catch (IOException ignored) {
            // Read-only descriptor: nothing can be lost.
        }
    }
}
