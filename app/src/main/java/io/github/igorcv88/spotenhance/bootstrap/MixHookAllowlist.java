package io.github.igorcv88.spotenhance.bootstrap;

import java.util.Map;

/**
 * The only non-cosmetic targets the module may hook, as exact descriptors. Kept apart from
 * {@link CosmeticHookAllowlist} so that list keeps rejecting every playback domain.
 */
public final class MixHookAllowlist {
    /** Descriptor to whether the hook may change what the host sends. */
    private static final Map<String, Boolean> TARGETS = Map.of(
            "Lp/dd8;->d0(Lcom/spotify/player/esperanto/proto/EsSignalRequest$SignalRequest;Lp/uxo;)Ljava/lang/Object;",
            true,
            "Lcom/spotify/player/model/AutoValue_PlayerState$Builder;->build()Lcom/spotify/player/model/PlayerState;",
            false);

    private MixHookAllowlist() {}

    public static boolean isAllowed(String descriptor, boolean mutating) {
        Boolean mayMutate = descriptor == null ? null : TARGETS.get(descriptor);
        return mayMutate != null && (mayMutate || !mutating);
    }
}
