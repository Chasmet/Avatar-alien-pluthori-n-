package fr.chk.alienlive;

import android.content.Context;
import android.content.SharedPreferences;

final class VoiceSettings {
    /** Les anciennes valeurs trop chargées sont réduites une seule fois.
      * Conserver les volumes inférieurs et les sélections de timbre. */
    static SharedPreferences prepare(Context c){
        SharedPreferences p=AlienData.prefs(c);
        if(!p.getBoolean("clearVoiceDefaults",false)){
            p.edit().putBoolean("clearVoiceDefaults",true)
                .putInt("voiceDepth",Math.min(p.getInt("voiceDepth",52),52))
                .putInt("voiceMix",Math.min(p.getInt("voiceMix",30),30))
                .putInt("voiceAmbience",Math.min(p.getInt("voiceAmbience",16),16))
                .putBoolean("voiceClear",true).apply();
        }
        return p;
    }
}
