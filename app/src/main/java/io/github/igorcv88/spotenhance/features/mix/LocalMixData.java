package io.github.igorcv88.spotenhance.features.mix;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;

import io.github.igorcv88.spotenhance.compat.ReflectionProfile;

/** Turns an analysis into Spotify's own beat and waveform objects. */
final class LocalMixData {
    /** Catalog waveforms say 44100 here, presumably the sample rate. */
    private static final int WAVEFORM_RATE = 44100;

    private final Constructor<?> beats;
    private final Constructor<?> beat;
    private final Constructor<?> waveform;
    private final Constructor<?> level;

    LocalMixData(ClassLoader loader, ReflectionProfile profile) throws ReflectiveOperationException {
        beats = (Constructor<?>) profile.resolveMethod("mix.trackBeats", loader);
        beat = (Constructor<?>) profile.resolveMethod("mix.trackBeat", loader);
        waveform = (Constructor<?>) profile.resolveMethod("mix.trackWaveform", loader);
        level = (Constructor<?>) profile.resolveMethod("mix.waveformLevel", loader);
    }

    boolean provides(Class<?> wanted) {
        return wanted == beats.getDeclaringClass() || wanted == waveform.getDeclaringClass();
    }

    /** Returns null for beats when the track has none worth showing. */
    Object create(Class<?> wanted, TrackAnalysis analysis) throws ReflectiveOperationException {
        if (wanted == waveform.getDeclaringClass()) {
            return waveform.newInstance(WAVEFORM_RATE, analysis.bucketMs(), levels(analysis.low()),
                    levels(analysis.mid()), levels(analysis.high()));
        }
        if (!analysis.hasBeats()) return null;
        BeatGrid grid = analysis.grid();
        float confidence = (float) grid.confidence();
        ArrayList<Object> list = new ArrayList<>();
        for (int i = 0; i < analysis.beatCount() && analysis.beatMs(i) < analysis.durationMs(); i++) {
            boolean last = i + 1 == analysis.beatCount();
            float seconds = (float) ((last ? grid.periodMs() : analysis.beatMs(i + 1) - analysis.beatMs(i)) / 1000);
            int position = analysis.beatInBar(i);
            list.add(beat.newInstance((float) (analysis.beatMs(i) / 1000), seconds, confidence,
                    position == 1 ? confidence : 0f, position));
        }
        // The transition of a local pair has no hash either, so the two agree.
        return beats.newInstance(TrackAnalysis.BEATS_PER_BAR, "", list);
    }

    private ArrayList<Object> levels(byte[] values) throws ReflectiveOperationException {
        Object[] shared = new Object[256];
        ArrayList<Object> list = new ArrayList<>(values.length);
        for (byte value : values) {
            int index = value & 0xFF;
            if (shared[index] == null) shared[index] = level.newInstance(value);
            list.add(shared[index]);
        }
        return list;
    }

    boolean isWaveform(Object data) {
        return waveform.getDeclaringClass().isInstance(data);
    }

    /** Numbers and sizes only, to compare our waveform with a real one. */
    String describe(Object data) throws IllegalAccessException {
        StringBuilder text = new StringBuilder();
        for (Field field : data.getClass().getDeclaredFields()) {
            field.setAccessible(true);
            Object content = field.get(data);
            text.append(field.getName()).append('=')
                    .append(content instanceof ArrayList<?> list ? "size " + list.size() : content).append(' ');
        }
        return text.toString().trim();
    }
}
