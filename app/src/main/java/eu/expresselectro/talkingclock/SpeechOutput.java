package eu.expresselectro.talkingclock;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class SpeechOutput {
    private static final Locale POLISH = new Locale("pl", "PL");
    private static final String[] POLISH_HOURS = {
        "zero", "pierwsza", "druga", "trzecia", "czwarta", "piąta",
        "szósta", "siódma", "ósma", "dziewiąta", "dziesiąta", "jedenasta",
        "dwunasta", "trzynasta", "czternasta", "piętnasta", "szesnasta", "siedemnasta",
        "osiemnasta", "dziewiętnasta", "dwudziesta", "dwudziesta pierwsza",
        "dwudziesta druga", "dwudziesta trzecia"
    };
    private final Context context;
    private final SharedPreferences prefs;
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private int generation;
    private boolean initialized;
    private Voice defaultVoice;
    private Voice current;
    private String problem = "";
    private String engine;
    private List<Voice> voices = Collections.emptyList();

    SpeechOutput(Context context, SharedPreferences prefs, Runnable changed) {
        this.context = context.getApplicationContext();
        this.prefs = prefs;
        this.changed = changed;
    }

    void open() {
        close();
        int request = generation;
        engine = prefs.getString("engine", "");
        TextToSpeech.OnInitListener listener = status -> main.post(() -> {
            if (request != generation || tts == null) return;
            initialized = status == TextToSpeech.SUCCESS;
            if (initialized) {
                tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                Voice systemVoice = tts.getVoice();
                int languageStatus = tts.setLanguage(POLISH);
                defaultVoice = languageStatus >= 0 ? tts.getVoice() : systemVoice;
                ArrayList<Voice> available = new ArrayList<>();
                Set<Voice> offered = tts.getVoices();
                if (offered != null) for (Voice v : offered) {
                    if (v == null || v.getLocale() == null) continue;
                    Set<String> features = v.getFeatures();
                    if (features == null || !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) available.add(v);
                }
                available.sort(Comparator.comparing((Voice v) -> !"pl".equals(v.getLocale().getLanguage()))
                    .thenComparing(v -> v.getLocale().getDisplayName(POLISH)).thenComparing(Voice::getName));
                voices = available;
                applyVoice();
            } else {
                problem = "Nie udało się uruchomić syntezatora. Wybierz inny silnik lub sprawdź dane głosowe Androida.";
                changed.run();
            }
        });
        tts = engine.isEmpty() ? new TextToSpeech(context, listener) : new TextToSpeech(context, listener, engine);
    }

    String voiceKey() { return "voice:" + engine; }

    List<TextToSpeech.EngineInfo> engines() {
        return tts == null ? Collections.emptyList() : tts.getEngines();
    }

    List<Voice> voices() { return voices; }
    Voice current() { return current; }
    boolean ready() { return initialized && current != null; }
    String problem() { return problem; }

    void applyVoice() {
        if (!initialized) return;
        String name = prefs.getString(voiceKey(), "");
        Voice selected = null;
        for (Voice v : voices) if (v.getName().equals(name)) { selected = v; break; }
        problem = "";
        if (!name.isEmpty() && selected == null) problem = "Wybrany głos jest niedostępny. Używany jest głos domyślny.";
        Voice desired = selected == null ? defaultVoice : selected;
        if (desired != null && tts.setVoice(desired) == TextToSpeech.SUCCESS) current = desired;
        else {
            current = tts.getVoice();
            problem = current == null ? "Brak gotowego głosu. Sprawdź dane głosowe silnika." :
                "Silnik używa głosu zastępczego.";
        }
        changed.run();
    }

    static String timePhrase(long time, Locale locale) {
        if ("pl".equals(locale.getLanguage())) {
            Calendar clock = Calendar.getInstance(locale);
            clock.setTimeInMillis(time);
            if (clock.get(Calendar.MINUTE) == 30) {
                return "Jest godzina " + POLISH_HOURS[clock.get(Calendar.HOUR_OF_DAY)] + " trzydzieści";
            }
        }
        String prefix = "pl".equals(locale.getLanguage()) ? "Jest godzina " : "en".equals(locale.getLanguage()) ? "It is " : "";
        return prefix + new SimpleDateFormat("HH:mm", locale).format(new Date(time));
    }

    boolean speakTime(long time) {
        if (!ready()) return false;
        String phrase = timePhrase(time, current.getLocale());
        tts.setSpeechRate(0.5f + prefs.getInt("rate", 50) / 100f);
        Bundle params = new Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, prefs.getInt("volume", 100) / 100f);
        return tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, params, "clock-" + time) == TextToSpeech.SUCCESS;
    }

    static String describe(Voice voice) {
        return voice.getLocale().getDisplayName(POLISH) + " · " + voice.getName()
            + (voice.isNetworkConnectionRequired() ? " · online" : "");
    }

    void close() {
        generation++;
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        voices = Collections.emptyList();
        initialized = false;
        defaultVoice = null;
        current = null;
        problem = "";
    }
}
