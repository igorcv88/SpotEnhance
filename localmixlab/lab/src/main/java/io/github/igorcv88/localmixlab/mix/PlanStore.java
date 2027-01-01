package io.github.igorcv88.localmixlab.mix;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import io.github.igorcv88.localmixlab.AtomicFiles;

/** One file per pair of tracks, written whole on every edit, newest first. */
public final class PlanStore {
    private final File directory;

    public PlanStore(File directory) {
        this.directory = directory;
    }

    public void save(MixPlan plan) throws IOException {
        AtomicFiles.write(file(plan), plan.toJson());
    }

    /** Readable plans, most recently saved first. Damaged files are skipped. */
    public List<MixPlan> list() {
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".plan.json"));
        List<MixPlan> plans = new ArrayList<>();
        if (files == null) return plans;
        List<File> ordered = new ArrayList<>(List.of(files));
        ordered.sort(Comparator.comparingLong(File::lastModified).reversed());
        for (File file : ordered) {
            try {
                plans.add(MixPlan.fromJson(AtomicFiles.read(file)));
            } catch (IOException | JSONException | IllegalArgumentException damaged) {
                // Left on disk: it may come from a newer version.
            }
        }
        return plans;
    }

    public MixPlan find(String hashA, String hashB) {
        for (MixPlan plan : list()) {
            if (plan.a().hash().equals(hashA) && plan.b().hash().equals(hashB)) return plan;
        }
        return null;
    }

    private File file(MixPlan plan) {
        return new File(directory, plan.a().hash().substring(0, 24) + "-"
                + plan.b().hash().substring(0, 24) + ".plan.json");
    }
}
