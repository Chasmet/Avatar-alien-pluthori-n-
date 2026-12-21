package fr.chk.alienlive;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

/** Préécoute locale. Le comparateur n'écrit jamais dans le profil du direct. */
public final class VoiceActivity extends Activity {
    private static final int NATURAL=4,REQUEST_MIC=77;
    private static final String[] DESCRIPTIONS={
        "Une voix profonde avec un écho discret.",
        "Un grave plus léger et une vibration régulière.",
        "Un timbre métallique avec une résonance brève.",
        "Un écho léger pour une voix plus aérienne.",
        "Le micro sans transformation, pour vérifier ton niveau.",
        "La voix la plus grave du studio.",
        "Une vibration rugueuse sur les syllabes.",
        "Un écho plus long pour une voix mystérieuse."
    };
    private VoiceEngine engine;
    private TextView state,depthText,mixText,description,db;
    private SeekBar depth,mix;
    private Switch compare;
    private Button toggle,reset;
    private ProgressBar audioLevel;
    private int preset;
    private boolean resumed,permissionPending,startOnResume;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable meter=new Runnable(){
        @Override public void run(){
            if(!resumed)return;
            if(!engine.isRunning()){
                String message=state.getText().toString();
                if(message.equals(VoiceEngine.PRESETS[preset])||compare.isChecked())message="Préécoute interrompue.";
                engine.stop();
                reflectPlayback(false);
                state.setText(message);
                return;
            }
            float level=engine.getLevel();
            int decibels=Math.min(0,Math.round(20f*(float)Math.log10(Math.max(.001f,level))));
            audioLevel.setProgress(decibels+60);
            db.setText(decibels<=-60?"≤ −60 dBFS":decibels+" dBFS");
            ui.postDelayed(this,100);
        }
    };
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        setContentView(R.layout.activity_voice);
        state=findViewById(R.id.voiceState);
        toggle=findViewById(R.id.voiceToggle);
        reset=findViewById(R.id.voiceReset);
        compare=findViewById(R.id.voiceCompare);
        db=findViewById(R.id.voiceDb);
        audioLevel=findViewById(R.id.voiceLevel);
        description=findViewById(R.id.voiceDescription);
        depthText=findViewById(R.id.voiceDepthLabel);
        mixText=findViewById(R.id.voiceMixLabel);
        depth=findViewById(R.id.voiceDepth);
        mix=findViewById(R.id.voiceMix);
        engine=new VoiceEngine(message->runOnUiThread(()->{
            if(resumed&&!isFinishing()&&!isDestroyed())state.setText(message);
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
        Spinner spinner=findViewById(R.id.voicePresets);
        spinner.setPrompt("Choisir un timbre");
        spinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,VoiceEngine.PRESETS));
        preset=Math.max(0,Math.min(VoiceEngine.PRESETS.length-1,AlienData.prefs(this).getInt("voicePreset",0)));
        spinner.setSelection(preset);
        applyPreset();
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(AdapterView<?> parent,View view,int index,long id){
                if(index==preset)return;
                preset=index;
                applyPreset();
                AlienData.prefs(VoiceActivity.this).edit().putInt("voicePreset",index).apply();
            }
            @Override public void onNothingSelected(AdapterView<?> parent){}
        });
        compare.setOnCheckedChangeListener((button,raw)->{
            engine.setPreset(raw?NATURAL:preset);
            if(engine.isRunning())state.setText(raw?"Comparaison sans effet":VoiceEngine.PRESETS[preset]);
            enableEffects();
        });
        reset.setOnClickListener(v->{
            depth.setProgress(75);
            mix.setProgress(85);
            updateFx();
            saveFx();
        });
        toggle.setOnClickListener(v->{
            if(engine.isRunning()){
                engine.stop();
                reflectPlayback(false);
            }else if(!permissionPending){
                if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                    permissionPending=true;
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_MIC);
                }else startAudio();
            }
        });
        findViewById(R.id.saveVoice).setOnClickListener(v->finish());
    }
    private void applyPreset(){
        compare.setChecked(false);
        engine.setPreset(preset);
        description.setText(preset<DESCRIPTIONS.length?DESCRIPTIONS[preset]:VoiceEngine.PRESETS[preset]);
        enableEffects();
        compare.setVisibility(engine.isRunning()&&preset!=NATURAL?View.VISIBLE:View.GONE);
        if(engine.isRunning())state.setText(VoiceEngine.PRESETS[preset]);
    }
    private void enableEffects(){
        boolean enabled=preset!=NATURAL&&!compare.isChecked();
        depth.setEnabled(enabled);
        mix.setEnabled(enabled);
        reset.setEnabled(enabled);
        depthText.setAlpha(enabled?1f:.55f);
        mixText.setAlpha(enabled?1f:.55f);
    }
    private void saveFx(){
        AlienData.prefs(this).edit().putInt("voiceDepth",depth.getProgress())
            .putInt("voiceMix",mix.getProgress()).apply();
    }
    private void updateFx(){
        engine.setDepth(depth.getProgress()/100f);
        engine.setMix(mix.getProgress()/100f);
        depthText.setText("Profondeur  ·  "+depth.getProgress()+" %");
        mixText.setText("Intensité de l’effet  ·  "+mix.getProgress()+" %");
    }
    private void reflectPlayback(boolean active){
        ui.removeCallbacks(meter);
        toggle.setText(active?"Arrêter la préécoute":"Écouter au micro");
        if(active){
            state.setText(VoiceEngine.PRESETS[preset]);
            compare.setVisibility(preset==NATURAL?View.GONE:View.VISIBLE);
            ui.post(meter);
        }else{
            compare.setChecked(false);
            compare.setVisibility(View.GONE);
            db.setText("Micro coupé");
            audioLevel.setProgress(0);
        }
    }
    private void startAudio(){
        if(!resumed){startOnResume=true;return;}
        startOnResume=false;
        reflectPlayback(engine.start());
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==REQUEST_MIC&&permissionPending){
            permissionPending=false;
            if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)startAudio();
            else state.setText("Autorise le micro pour tester ta voix.");
        }
    }
    @Override protected void onPause(){
        resumed=false;
        saveFx();
        if(engine.isRunning())state.setText("Préécoute arrêtée.");
        engine.stop();
        reflectPlayback(false);
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();
        resumed=true;
        if(startOnResume)startAudio();
    }
    @Override protected void onDestroy(){
        ui.removeCallbacks(meter);
        if(engine!=null)engine.stop();
        super.onDestroy();
    }
}
