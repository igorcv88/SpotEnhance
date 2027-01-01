# Handoff: X1, X2 and X3 (independent local mixing)

> Executed on branch `pr-x`; its current state is in `localmixlab/README.md` there. The text below is
> the original brief.

Read first, on branch `pr-x0` (worktree `C:\Users\igorv\SpotEnhance-x0`):
`docs/x0/X0_LOCAL_MIX_INVESTIGATION.md`, `docs/x0/HANDOFF_X.md`, `tools/x0/`.

## Where things stand

- `pr-x0` (`b594903`) is local only: never pushed, no PR. It branches from `main`, not from the
  visual stack, and must stay that way.
- X0 verdict, from static analysis of `9.1.94.1929` and `9.2.14.2576`: no supported host path feeds
  local analysis into the official Mix editor while keeping the `spotify:local` identity. X1 and X2
  therefore build a separate `LocalMixLab`.
- The five pairings in the X0 table are predictions. None has been tried on a device.
- No X1, X2 or X3 code exists.

## Scope

| Stage | Build | Done when |
|---|---|---|
| X1 | Analysis of user-selected SAF files, off the main thread: BPM, beat offsets, bounded waveform memory, cache by content hash, manual correction | Synthetic click fixtures give the expected BPM and offsets. Clicks cannot validate key detection; use other fixtures or leave key out |
| X2 | `LocalMixLab` in its own app process: audible transitions, save and resume local plans | Transitions verified by ear on the device; plans survive process death |
| X3 | Missing files, revoked grants, thermal load, battery, five matched Perfetto runs at 120 Hz | p95 and p99 reported; reject the track, or keep it separate, if visual p95 overrun grows by more than 0.5 ms |

## Hard limits

No catalog audio, no official playlist writes, no spoofed track ids, no eligibility, entitlement,
account, region or DRM changes, no background player inside `com.spotify.music`, no `INTERNET`
permission in the settings app. Do not copy code from unlicensed projects; keep GPL-3.0-only,
`NOTICE` and `docs/PROVENANCE_LEDGER.md` up to date.

## Facts that affect the work

- Phone: `SM-S938B`, Android 17, no root, stock Spotify. `LocalMixLab` needs neither root nor a
  hooking framework; anything that must run inside Spotify cannot be tested there today.
- Local toolchain: JDK 17, Android SDK platforms 34–37, `adb` present, no emulator image.
- `./gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease` is
  the gate. Robolectric is pinned to SDK 34; AGSL needs `@Config(sdk = 35)`.
- CI can fail with `HTTP response code: 429` while Robolectric downloads `android-all` from Maven
  Central. It hit two push runs on 2026-12-31; `gh run rerun <id> --failed` passed on the same
  commits. Any other failure is real.
- The repository uses SHA-256 object ids. CI publishes a signed preview APK on each non-`main` push,
  kept 24 hours. Do not change the workflow or secrets.
- `tools/perf/analyze_overrun.py` can be reused for X3 once the process name in
  `frame_overrun.sql` points at the lab app.
- Visual stack: `pr-a` to `pr-f`, since consolidated into `pr-a-f`, not merged. See `docs/VALIDATION.md` for
  its open device work.
