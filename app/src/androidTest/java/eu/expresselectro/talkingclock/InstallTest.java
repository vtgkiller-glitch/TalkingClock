package eu.expresselectro.talkingclock;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import static org.junit.Assume.assumeTrue;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class InstallTest {
    private final Context app = ApplicationProvider.getApplicationContext();

    // CI invokes these two methods on opposite sides of adb install -r.
    @Test public void saveSettingsOnOldVersion() throws Exception {
        assumeTrue("saveSettingsOnOldVersion".equals(InstrumentationRegistry.getArguments().getString("phase")));
        assertEquals("1.1", app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName);
        assertTrue(app.getSharedPreferences("clock", 0).edit()
            .putInt("interval", 15).putInt("volume", 64).putBoolean("quiet", true).commit());
    }

    @Test public void settingsSurviveUpgrade() throws Exception {
        assumeTrue("settingsSurviveUpgrade".equals(InstrumentationRegistry.getArguments().getString("phase")));
        assertTrue(app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionCode > 2);
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            SharedPreferences p = app.getSharedPreferences("clock", 0);
            assertEquals(15, p.getInt("interval", -1));
            assertEquals(64, p.getInt("volume", -1));
            assertTrue(p.getBoolean("quiet", false));
        }
    }

    @Test public void launcherAndServiceStartOnSupportedAndroid() {
        assertTrue(app.getDrawable(app.getApplicationInfo().icon) instanceof AdaptiveIconDrawable);
        AdaptiveIconDrawable icon = (AdaptiveIconDrawable) app.getDrawable(app.getApplicationInfo().icon);
        assertNotNull(icon.getForeground());
        assertNotNull(icon.getBackground());
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(activity -> activity.startForegroundService(
                new Intent(activity, ClockService.class).setAction(ClockService.START)));
            awaitRunning(scene, true);
            scene.onActivity(activity -> activity.stopService(new Intent(activity, ClockService.class)));
            awaitRunning(scene, false);
        }
    }

    private static void awaitRunning(ActivityScenario<MainActivity> scene, boolean expected) {
        long deadline = SystemClock.elapsedRealtime() + 10000;
        boolean[] state = new boolean[1];
        do {
            scene.onActivity(activity -> state[0] = ClockService.running());
            if (state[0] == expected) return;
            SystemClock.sleep(100);
        } while (SystemClock.elapsedRealtime() < deadline);
        fail("Expected clock running = " + expected);
    }

    private static Button button(View view, String title) {
        if (view instanceof Button && title.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button result = button(group.getChildAt(i), title);
                if (result != null) return result;
            }
        }
        return null;
    }

    @Test @SdkSuppress(minSdkVersion = 33)
    public void startAfterNotificationPermissionDenied() {
        assumeTrue("startAfterNotificationPermissionDenied".equals(InstrumentationRegistry.getArguments().getString("phase")));
        assertEquals(PackageManager.PERMISSION_DENIED, app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS));
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(activity -> button(activity.getWindow().getDecorView(), "Uruchom").performClick());
            awaitRunning(scene, true);
            scene.onActivity(activity -> {
                assertTrue(button(activity.getWindow().getDecorView(), "Włącz powiadomienie zegara").isShown());
                button(activity.getWindow().getDecorView(), "Zatrzymaj").performClick();
            });
            awaitRunning(scene, false);
        }
    }
}
