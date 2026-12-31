package io.github.igorcv88.spotenhance.compat;

import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Base contract for an exact, fail-closed Spotify version profile. */
public abstract class ReflectionProfile {
    private final String versionName;
    private final long versionCode;
    private final String expectedBaseSha256Prefix;
    private final Map<String, VisualTarget.MethodTarget> methods;
    private final Map<String, VisualTarget.FieldTarget> fields;
    private final Map<String, Executable> resolvedMethods = new LinkedHashMap<>();
    private final Map<String, Field> resolvedFields = new LinkedHashMap<>();

    protected ReflectionProfile(
            String versionName,
            long versionCode,
            String expectedBaseSha256Prefix,
            Map<String, VisualTarget.MethodTarget> methods,
            Map<String, VisualTarget.FieldTarget> fields) {
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.expectedBaseSha256Prefix = expectedBaseSha256Prefix;
        this.methods = Collections.unmodifiableMap(new LinkedHashMap<>(methods));
        this.fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
    }

    public final String versionName() { return versionName; }
    public final long versionCode() { return versionCode; }
    public final String expectedBaseSha256Prefix() { return expectedBaseSha256Prefix; }
    public final Map<String, VisualTarget.MethodTarget> methodTargets() { return methods; }
    public final Map<String, VisualTarget.FieldTarget> fieldTargets() { return fields; }

    public final VisualTarget.MethodTarget methodTarget(String role) {
        VisualTarget.MethodTarget target = methods.get(role);
        if (target == null) throw new IllegalArgumentException("Unmapped method role: " + role);
        return target;
    }

    public final VisualTarget.FieldTarget fieldTarget(String role) {
        VisualTarget.FieldTarget target = fields.get(role);
        if (target == null) throw new IllegalArgumentException("Unmapped field role: " + role);
        return target;
    }

    public final synchronized Executable resolveMethod(String role, ClassLoader loader)
            throws ReflectiveOperationException {
        Executable cached = resolvedMethods.get(role);
        if (cached != null) return cached;
        Executable resolved = methodTarget(role).resolve(loader);
        resolvedMethods.put(role, resolved);
        return resolved;
    }

    public final synchronized Field resolveField(String role, ClassLoader loader)
            throws ReflectiveOperationException {
        Field cached = resolvedFields.get(role);
        if (cached != null) return cached;
        Field resolved = fieldTarget(role).resolve(loader);
        resolvedFields.put(role, resolved);
        return resolved;
    }

    protected static void putMethod(Map<String, VisualTarget.MethodTarget> map, String role, String descriptor) {
        if (map.put(role, new VisualTarget.MethodTarget(descriptor)) != null) {
            throw new IllegalStateException("Duplicate method role: " + role);
        }
    }

    protected static void putField(
            Map<String, VisualTarget.FieldTarget> map,
            String role,
            String owner,
            String name,
            String type,
            boolean expectStatic) {
        if (map.put(role, new VisualTarget.FieldTarget(owner, name, type, expectStatic)) != null) {
            throw new IllegalStateException("Duplicate field role: " + role);
        }
    }
}
