package eu.expresselectro.talkingclock;

import android.content.Intent;
import android.media.AudioFormat;
import android.speech.tts.*;
import java.util.*;

public class SampleEngine extends TextToSpeechService {
    static final String SPOKEN = "eu.expresselectro.talkingclock.test.SPOKEN";
    @Override protected String[] onGetLanguage() { return new String[]{"pol","POL",""}; }
    @Override protected int onIsLanguageAvailable(String lang,String country,String variant) {
        return "pol".equals(lang) ? TextToSpeech.LANG_COUNTRY_AVAILABLE : TextToSpeech.LANG_NOT_SUPPORTED;
    }
    @Override protected int onLoadLanguage(String lang,String country,String variant) { return onIsLanguageAvailable(lang,country,variant); }
    @Override public List<Voice> onGetVoices() {
        List<Voice> result = new ArrayList<>();
        for (String id:new String[]{"Test-A","Test-B"}) result.add(new Voice(id,new Locale("pl","PL"),Voice.QUALITY_NORMAL,
            Voice.LATENCY_NORMAL,false,Collections.emptySet()));
        return result;
    }
    @Override public String onGetDefaultVoiceNameFor(String lang,String country,String variant) { return "Test-A"; }
    @Override public int onLoadVoice(String name) { return onIsValidVoiceName(name); }
    @Override public int onIsValidVoiceName(String name) { return "Test-A".equals(name)||"Test-B".equals(name) ? TextToSpeech.SUCCESS : TextToSpeech.ERROR; }
    @Override protected void onStop() {}
    @Override protected void onSynthesizeText(SynthesisRequest req,SynthesisCallback cb) {
        sendBroadcast(new Intent(SPOKEN).setPackage("eu.expresselectro.talkingclock")
            .putExtra("voice",req.getVoiceName()).putExtra("text",req.getCharSequenceText().toString()));
        cb.start(16000,AudioFormat.ENCODING_PCM_16BIT,1);
        cb.audioAvailable(new byte[320],0,320);
        cb.done();
    }
}
