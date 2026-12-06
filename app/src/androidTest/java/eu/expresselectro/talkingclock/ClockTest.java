package eu.expresselectro.talkingclock;

import android.app.*;
import android.content.*;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.service.notification.StatusBarNotification;
import android.view.*;
import android.widget.*;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

@androidx.test.filters.SdkSuppress(minSdkVersion=29)
@RunWith(AndroidJUnit4.class)
public class ClockTest {
    @Test public void halfHourAnnouncementsUsePolishHourNames() {
        java.util.Calendar clock = java.util.Calendar.getInstance();
        clock.clear();
        clock.set(2026, java.util.Calendar.DECEMBER, 6, 11, 30);
        java.util.Locale pl = new java.util.Locale("pl", "PL");
        int[] hours = {0, 11, 12, 20, 21, 23};
        String[] names = {"zero", "jedenasta", "dwunasta", "dwudziesta", "dwudziesta pierwsza", "dwudziesta trzecia"};
        for (int i = 0; i < hours.length; i++) {
            clock.set(java.util.Calendar.HOUR_OF_DAY, hours[i]);
            assertEquals("Jest godzina " + names[i] + " trzydzieści", SpeechOutput.timePhrase(clock.getTimeInMillis(), pl));
        }
        clock.set(java.util.Calendar.HOUR_OF_DAY, 11);
        assertEquals("It is 11:30", SpeechOutput.timePhrase(clock.getTimeInMillis(), java.util.Locale.US));
        clock.set(java.util.Calendar.MINUTE, 31);
        assertEquals("Jest godzina 11:31", SpeechOutput.timePhrase(clock.getTimeInMillis(), pl));
    }

    private static void waitFor(String what, BooleanSupplier condition) {
        long end = SystemClock.elapsedRealtime()+45000;
        while (!condition.getAsBoolean()) {
            if (SystemClock.elapsedRealtime()>end) fail(what);
            SystemClock.sleep(120);
        }
    }
    private static TextView find(View v,String text) {
        if (v instanceof TextView && ((TextView)v).getText().toString().contains(text)) return (TextView)v;
        if (v instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)v;
            for (int i=0;i<group.getChildCount();i++) {
                TextView child=find(group.getChildAt(i),text);
                if (child!=null) return child;
            }
        }
        return null;
    }
    private static boolean present(ActivityScenario<MainActivity> scene,String text) {
        boolean[] found={false};
        scene.onActivity(a->found[0]=find(a.getWindow().getDecorView(),text)!=null);
        return found[0];
    }
    private static void click(ActivityScenario<MainActivity> scene,String text) {
        scene.onActivity(a->{TextView v=find(a.getWindow().getDecorView(),text); assertNotNull(text,v); assertTrue(text,v.isEnabled()); v.performClick();});
    }
    private static ListView listIn(View v) {
        if (v instanceof ListView) return (ListView)v;
        if (v instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)v;
            for (int i=0;i<group.getChildCount();i++) {
                ListView list=listIn(group.getChildAt(i));
                if (list!=null) return list;
            }
        }
        return null;
    }
    private static void choose(ActivityScenario<MainActivity> scene,String value) {
        waitFor("Dialog option "+value,()->{
            boolean[] chosen={false};
            scene.onActivity(activity->{
                for (View root : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                    ListView list=listIn(root);
                    if (list==null || !list.isShown()) continue;
                    ListAdapter options=list.getAdapter();
                    for (int i=0;i<options.getCount();i++) {
                        if (options.getItem(i).toString().contains(value)) {
                            chosen[0]=list.performItemClick(options.getView(i,null,list),i,options.getItemId(i));
                            return;
                        }
                    }
                }
            });
            return chosen[0];
        });
    }
    private static Notification notice(Context c) {
        for (StatusBarNotification s:c.getSystemService(NotificationManager.class).getActiveNotifications())
            if (s.getId()==ClockService.NOTICE) return s.getNotification();
        return null;
    }
    private static void action(Context c,String title) throws Exception {
        Notification n=notice(c);assertNotNull(n);
        for (Notification.Action a:n.actions) if (a.title.toString().startsWith(title)) { a.actionIntent.send(); return; }
        fail(title);
    }

    @Test public void speechStatusAndNotificationControls() throws Exception {
        Context c=ApplicationProvider.getApplicationContext();
        Drawable launcherIcon = c.getDrawable(c.getApplicationInfo().icon);
        assertTrue("Adaptive launcher icon", launcherIcon instanceof AdaptiveIconDrawable);
        AdaptiveIconDrawable icon = (AdaptiveIconDrawable) launcherIcon;
        assertNotNull(icon.getForeground());
        assertNotNull(icon.getBackground());
        if (Build.VERSION.SDK_INT >= 33) assertNotNull(icon.getMonochrome());
        SharedPreferences p=c.getSharedPreferences("clock",0);
        String engine=InstrumentationRegistry.getInstrumentation().getContext().getPackageName();
        p.edit().clear().putInt("interval",1).putInt("volume",95).commit();
        LinkedBlockingQueue<Intent> spoken=new LinkedBlockingQueue<>();
        BroadcastReceiver receiver=new BroadcastReceiver() {
            @Override public void onReceive(Context ctx,Intent i) { spoken.add(i); }
        };
        if (Build.VERSION.SDK_INT>=33) c.registerReceiver(receiver,new IntentFilter(SampleEngine.SPOKEN),Context.RECEIVER_EXPORTED);
        else c.registerReceiver(receiver,new IntentFilter(SampleEngine.SPOKEN));
        try (ActivityScenario<MainActivity> scene=ActivityScenario.launch(MainActivity.class)) {
            click(scene,"Wybierz silnik");
            choose(scene,"Testowy syntezator");
            waitFor("Engine selected",()->engine.equals(p.getString("engine","")));
            waitFor("Available default Polish voice",()->present(scene,"Test-A"));
            assertTrue(present(scene,"Zegar zatrzymany"));
            click(scene,"Wybierz głos");
            choose(scene,"Test-B");
            waitFor("Saved explicit voice",()->"Test-B".equals(p.getString("voice:"+engine,"")));
            click(scene,"Odsłuchaj godzinę");
            Intent preview=spoken.poll(30,TimeUnit.SECONDS);assertNotNull("preview",preview);
            assertEquals("Test-B",preview.getStringExtra("voice"));
            assertTrue(preview.getStringExtra("text").startsWith("Jest godzina "));
            assertNull(notice(c));

            click(scene,"Uruchom");
            waitFor("Green running state",()->present(scene,"Zegar działa"));
            Intent announced=spoken.poll(30,TimeUnit.SECONDS);assertNotNull("background clock",announced);
            assertEquals("Test-B",announced.getStringExtra("voice"));
            waitFor("Ongoing notification",()->notice(c)!=null && notice(c).actions.length==3);
            assertEquals(R.drawable.ic_clock_speaking, notice(c).getSmallIcon().getResId());
            action(c,"Głośniej");waitFor("Volume capped at 100",()->p.getInt("volume",-1)==100);
            action(c,"Ciszej");waitFor("Volume reflected on screen",()->present(scene,"Głośność odczytu · 90%"));
            waitFor("Volume reflected in notification",()->notice(c).extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("90%"));
            scene.moveToState(Lifecycle.State.CREATED);
            action(c,"Zatrzymaj");waitFor("Notification removed while app is backgrounded",()->notice(c)==null);
            scene.moveToState(Lifecycle.State.RESUMED);
            assertTrue(present(scene,"Zegar zatrzymany"));
            waitFor("Saved voice after reopening",()->present(scene,"Test-B"));
            assertEquals(90,p.getInt("volume",-1));
        } finally {
            c.stopService(new Intent(c,ClockService.class));
            c.unregisterReceiver(receiver);
        }
    }
}
