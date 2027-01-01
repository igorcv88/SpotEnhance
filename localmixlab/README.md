# LocalMixLab

Mixes two audio files you pick from the phone. It is a separate app (`io.github.igorcv88.localmixlab`,
Android 13+) that requests no permissions, does not touch Spotify and cannot use catalog tracks. X0
found no supported way to do this inside the official Mix editor; see
`../docs/x0/X0_LOCAL_MIX_INVESTIGATION.md`.

```bash
./gradlew :lab:testDebugUnitTest :lab:lintDebug :lab:assembleDebug :lab:assembleRelease
adb install lab/build/outputs/apk/debug/lab-debug.apk
```

## Use

1. Choose track A and track B. Each is analysed once; the result is cached by content hash.
2. Check the BPM and first beat. **Correct beats** overrides them, including half and double tempo.
3. Move the entry of B, its cue point and the length in beats, then **Play transition**.
4. The transition and the playback position are saved automatically, one per pair of files.
   **Resume** continues from where it stopped, also after the app was closed.

Playback stops when the app leaves the screen.

## How it works

- `analysis/`: streaming BPM and beat-offset detection, a waveform of at most 2048 buckets and the
  cache. Samples are never kept. The grid has one constant tempo, so music that drifts needs manual
  correction. Musical key is not detected.
- `mix/`: the plan, its store, and a 48 kHz renderer. B is played up to 8 % faster or slower to match
  A, which also shifts its pitch, and returns to its own tempo over 8 s after the overlap.
- `TrackLoader` tells missing files, withdrawn access and undecodable files apart. A file whose
  content changed gets a new transition instead of the old offsets.
- `LoadPolicy`: from thermal status *severe*, playback and analysis stop; at *moderate* or in battery
  saver the playhead updates 4 times a second instead of 30.

## Status

| Stage | Verified | Still open |
|---|---|---|
| X1 | BPM and every beat offset of the 90, 120 and 150 BPM click tracks; 22.05, 44.1 and 48 kHz; noise, silence, cache and correction. On the SM-S938B: WAV and AAC click tracks through its own decoders | Real music |
| X2 | Rendered beats of both tracks within 1 ms in the overlap; resuming mid-mix; plans reopened by a new activity from disk. On the SM-S938B: exact seeking, and mixes rendered over 50 times faster than real time | **Listening on the device**; killing the real process and reopening |
| X3 | Missing, withdrawn and changed files and the thermal rule, with simulated providers and sensors | The same on the phone; battery; **five matched Perfetto runs, so there is no p95 or p99 yet** |

Until the open items are done, X2 and X3 do not meet their acceptance criteria and the experiment
stays separate. No CI job builds this project.

## Finishing X2 and X3 on the phone

1. `../tools/x3/probe/run.sh`: silent check of decoding, seeking, analysis and rendering speed. Passed on the
   SM-S938B on 2026-12-31.
2. Listen to a transition. Then run `adb shell am kill io.github.igorcv88.localmixlab` with the app in
   the background and reopen it: the same transition and position must return.
3. Delete one of the files, and separately clear the app's file access, and reopen: the track must
   say what happened.
4. Frame timing at 120 Hz, with the phone cool. Target: p95 overrun while a mix plays at most 0.5 ms
   above the silent runs.

```bash
tools/x3/perf/collect_perfetto.sh baseline results   # from the repository root, app open and silent
tools/x3/perf/collect_perfetto.sh playing results    # after pressing Play transition
for t in results/*.pftrace; do trace_processor_shell -q tools/x3/perf/frame_overrun.sql "$t" > "${t%.pftrace}.csv"; done
python tools/x3/perf/analyze_overrun.py --baseline results/baseline[1-5].csv --playing results/playing[1-5].csv
```

The `*-state.txt` files next to the traces hold the thermal status, battery level and temperature
before and after each run. Neither the collection script nor the query has run against a device yet.
