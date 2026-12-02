package eu.expresselectro.talkingclock;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final int BACK = 0xff111827, PANEL = 0xff1d283a, TEXT = 0xfff4f6fb, MUTED = 0xffbecbdb;
    private static final int GREEN = 0xff176241, RED = 0xff962f43, IDLE = 0xff364356;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
    private final Runnable stateObserver = this::showStatus;
    private final Runnable tick = new Runnable() {
        public void run() {
            clock.setText(time.format(new Date()));
            handler.postDelayed(this, 1000 - System.currentTimeMillis() % 1000);
        }
    };
    private SharedPreferences prefs;
    private LinearLayout page;
    private TextView clock, status, engineName, voiceName, speechInfo, volumeLabel, rateLabel;
    private SeekBar volume, rate;
    private Button start, stop, chooseVoice, preview, permission;
    private SpeechOutput speech;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("clock", MODE_PRIVATE);
        ClockService.ensureChannel(this);
        getWindow().setStatusBarColor(BACK);
        getWindow().setNavigationBarColor(BACK);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BACK);
        scroll.setFillViewport(true);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(14), dp(18), dp(24));
        scroll.addView(page);
        setContentView(scroll);

        TextView heading = text(page, "Talking Clock", 25, TEXT);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout timer = section();
        clock = text(timer, "", 46, TEXT);
        clock.setTypeface(Typeface.MONOSPACE);
        status = text(timer, "", 18, TEXT);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout controls = new LinearLayout(this);
        timer.addView(controls);
        start = button("Uruchom", v -> startClock());
        stop = button("Zatrzymaj", v -> stopService(new Intent(this, ClockService.class)));
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -2, 1);
        left.setMarginEnd(dp(6));
        controls.addView(start, left);
        controls.addView(stop, new LinearLayout.LayoutParams(0, -2, 1));
        permission = button("Włącz powiadomienie zegara", v -> openNotificationSettings());
        timer.addView(permission);

        LinearLayout schedule = section();
        title(schedule, "Odczyt godziny");
        text(schedule, "Interwał", 14, MUTED);
        Integer[] values = {1, 5, 10, 15, 30, 60};
        List<String> labels = new ArrayList<>();
        for (int n : values) labels.add(n + " min");
        Spinner interval = new Spinner(this);
        interval.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
        interval.setSelection(Math.max(0, Arrays.asList(values).indexOf(prefs.getInt("interval", 10))));
        schedule.addView(interval);
        interval.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(AdapterView<?> parent) {}
            public void onItemSelected(AdapterView<?> parent, View v, int i, long id) {
                prefs.edit().putInt("interval", values[i]).apply();
            }
        });
        Switch quiet = new Switch(this);
        quiet.setText("Cisza nocna 22:00–07:00");
        quiet.setChecked(prefs.getBoolean("quiet", false));
        quiet.setMinHeight(dp(48));
        schedule.addView(quiet);
        quiet.setOnCheckedChangeListener((b, on) -> prefs.edit().putBoolean("quiet", on).apply());

        LinearLayout sound = section();
        title(sound, "Głos i głośność");
        engineName = text(sound, "", 15, MUTED);
        sound.addView(button("Wybierz silnik", v -> enginesDialog()));
        voiceName = text(sound, "", 15, MUTED);
        chooseVoice = button("Wybierz głos", v -> voicesDialog());
        sound.addView(chooseVoice);
        speechInfo = text(sound, "", 14, MUTED);
        volumeLabel = text(sound, "", 16, TEXT);
        volume = slider(sound, "volume", 100, "Głośność odczytu");
        rateLabel = text(sound, "", 16, TEXT);
        rate = slider(sound, "rate", 50, "Szybkość mowy");
        preview = button("Odsłuchaj godzinę", v -> {
            if (speech == null || !speech.speakTime(System.currentTimeMillis()))
                Toast.makeText(this, "Odczyt jest chwilowo niedostępny", Toast.LENGTH_SHORT).show();
        });
        sound.addView(preview);
        showLevels();
        showStatus();
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private LinearLayout section() {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(dp(15), dp(12), dp(15), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PANEL);
        bg.setCornerRadius(dp(14));
        group.setBackground(bg);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(12);
        page.addView(group, params);
        return group;
    }
    private TextView text(LinearLayout parent, String label, int size, int color) {
        TextView t = new TextView(this);
        t.setText(label); t.setTextSize(size); t.setTextColor(color);
        t.setPadding(0,dp(3),0,dp(4)); parent.addView(t);
        return t;
    }
    private void title(LinearLayout group, String label) {
        text(group, label, 19, TEXT).setTypeface(Typeface.DEFAULT, Typeface.BOLD);
    }
    private Button button(String label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label); b.setAllCaps(false); b.setTextColor(TEXT); b.setOnClickListener(click);
        b.setBackgroundTintList(ColorStateList.valueOf(IDLE));
        return b;
    }
    private SeekBar slider(LinearLayout group, String key, int fallback, String description) {
        SeekBar bar = new SeekBar(this);
        bar.setContentDescription(description); bar.setMax(100);
        bar.setProgress(prefs.getInt(key, fallback)); bar.setMinimumHeight(dp(40));
        group.addView(bar);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
            public void onProgressChanged(SeekBar s, int value, boolean user) {
                if (user) prefs.edit().putInt(key, value).apply();
            }
        });
        return bar;
    }
    private void showLevels() {
        int vol = prefs.getInt("volume", 100), speed = prefs.getInt("rate", 50);
        volume.setProgress(vol); rate.setProgress(speed);
        volumeLabel.setText("Głośność odczytu · " + vol + "%");
        rateLabel.setText(String.format(new Locale("pl"), "Szybkość mowy · %.2f×", 0.5f + speed / 100f));
    }
    private void showStatus() {
        boolean on = ClockService.running();
        status.setText(on ? "●  Zegar działa" : "●  Zegar zatrzymany");
        status.setTextColor(on ? 0xff8aefbb : 0xffffacb6);
        start.setBackgroundTintList(ColorStateList.valueOf(on ? GREEN : IDLE));
        stop.setBackgroundTintList(ColorStateList.valueOf(on ? IDLE : RED));
        start.setEnabled(!on); stop.setEnabled(on);
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel channel = nm.getNotificationChannel(ClockService.CHANNEL);
        permission.setVisibility(on && (!nm.areNotificationsEnabled() || channel.getImportance() == NotificationManager.IMPORTANCE_NONE)
            ? View.VISIBLE : View.GONE);
    }
    private void startClock() {
        startForegroundService(new Intent(this, ClockService.class).setAction(ClockService.START));
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }
    private void openNotificationSettings() {
        boolean enabled = getSystemService(NotificationManager.class).areNotificationsEnabled();
        Intent settings = new Intent(enabled ? Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS : Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        if (enabled) settings.putExtra(Settings.EXTRA_CHANNEL_ID, ClockService.CHANNEL);
        startActivity(settings);
    }
    private void showVoice() {
        String engine = prefs.getString("engine", "");
        String label = engine.isEmpty() ? "Domyślny Androida" : engine;
        List<TextToSpeech.EngineInfo> engines = speech.engines();
        for (TextToSpeech.EngineInfo item : engines) if (item.name.equals(engine)) label = item.label;
        engineName.setText("Silnik · " + label);
        Voice current = speech.current();
        voiceName.setText(current == null ? "Głos · —" : "Głos · " + SpeechOutput.describe(current));
        chooseVoice.setEnabled(!speech.voices().isEmpty());
        preview.setEnabled(speech.ready());
        String hint = speech.problem();
        if (hint.isEmpty() && !speech.ready()) hint = "Wczytywanie syntezatora…";
        speechInfo.setText(hint);
        speechInfo.setVisibility(hint.isEmpty() ? View.GONE : View.VISIBLE);
    }
    private void enginesDialog() {
        if (speech == null) return;
        List<TextToSpeech.EngineInfo> engines = speech.engines();
        String selected = prefs.getString("engine", "");
        String[] names = new String[engines.size() + 1];
        names[0] = "Domyślny Androida";
        int index = 0;
        for (int i=0; i<engines.size(); i++) {
            names[i+1] = engines.get(i).label;
            if (engines.get(i).name.equals(selected)) index = i+1;
        }
        new AlertDialog.Builder(this).setTitle("Silnik mowy").setSingleChoiceItems(names, index, (d,i) -> {
            prefs.edit().putString("engine", i==0 ? "" : engines.get(i-1).name).apply();
            d.dismiss();
        }).setNegativeButton("Anuluj", null).show();
    }
    private void voicesDialog() {
        if (speech == null) return;
        List<Voice> voices = speech.voices();
        String key = speech.voiceKey(), selected = prefs.getString(key, "");
        String[] names = new String[voices.size()+1];
        names[0] = "Domyślny głos silnika";
        int index = 0;
        for (int i=0; i<voices.size(); i++) {
            names[i+1] = SpeechOutput.describe(voices.get(i));
            if (voices.get(i).getName().equals(selected)) index = i+1;
        }
        new AlertDialog.Builder(this).setTitle("Głos do odczytu godziny").setSingleChoiceItems(names,index,(d,i) -> {
            prefs.edit().putString(key, i==0 ? "" : voices.get(i-1).getName()).apply();
            d.dismiss();
        }).setNegativeButton("Anuluj",null).show();
    }
    @Override protected void onStart() {
        super.onStart();
        prefs.registerOnSharedPreferenceChangeListener(this);
        ClockService.observe(stateObserver);
        speech = new SpeechOutput(this, prefs, this::showVoice);
        speech.open(); showVoice(); showStatus(); showLevels(); tick.run();
    }
    private void refreshNotification() {
        showStatus();
        if (ClockService.running() && getSystemService(NotificationManager.class).areNotificationsEnabled())
            startService(new Intent(this, ClockService.class).setAction(ClockService.REFRESH));
    }
    @Override protected void onResume() { super.onResume(); refreshNotification(); }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        refreshNotification();
    }
    @Override public void onSharedPreferenceChanged(SharedPreferences p,String key) {
        if (key == null) return;
        if (key.equals("volume") || key.equals("rate")) showLevels();
        if (speech != null && key.equals("engine")) { speech.open(); showVoice(); }
        else if (speech != null && key.equals(speech.voiceKey())) speech.applyVoice();
    }
    @Override protected void onStop() {
        ClockService.removeObserver(stateObserver);
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        handler.removeCallbacksAndMessages(null);
        if (speech != null) { speech.close(); speech = null; }
        super.onStop();
    }
}
