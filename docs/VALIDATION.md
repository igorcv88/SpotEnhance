# SpotEnhance — validation status (2026-12-31)

## Device

Samsung `SM-S938B`, Android 17 (SDK 37), One UI `90000`, 1440x3120 with a 120 Hz mode. Spotify
`9.2.14.2576` (150226544), installed from the Play Store. No `su`, no LSPosed or LSPatch.

**The module was not loaded into Spotify.** Nothing on this phone can load it, and the phone was in
use, so no app was launched and no input was injected.

## Verified on the device

| Check | Method | Result |
|---|---|---|
| Installed APK matches the pinned profile | `base.apk` pulled read-only | SHA-256 `c9afd411b92e51c3…` matches `Profile_9_2_14_2576` |
| Hook and reflection targets | `tools/check_profile_targets.py` | 22/22 present (also 22/22 in the local `9.1.94` APK) |
| Resource ids used by PRs C, D and E | `aapt2 dump resources` | 19/19 present in `9.2.14` |
| AGSL lens shader on the real GPU | `tools/lens_probe` | compiles; all three styles and both lens profiles blur |
| Perfetto accepts `tools/perf/spotenhance.pbtx` | 200 ms recording, deleted unread | exit 0 |

### Off-screen lens timing

Wall time from `syncAndDraw` to the delivered buffer, 1440x600 target, lens layers re-recorded every
frame, 300 frames paced at 8 ms, five repetitions per case:

| Lenses | p50 | p95 |
|---|---|---|
| 0 | 0.7–1.0 ms | 1.3–6.3 ms |
| 1 | 1.6–2.6 ms | 3.7–7.3 ms |
| 3 | 3.8–5.3 ms | 7.8–9.9 ms |

This is **not** Spotify frame overrun and cannot pass or fail the +0.5 ms target. It does show that
a re-recorded lens is not free (about 1.5 ms of median pipeline time each here), so the target is at
risk while scrolling with several lenses and must be measured with the module loaded.

Each lens takes 3.3–5.1 MiB of the 16 MiB offscreen budget at 1320x300, plus its backdrop. Lenses
that do not fit fall back to a flat wash.

## Regression matrix

"Unit" means an automated JVM test covers it. Every row still needs the device.

| Area | Expected with the module on | Unit | Device |
|---|---|---|---|
| Playback, transport controls, queue editing | unchanged; only backgrounds are replaced | clicks in sheets | open |
| Ads, account, Premium, DRM, eligibility | no hook touches them | cosmetic allowlist | open |
| Create and Premium tabs | present and clickable | no | open |
| Unsupported version or other process | no hooks, native UI | yes | open |
| Each kill switch and the master switch | that surface stays native after restart | headers, sheets, lyrics | open |
| Navbar and mini-player | one lens each; restored on stop | yes | open |
| Now Playing chrome and tint | capsules, footer, video stays native | yes | open |
| Page headers | glass bars; lists and Compose untouched | yes | open |
| Sheets and queue | drag, swipe dismiss, IME, back | restore and dismiss | open |
| Lyrics | native lyrics inside a card; no new access | yes | open |
| Accessibility | same TalkBack order and labels, readable contrast | content description | open |
| Rotation, split screen, background and return | no stale or missing glass | partly | open |
| Zero backdrop recordings while idle | `backdrop_records.sql` prints 0 | no | open |
| p95 overrun within baseline + 0.5 ms | `analyze_overrun.py` passes | analyzer only | open |
| Memory and thermal over five runs | no growth, thermal status 0 | no | open |

## To finish the validation

1. Load the module: root plus LSPosed, or a rootless patcher such as LSPatch. A rootless patcher
   means replacing the Play Store Spotify, which removes its login and downloads, and its behaviour
   on Android 17 has not been checked. That choice belongs to the owner of the phone.
2. Walk the matrix above.
3. Run `tools/perf` (see its README). The collection script and SQL have not been run against a real
   trace yet.
4. Sign off before any release.
