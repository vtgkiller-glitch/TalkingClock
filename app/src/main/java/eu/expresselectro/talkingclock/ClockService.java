package eu.expresselectro.talkingclock;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

public class ClockService extends Service implements SharedPreferences.OnSharedPreferenceChangeListener {
    static final String START = "clock.start", STOP = "clock.stop", LOWER = "clock.lower", RAISE = "clock.raise";
    static final String REFRESH = "clock.refresh";
    static final String CHANNEL = "clock";
    static final int NOTICE = 1;
    private static final Set<Runnable> observers = new HashSet<>();
    private static boolean running;
    static boolean running() { return running; }
    static void observe(Runnable listener) { observers.add(listener); }
    static void removeObserver(Runnable listener) { observers.remove(listener); }
    private static void setRunning(boolean value) {
        if (running == value) return;
        running = value;
        for (Runnable listener : new HashSet<>(observers)) listener.run();
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private SpeechOutput speech;
    private PowerManager.WakeLock wakeLock;
    private long lastMinute = -1;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long time = System.currentTimeMillis();
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(time);
            int hour = c.get(Calendar.HOUR_OF_DAY);
            long minute = time / 60000;
            if (minute != lastMinute && c.get(Calendar.MINUTE) % Math.max(1, prefs.getInt("interval", 10)) == 0
                && (!prefs.getBoolean("quiet", false) || (hour >= 7 && hour < 22))
                && speech.speakTime(time)) lastMinute = minute;
            handler.postDelayed(this, 1000 - time % 1000);
        }
    };

    static void ensureChannel(Context c) {
        c.getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL, "Działanie zegara", NotificationManager.IMPORTANCE_LOW));
    }

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("clock", MODE_PRIVATE);
        ensureChannel(this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (START.equals(action)) {
            if (!running) {
                startForeground(NOTICE, notification());
                wakeLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TalkingClock:timer");
                wakeLock.acquire();
                speech = new SpeechOutput(this, prefs, () -> {});
                speech.open();
                prefs.registerOnSharedPreferenceChangeListener(this);
                setRunning(true);
                handler.post(tick);
            }
        } else if (STOP.equals(action) || !running) {
            finishClock();
            stopSelfResult(startId);
        } else if (REFRESH.equals(action)) {
            getSystemService(NotificationManager.class).notify(NOTICE, notification());
        } else if (LOWER.equals(action) || RAISE.equals(action)) {
            int volume = prefs.getInt("volume", 100);
            prefs.edit().putInt("volume", Math.max(0, Math.min(100, volume + (RAISE.equals(action) ? 10 : -10)))).apply();
        }
        return START_NOT_STICKY;
    }

    private Notification.Action action(String command, String title, int icon) {
        Intent intent = new Intent(this, ClockService.class).setAction(command);
        PendingIntent pi = PendingIntent.getService(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon),title,pi).build();
    }

    private Notification notification() {
        int volume = prefs.getInt("volume", 100);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Talking Clock działa w tle")
            .setContentText("Co " + prefs.getInt("interval", 10) + " min · Głośność mowy " + volume + "%")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)

            .addAction(action(LOWER, "Ciszej −", android.R.drawable.ic_media_rew))
            .addAction(action(RAISE, "Głośniej +", android.R.drawable.ic_media_ff))
            .addAction(action(STOP, "Zatrzymaj", android.R.drawable.ic_menu_close_clear_cancel));
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return builder.build();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if (!running || key == null) return;
        if (key.equals("engine")) speech.open();
        else if (key.equals(speech.voiceKey())) speech.applyVoice();
        if (key.equals("volume") || key.equals("interval")) getSystemService(NotificationManager.class).notify(NOTICE, notification());
    }

    private void finishClock() {
        setRunning(false);
        handler.removeCallbacksAndMessages(null);
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        if (speech != null) { speech.close(); speech = null; }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
    }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() { finishClock(); super.onDestroy(); }
}
