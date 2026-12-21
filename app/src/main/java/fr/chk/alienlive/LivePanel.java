package fr.chk.alienlive;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Contrôle uniquement le mix local. La réception chez le public reste à vérifier. */
final class LivePanel extends Dialog {
    private final MainActivity host;
    private final VoiceEngine voice;
    private final SharedPreferences prefs;
    private final TextView status,name;
    private final ProgressBar level;
    private final Button mic,solo,game,media,full,chime,record,share,save;
    private LiveVoiceClip clip;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable meter=this::refresh;
    private final Runnable finishTone=this::stopTone;
    private AudioTrack tone;
    private String warning;
    private long checkedAt;

    LivePanel(MainActivity host,VoiceEngine voice){
        super(host);
        this.host=host;
        this.voice=voice;
        prefs=AlienData.prefs(host);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(R.layout.dialog_live);
        status=findViewById(R.id.shareStatus);
        name=findViewById(R.id.shareVoiceName);
        level=findViewById(R.id.shareSpeech);
        mic=findViewById(R.id.shareMic);
        solo=findViewById(R.id.shareSolo);
        game=findViewById(R.id.shareGame);
        media=findViewById(R.id.shareMedia);
        chime=findViewById(R.id.shareChime);
        full=findViewById(R.id.shareFull);
        record=findViewById(R.id.shareRecord);
        share=findViewById(R.id.shareClip);
        save=findViewById(R.id.shareSave);
        save.setOnClickListener(v->host.saveLiveClip(clip));
        record.setOnClickListener(v->{
            if(clip!=null&&!clip.done())clip.finish();
            else{
                clip=voice.beginClip();
                if(clip==null)
                    android.widget.Toast.makeText(host,"Active d’abord la voix.",android.widget.Toast.LENGTH_SHORT).show();
            }
            settingsChanged();
        });
        share.setOnClickListener(v->{
            LiveVoiceClip selected=clip;
            if(selected==null||!selected.done()||selected.frames()==0)return;
            host.setSceneVoice(false);
            VoiceShare.choose(host,selected::writeWave);
        });
        mic.setOnClickListener(v->{
            stopTone();
            host.setSceneVoice(!host.speaking());
            settingsChanged();
        });
        solo.setOnClickListener(v->{
            prefs.edit().putBoolean("voiceSolo",!prefs.getBoolean("voiceSolo",false)).apply();
            restartIfNeeded();
        });
        game.setOnClickListener(v->route(true));
        media.setOnClickListener(v->route(false));
        chime.setOnClickListener(v->testSound());
        full.setOnClickListener(v->{dismiss();host.showAvatar();});
        findViewById(R.id.shareInspect).setOnClickListener(v->{dismiss();host.chooseCapture();});
        findViewById(R.id.shareClose).setOnClickListener(v->dismiss());
        setOnDismissListener(d->pauseChecks());
    }

    private void route(boolean asGame){
        if(asGame==prefs.getBoolean("voiceGame",true))return;
        prefs.edit().putBoolean("voiceGame",asGame).apply();
        restartIfNeeded();
    }
    private void restartIfNeeded(){
        stopTone();
        if(host.speaking())host.setSceneVoice(true);
        settingsChanged();
    }
    private void settingsChanged(){
        checkedAt=0;
        boolean asGame=prefs.getBoolean("voiceGame",true),dry=prefs.getBoolean("voiceSolo",false);
        boolean clear=dry||prefs.getBoolean("voiceClear",true);
        int id=Math.max(0,Math.min(VoiceEngine.PRESETS.length-1,prefs.getInt("voicePreset",0)));
        name.setText(VoiceEngine.PRESETS[id]+(clear?"  ·  Parole claire":"  ·  Effets")+
            "  ·  Fond "+(dry?0:prefs.getInt("voiceAmbience",VoiceEngine.DEFAULT_AMBIENCE))+" %");
        game.setSelected(asGame);
        media.setSelected(!asGame);
        game.setText(asGame?"✓ Jeu mobile":"Jeu mobile");
        media.setText(asGame?"Multimédia":"✓ Multimédia");
        solo.setSelected(dry);
        solo.setText(dry?"✓ Voix seule · rétablir le mix":"Voix seule · sans ambiance");
        ui.removeCallbacks(meter);
        refresh();
    }
    void open(){
        show();
        Window w=getWindow();
        if(w!=null){
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.WRAP_CONTENT);
            w.setVolumeControlStream(AudioManager.STREAM_MUSIC);
        }
        settingsChanged();
    }
    void resumeChecks(){if(isShowing())settingsChanged();}
    void pauseChecks(){ui.removeCallbacks(meter);stopTone();}

    private void refresh(){
        if(!isShowing()||!host.foreground())return;
        boolean on=host.speaking();
        long now=android.os.SystemClock.uptimeMillis();
        if(checkedAt==0||now-checkedAt>=500){
            checkedAt=now;
            warning=warning(host,voice,on);
        }
        String text=warning!=null?warning:on?
            (voice.getSpokenLevel()>.003f?"Voix détectée sur ce téléphone":"Parle pour vérifier ta voix")+
            " · contrôle le LIVE sur un autre appareil.":
            "Voix coupée. Les 3 notes fonctionnent aussi sans micro.";
        if(!text.contentEquals(status.getText()))status.setText(text);
        status.setTextColor(host.getResources().getColor(warning==null?R.color.studio_text:R.color.studio_warning));
        level.setProgress(on?Math.max(0,60+Math.round(20f*(float)Math.log10(Math.max(.001f,voice.getSpokenLevel())))):0);
        if(mic.isSelected()!=on||full.getTag()==null){
            mic.setSelected(on);
            mic.setText(on?"Couper la voix":"Activer la voix");
            full.setText(on?"Plein écran avec la voix":"Plein écran sans voix");
            full.setTag(Boolean.TRUE);
        }
        LiveVoiceClip current=clip;
        boolean recording=current!=null&&!current.done();
        record.setEnabled(on||recording);
        record.setSelected(recording);
        record.setText(recording?"Arrêter l’essai · "+(15-current.frames()/LiveVoiceClip.RATE)+" s":"Enregistrer la voix du direct · 15 s");
        boolean available=current!=null&&current.done()&&current.frames()>0;
        share.setVisibility(available?View.VISIBLE:View.GONE);
        save.setVisibility(available?View.VISIBLE:View.GONE);
        if(available)share.setText(current.speech()?"Partager le son transformé (WAV)":"Partager l’essai (aucune parole détectée)");
        ui.postDelayed(meter,120);
    }

    static String warning(Context c,VoiceEngine voice,boolean on){
        if(on&&voice.isSilenced())return "Android a coupé le micro. Coupe le micro TikTok et garde le son interne.";
        AudioManager audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        if(audio!=null&&audio.getStreamVolume(AudioManager.STREAM_MUSIC)==0)
            return "Volume multimédia à zéro. Monte le son du téléphone.";
        if(on&&voice.missingInput())return "Aucun signal du micro. Vérifie les accès et le micro TikTok.";
        if(Build.VERSION.SDK_INT<29)return "Le partage du son interne nécessite Android 10 ou une fonction du fabricant.";
        return null;
    }

    private void testSound(){
        stopTone();
        if(!voice.playCheck()){
            // Test possible même avant l'autorisation micro. Mêmes attributs
            // que la scène, sans démarrer d'enregistreur ni ouvrir le micro.
            try{
                int rate=VoiceEngine.SAMPLE_RATE;
                short[] pcm=new short[rate];
                LiveCheck.mix(pcm,pcm.length,0,rate);
                AudioFormat format=new AudioFormat.Builder().setSampleRate(rate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
                tone=new AudioTrack(VoiceEngine.shareAttributes(prefs.getBoolean("voiceGame",true)),
                    format,pcm.length*2,AudioTrack.MODE_STATIC,AudioManager.AUDIO_SESSION_ID_GENERATE);
                if(tone.write(pcm,0,pcm.length)!=pcm.length)throw new IllegalStateException();
                tone.play();
            }catch(RuntimeException e){
                stopTone();
                android.widget.Toast.makeText(host,"Sortie indisponible. Essaie l’autre piste.",android.widget.Toast.LENGTH_LONG).show();
                return;
            }
        }
        chime.setText("Écoute les 3 notes…");
        chime.setEnabled(false);
        ui.postDelayed(finishTone,1450);
    }
    private void stopTone(){
        ui.removeCallbacks(finishTone);
        if(tone!=null){tone.release();tone=null;}
        chime.setEnabled(true);
        chime.setText("Jouer les 3 notes");
    }
}
