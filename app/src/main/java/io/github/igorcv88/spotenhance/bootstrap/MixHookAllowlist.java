package io.github.igorcv88.spotenhance.bootstrap;

import java.util.Map;

/**
 * The only non-cosmetic targets the module may hook, as exact descriptors. Kept apart from
 * {@link CosmeticHookAllowlist} so that list keeps rejecting every playback domain.
 */
public final class MixHookAllowlist {
    /** Descriptor to whether the hook may change the host's arguments or result. */
    private static final Map<String, Boolean> TARGETS = Map.of(
            "Lp/dd8;->d0(Lcom/spotify/player/esperanto/proto/EsSignalRequest$SignalRequest;Lp/uxo;)Ljava/lang/Object;",
            true,
            "Lp/enh0;-><init>(Ljava/lang/String;ILjava/lang/String;Lp/i0r1;ZLjava/util/List;Ljava/util/Map;Lp/ltb1;Ljava/lang/String;ZZZZLp/xkf1;Lp/xkf1;Lp/z1p0;Lp/bl40;)V",
            true,
            "Lp/orh0;->v(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lp/fqd;Lp/uxo;)Ljava/lang/Object;",
            true,
            "Lp/dd8;->p(Lcom/spotify/automix/esperanto/proto/EsAutomix$GetComputedTransitionsRequest;Lp/uxo;)Ljava/lang/Object;",
            true,
            "Lp/p6j0;->k(Ljava/lang/Throwable;)V",
            false,
            "Lp/pl40;-><init>(Lp/cl40;ZLjava/lang/String;Lp/br70;Lp/y620;Lp/y620;Ljava/util/Map;)V",
            false,
            "Lp/km40;->d(Ljava/lang/String;Lp/zl40;)Lp/hm40;",
            true,
            "Lcom/spotify/player/model/AutoValue_PlayerState$Builder;->build()Lcom/spotify/player/model/PlayerState;",
            false);

    private MixHookAllowlist() {}

    public static boolean isAllowed(String descriptor, boolean mutating) {
        Boolean mayMutate = descriptor == null ? null : TARGETS.get(descriptor);
        return mayMutate != null && (mayMutate || !mutating);
    }
}
