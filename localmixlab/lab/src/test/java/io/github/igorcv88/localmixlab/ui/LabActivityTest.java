package io.github.igorcv88.localmixlab.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.function.BooleanSupplier;

import io.github.igorcv88.localmixlab.analysis.AnalysisCache;
import io.github.igorcv88.localmixlab.analysis.BeatGrid;
import io.github.igorcv88.localmixlab.analysis.TrackAnalysis;
import io.github.igorcv88.localmixlab.mix.MixPlan;
import io.github.igorcv88.localmixlab.mix.PlanStore;

@RunWith(RobolectricTestRunner.class)
public final class LabActivityTest {
    private static final byte[] BYTES_A = {1};
    private static final byte[] BYTES_B = {2};
    private PlanStore plans;
    private MixPlan saved;

    @Before
    public void setUp() throws Exception {
        File root = RuntimeEnvironment.getApplication().getFilesDir();
        AnalysisCache cache = new AnalysisCache(new File(root, "analysis"));
        plans = new PlanStore(new File(root, "plans"));
        String a = AnalysisCache.hash(new ByteArrayInputStream(BYTES_A), () -> false);
        String b = AnalysisCache.hash(new ByteArrayInputStream(BYTES_B), () -> false);
        TrackAnalysis analysis = new TrackAnalysis(60_000, new BeatGrid(120, 0, 1), new byte[]{9}, 60_000);
        cache.save(a, analysis);
        cache.save(b, analysis);
        saved = new MixPlan(new MixPlan.Track("content://t/a", "First", a),
                new MixPlan.Track("content://t/b", "Second", b),
                40_000, 4000, 500, 1, MixPlan.Curve.LINEAR, 41_234);
        plans.save(saved);
    }

    private void provide(String uri, byte[] content) {
        shadowOf(RuntimeEnvironment.getApplication().getContentResolver())
                .registerInputStreamSupplier(android.net.Uri.parse(uri), () -> new ByteArrayInputStream(content));
    }

    private static void waitFor(BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 200 && !condition.getAsBoolean(); i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue("timed out", condition.getAsBoolean());
    }

    private static TextView find(View view, String text) {
        if (view instanceof TextView label && label.getText().toString().contains(text)) return label;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = find(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static TextView find(LabActivity activity, String text) {
        return find(activity.getWindow().getDecorView(), text);
    }

    @Test
    public void aNewProcessReopensTheLastTransitionWhereItStopped() throws Exception {
        provide("content://t/a", BYTES_A);
        provide("content://t/b", BYTES_B);
        try (ActivityController<LabActivity> controller = Robolectric.buildActivity(LabActivity.class)) {
            LabActivity activity = controller.setup().get();
            waitFor(() -> find(activity, "B enters at 0:40.0 from 0:00.5, over 4.0 s") != null);
            assertTrue(find(activity, "linear fade").isShown());
            assertTrue(find(activity, "Resume").isEnabled());

            find(activity, "+16").performClick();
            controller.pause().stop();
            assertEquals("edits are on disk once the activity stops",
                    48_000, plans.list().get(0).fadeStartMs(), 1e-6);
            assertEquals(41_234, plans.list().get(0).positionMs(), 1e-6);
        }
    }

    @Test
    public void aLostFileIsExplainedAndTheSavedPlanKept() throws Exception {
        provide("content://t/a", BYTES_A);
        shadowOf(RuntimeEnvironment.getApplication().getContentResolver()).registerInputStreamSupplier(
                android.net.Uri.parse("content://t/b"), () -> { throw new SecurityException(); });
        try (ActivityController<LabActivity> controller = Robolectric.buildActivity(LabActivity.class)) {
            LabActivity activity = controller.setup().get();
            waitFor(() -> find(activity, "access was withdrawn") != null);
            assertFalse(find(activity, "Play transition").isShown());
            controller.pause().stop();
        }
        assertEquals(saved, plans.list().get(0));
    }

    @Test
    public void aChangedFileGetsANewTransitionInsteadOfTheOldOffsets() throws Exception {
        provide("content://t/a", BYTES_A);
        provide("content://t/b", BYTES_A);
        try (ActivityController<LabActivity> controller = Robolectric.buildActivity(LabActivity.class)) {
            LabActivity activity = controller.setup().get();
            waitFor(() -> find(activity, "A file changed") != null);
            assertNull(find(activity, "0:40.0"));
        }
        assertEquals("the old plan is still there", 2, plans.list().size());
    }

    @Test
    public void loadingWaitsForAHotPhoneToCoolDown() throws Exception {
        provide("content://t/a", BYTES_A);
        provide("content://t/b", BYTES_B);
        PowerManager power = RuntimeEnvironment.getApplication().getSystemService(PowerManager.class);
        shadowOf(power).setCurrentThermalStatus(PowerManager.THERMAL_STATUS_SEVERE);
        try (ActivityController<LabActivity> controller = Robolectric.buildActivity(LabActivity.class)) {
            LabActivity activity = controller.setup().get();
            waitFor(() -> find(activity, "waiting for the phone to cool down") != null);
            shadowOf(power).setCurrentThermalStatus(PowerManager.THERMAL_STATUS_NONE);
            controller.pause().stop().start().resume();
            waitFor(() -> find(activity, "B enters at 0:40.0") != null);
        }
    }

    @Test
    public void onlyThePickerIsUsedAndNoPermissionIsRequested() throws Exception {
        PackageInfo info = RuntimeEnvironment.getApplication().getPackageManager().getPackageInfo(
                RuntimeEnvironment.getApplication().getPackageName(), PackageManager.GET_PERMISSIONS);
        assertTrue(info.requestedPermissions == null || info.requestedPermissions.length == 0);
        try (ActivityController<LabActivity> controller = Robolectric.buildActivity(LabActivity.class)) {
            LabActivity activity = controller.setup().get();
            find(activity, "Choose track A").performClick();
            Intent intent = shadowOf(activity).getNextStartedActivity();
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.getAction());
            assertEquals("audio/*", intent.getType());
        }
    }
}
