package com.vijay.joyride;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.util.Locale;

/** Uses the Android media audio route (Bluetooth when selected by the OS). */
final class VoiceFeedback {
    static boolean prepare(Context context,TextToSpeech engine,int language,boolean offline){
        if(engine==null)return false;
        Locale locale=Locale.forLanguageTag(BuddyLanguage.voice(language));
        try{
            engine.setAudioAttributes(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
            if(offline){
                java.util.Set<Voice> voices=engine.getVoices();
                if(voices==null)return false;
                for(Voice v:voices)if(!v.isNetworkConnectionRequired()&&v.getLocale().getLanguage().equals(locale.getLanguage()))return engine.setVoice(v)==TextToSpeech.SUCCESS;
                return false;
            }
            return engine.setLanguage(locale)>=TextToSpeech.LANG_AVAILABLE;
        }catch(RuntimeException e){return false;}
    }
}
