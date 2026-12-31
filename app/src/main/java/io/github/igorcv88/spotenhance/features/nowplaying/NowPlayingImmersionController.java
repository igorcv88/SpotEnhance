package io.github.igorcv88.spotenhance.features.nowplaying;

import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;

final class NowPlayingImmersionController {
    private WindowInsetsController hiddenByUs;

    void enter(View root) {
        WindowInsets insets = root.getRootWindowInsets();
        WindowInsetsController controller = root.getWindowInsetsController();
        if (hiddenByUs == null && controller != null && insets != null
                && insets.isVisible(WindowInsets.Type.statusBars())) {
            hiddenByUs = controller;
            controller.hide(WindowInsets.Type.statusBars());
        }
    }

    void restore() {
        if (hiddenByUs != null) {
            WindowInsetsController controller = hiddenByUs;
            hiddenByUs = null;
            controller.show(WindowInsets.Type.statusBars());
        }
    }
}
