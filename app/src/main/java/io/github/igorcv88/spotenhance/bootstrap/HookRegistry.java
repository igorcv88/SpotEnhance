package io.github.igorcv88.spotenhance.bootstrap;

import io.github.igorcv88.spotenhance.compat.ReflectionProfile;

/**
 * Isolated, fail-closed cosmetic hook registry.
 *
 * <p>Verifies profile presence, surface kill switch, and {@link CosmeticHookAllowlist} before
 * invoking any surface installer. On failure, executes the caller's rollback action and records a
 * sanitized fallback counter without crashing the host application.</p>
 */
public final class HookRegistry {

    @FunctionalInterface
    public interface Installer {
        void install() throws Exception;
    }

    private final FeatureHealth health;

    public HookRegistry(FeatureHealth health) {
        this.health = health == null ? new FeatureHealth() : health;
    }

    public boolean registerSurface(
            String surface,
            String primaryTargetClass,
            boolean readOnlyObserver,
            ConfigSnapshot config,
            ReflectionProfile profile,
            Installer installer,
            Runnable rollback) {
        if (profile == null || config == null || !config.isSurfaceEnabled(surface)) {
            return false;
        }
        if (!CosmeticHookAllowlist.isAllowedTarget(surface, primaryTargetClass, readOnlyObserver)) {
            health.recordFallback(surface, "allowlist_rejected");
            ModuleLog.error("Blocked non-allowlisted target for surface " + surface, null);
            return false;
        }
        try {
            installer.install();
            health.recordAttach(surface);
            return true;
        } catch (Throwable t) {
            health.recordFallback(surface, t.getClass().getSimpleName());
            ModuleLog.error("Surface installation failed for " + surface, t);
            if (rollback != null) {
                try {
                    rollback.run();
                } catch (Throwable rollbackFailure) {
                    ModuleLog.error("Surface rollback failed for " + surface, rollbackFailure);
                }
            }
            return false;
        }
    }

    public FeatureHealth health() {
        return health;
    }
}
