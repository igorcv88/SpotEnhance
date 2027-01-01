package io.github.igorcv88.spotenhance.compat;

import java.util.LinkedHashMap;
import java.util.Map;

/** Pinned visual targets verified offline against Spotify 9.1.94.1929 (147600575). */
public final class Profile_9_1_94_1929 extends ReflectionProfile {
    public static final String VERSION_NAME = "9.1.94.1929";
    public static final long VERSION_CODE = 147600575L;
    public static final String BASE_SHA256_PREFIX = "a0a6fbe6b872";

    public Profile_9_1_94_1929() {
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
                "Lcom/spotify/player/model/PlayerState;->track()Lp/t1q0;");
        putMethod(m, "artwork.trackPresent",
                "Lp/t1q0;->c()Z");
        putMethod(m, "artwork.trackValue",
                "Lp/t1q0;->b()Ljava/lang/Object;");
        putMethod(m, "artwork.trackMetadata",
                "Lcom/spotify/player/model/ContextTrack;->metadata()Lp/on70;");
        putMethod(m, "artwork.trackUid",
                "Lcom/spotify/player/model/ContextTrack;->uid()Ljava/lang/String;");
        return m;
    }

    private static Map<String, VisualTarget.FieldTarget> buildFields() {
        Map<String, VisualTarget.FieldTarget> f = new LinkedHashMap<>();
        putField(f, "player.overlayDrawable",
                "com.spotify.nowplaying.uiusecases.overlay.OverlayHidingGradientBackgroundView",
                "V0",
                "android.graphics.drawable.GradientDrawable",
                false);
        return f;
    }
}
