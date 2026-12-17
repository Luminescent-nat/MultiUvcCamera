package com.cameratest.multicam;

import android.view.View;
import android.widget.FrameLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.cameratest.multicam.ui.PreviewCell;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class PreviewCellLayoutTest {
    @Test public void sourceSizeChangesNeverCollapseSurfaceToOnePixel() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            PreviewCell cell = new PreviewCell(InstrumentationRegistry.getInstrumentation().getTargetContext(),
                    1, new NoopListener());
            cell.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
            cell.layout(0, 0, 600, 400);
            cell.setSourceSize(480, 320);
            assertSurfaceLargeEnough(cell);
            cell.setSourceSize(3840, 2160);
            assertSurfaceLargeEnough(cell);
            cell.setSourceSize(1920, 1080);
            assertSurfaceLargeEnough(cell);
        });
    }

    private static void assertSurfaceLargeEnough(PreviewCell cell) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) cell.getSurfaceView().getLayoutParams();
        assertTrue("surface width collapsed: " + params.width, params.width > 1);
        assertTrue("surface height collapsed: " + params.height, params.height > 1);
    }

    private static final class NoopListener implements PreviewCell.Listener {
        @Override public void onSurfaceReady(int channelId, boolean ready) { }
        @Override public void onSettings(int channelId) { }
        @Override public void onRetry(int channelId) { }
        @Override public void onStop(int channelId) { }
    }
}
