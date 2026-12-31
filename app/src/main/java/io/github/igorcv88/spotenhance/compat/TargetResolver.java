package io.github.igorcv88.spotenhance.compat;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Fail-closed resolver matching only exact verified (versionName, versionCode) pairs. */
public final class TargetResolver {
    private static final List<ReflectionProfile> PROFILES = Collections.unmodifiableList(Arrays.asList(
            new Profile_9_1_94_1929(),
            new Profile_9_2_14_2576()
    ));

    private TargetResolver() {}

    public static List<ReflectionProfile> supportedProfiles() {
        return PROFILES;
    }

    public static Result resolve(String versionName, long versionCode) {
        if (versionName == null || versionName.isEmpty()) {
            return Result.unsupported("missing_version_name");
        }
        for (ReflectionProfile candidate : PROFILES) {
            if (candidate.versionName().equals(versionName) && candidate.versionCode() == versionCode) {
                return Result.supported(candidate);
            }
        }
        return Result.unsupported("unmapped_version:" + versionName + "/" + versionCode);
    }

    public static final class Result {
        private final ReflectionProfile profile;
        private final String reason;

        private Result(ReflectionProfile profile, String reason) {
            this.profile = profile;
            this.reason = reason;
        }

        public static Result supported(ReflectionProfile profile) {
            return new Result(profile, "matched");
        }

        public static Result unsupported(String reason) {
            return new Result(null, reason);
        }

        public boolean isSupported() { return profile != null; }
        public ReflectionProfile profile() { return profile; }
        public String reason() { return reason; }
    }
}
