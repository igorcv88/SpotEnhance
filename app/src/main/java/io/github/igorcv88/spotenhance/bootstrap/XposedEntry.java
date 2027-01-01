package io.github.igorcv88.spotenhance.bootstrap;

import android.app.Application;
import android.app.Dialog;
import io.github.igorcv88.spotenhance.features.library.HostSearch;
import io.github.igorcv88.spotenhance.features.mix.MixProbeHooks;
import io.github.igorcv88.spotenhance.features.sheets.SheetChrome;
import io.github.igorcv88.spotenhance.features.nowplaying.ExpandedNowPlayingController;
import android.content.Context;

import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import io.github.igorcv88.spotenhance.compat.ApkIdentity;
import io.github.igorcv88.spotenhance.compat.TargetResolver;
import io.github.igorcv88.spotenhance.settings.ConfigTransport;
import io.github.igorcv88.spotenhance.telemetry.FrameMetrics;
import io.github.igorcv88.spotenhance.telemetry.LifecycleMetrics;
import io.github.igorcv88.spotenhance.telemetry.ThreadReport;

/**
 * Xposed API 82 entry point.
 *
 * <p>Attaches exclusively to the main UI process of {@code com.spotify.music} and fails closed on
 * any unmapped version without modifying UI, network, or playback state.</p>
 */
public final class XposedEntry implements IXposedHookLoadPackage, IXposedHookZygoteInit {
    public static final String SPOTIFY_PACKAGE = "com.spotify.music";

    private final AtomicBoolean initialized = new AtomicBoolean(false);
    private final FeatureHealth health = new FeatureHealth();
    private final FrameMetrics frameMetrics = new FrameMetrics();
    private final LifecycleMetrics lifecycleMetrics = new LifecycleMetrics();
    private final PageLifecycle pageLifecycle = new PageLifecycle();

    @Override
    public void initZygote(StartupParam startupParam) {
        // Reserved for module path diagnostics if needed; zero Zygote-wide hooks installed.
    }

    public static boolean shouldInitializeInProcess(String packageName, String processName) {
        return SPOTIFY_PACKAGE.equals(packageName) && SPOTIFY_PACKAGE.equals(processName);
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || !shouldInitializeInProcess(lpparam.packageName, lpparam.processName)) {
            return;
        }
        long startNs = System.nanoTime();
        try {
            XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable() || !initialized.compareAndSet(false, true)) {
                        return;
                    }
                    Context context = (Context) param.args[0];
                    Application app = (Application) param.thisObject;
                    onSpotifyApplicationAttached(context, app, lpparam.classLoader, lpparam.processName);
                }
            });
        } catch (Throwable t) {
            ModuleLog.error("Failed to hook Application.attach", t);
        } finally {
            lifecycleMetrics.recordLoadPackageNs(System.nanoTime() - startNs);
        }
    }

    private void onSpotifyApplicationAttached(
            Context context,
            Application application,
            ClassLoader classLoader,
            String processName) {
        long startNs = System.nanoTime();
        try {
            ApkIdentity identity = ApkIdentity.fromContextFast(context, SPOTIFY_PACKAGE, processName);
            TargetResolver.Result resolution = TargetResolver.resolve(identity.versionName, identity.versionCode);
            if (!resolution.isSupported()) {
                health.recordFallback("bootstrap", "unsupported_version");
                ModuleLog.info("Fail-closed: unsupported Spotify version "
                        + identity.versionName + " (" + identity.versionCode + "); UI kept native.");
                return;
            }
            ConfigSnapshot config = ConfigTransport.loadInHost(context);
            FrameMetrics.setDiagnosticsEnabled(config.diagnosticsEnabled);
            ThreadReport.install(application);
            if (config.isMixLocalProbeEnabled()) {
                HostSearch search = HostSearch.install(application, classLoader, resolution.profile());
                MixProbeHooks.install(classLoader, resolution.profile(), health, search);
            }
            if (!config.enabled || !config.effectsEnabled) {
                ModuleLog.info("Bootstrap attached (profile=" + identity.versionName
                        + ", effectsEnabled=" + config.effectsEnabled
                        + ", mixLocalProbe=" + config.mixLocalProbe + "); Spotify UI unaltered.");
                return;
            }
            pageLifecycle.install(application);
            HookRegistry registry = new HookRegistry(health);
            installVisualSurfaces(context, application, classLoader, resolution.profile(), config, registry);
        } catch (Throwable t) {
            health.recordFallback("bootstrap", t.getClass().getSimpleName());
            ModuleLog.error("Bootstrap initialization failed; UI left native", t);
        } finally {
            lifecycleMetrics.recordAttachNs(System.nanoTime() - startNs);
        }
    }

    /** Surface registration hook point populated incrementally across PRs B and C. */
    private void installVisualSurfaces(
            Context context,
            Application application,
            ClassLoader classLoader,
            io.github.igorcv88.spotenhance.compat.ReflectionProfile profile,
            ConfigSnapshot config,
            HookRegistry registry) {
        io.github.igorcv88.spotenhance.host.VisualHost visualHost =
                new io.github.igorcv88.spotenhance.host.VisualHost(health, frameMetrics, config);
        pageLifecycle.addListener(visualHost);
        visualHost.registerChromeSurfaces(classLoader, profile, registry);
        for (String surface : new String[]{"nowplaying", "immersion"}) {
            ExpandedNowPlayingController controller =
                    new ExpandedNowPlayingController(config, surface.equals("immersion"));
            registry.registerSurface(surface, ExpandedNowPlayingController.TARGET, false,
                    config, profile, () -> pageLifecycle.addListener(controller), null);
        }
        SheetChrome sheets = new SheetChrome(config, health);
        String surface = config.isSurfaceEnabled(SheetChrome.SHEETS)
                ? SheetChrome.SHEETS : SheetChrome.LYRICS;
        registry.registerSurface(surface, "android.app.Dialog", false, config, profile, () -> {
            XposedHelpers.findAndHookMethod(Dialog.class, "show", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    try {
                        sheets.onDialogShown((Dialog) param.thisObject);
                    } catch (Throwable failure) {
                        ModuleLog.error("Dialog styling failed", failure);
                    }
                }
            });
            // After the hook: a failed installation must leave every window native.
            pageLifecycle.addListener(sheets);
        }, null);
        ModuleLog.info("Chrome visual surfaces registered for profile " + profile.versionName());
    }
}
