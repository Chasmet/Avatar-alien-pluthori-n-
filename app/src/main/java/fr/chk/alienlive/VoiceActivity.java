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
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

/** Le test différé coupe la capture avant la lecture, même sans casque. */
public final class VoiceActivity extends Activity {
    private static final int REQUEST_MIC=77, EXPORT=78;
    private static final int DEFAULT_AMBIENCE=VoiceEngine.DEFAULT_AMBIENCE;
    private static final String[] DESCRIPTIONS={
        "Un grave profond et enveloppant.",
        "Un timbre posé et solennel.",
        "Un grave légèrement métallique.",
        "Une voix aérienne aux reflets aigus.",
        "Des syllabes nettes et mécaniques.",
        "Une basse massive et puissante.",
        "Un timbre rugueux et sifflant.",
        "Une voix ondulante pour les récits.",
        "Un souffle sombre et feutré.",
        "Une voix à l’intonation ondulante.",
        "Une voix claire et mélodieuse.",
        "Le ton ferme d’un pilote de garde.",
        "Une résonance profonde et rythmée.",
        "Des harmoniques fines et brillantes.",
        "Un grave diffus et lointain."
    };
    private enum Mode { IDLE, SAMPLE, LIVE, PLAY, AMBIENCE }
    private Mode mode=Mode.IDLE, requested;
    private VoiceEngine engine;
    private AudioTrack player;
    private VoiceSample recording,clip,playingClip;
    private Thread previewWorker;
    private boolean clipHasSpeech;
    private int restoreLevel=DEFAULT_AMBIENCE;
    private TextView state,depthText,mixText,description,db,outputDb,clipInfo;
    private TextView number,ambienceText,ambienceName;
    private SeekBar depth,mix,ambience;
    private Spinner presets;
    private Button toggle,reset,record,play,export,previous,next,mute,preview,send,applyLive;
    private android.widget.Switch clearMode;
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
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        VoiceSettings.prepare(this);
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
        send=findViewById(R.id.voiceSend);
        applyLive=findViewById(R.id.voiceApplyLive);
        clearMode=findViewById(R.id.voiceClear);
        clearMode.setChecked(AlienData.prefs(this).getBoolean("voiceClear",true));
        description=findViewById(R.id.voiceDescription);
        depthText=findViewById(R.id.voiceDepthLabel);
        mixText=findViewById(R.id.voiceMixLabel);
        depth=findViewById(R.id.voiceDepth);
        mix=findViewById(R.id.voiceMix);
        number=findViewById(R.id.voiceNumber);
        ambience=findViewById(R.id.voiceAmbience);
        ambienceText=findViewById(R.id.voiceAmbienceLabel);
        ambienceName=findViewById(R.id.voiceAmbienceName);
        previous=findViewById(R.id.voicePrevious);
        next=findViewById(R.id.voiceNext);
        preview=findViewById(R.id.voicePreview);
        mute=findViewById(R.id.voiceMute);
        presets=findViewById(R.id.voicePresets);
        clip=(VoiceSample)getLastNonConfigurationInstance();
        if(saved!=null){
            clipHasSpeech=saved.getBoolean("clipHasSpeech");
            restoreLevel=saved.getInt("restoreLevel",DEFAULT_AMBIENCE);
        }
        engine=new VoiceEngine(message->runOnUiThread(()->{
            if(resumed&&(mode==Mode.LIVE||mode==Mode.SAMPLE))state.setText(message);
        }));
        depth.setProgress(AlienData.prefs(this).getInt("voiceDepth",VoiceEngine.DEFAULT_DEPTH));
        mix.setProgress(AlienData.prefs(this).getInt("voiceMix",VoiceEngine.DEFAULT_MIX));
        ambience.setProgress(AlienData.prefs(this).getInt("voiceAmbience",DEFAULT_AMBIENCE));
        updateFx();
        SeekBar.OnSeekBarChangeListener changes=new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar s,int v,boolean user){updateFx();}
            @Override public void onStartTrackingTouch(SeekBar s){}
            @Override public void onStopTrackingTouch(SeekBar s){saveFx();}
        };
        depth.setOnSeekBarChangeListener(changes);
        mix.setOnSeekBarChangeListener(changes);
        ambience.setOnSeekBarChangeListener(changes);
        presets.setPrompt("Voix et ambiances");
        presets.setAdapter(new PresetList());
        preset=Math.max(0,Math.min(VoiceEngine.PRESETS.length-1,AlienData.prefs(this).getInt("voicePreset",0)));
        presets.setSelection(preset);
        applyPreset();
        presets.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(AdapterView<?> parent,View view,int index,long id){
                if(index==presets.getSelectedItemPosition())selectPreset(index);
            }
            @Override public void onNothingSelected(AdapterView<?> parent){}
        });
        previous.setOnClickListener(v->selectPreset((preset+VoiceEngine.PRESETS.length-1)%VoiceEngine.PRESETS.length));
        next.setOnClickListener(v->selectPreset((preset+1)%VoiceEngine.PRESETS.length));
        mute.setOnClickListener(v->{
            ambience.setProgress(ambience.getProgress()>0?0:restoreLevel);
            saveFx();
        });
        preview.setOnClickListener(v->{
            if(mode==Mode.AMBIENCE)stopAudio("Écoute arrêtée.");
            else previewAmbience();
        });
        reset.setOnClickListener(v->{
            depth.setProgress(VoiceEngine.DEFAULT_DEPTH);
            mix.setProgress(VoiceEngine.DEFAULT_MIX);
            ambience.setProgress(DEFAULT_AMBIENCE);
            clearMode.setChecked(true);
            saveFx();
        });
        record.setOnClickListener(v->requestAudio(Mode.SAMPLE));
        toggle.setOnClickListener(v->requestAudio(Mode.LIVE));
        play.setOnClickListener(v->{
            if(mode==Mode.PLAY)stopAudio("Lecture arrêtée.");
            else listen(clip,Mode.PLAY);
        });
        clearMode.setOnCheckedChangeListener((v,on)->{
            saveFx();
            if(mode==Mode.LIVE){
                engine.setOutput(on,AlienData.prefs(this).getBoolean("voiceGame",true));
                if(!engine.start())stopAudio("Micro indisponible.");
            }
        });
        send.setOnClickListener(v->{
            VoiceSample selected=clip;
            if(selected==null)return;
            stopAudio(null);
            VoiceShare.choose(this,selected::writeWave);
        });
        applyLive.setOnClickListener(v->{
            saveFx();
            AlienData.prefs(this).edit().putBoolean("voiceSolo",false).apply();
            stopAudio(null);
            setResult(RESULT_OK);
            finish();
        });
        export.setOnClickListener(v->chooseFile());
        findViewById(R.id.saveVoice).setOnClickListener(v->finish());
        showControls();
    }

    /** L’ambiance est visible dès le choix du timbre, même sans autoriser le micro. */
    private final class PresetList extends ArrayAdapter<String> {
        PresetList(){super(VoiceActivity.this,android.R.layout.simple_spinner_item,VoiceEngine.PRESETS);}
        @Override public View getView(int pos,View view,ViewGroup parent){
            TextView label=(TextView)super.getView(pos,view,parent);
            label.setGravity(android.view.Gravity.CENTER);
            label.setTextSize(17);
            label.setTextColor(getResources().getColor(R.color.studio_text));
            label.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            return label;
        }
        @Override public View getDropDownView(int pos,View view,ViewGroup parent){
            TextView row=view instanceof TextView ? (TextView)view :
                (TextView)getLayoutInflater().inflate(android.R.layout.simple_spinner_dropdown_item,parent,false);
            int pad=Math.round(12*getResources().getDisplayMetrics().density);
            row.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setSingleLine(false);
            row.setMaxLines(4);
            row.setPaddingRelative(pad,pad,pad,pad);
            row.setTextSize(16);
            row.setTextColor(getResources().getColor(pos==preset?R.color.studio_accent:R.color.studio_text));
            String title=VoiceEngine.PRESETS[pos];
            SpannableString text=new SpannableString(title+"\n"+VoiceEngine.AMBIENCES[pos]);
            text.setSpan(new RelativeSizeSpan(.85f),title.length()+1,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new ForegroundColorSpan(getResources().getColor(R.color.studio_muted)),
                title.length()+1,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            row.setText(text);
            return row;
        }
    }
    private void selectPreset(int index){
        if(index==preset||!presets.isEnabled())return;
        preset=index;
        if(presets.getSelectedItemPosition()!=index)presets.setSelection(index);
        applyPreset();
        AlienData.prefs(this).edit().putInt("voicePreset",index).apply();
        if(mode==Mode.AMBIENCE)previewAmbience();
    }
    private void applyPreset(){
        engine.setPreset(preset);
        number.setText("Voix   "+(preset+1)+" / "+VoiceEngine.PRESETS.length);
        description.setText(DESCRIPTIONS[preset]);
        ambienceName.setText(VoiceEngine.AMBIENCES[preset]);
        if(mode==Mode.LIVE)state.setText("Écoute locale · "+VoiceEngine.PRESETS[preset]);
    }
    private void saveFx(){
        AlienData.prefs(this).edit().putInt("voiceDepth",depth.getProgress())
            .putInt("voiceMix",mix.getProgress()).putInt("voiceAmbience",ambience.getProgress())
            .putBoolean("voiceClear",clearMode.isChecked()).apply();
    }
    private void updateFx(){
        engine.setDepth(depth.getProgress()/100f);
        engine.setMix(mix.getProgress()/100f);
        depthText.setText("Profondeur  ·  "+depth.getProgress()+" %");
        mixText.setText("Texture vocale  ·  "+mix.getProgress()+" %");
        int level=ambience.getProgress();
        engine.setAmbience(level/100f);
        if(level>0)restoreLevel=level;
        ambienceText.setText(level==0?"Ambiance coupée":"Ambiance  ·  "+level+" %");
        mute.setText(level==0?"Rétablir":"Couper");
        mute.setContentDescription(level==0?"Rétablir l’ambiance sonore":"Couper l’ambiance sonore");
        mute.setSelected(level==0);
        if(mode==Mode.AMBIENCE){
            if(level==0)stopAudio("Préécoute arrêtée.");
            else if(player!=null)player.setVolume(level/100f);
        }
        updatePreviewButton();
    }
    private void updatePreviewButton(){
        boolean muted=ambience.getProgress()==0;
        boolean listening=mode==Mode.AMBIENCE;
        preview.setEnabled(!permissionPending&&!muted&&(mode==Mode.IDLE||listening));
        preview.setSelected(listening);
        preview.setAlpha(preview.isEnabled()?1f:.48f);
        preview.setText(listening?"Arrêter l’ambiance":muted?"Ambiance coupée":"Écouter l’ambiance · 6 s");
    }
    private void showControls(){
        boolean live=mode==Mode.LIVE, sampling=mode==Mode.SAMPLE, playing=mode==Mode.PLAY;
        boolean previewing=mode==Mode.AMBIENCE;
        boolean edit=!sampling&&!playing&&!permissionPending;
        presets.setEnabled(edit);
        previous.setEnabled(edit);
        next.setEnabled(edit);
        ambience.setEnabled(edit);
        mute.setEnabled(edit);
        updatePreviewButton();
        depth.setEnabled(edit);
        clearMode.setEnabled(edit);
        applyLive.setEnabled(edit);
        send.setEnabled(edit);
        mix.setEnabled(edit);
        reset.setEnabled(edit);
        toggle.setEnabled(edit);
        toggle.setSelected(live);
        toggle.setText(live?"Arrêter l’écoute":"Écoute locale au casque");
        record.setEnabled(!permissionPending&&!live&&!playing);
        record.setAlpha(record.isEnabled()?1f:.45f);
        record.setText(sampling?"Annuler l’essai":clip==null?"Tester ma voix · 6 s":"Nouvel essai · 6 s");
        clipPanel.setVisibility(clip!=null&&!sampling&&!live&&!previewing?View.VISIBLE:View.GONE);
        if(clip!=null)clipInfo.setText((clipHasSpeech?"Dernier essai · ":"Aucune parole détectée · ")+clip.settings);
        play.setText(playing?"Arrêter":"Réécouter");
        export.setEnabled(!exporting&&!permissionPending);
        progress.setVisibility(sampling||playing||previewing?View.VISIBLE:View.GONE);
        progress.setProgress(0);
        db.setText("Coupé");
        outputDb.setText("—");
        inputLevel.setProgress(0);
        outputLevel.setProgress(0);
    }

    private void requestAudio(Mode target){
        if(mode==Mode.AMBIENCE)stopAudio(null);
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
        engine.setOutput(clearMode.isChecked(),AlienData.prefs(this).getBoolean("voiceGame",true));
        mode=requested;
        requested=null;
        if(mode==Mode.SAMPLE){
            recording=new VoiceSample(VoiceEngine.PRESETS[preset]+" · "+
                (ambience.getProgress()==0?"sans ambiance":VoiceEngine.AMBIENCES[preset]+" "+ambience.getProgress()+" %")+
                "\nProfondeur "+depth.getProgress()+" % · Texture "+mix.getProgress()+" %");
            if(!engine.startSample(recording.pcm)){stopAudio(null);return;}
            state.setText("Parle maintenant. La lecture suivra automatiquement.");
        }else{
            if(!engine.start()){stopAudio(null);return;}
            state.setText("Écoute locale · "+VoiceEngine.PRESETS[preset]);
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
        if(mode==Mode.PLAY||mode==Mode.AMBIENCE){
            int pos=Math.min(VoiceSample.FRAMES,player.getPlaybackHeadPosition());
            if(pos==VoiceSample.FRAMES||elapsed>8000){
                String done=mode==Mode.AMBIENCE?"Ambiance terminée. Tu peux tester ta voix.":
                    clipHasSpeech?"Essai terminé. Tu peux le réécouter ou l’exporter.":"Aucune parole détectée. Vérifie le micro.";
                stopAudio(pos==VoiceSample.FRAMES?done:"Lecture interrompue. Vérifie la sortie audio.");
                return;
            }
            progress.setProgress(pos);
            float gain=mode==Mode.AMBIENCE?ambience.getProgress()/100f:1f;
            setLevel(outputLevel,outputDb,playingClip.level(pos)*gain);
        }else{
            boolean running=engine.isRunning();
            if(mode==Mode.SAMPLE){
                int frames=engine.sampleCount();
                if(frames==VoiceSample.FRAMES){
                    VoiceSample complete=recording;
                    boolean speech=engine.sampleHasSpeech();
                    stopAudio(null);
                    if(complete.loudest()==0f){
                        state.setText("Aucun son. Vérifie le micro et rapproche-toi.");
                        return;
                    }
                    clip=complete;
                    clipHasSpeech=speech;
                    listen(clip,Mode.PLAY);
                    return;
                }
                if(elapsed>10000){stopAudio("Le micro ne répond pas. Ferme les autres enregistreurs et réessaie.");return;}
                progress.setProgress(frames);
                record.setText("Annuler · "+(6-frames/VoiceSample.RATE)+" s");
            }
            if(!running){stopAudio("Capture interrompue. Vérifie le micro et réessaie.");return;}
            if(engine.isSilenced())state.setText("Android a coupé le micro. Coupe celui de l’enregistreur ou de TikTok.");
            else if(engine.missingInput())state.setText("Aucun signal du micro. Vérifie le micro des autres applications.");
            setLevel(inputLevel,db,engine.getLevel());
            setLevel(outputLevel,outputDb,engine.getOutputLevel());
        }
        ui.postDelayed(meter,100);
    }

    // La synthèse ne lit jamais le micro et n’écrase pas l’essai vocal en mémoire.
    static VoiceSample renderAmbience(int index){
        VoiceAmbience mixer=new VoiceAmbience();
        VoiceSample audio=new VoiceSample(VoiceEngine.AMBIENCES[index]);
        short[] block=new short[VoiceSample.RATE/50];
        for(int at=0;at<audio.pcm.length;at+=block.length){
            if(Thread.currentThread().isInterrupted())return null;
            int count=Math.min(block.length,audio.pcm.length-at);
            Arrays.fill(block,(short)0);
            // Le gain reste pilotable pendant la lecture du tampon.
            mixer.mix(block,count,index,1f);
            System.arraycopy(block,0,audio.pcm,at,count);
        }
        int ramp=VoiceSample.RATE/40;
        for(int i=0;i<ramp;i++){
            int end=audio.pcm.length-1-i;
            audio.pcm[end]=(short)(audio.pcm[end]*i/ramp);
        }
        return audio;
    }

    private void previewAmbience(){
        if(!resumed||permissionPending||ambience.getProgress()==0)return;
        if(mode==Mode.AMBIENCE)stopAudio(null);
        if(mode!=Mode.IDLE)return;
        mode=Mode.AMBIENCE;
        showControls();
        state.setText("Préparation de l’ambiance…");
        int index=preset;
        previewWorker=new Thread(()->{
            Thread worker=Thread.currentThread();
            try{
                VoiceSample audio=renderAmbience(index);
                if(audio==null)return;
                ui.post(()->{
                    if(worker!=previewWorker||!resumed)return;
                    previewWorker=null;
                    listen(audio,Mode.AMBIENCE);
                });
            }catch(RuntimeException e){
                ui.post(()->{if(worker==previewWorker)stopAudio("Ambiance indisponible. Réessaie.");});
            }
        },"Pluthor-Ambiance");
        previewWorker.start();
    }

    private void listen(VoiceSample audio,Mode target){
        if(audio==null||!resumed)return;
        boolean previewing=target==Mode.AMBIENCE;
        try{
            AudioAttributes attrs=VoiceEngine.shareAttributes(AlienData.prefs(this).getBoolean("voiceGame",true));
            AudioFormat fmt=new AudioFormat.Builder().setSampleRate(VoiceSample.RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
            player=new AudioTrack(attrs,fmt,audio.pcm.length*2,AudioTrack.MODE_STATIC,AudioManager.AUDIO_SESSION_ID_GENERATE);
            if(player.write(audio.pcm,0,audio.pcm.length)!=audio.pcm.length)throw new IllegalStateException();
            if(previewing)player.setVolume(ambience.getProgress()/100f);
            player.play();
            playingClip=audio;
            mode=target;
            state.setText(previewing?audio.settings+" · micro coupé":
                clipHasSpeech?"Lecture de ton essai · micro coupé":"Aucune parole détectée. Écoute de l’ambiance seule.");
            beginMeter();
        }catch(RuntimeException e){
            stopAudio(previewing?"Lecture de l’ambiance impossible.":"Lecture impossible. Tu peux exporter le WAV.");
        }
    }
    private void stopAudio(String message){
        ui.removeCallbacks(meter);
        mode=Mode.IDLE;
        if(previewWorker!=null){
            previewWorker.interrupt();
            previewWorker=null;
        }
        engine.stop();
        recording=null;
        playingClip=null;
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
        state.setText("Export du mixage…");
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
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        out.putBoolean("clipHasSpeech",clipHasSpeech);
        out.putInt("restoreLevel",restoreLevel);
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
