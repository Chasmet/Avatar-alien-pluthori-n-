package fr.chk.alienlive;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.IOException;
import java.io.OutputStream;

/** Le test différé coupe la capture avant la lecture, même sans casque. */
public final class VoiceActivity extends Activity {
    private static final int REQUEST_MIC=77, EXPORT=78;
    private static final String[] DESCRIPTIONS={
        "Une voix profonde pour les dialogues de Pluthor.",
        "Un grave plus léger pour la narration.",
        "Une résonance métallique sur les syllabes.",
        "Un timbre aérien, plus aigu.",
        "Un timbre de synthèse très marqué.",
        "La voix la plus grave du studio.",
        "Un grain rugueux sur les syllabes.",
        "Une intonation mystérieuse pour les récits."
    };
    private enum Mode { IDLE, SAMPLE, LIVE, PLAY }
    private Mode mode=Mode.IDLE, requested;
    private VoiceEngine engine;
    private AudioTrack player;
    private VoiceSample recording,clip;
    private TextView state,depthText,mixText,description,db,outputDb,clipInfo;
    private SeekBar depth,mix;
    private Spinner presets;
    private Button toggle,reset,record,play,export;
    private View clipPanel;
    private ProgressBar inputLevel,outputLevel,progress;
    private int preset;
    private boolean resumed,permissionPending,exporting;
    private long started;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable meter=this::tick;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        setContentView(R.layout.activity_voice);
        state=findViewById(R.id.voiceState);
        toggle=findViewById(R.id.voiceToggle);
        reset=findViewById(R.id.voiceReset);
        db=findViewById(R.id.voiceDb);
        outputDb=findViewById(R.id.voiceOutputDb);
        inputLevel=findViewById(R.id.voiceLevel);
        outputLevel=findViewById(R.id.voiceOutputLevel);
        progress=findViewById(R.id.voiceProgress);
        progress.setMax(VoiceSample.FRAMES);
        clipPanel=findViewById(R.id.voiceSamplePanel);
        clipInfo=findViewById(R.id.voiceSampleInfo);
        record=findViewById(R.id.voiceRecord);
        play=findViewById(R.id.voicePlay);
        export=findViewById(R.id.voiceExport);
        description=findViewById(R.id.voiceDescription);
        depthText=findViewById(R.id.voiceDepthLabel);
        mixText=findViewById(R.id.voiceMixLabel);
        depth=findViewById(R.id.voiceDepth);
        mix=findViewById(R.id.voiceMix);
        presets=findViewById(R.id.voicePresets);
        clip=(VoiceSample)getLastNonConfigurationInstance();
        engine=new VoiceEngine(message->runOnUiThread(()->{
            if(resumed&&(mode==Mode.LIVE||mode==Mode.SAMPLE))state.setText(message);
        }));
        depth.setProgress(AlienData.prefs(this).getInt("voiceDepth",75));
        mix.setProgress(AlienData.prefs(this).getInt("voiceMix",85));
        updateFx();
        SeekBar.OnSeekBarChangeListener changes=new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar s,int v,boolean user){if(user)updateFx();}
            @Override public void onStartTrackingTouch(SeekBar s){}
            @Override public void onStopTrackingTouch(SeekBar s){saveFx();}
        };
        depth.setOnSeekBarChangeListener(changes);
        mix.setOnSeekBarChangeListener(changes);
        presets.setPrompt("Choisir un timbre");
        presets.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,VoiceEngine.PRESETS));
        preset=Math.max(0,Math.min(VoiceEngine.PRESETS.length-1,AlienData.prefs(this).getInt("voicePreset",0)));
        presets.setSelection(preset);
        applyPreset();
        presets.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(AdapterView<?> parent,View view,int index,long id){
                if(index==preset)return;
                preset=index;
                applyPreset();
                AlienData.prefs(VoiceActivity.this).edit().putInt("voicePreset",index).apply();
            }
            @Override public void onNothingSelected(AdapterView<?> parent){}
        });
        reset.setOnClickListener(v->{
            depth.setProgress(75);
            mix.setProgress(85);
            updateFx();
            saveFx();
        });
        record.setOnClickListener(v->requestAudio(Mode.SAMPLE));
        toggle.setOnClickListener(v->requestAudio(Mode.LIVE));
        play.setOnClickListener(v->{
            if(mode==Mode.PLAY)stopAudio("Lecture arrêtée.");
            else listen();
        });
        export.setOnClickListener(v->chooseFile());
        findViewById(R.id.saveVoice).setOnClickListener(v->finish());
        showControls();
    }

    private void applyPreset(){
        engine.setPreset(preset);
        description.setText(DESCRIPTIONS[preset]);
        if(mode==Mode.LIVE)state.setText(VoiceEngine.PRESETS[preset]);
    }
    private void saveFx(){
        AlienData.prefs(this).edit().putInt("voiceDepth",depth.getProgress())
            .putInt("voiceMix",mix.getProgress()).apply();
    }
    private void updateFx(){
        engine.setDepth(depth.getProgress()/100f);
        engine.setMix(mix.getProgress()/100f);
        depthText.setText("Profondeur  ·  "+depth.getProgress()+" %");
        mixText.setText("Texture robotique  ·  "+mix.getProgress()+" %");
    }
    private void showControls(){
        boolean live=mode==Mode.LIVE, sampling=mode==Mode.SAMPLE, playing=mode==Mode.PLAY;
        boolean edit=!sampling&&!playing;
        presets.setEnabled(edit);
        depth.setEnabled(edit);
        mix.setEnabled(edit);
        reset.setEnabled(edit);
        toggle.setEnabled(!permissionPending&&edit);
        toggle.setSelected(live);
        toggle.setText(live?"Arrêter le direct":"Écouter en direct au casque");
        record.setEnabled(!permissionPending&&!live&&!playing);
        record.setAlpha(record.isEnabled()?1f:.45f);
        record.setText(sampling?"Annuler l’essai":clip==null?"Tester ma voix · 6 s":"Nouvel essai · 6 s");
        clipPanel.setVisibility(clip!=null&&!sampling&&!live?View.VISIBLE:View.GONE);
        if(clip!=null)clipInfo.setText("Dernier essai · "+clip.settings);
        play.setText(playing?"Arrêter":"Réécouter");
        export.setEnabled(!exporting&&!permissionPending);
        progress.setVisibility(sampling||playing?View.VISIBLE:View.GONE);
        progress.setProgress(0);
        db.setText("Coupé");
        outputDb.setText("—");
        inputLevel.setProgress(0);
        outputLevel.setProgress(0);
    }

    private void requestAudio(Mode target){
        if(mode==target){stopAudio(target==Mode.LIVE?"Direct arrêté.":"Essai annulé.");return;}
        if(mode!=Mode.IDLE||permissionPending)return;
        requested=target;
        if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            permissionPending=true;
            showControls();
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_MIC);
        }else startAudio();
    }
    private void startAudio(){
        if(!resumed||requested==null||permissionPending)return;
        mode=requested;
        requested=null;
        if(mode==Mode.SAMPLE){
            recording=new VoiceSample(VoiceEngine.PRESETS[preset]+" · "+depth.getProgress()+" % / "+mix.getProgress()+" %");
            if(!engine.startSample(recording.pcm)){stopAudio(null);return;}
            state.setText("Parle maintenant. La lecture suivra automatiquement.");
        }else{
            if(!engine.start()){stopAudio(null);return;}
            state.setText("Direct · "+VoiceEngine.PRESETS[preset]);
        }
        beginMeter();
    }
    private void beginMeter(){
        showControls();
        started=SystemClock.elapsedRealtime();
        ui.post(meter);
    }
    private static void setLevel(ProgressBar bar,TextView label,float rms){
        int db=Math.min(0,Math.round(20f*(float)Math.log10(Math.max(.001f,rms))));
        bar.setProgress(db+60);
        label.setText(db<=-60?"≤−60 dBFS":db+" dBFS");
    }
    private void tick(){
        if(!resumed||mode==Mode.IDLE)return;
        long elapsed=SystemClock.elapsedRealtime()-started;
        if(mode==Mode.PLAY){
            int pos=Math.min(VoiceSample.FRAMES,player.getPlaybackHeadPosition());
            if(pos==VoiceSample.FRAMES||elapsed>8000){
                stopAudio(pos==VoiceSample.FRAMES?"Essai terminé. Tu peux le réécouter ou l’exporter.":"Lecture interrompue. Vérifie la sortie audio.");
                return;
            }
            progress.setProgress(pos);
            setLevel(outputLevel,outputDb,clip.level(pos));
        }else{
            boolean running=engine.isRunning();
            if(mode==Mode.SAMPLE){
                int frames=engine.sampleCount();
                if(frames==VoiceSample.FRAMES){
                    VoiceSample complete=recording;
                    stopAudio(null);
                    if(complete.loudest()<.001f){
                        state.setText("Essai trop faible. Rapproche le micro et vérifie que les deux niveaux bougent.");
                        return;
                    }
                    clip=complete;
                    listen();
                    return;
                }
                if(elapsed>10000){stopAudio("Le micro ne répond pas. Ferme les autres enregistreurs et réessaie.");return;}
                progress.setProgress(frames);
                record.setText("Annuler · "+(6-frames/VoiceSample.RATE)+" s");
            }
            if(!running){stopAudio("Capture interrompue. Vérifie le micro et réessaie.");return;}
            setLevel(inputLevel,db,engine.getLevel());
            setLevel(outputLevel,outputDb,engine.getOutputLevel());
        }
        ui.postDelayed(meter,100);
    }

    private void listen(){
        if(mode!=Mode.IDLE||clip==null||!resumed)return;
        try{
            AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            AudioFormat fmt=new AudioFormat.Builder().setSampleRate(VoiceSample.RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
            player=new AudioTrack(attrs,fmt,clip.pcm.length*2,AudioTrack.MODE_STATIC,AudioManager.AUDIO_SESSION_ID_GENERATE);
            if(player.write(clip.pcm,0,clip.pcm.length)!=clip.pcm.length)throw new IllegalStateException();
            player.play();
            mode=Mode.PLAY;
            state.setText("Lecture de la voix transformée · micro coupé");
            beginMeter();
        }catch(RuntimeException e){stopAudio("Lecture impossible. Tu peux exporter le WAV.");}
    }
    private void stopAudio(String message){
        ui.removeCallbacks(meter);
        mode=Mode.IDLE;
        engine.stop();
        recording=null;
        if(player!=null){
            try{player.stop();}catch(RuntimeException ignored){}
            player.release();
            player=null;
        }
        showControls();
        if(message!=null)state.setText(message);
    }

    private void chooseFile(){
        if(clip==null||exporting)return;
        stopAudio(null);
        Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("audio/wav").putExtra(Intent.EXTRA_TITLE,"Pluthor-Voix.wav");
        try{startActivityForResult(save,EXPORT);}
        catch(android.content.ActivityNotFoundException e){state.setText("Aucun sélecteur de fichiers disponible.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=EXPORT)return;
        Uri uri=data==null?null:data.getData();
        if(result!=RESULT_OK||uri==null){state.setText("Export annulé.");return;}
        VoiceSample sample=clip;
        if(sample==null){state.setText("Essai expiré. Lance un nouvel essai.");return;}
        exporting=true;
        export.setEnabled(false);
        state.setText("Export de la voix transformée…");
        new Thread(()->{
            boolean success=true;
            try(OutputStream out=getContentResolver().openOutputStream(uri)){
                if(out==null)throw new IOException();
                sample.writeWave(out);
            }catch(IOException|RuntimeException e){success=false;}
            String resultText=success?"WAV enregistré.":"Échec de l’export WAV. Choisis un autre emplacement.";
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                exporting=false;
                export.setEnabled(true);
                if(mode==Mode.IDLE)state.setText(resultText);
            });
        },"Pluthor-WAV").start();
    }
    // Ne jamais sérialiser le PCM dans un Bundle ou sur disque pendant une rotation.
    @Override public Object onRetainNonConfigurationInstance(){return clip;}

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==REQUEST_MIC&&permissionPending){
            permissionPending=false;
            if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)startAudio();
            else{
                requested=null;
                showControls();
                state.setText("Autorise le micro pour tester ta voix.");
            }
        }
    }
    @Override protected void onPause(){
        resumed=false;
        saveFx();
        stopAudio(mode==Mode.IDLE?null:"Écoute arrêtée.");
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();
        resumed=true;
        startAudio();
    }
}
