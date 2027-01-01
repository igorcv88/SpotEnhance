# How the official Mix works (Spotify 9.1.94.1929)

Static analysis with JADX and the protobuf descriptors embedded in `liborbit-jni-spotify.so`. Nothing
here was observed at run time. Class names are obfuscated and change with every build; they have not
been checked in 9.2.14.

## Findings

1. **The gate is per item and comes with the playlist data.** `p.dlj0.d()` reads the item attributes
   `not-mixable` and `not-mixable.reason` (`free`, `opt-out`, `entity-kind`). `p.zmj0` uses the result
   of both neighbours to enable the transition row; `p.vy21.p()` is another user. Which value a local
   file gets is not known.
2. **A transition is one client-side message.** `spotify.automix.proto.Transition` holds the overlap
   (`start_a_ms`, `start_b_ms`, `duration_ms`, `duration_bars`, speeds, BPM, both URIs) and the preset
   with optional curves for volume, three-band EQ, filter, echo, reverb, delay, loop blocks and
   jogwheel. The message does not limit where in a track the overlap lies. Where the editor enforces
   its position limit was not found.
3. **The editor preview takes both tracks and the recipe from the client.** `p.srj0.d()` plays the
   context `spotify:mixing:preview` and sends the player signal `automix-preview` with a base64
   `Preview` (`track_uri_1`, `track_uri_2`, `transition_recipe`, item speeds).
4. **The saved recipe travels as item metadata** `automix.auto_transition_recipe` (base64
   `Transition`). `p.igf1.d()` rejects it unless both of its ids match the two neighbours.
5. **The native player has metadata keys for the whole effect chain**: `audio.fade_in_start_time`,
   `audio.fade_out_eq_low_gain_curves`, `audio.fade_in_filter_cutoff_curves`, reverb, echo, delay and
   more. It contains the Rubber Band time stretcher and resolves local files itself
   (`MediaResolutionLocalFile`).
6. **Auto needs analysis that local files lack.** Strings show scoring by cue points, key, genre,
   vocal activity, beats and downbeats; `GetComputedTransitions` takes only URIs and speeds. The
   inputs are extended-metadata records (`Mixability`, `Beats`, `VocalActivity`, `TrackSections`,
   `Cuepoints`, `ThreeBandWaveforms`).
7. **Saving goes to the server** (`set-transition` signal, `mix-list-lens/api/v0/store-transition`).

## What this changes in the X0 decision

X0 concluded that local mixing had to be independent. That holds for a *supported* path, but findings
2, 3 and 5 show that a hook inside Spotify might drive the official engine with a local track.

Undecided until tried in a hooked Spotify: does the native player accept `spotify:local:` in `Preview`,
and does it apply a recipe to a local neighbour during normal playlist playback?
