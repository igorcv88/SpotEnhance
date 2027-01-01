# Can local files use the official Mix editor?

> Incomplete: see `MIX_INTERNALS.md`. A hook inside Spotify may be able to drive the official engine.

Decision: keep local mixing independent. Neither inspected build exposed a supported path for supplying local analysis while retaining the local URI. This is static evidence, without account or playback tests.

## Reproduction

Extract classes10.dex separately from each APK and run Android SDK `dexdump -d classes10.dex`. Inspect the class descriptors in the table and their string constants.

| Build and SHA-256 | Item mapper | Reason enum |
|---|---|---|
| 9.1.94.1929 a0a6fbe6b87249bd3de88f16b342cce233f94513d41a0f6f2a06558ba51a9304 | Lp/dlj0; | Lp/ftn0; |
| 9.2.14.2576 c9afd411b92e51c34d777e89d12e6c08aa05b6d72af529e5e02a3c5587f422bb | Lp/urp0; | Lp/fju0; |

Both enum initializers pair free with Free, opt-out with OptOut and entity-kind with EntityKind. There is no dedicated local constant. The actual reason assigned to a given file remains unverified.

## Contract review

The profile investigation recorded classes2.dex OpenedAudioFiles.toSpotifyLocalUri encoding artist, album, title and seconds in spotify:local. The newer STS route spotify:internal:local_files_import uses spotify.local_files_esperanto.proto.LocalFiles. Import alone supplies no evidence of catalog analysis.

Check playlist mix format, mix-type, set-transition and not-mixable separately. The editor consumes MixabilityTrait, ThreeBandWaveforms, TrackSections and Cuepoints. Native spotify.automix.esperanto.proto.Automix computes transitions using GetComputedTransitionsRequest and TrackPair. Persistence uses mix-list-lens/api/v0/store-transition and an etag. No requests were sent.

| Pair or condition | Expected behavior to verify on device |
|---|---|
| Eligible catalog pair | Control for editor and persistence |
| Catalog pair with only-auto | Manual editing unavailable |
| Catalog to local | Check missing analysis on destination |
| Local to catalog | Check missing analysis on source |
| Local to local including STS | Check both URIs and waveform availability |

Record only UI outcomes. Never change eligibility, identity or account state.
