# Independent local audio work

> X1 and X2 are implemented in `localmixlab/`, X3 tooling in `tools/x3/`. What is verified and what
> still needs the phone is listed in `localmixlab/README.md`. The text below is the original brief.

From the repository root run `python -m unittest discover -s tools/x0`. Run `python tools/x0/generate_synthetic_fixtures.py` in a fresh output directory using the absolute script path to create fixtures. Existing same-name files there are replaced.

X1 should analyze user-selected SAF files off the main thread. Compare BPM and beat offsets against the synthetic clicks, bound waveform memory, cache by hash and allow manual correction. Clicks cannot validate key detection.

X2 should run LocalMixLab in a separate app process outside Spotify. Verify audible transitions and save and resume local plans. Never read catalog audio or modify official playlists.

X3 should test missing files, revoked grants, thermal load and battery on SM-S938B. Compare five matched Perfetto runs at 120 Hz (8.33 ms per frame), reporting p95 and p99. Reject a visual p95 overrun increase above 0.5 ms versus baseline. Keep separate or close the experiment.
