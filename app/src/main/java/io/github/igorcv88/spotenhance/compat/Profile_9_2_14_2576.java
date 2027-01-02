package io.github.igorcv88.spotenhance.compat;

import java.util.LinkedHashMap;
import java.util.Map;

/** Pinned visual targets verified offline against Spotify 9.2.14.2576 (150226544, S25 Ultra). */
public final class Profile_9_2_14_2576 extends ReflectionProfile {
    public static final String VERSION_NAME = "9.2.14.2576";
    public static final long VERSION_CODE = 150226544L;
    public static final String BASE_SHA256_PREFIX = "c9afd411b92e";

    public Profile_9_2_14_2576() {
        super(VERSION_NAME, VERSION_CODE, BASE_SHA256_PREFIX, buildMethods(), buildFields());
    }

    private static Map<String, VisualTarget.MethodTarget> buildMethods() {
        Map<String, VisualTarget.MethodTarget> m = new LinkedHashMap<>();
        putMethod(m, "main.activity",
                "Lcom/spotify/music/SpotifyMainActivity;->onCreate(Landroid/os/Bundle;)V");
        putMethod(m, "mini.backgroundSet",
                "Lcom/spotify/mainlayout/ui/view/containers/MainLayoutContentContainerView;->setBackgroundColor-8_81llA(J)V");
        putMethod(m, "mini.backgroundGet",
                "Lcom/spotify/mainlayout/ui/view/containers/MainLayoutContentContainerView;->getBackgroundColor-0d7_KjU()J");
        putMethod(m, "mini.cornerRadiusGet",
                "Lcom/spotify/mainlayout/ui/view/containers/MainLayoutContentContainerView;->getCornerRadius-D9Ej5fM()F");
        putMethod(m, "navigation.gradient",
                "Lcom/spotify/mainlayout/ui/view/gradient/MainLayoutGradientView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V");
        putMethod(m, "navigation.bottomColor",
                "Lcom/spotify/mainlayout/ui/view/gradient/MainLayoutGradientView;->setBottomColor(Ljava/lang/Integer;)V");
        putMethod(m, "navigation.getBottomColor",
                "Lcom/spotify/mainlayout/ui/view/gradient/MainLayoutGradientView;->getBottomColor()Ljava/lang/Integer;");
        putMethod(m, "navigation.topColor",
                "Lcom/spotify/mainlayout/ui/view/gradient/MainLayoutGradientView;->setTopColor(Ljava/lang/Integer;)V");
        putMethod(m, "navigation.getTopColor",
                "Lcom/spotify/mainlayout/ui/view/gradient/MainLayoutGradientView;->getTopColor()Ljava/lang/Integer;");
        putMethod(m, "player.activity",
                "Lcom/spotify/nowplaying/musicinstallation/NowPlayingActivity;->onCreate(Landroid/os/Bundle;)V");
        putMethod(m, "player.peekScroll",
                "Lcom/spotify/nowplaying/scroll/view/PeekScrollView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V");
        putMethod(m, "player.overlay",
                "Lcom/spotify/nowplaying/uiusecases/overlay/OverlayHidingGradientBackgroundView;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V");
        putMethod(m, "player.overlayColor",
                "Lcom/spotify/nowplaying/uiusecases/overlay/OverlayHidingGradientBackgroundView;->setColor(I)V");
        putMethod(m, "player.videoSurface",
                "Lcom/spotify/betamax/player/VideoSurfaceView;->getSurfaceView()Landroid/view/SurfaceView;");
        putMethod(m, "player.videoTexture",
                "Lcom/spotify/betamax/player/VideoSurfaceView;->getTextureView()Landroid/view/TextureView;");
        putMethod(m, "artwork.playerStateBuild",
                "Lcom/spotify/player/model/AutoValue_PlayerState$Builder;->build()Lcom/spotify/player/model/PlayerState;");
        putMethod(m, "artwork.currentTrack",
                "Lcom/spotify/player/model/PlayerState;->track()Lp/uyw0;");
        putMethod(m, "artwork.trackPresent",
                "Lp/uyw0;->c()Z");
        putMethod(m, "artwork.trackValue",
                "Lp/uyw0;->b()Ljava/lang/Object;");
        putMethod(m, "artwork.trackMetadata",
                "Lcom/spotify/player/model/ContextTrack;->metadata()Lp/j6c0;");
        putMethod(m, "artwork.trackUid",
                "Lcom/spotify/player/model/ContextTrack;->uid()Ljava/lang/String;");
        putMethod(m, "mix.trackUri",
                "Lcom/spotify/player/model/ContextTrack;->uri()Ljava/lang/String;");
        putMethod(m, "mix.contextUri",
                "Lcom/spotify/player/model/PlayerState;->contextUri()Ljava/lang/String;");
        putMethod(m, "mix.isPlaying", "Lcom/spotify/player/model/PlayerState;->isPlaying()Z");
        putMethod(m, "mix.isPaused", "Lcom/spotify/player/model/PlayerState;->isPaused()Z");
        putMethod(m, "mix.isBuffering", "Lcom/spotify/player/model/PlayerState;->isBuffering()Z");
        putMethod(m, "mix.sendSignal",
                "Lp/dd8;->d0(Lcom/spotify/player/esperanto/proto/EsSignalRequest$SignalRequest;Lp/uxo;)Ljava/lang/Object;");
        putMethod(m, "mix.playlistItem",
                "Lp/enh0;-><init>(Ljava/lang/String;ILjava/lang/String;Lp/i0r1;ZLjava/util/List;Ljava/util/Map;Lp/ltb1;Ljava/lang/String;ZZZZLp/xkf1;Lp/xkf1;Lp/z1p0;Lp/bl40;)V");
        putMethod(m, "mix.itemSignal",
                "Lp/orh0;->v(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Lp/fqd;Lp/uxo;)Ljava/lang/Object;");
        putMethod(m, "mix.computedTransitions",
                "Lp/dd8;->p(Lcom/spotify/automix/esperanto/proto/EsAutomix$GetComputedTransitionsRequest;Lp/uxo;)Ljava/lang/Object;");
        putMethod(m, "mix.parseMessage",
                "Lcom/google/protobuf/f;->parseFrom(Lcom/google/protobuf/f;[B)Lcom/google/protobuf/f;");
        putMethod(m, "mix.trackData", "Lp/km40;->d(Ljava/lang/String;Lp/zl40;)Lp/hm40;");
        putMethod(m, "mix.trackDataReader", "Lp/ol40;->accept(Ljava/lang/Object;)V");
        putMethod(m, "mix.trackDataType", "Lp/zl40;->type()Ljava/lang/Class;");
        putMethod(m, "mix.trackDataResult", "Lp/hm40;-><init>(Ljava/lang/String;Lp/np40;Lp/gm40;)V");
        putMethod(m, "mix.trackDataStatus", "Lp/gm40;-><init>(ZLp/fm40;)V");
        putMethod(m, "mix.trackLength",
                "Lp/usn;-><init>(JLjava/util/List;Ljava/util/List;Ljava/util/List;)V");
        putMethod(m, "mix.trackIdentity",
                "Lp/pqb0;-><init>(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/util/List;Lp/oqb0;Ljava/util/List;)V");
        putMethod(m, "mix.trackArtist", "Lp/mqb0;-><init>(Ljava/lang/String;Ljava/lang/String;)V");
        putMethod(m, "mix.trackTempo", "Lp/ne8;-><init>(DLjava/lang/String;ILp/me8;)V");
        putMethod(m, "mix.trackKey", "Lp/me8;-><init>(Ljava/lang/String;Ljava/lang/String;)V");
        putMethod(m, "mix.trackCover", "Lp/ypt1;-><init>(Lp/tsb0;Lp/tsb0;Lp/e9s1;Lp/xrb0;Lp/tsb0;Lp/tsb0;)V");
        putMethod(m, "mix.trackImages", "Lp/tsb0;-><init>(Ljava/util/List;Lp/xrb0;I)V");
        putMethod(m, "mix.trackBeats", "Lp/bnb;-><init>(ILjava/lang/String;Ljava/util/ArrayList;)V");
        putMethod(m, "mix.trackBeat", "Lp/lmb;-><init>(FFFFI)V");
        putMethod(m, "mix.trackWaveform",
                "Lp/n3n1;-><init>(IILjava/util/ArrayList;Ljava/util/ArrayList;Ljava/util/ArrayList;)V");
        putMethod(m, "mix.waveformLevel", "Lp/urp1;-><init>(B)V");
        putMethod(m, "mix.trackDataSource",
                "Lp/pl40;-><init>(Lp/cl40;ZLjava/lang/String;Lp/br70;Lp/y620;Lp/y620;Ljava/util/Map;)V");
        putMethod(m, "mix.queryItem", "Lp/em40;-><init>(Ljava/lang/String;Ljava/lang/Class;Z)V");
        putMethod(m, "mix.queryItems", "Lp/o47;-><init>(Ljava/util/ArrayList;B)V");
        putMethod(m, "mix.query", "Lp/yg;-><init>(Ljava/lang/String;ZLp/br70;)V");
        putMethod(m, "mix.sendQuery", "Lp/hl40;->b(Lp/yg;)Lio/reactivex/rxjava3/core/Observable;");
        putMethod(m, "mix.subscribe",
                "Lio/reactivex/rxjava3/core/Observable;->subscribe(Lio/reactivex/rxjava3/functions/Consumer;Lio/reactivex/rxjava3/functions/Consumer;)Lio/reactivex/rxjava3/disposables/Disposable;");
        putMethod(m, "mix.dispose", "Lio/reactivex/rxjava3/disposables/Disposable;->dispose()V");
        putMethod(m, "mix.readAnswer", "Lp/im40;->a(Ljava/lang/Class;Ljava/lang/String;)Lp/hm40;");
        putMethod(m, "library.services",
                "Lcom/spotify/connectivity/httpretrofit/RetrofitMaker;-><init>(Lp/cpa1;Lp/o8b0;Lp/cpa1;Lp/o8b0;Lp/fpa1;)V");
        putMethod(m, "library.createService",
                "Lcom/spotify/connectivity/httpretrofit/RetrofitMaker;->createWebgateService(Ljava/lang/Class;Ljava/lang/String;)Ljava/lang/Object;");
        putMethod(m, "library.search",
                "Lp/hyc1;->a(Ljava/util/Map;Ljava/util/Map;)Lio/reactivex/rxjava3/core/Single;");
        putMethod(m, "mix.queueService", "Lp/lf30;-><init>(Lp/xto;Lp/bvj0;)V");
        putMethod(m, "mix.subscribeSingle",
                "Lio/reactivex/rxjava3/core/Single;->subscribe(Lio/reactivex/rxjava3/functions/Consumer;Lio/reactivex/rxjava3/functions/Consumer;)Lio/reactivex/rxjava3/disposables/Disposable;");
        putMethod(m, "mix.playerOptions", "Lcom/spotify/player/model/PlayerState;->options()Lcom/spotify/player/model/PlayerOptions;");
        putMethod(m, "mix.shuffling", "Lcom/spotify/player/model/PlayerOptions;->shufflingContext()Z");
        putMethod(m, "mix.repeating", "Lcom/spotify/player/model/PlayerOptions;->repeatingContext()Z");
        putMethod(m, "mix.position", "Lcom/spotify/player/model/PlayerState;->position(J)Lp/uyw0;");
        putMethod(m, "mix.callSingle",
                "Lcom/spotify/esperanto/esperanto/Transport;->callSingle(Ljava/lang/String;Ljava/lang/String;[B)Lio/reactivex/rxjava3/core/Single;");
        putMethod(m, "mix.openStream",
                "Lcom/spotify/esperanto/esperantoimpl/NativeCoroutineTransport$callStream$1;->invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;");
        putMethod(m, "mix.streamMessage",
                "Lcom/spotify/esperanto/esperantoimpl/NativeCoroutineTransport$callStream$1$callback$1;->send([B)V");
        putMethod(m, "mix.observableStream",
                "Lcom/spotify/esperanto/esperantoimpl/NativeTransport;->callStream(Ljava/lang/String;Ljava/lang/String;[B)Lio/reactivex/rxjava3/core/Observable;");
        putMethod(m, "mix.combineLatest",
                "Lio/reactivex/rxjava3/core/Observable;->combineLatest(Lio/reactivex/rxjava3/core/ObservableSource;Lio/reactivex/rxjava3/core/ObservableSource;Lio/reactivex/rxjava3/functions/BiFunction;)Lio/reactivex/rxjava3/core/Observable;");
        putMethod(m, "mix.trigger", "Lio/reactivex/rxjava3/subjects/BehaviorSubject;-><init>(Ljava/lang/Object;)V");
        putMethod(m, "mix.fireTrigger", "Lio/reactivex/rxjava3/subjects/BehaviorSubject;->onNext(Ljava/lang/Object;)V");
        putMethod(m, "mix.itemPermission", "Lp/fng1;-><init>(ILjava/lang/String;[B)V");
        putMethod(m, "mix.verifySave",
                "Lp/xkl1;->Q(Ljava/lang/String;Ljava/lang/String;Lp/uxo;)Ljava/lang/Object;");
        putMethod(m, "mix.play",
                "Lp/yto;->d(Lcom/spotify/player/esperanto/proto/EsPlay$PlayRequest;)Lio/reactivex/rxjava3/core/Single;");
        putMethod(m, "mix.playDirect",
                "Lp/dd8;->M(Lcom/spotify/player/esperanto/proto/EsPlay$PlayRequest;Lp/uxo;)Ljava/lang/Object;");
        putMethod(m, "mix.nextTracks", "Lcom/spotify/player/model/PlayerState;->nextTracks()Lp/b6c0;");
        putMethod(m, "mix.contextMetadata", "Lcom/spotify/player/model/PlayerState;->contextMetadata()Lp/j6c0;");
        putMethod(m, "mix.queueRevision", "Lcom/spotify/player/model/PlayerState;->queueRevision()Ljava/lang/String;");
        putMethod(m, "mix.trackProvider",
                "Lcom/spotify/player/model/ContextTrack;->provider()Ljava/lang/String;");
        putMethod(m, "mix.succeededResult", "Lp/faa1;-><init>(Ljava/lang/Object;)V");
        putMethod(m, "mix.pageFailed", "Lp/p6j0;->k(Ljava/lang/Throwable;)V");
        putMethod(m, "mix.editorPage", "Lp/oup0;->e()V");
        putMethod(m, "mix.messageBytes", "Lp/r7;->toByteArray()[B");
        putMethod(m, "mix.bytes", "Lp/fqd;->t()[B");
        putMethod(m, "mix.failedResult", "Lp/caa1;-><init>(Lp/aaa1;)V");
        putMethod(m, "mix.failure", "Lp/z9a1;-><init>(Ljava/lang/String;I)V");
        return m;
    }

    private static Map<String, VisualTarget.FieldTarget> buildFields() {
        Map<String, VisualTarget.FieldTarget> f = new LinkedHashMap<>();
        putField(f, "player.overlayDrawable",
                "com.spotify.nowplaying.uiusecases.overlay.OverlayHidingGradientBackgroundView",
                "S0",
                "android.graphics.drawable.GradientDrawable",
                false);
        putField(f, "mix.computedDefault",
                "com.spotify.automix.esperanto.proto.EsAutomix$GetComputedTransitionsResponse", "b",
                "com.spotify.automix.esperanto.proto.EsAutomix$GetComputedTransitionsResponse", true);
        putField(f, "mix.trackDataValue", "p.hm40", "b", "p.np40", false);
        putField(f, "mix.tempoBpm", "p.ne8", "a", "double", false);
        putField(f, "mix.trackDataFound", "p.fm40", "b", "p.fm40", true);
        putField(f, "mix.beatList", "p.bnb", "b", "java.util.ArrayList", false);
        putField(f, "mix.beatTime", "p.lmb", "a", "float", false);
        putField(f, "mix.beatPosition", "p.lmb", "c", "int", false);
        putField(f, "mix.waveformBucket", "p.n3n1", "b", "int", false);
        putField(f, "mix.waveformLow", "p.n3n1", "c", "java.util.ArrayList", false);
        putField(f, "mix.waveformMid", "p.n3n1", "d", "java.util.ArrayList", false);
        putField(f, "mix.waveformValue", "p.urp1", "a", "byte", false);
        putField(f, "mix.wrappedPlayer", "p.yf30", "b", "p.yto", false);
        putField(f, "mix.playerTransport",
                "com.spotify.esperanto.esperanto.ClientBase", "transport", "com.spotify.esperanto.esperanto.Transport", false);
        putField(f, "mix.streamService", "com.spotify.esperanto.esperantoimpl.NativeCoroutineTransport$callStream$1", "$service", "java.lang.String", false);
        putField(f, "mix.streamMethod", "com.spotify.esperanto.esperantoimpl.NativeCoroutineTransport$callStream$1", "$method", "java.lang.String", false);
        putField(f, "mix.streamScope", "com.spotify.esperanto.esperantoimpl.NativeCoroutineTransport$callStream$1", "L$0", "java.lang.Object", false);
        putField(f, "mix.receiverScope",
                "com.spotify.esperanto.esperantoimpl.NativeCoroutineTransport$callStream$1$callback$1", "$$this$callbackFlow", "p.at31", false);
        putField(f, "mix.permissionName", "p.fng1", "a", "java.lang.String", false);
        putField(f, "mix.unit", "p.vbq1", "a", "p.vbq1", true);
        putField(f, "mix.signalId",
                "com.spotify.player.esperanto.proto.EsSignalRequest$SignalRequest", "b", "java.lang.String", false);
        putField(f, "mix.signalArgument",
                "com.spotify.player.esperanto.proto.EsSignalRequest$SignalRequest", "c", "java.lang.String", false);
        return f;
    }
}
