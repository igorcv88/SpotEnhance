package io.github.igorcv88.spotenhance.bootstrap;

import org.json.JSONObject;

import java.util.Objects;

/**
 * Validated, immutable visual configuration snapshot.
 *
 * <p>In PR A bootstrap mode, {@link #effectsEnabled} defaults to {@code false} so official Spotify
 * starts 100% unaltered until optical surfaces are explicitly activated.</p>
 */
public final class ConfigSnapshot {
    public static final int SCHEMA_VERSION = 1;
    public static final int MIN_TRANSITION_MS = 180;
    public static final int MAX_TRANSITION_MS = 320;
    public static final int DEFAULT_TRANSITION_MS = 240;

    public enum Style {
        LIQUID("liquid"),
        CLEAR("clear"),
        FROSTED("frosted");

        public final String id;
        Style(String id) { this.id = id; }

        public static Style parse(String raw, Style fallback) {
            if (raw == null) return fallback;
            for (Style s : values()) {
                if (s.id.equalsIgnoreCase(raw)) return s;
            }
            return fallback;
        }
    }

    public enum LensProfile {
        SMOOTH_SLAB("smooth"),
        SNELL_BEVEL("snell");

        public final String id;
        LensProfile(String id) { this.id = id; }

        public static LensProfile parse(String raw, LensProfile fallback) {
            if (raw == null) return fallback;
            for (LensProfile lp : values()) {
                if (lp.id.equalsIgnoreCase(raw)) return lp;
            }
            return fallback;
        }
    }

    public final long generation;
    public final boolean enabled;
    public final boolean effectsEnabled;
    public final boolean navbarGlass;
    public final boolean miniPlayerGlass;
    public final boolean nowPlayingGlass;
    public final boolean nowPlayingImmersion;
    public final boolean headerGlass;
    public final boolean sheetGlass;
    public final boolean lyricsStyle;
    public final boolean diagnosticsEnabled;
    /** Experimental and off by default: see docs/HOOK_ALLOWLIST.md, "Mix". */
    public final boolean mixLocalProbe;
    public final Style style;
    public final LensProfile lensProfile;
    public final int blur;
    public final int refraction;
    public final int dispersion;
    public final int tint;
    public final int edgeHighlight;
    public final int transitionDurationMs;

    private ConfigSnapshot(Builder b) {
        this.generation = Math.max(1L, b.generation);
        this.enabled = b.enabled;
        this.effectsEnabled = b.effectsEnabled;
        this.navbarGlass = b.navbarGlass;
        this.miniPlayerGlass = b.miniPlayerGlass;
        this.nowPlayingGlass = b.nowPlayingGlass;
        this.nowPlayingImmersion = b.nowPlayingImmersion;
        this.headerGlass = b.headerGlass;
        this.sheetGlass = b.sheetGlass;
        this.lyricsStyle = b.lyricsStyle;
        this.diagnosticsEnabled = b.diagnosticsEnabled;
        this.mixLocalProbe = b.mixLocalProbe;
        this.style = b.style == null ? Style.LIQUID : b.style;
        this.lensProfile = b.lensProfile == null ? LensProfile.SMOOTH_SLAB : b.lensProfile;
        this.blur = clamp100(b.blur);
        this.refraction = clamp100(b.refraction);
        this.dispersion = clamp100(b.dispersion);
        this.tint = clamp100(b.tint);
        this.edgeHighlight = clamp100(b.edgeHighlight);
        this.transitionDurationMs = Math.max(MIN_TRANSITION_MS, Math.min(MAX_TRANSITION_MS, b.transitionDurationMs));
    }

    public static ConfigSnapshot bootstrapDefault() {
        return new Builder().build();
    }

    public boolean isSurfaceEnabled(String surface) {
        if (!enabled || !effectsEnabled || surface == null) return false;
        return switch (surface) {
            case "navbar" -> navbarGlass;
            case "miniplayer" -> miniPlayerGlass;
            case "nowplaying" -> nowPlayingGlass;
            case "immersion" -> nowPlayingImmersion;
            case "header" -> headerGlass;
            case "sheet" -> sheetGlass;
            case "lyrics" -> lyricsStyle;
            default -> false;
        };
    }

    /** Independent of {@link #effectsEnabled}: the probe changes no visual surface. */
    public boolean isMixLocalProbeEnabled() {
        return enabled && mixLocalProbe;
    }

    public int effectFingerprint() {
        return Objects.hash(style, lensProfile, blur, refraction, dispersion, tint, edgeHighlight);
    }

    public Builder toBuilder() {
        return new Builder(this);
    }

    public String toJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("schema", SCHEMA_VERSION);
            o.put("generation", generation);
            o.put("enabled", enabled);
            o.put("effectsEnabled", effectsEnabled);
            o.put("navbarGlass", navbarGlass);
            o.put("miniPlayerGlass", miniPlayerGlass);
            o.put("nowPlayingGlass", nowPlayingGlass);
            o.put("nowPlayingImmersion", nowPlayingImmersion);
            o.put("headerGlass", headerGlass);
            o.put("sheetGlass", sheetGlass);
            o.put("lyricsStyle", lyricsStyle);
            o.put("diagnosticsEnabled", diagnosticsEnabled);
            o.put("mixLocalProbe", mixLocalProbe);
            o.put("style", style.id);
            o.put("lensProfile", lensProfile.id);
            o.put("blur", blur);
            o.put("refraction", refraction);
            o.put("dispersion", dispersion);
            o.put("tint", tint);
            o.put("edgeHighlight", edgeHighlight);
            o.put("transitionDurationMs", transitionDurationMs);
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    public static ConfigSnapshot fromJson(String raw) {
        ConfigSnapshot def = bootstrapDefault();
        if (raw == null || raw.trim().isEmpty()) return def;
        try {
            JSONObject o = new JSONObject(raw);
            return new Builder(def)
                    .generation(o.optLong("generation", def.generation))
                    .enabled(o.optBoolean("enabled", def.enabled))
                    .effectsEnabled(o.optBoolean("effectsEnabled", def.effectsEnabled))
                    .navbarGlass(o.optBoolean("navbarGlass", def.navbarGlass))
                    .miniPlayerGlass(o.optBoolean("miniPlayerGlass", def.miniPlayerGlass))
                    .nowPlayingGlass(o.optBoolean("nowPlayingGlass", def.nowPlayingGlass))
                    .nowPlayingImmersion(o.optBoolean("nowPlayingImmersion", def.nowPlayingImmersion))
                    .headerGlass(o.optBoolean("headerGlass", def.headerGlass))
                    .sheetGlass(o.optBoolean("sheetGlass", def.sheetGlass))
                    .lyricsStyle(o.optBoolean("lyricsStyle", def.lyricsStyle))
                    .diagnosticsEnabled(o.optBoolean("diagnosticsEnabled", def.diagnosticsEnabled))
                    .mixLocalProbe(o.optBoolean("mixLocalProbe", def.mixLocalProbe))
                    .style(Style.parse(o.optString("style", def.style.id), def.style))
                    .lensProfile(LensProfile.parse(o.optString("lensProfile", def.lensProfile.id), def.lensProfile))
                    .blur(o.optInt("blur", def.blur))
                    .refraction(o.optInt("refraction", def.refraction))
                    .dispersion(o.optInt("dispersion", def.dispersion))
                    .tint(o.optInt("tint", def.tint))
                    .edgeHighlight(o.optInt("edgeHighlight", def.edgeHighlight))
                    .transitionDurationMs(o.optInt("transitionDurationMs", def.transitionDurationMs))
                    .build();
        } catch (Exception ignored) {
            return def;
        }
    }

    private static int clamp100(int v) {
        return Math.max(0, Math.min(100, v));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ConfigSnapshot that)) return false;
        return generation == that.generation
                && enabled == that.enabled
                && effectsEnabled == that.effectsEnabled
                && navbarGlass == that.navbarGlass
                && miniPlayerGlass == that.miniPlayerGlass
                && nowPlayingGlass == that.nowPlayingGlass
                && nowPlayingImmersion == that.nowPlayingImmersion
                && headerGlass == that.headerGlass
                && sheetGlass == that.sheetGlass
                && lyricsStyle == that.lyricsStyle
                && diagnosticsEnabled == that.diagnosticsEnabled
                && mixLocalProbe == that.mixLocalProbe
                && blur == that.blur
                && refraction == that.refraction
                && dispersion == that.dispersion
                && tint == that.tint
                && edgeHighlight == that.edgeHighlight
                && transitionDurationMs == that.transitionDurationMs
                && style == that.style
                && lensProfile == that.lensProfile;
    }

    @Override
    public int hashCode() {
        return Objects.hash(generation, enabled, effectsEnabled, navbarGlass, miniPlayerGlass,
                nowPlayingGlass, nowPlayingImmersion, headerGlass, sheetGlass, lyricsStyle, diagnosticsEnabled, mixLocalProbe, style, lensProfile,
                blur, refraction, dispersion, tint, edgeHighlight, transitionDurationMs);
    }

    public static final class Builder {
        private long generation = 1L;
        private boolean enabled = true;
        private boolean effectsEnabled = false;
        private boolean navbarGlass = true;
        private boolean miniPlayerGlass = true;
        private boolean nowPlayingGlass = true;
        private boolean nowPlayingImmersion = true;
        private boolean headerGlass = true;
        private boolean sheetGlass = true;
        private boolean lyricsStyle = true;
        private boolean diagnosticsEnabled = false;
        private boolean mixLocalProbe = false;
        private Style style = Style.LIQUID;
        private LensProfile lensProfile = LensProfile.SMOOTH_SLAB;
        private int blur = 14;
        private int refraction = 74;
        private int dispersion = 45;
        private int tint = 28;
        private int edgeHighlight = 72;
        private int transitionDurationMs = DEFAULT_TRANSITION_MS;

        public Builder() {}

        public Builder(ConfigSnapshot s) {
            this.generation = s.generation;
            this.enabled = s.enabled;
            this.effectsEnabled = s.effectsEnabled;
            this.navbarGlass = s.navbarGlass;
            this.miniPlayerGlass = s.miniPlayerGlass;
            this.nowPlayingGlass = s.nowPlayingGlass;
            this.nowPlayingImmersion = s.nowPlayingImmersion;
            this.headerGlass = s.headerGlass;
            this.sheetGlass = s.sheetGlass;
            this.lyricsStyle = s.lyricsStyle;
            this.diagnosticsEnabled = s.diagnosticsEnabled;
            this.mixLocalProbe = s.mixLocalProbe;
            this.style = s.style;
            this.lensProfile = s.lensProfile;
            this.blur = s.blur;
            this.refraction = s.refraction;
            this.dispersion = s.dispersion;
            this.tint = s.tint;
            this.edgeHighlight = s.edgeHighlight;
            this.transitionDurationMs = s.transitionDurationMs;
        }

        public Builder generation(long v) { this.generation = v; return this; }
        public Builder enabled(boolean v) { this.enabled = v; return this; }
        public Builder effectsEnabled(boolean v) { this.effectsEnabled = v; return this; }
        public Builder navbarGlass(boolean v) { this.navbarGlass = v; return this; }
        public Builder miniPlayerGlass(boolean v) { this.miniPlayerGlass = v; return this; }
        public Builder nowPlayingGlass(boolean v) { this.nowPlayingGlass = v; return this; }
        public Builder nowPlayingImmersion(boolean v) { this.nowPlayingImmersion = v; return this; }
        public Builder headerGlass(boolean v) { this.headerGlass = v; return this; }
        public Builder sheetGlass(boolean v) { this.sheetGlass = v; return this; }
        public Builder lyricsStyle(boolean v) { this.lyricsStyle = v; return this; }
        public Builder diagnosticsEnabled(boolean v) { this.diagnosticsEnabled = v; return this; }
        public Builder mixLocalProbe(boolean v) { this.mixLocalProbe = v; return this; }
        public Builder style(Style v) { this.style = v; return this; }
        public Builder lensProfile(LensProfile v) { this.lensProfile = v; return this; }
        public Builder blur(int v) { this.blur = v; return this; }
        public Builder refraction(int v) { this.refraction = v; return this; }
        public Builder dispersion(int v) { this.dispersion = v; return this; }
        public Builder tint(int v) { this.tint = v; return this; }
        public Builder edgeHighlight(int v) { this.edgeHighlight = v; return this; }
        public Builder transitionDurationMs(int v) { this.transitionDurationMs = v; return this; }

        public ConfigSnapshot build() {
            return new ConfigSnapshot(this);
        }
    }
}
