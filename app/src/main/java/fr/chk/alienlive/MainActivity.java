package fr.chk.alienlive;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.ProgressBar;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Button;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private AlienStageView stage;
    private Alien3DView model3D;
    private boolean model3DReady=false;
    private int activeModel=-1;
    private boolean usingOriginalAlpha=false;
    private boolean previous3DWanted=false;
    private String activeCustomGlbId="";
    private FaceTracker tracker;
    private VoiceEngine voice;
    private Button voiceButton,lipMicButton;
    private boolean lipOnlyRequested;
    private boolean voiceRequested=false;
    static final int VOICE_STUDIO=102, CAPTURE_FILE=103, SAVE_LIVE_CLIP=104;
    private LiveVoiceClip pendingSave;
    private LivePanel panel;
    private Thread inspection;
    private String inspectionResult;
    private boolean showPanel;
    private long checkedSound;
    private String audioWarning;
    private View controls,header;
    private boolean animateLips=true;
    private volatile FaceCalibration activeCalibration;
    private boolean full=false,sceneryOnly;
    private TextView status,faceDiagnostics,audioStatus;
    private ProgressBar outputMeter;
    private long lastSignal;
    private String engineName="Suivi facial";
    private TextView characterName,sceneName,renderMode,lipValue;
    private ProgressBar lipMeter;
    private int nosePercent;
    private float lastPitchDegrees, trackedMouth,cameraRound,cameraWide,lastX=.5f,lastY=.5f,lastRoll;
    private long lastFaceMouthAt,frameTime,lastMeasurementText,lastFrame,lastMeter,lastScene;
    private boolean mouthMeasured,resumed,saver,micPermissionPending,cameraPermissionPending;
    private final LipMotion motion=new LipMotion();
    private final Runnable lipTicker=new Runnable(){
        @Override public void run(){
            if(!resumed)return;
            long now=SystemClock.uptimeMillis();
            if(lastFrame==0||now-lastFrame>=(saver?30L:14L)){
                lastFrame=now;
                updateMotion(now);
            }
            stage.postOnAnimation(this);
        }
    };
    private void updateMotion(long now){
        if(lastFaceMouthAt!=0&&now-lastFaceMouthAt>=LipMotion.FACE_TIMEOUT){
            clearFace();
            status.setText("Visage hors cadre");
        }
        WLipSync.Pose spoken=voice.lipPose();
        if(animateLips){
            motion.update(now,lastFaceMouthAt,mouthMeasured,trackedMouth,cameraRound,cameraWide,
                voice.lastLipAt(),activeCalibration.audioMouth(spoken.open),
                spoken.round,spoken.wide,spoken.confidence);
        }
        model3D.setLivePose(lastX,lastY,lastRoll,motion.open,motion.round,motion.wide);
        stage.setMouth(motion.open,motion.round,motion.wide);
        if(voiceRequested&&voice.isRunning()&&now-checkedSound>=600){
            checkedSound=now;
            String warning=LivePanel.warning(this,voice,true);
            if(full&&warning!=null&&!warning.equals(audioWarning))
                Toast.makeText(this,warning,Toast.LENGTH_LONG).show();
            audioWarning=warning;
        }
        if(!full&&now-lastMeter>=100){
            lastMeter=now;
            if(voice.isRunning()&&voiceRequested){
                float rms=voice.getSpokenLevel();
                int db=Math.round(20f*(float)Math.log10(Math.max(.001f,rms)));
                outputMeter.setProgress(60+db);
                if(voice.getSpokenLevel()>.003f)lastSignal=now;
                String msg=audioWarning!=null?audioWarning:now-lastSignal>=2200?"Parle ou vérifie le micro":
                    db<=-55?"Parle pour tester la sortie":voice.voiceName()+"   "+db+" dBFS";
                if(!msg.contentEquals(audioStatus.getText()))audioStatus.setText(msg);
            }
            int value=Math.round(motion.open*100f);
            if(lipMeter.getProgress()!=value||!animateLips){
                lipMeter.setProgress(value);
                lipValue.setText(animateLips?value+" %":"—");
            }
            if(lastFaceMouthAt!=0||voice.isRunning()){
                String input=lastFaceMouthAt!=0?engineName:"";
                if(voice.isRunning()&&animateLips)input+=(input.isEmpty()?"Micro seul":" + micro");
                if(!spoken.vowel.isEmpty())input+="  ·  "+spoken.vowel;
                if(!input.isEmpty()&&!input.contentEquals(status.getText()))status.setText(input);
            }
            if(now-lastScene>=1600){
                lastScene=now;
                sceneName.setText(stage.sceneName());
            }
        }
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        setContentView(R.layout.activity_main);
        VoiceSettings.prepare(this);
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        stage=findViewById(R.id.alienStage);
        model3D=new Alien3DView(this,new Alien3DView.Status(){
            @Override public void onReady(){
                model3DReady=true;sync3DMode();
                GlbCollection.Model selected=GlbCollection.selected(MainActivity.this);
                if(selected!=null&&model3D.isShowingCustom(selected.file))
                    GlbThumbnail.capture(model3D,selected.file);
            }
            @Override public void onError(String message){
                model3DReady=false;sync3DMode();
                if(status!=null)Toast.makeText(MainActivity.this,message+" · Retour au portrait",Toast.LENGTH_LONG).show();
            }
        });
        android.widget.FrameLayout frame=findViewById(R.id.stageFrame);
        frame.addView(model3D,1,new android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        model3D.setRigListener(()->{
            if(!resumed||activeCalibration==null||activeCustomGlbId.isEmpty())return;
            boolean usable=activeCalibration.hasRig()||model3D.hasNativeMouth();
            if(usable)renderMode.setText("GLB · VISAGE");
            else{
                renderMode.setText("GLB · À CALIBRER");
                if(!full)Toast.makeText(MainActivity.this,
                    "Place les yeux et la bouche dans Calibrer → Repères du GLB.",Toast.LENGTH_LONG).show();
            }
        });
        model3D.setVisibility(View.VISIBLE);
        controls=findViewById(R.id.controlPanel);
        header=findViewById(R.id.header);
        status=findViewById(R.id.status);
        audioStatus=findViewById(R.id.audioStatus);
        outputMeter=findViewById(R.id.outputMeter);
        faceDiagnostics=findViewById(R.id.faceDiagnostics);
        characterName=findViewById(R.id.characterName);
        sceneName=findViewById(R.id.sceneName);
        sceneName.setOnClickListener(v->{
            sceneryOnly=true;
            model3D.setVisibility(View.GONE);
            stage.set3DMode(true);
            setLive(true);
            Toast.makeText(this,"Décor seul · touche l’écran pour revenir",Toast.LENGTH_SHORT).show();
        });
        stage.setOnClickListener(v->{if(sceneryOnly)setLive(false);});
        renderMode=findViewById(R.id.renderMode);
        lipValue=findViewById(R.id.lipValue);
        lipMeter=findViewById(R.id.lipMeter);
        findViewById(R.id.buttonLive).setOnClickListener(v->openPanel());
        findViewById(R.id.buttonCalibrate).setOnClickListener(v->
            startActivity(new Intent(this,FaceCalibrationActivity.class).putExtra("quickLips",true)));
        findViewById(R.id.buttonAlien).setOnClickListener(v->openLibrary(false));
        findViewById(R.id.buttonScene).setOnClickListener(v->openLibrary(true));
        voiceButton=findViewById(R.id.buttonVoice);
        voice=new VoiceEngine(message->runOnUiThread(()->{
            if(!resumed||isFinishing())return;
            if(!voice.isRunning()){
                voiceRequested=lipOnlyRequested=false;
                updateAudioButtons();
            }
            if(!full||!voice.isRunning())Toast.makeText(this,message,Toast.LENGTH_SHORT).show();
        }));
        lipMicButton=findViewById(R.id.buttonLipMic);
        lipMicButton.setOnClickListener(v->{
            if(voice.isRunning())voiceRequested=lipOnlyRequested=false;
            else lipOnlyRequested=true;
            startVoice();
        });
        voiceButton.setOnClickListener(v->setSceneVoice(!speaking()));
        voiceButton.setOnLongClickListener(v->{openStudio();return true;});
        findViewById(R.id.buttonVoiceMenu).setOnClickListener(v->openStudio());
        findViewById(R.id.buttonSettings).setOnClickListener(v->startActivity(new Intent(this,SettingsActivity.class)));
        model3D.setOnLongClickListener(v->{
            if(full){setLive(false);return true;}
            return false;
        });
        stage.setOnLongClickListener(v->{
            if(full){setLive(false);return true;}
            return false;
        });
        tracker=new FaceTracker(this,new FaceTracker.Listener(){
            @Override public void onEngine(String name){engineName=name;status.setText("Suivi facial • "+name);}
            @Override public void onFrameTime(long uptimeMs){frameTime=uptimeMs;}
            @Override public void onLipWidth(float stretch){cameraWide=stretch;}
            @Override public void onGaze(float x,float y){
                model3D.setGaze(x,y);
                stage.setGaze(activeCalibration.gaze(x),activeCalibration.gaze(y));
            }
            @Override public void onUpperFace(float nx,float ny,float sl,float sr,float bl,float br,float wl,float wr){
                if(!resumed||activeCalibration==null)return;
                FaceCalibration cal=activeCalibration;
                float x=cal.nose(nx),y=cal.nose(ny),left=cal.nose(sl),right=cal.nose(sr);
                nosePercent=Math.round(100f*Math.max(Math.max(Math.abs(x),Math.abs(y)),Math.max(left,right)));
                if(!cal.independentEyes){float both=(wl+wr)*.5f;wl=both;wr=both;}
                // Le capteur est non retourné. Comme la prévisualisation caméra,
                // l’avatar affiche l’œil gauche de l’utilisateur à gauche de l’écran.
                stage.setUpperFace(x,y,right,left,cal.brow(br),cal.brow(bl),wr,wl);
                model3D.setUpperFace(x,y,right,left,cal.brow(br),cal.brow(bl),wr,wl);
            }
            @Override public void onPose(float x,float y,float roll,float mouth){
                runOnUiThread(()->{
                    if(!resumed)return;
                    stage.updateHead(x,y,roll);
                    lastX=x;lastY=y;lastRoll=roll;
                    FaceCalibration cal=activeCalibration;
                    trackedMouth=cal.mouth(mouth);
                    lastFaceMouthAt=frameTime>0?frameTime:SystemClock.uptimeMillis();
                });
            }
            @Override public void onExpression(float yaw,float pitch,float leftBlink,float rightBlink){
                runOnUiThread(()->{
                    if(!resumed)return;
                    lastPitchDegrees=pitch*28f;
                    FaceCalibration cal=activeCalibration;
                    float l=cal==null?leftBlink:cal.blink(leftBlink);
                    float r=cal==null?rightBlink:cal.blink(rightBlink);
                    if(cal!=null&&!cal.independentEyes){float both=(l+r)*.5f;l=both;r=both;}
                    stage.updateExpression(cal.head(yaw),cal.head(cal.reverseVertical?-pitch:pitch),r,l);
                    model3D.setExpression(cal==null?yaw:cal.head(yaw),
                        cal==null?pitch:cal.head(pitch),r,l);
                });
            }
            @Override public void onCheeksAndLips(float left,float right,float pucker,boolean lipContours){
                runOnUiThread(()->{
                    mouthMeasured=lipContours;
                    cameraRound=pucker;
                    stage.setCheeksAndLips(left,right,0f,lipContours);
                    model3D.setCheeksAndLips(animateLips?left:0f,animateLips?right:0f,0f);
                });
            }
            @Override public void onLipCorners(float left,float right,float slide){
                if(!animateLips){stage.setLipCorners(0f,0f,0f);model3D.setLipCorners(0f,0f,0f);return;}
                stage.setLipCorners(left,right,slide);model3D.setLipCorners(left,right,slide);
            }
            @Override public void onFacialMeasurements(float leftOpen,float rightOpen,float mouth,float smile){
                runOnUiThread(()->{
                    if(!resumed||full)return;
                    long now=android.os.SystemClock.uptimeMillis();
                    if(faceDiagnostics.getVisibility()==View.VISIBLE && now-lastMeasurementText>=200L){
                        lastMeasurementText=now;
                        String left=leftOpen<0f?"N/D":Math.round(leftOpen*100f)+"%";
                        String right=rightOpen<0f?"N/D":Math.round(rightOpen*100f)+"%";
                        String smileText=smile<0f?"N/D":Math.round(smile*100f)+"%";
                        faceDiagnostics.setText("VISAGE DÉTECTÉ • Œil G "+left+" • Œil D "+right
                            +" • Nez "+nosePercent+" % • Bouche "+Math.round(mouth*100f)+"% • Sourire "+smileText
                            +" • Haut/bas "+Math.round(lastPitchDegrees)+"°");
                    }
                });
            }
            @Override public void onStatus(String message){
                runOnUiThread(()->{
                    if(!resumed)return;
                    boolean lost=message.startsWith("Visage non détecté");
                    if(lost && lastFaceMouthAt>0L &&
                            SystemClock.uptimeMillis()-lastFaceMouthAt<LipMotion.FACE_TIMEOUT)return;
                    status.setText(message);
                    if(lost){
                        clearFace();
                        if(faceDiagnostics.getVisibility()==View.VISIBLE)
                            faceDiagnostics.setText("Visage non détecté : replace-toi devant la caméra");
                    }
                });
            }
        });
    }
    private void clearFace(){
        lastFaceMouthAt=frameTime=0;lastX=lastY=.5f;lastRoll=trackedMouth=cameraRound=cameraWide=0f;mouthMeasured=false;
        nosePercent=0;
        stage.clearTracking();model3D.clearTracking();
        if(faceDiagnostics.getVisibility()==View.VISIBLE)
            faceDiagnostics.setText("En attente du visage");
    }
    private void sync3DMode(){
        if(model3D==null||stage==null)return;
        int selected=AlienData.character(this);
        // PRIORITÉ VISUELLE : le rendu de la version stable 0.6.9 reste la référence.
        // Les GLB reconstruits sont disponibles uniquement après activation volontaire.
        boolean experimentalOthers=AlienData.prefs(this).getBoolean("experimental3D",false);
        boolean experimentalAlpha=AlienData.prefs(this).getBoolean("experimentalAlpha",false);
        boolean originalAlpha=!experimentalAlpha;
        GlbCollection.Model imported=selected==AlienData.CUSTOM_CHARACTER?GlbCollection.selected(this):null;
        boolean importedWanted=imported!=null;
        boolean wanted=AlienData.prefs(this).getBoolean("useModel3D",true)
                &&(importedWanted||selected==0||(selected<AlienData.MODEL_FILES.length
                    &&(experimentalOthers||AlienData.prefs(this).getBoolean("model3d_"+selected,false))));
        String nextCustomId=imported==null?"":imported.id;
        if(selected!=activeModel || !nextCustomId.equals(activeCustomGlbId)
                || (selected==0&&usingOriginalAlpha!=originalAlpha)
                || (wanted&&!previous3DWanted)){
            model3DReady=false;
            activeModel=selected;
            activeCustomGlbId=nextCustomId;
            usingOriginalAlpha=originalAlpha;
            if(wanted){
                if(importedWanted)model3D.setCustomModel(imported.file);
                else model3D.setCharacter(selected,originalAlpha);
            }
        }
        previous3DWanted=wanted;
        model3D.setVisibility(wanted&&!sceneryOnly?View.VISIBLE:View.GONE);
        stage.set3DMode(sceneryOnly||(wanted&&model3DReady));
        renderMode.setText(wanted&&model3DReady?(importedWanted?
            (activeCalibration!=null&&activeCalibration.hasRig()?"GLB · VISAGE":"MODÈLE GLB"):"MODÈLE 3D"):"PORTRAIT 2D");
        characterName.setText(stage.characterName());
        sceneName.setText(stage.sceneName());
        model3D.setHeadTracking(AlienData.prefs(this).getBoolean("followHead",true));
        FaceCalibration cal=activeCalibration;
        model3D.setFaceCalibration(cal);
        model3D.setReverseVertical(cal!=null?cal.reverseVertical:
            AlienData.prefs(this).getBoolean("reverseVertical",false));
        model3D.setEyeAnimations(AlienData.prefs(this).getBoolean("animateEyes",true));
        model3D.setBatterySaver(AlienData.prefs(this).getBoolean("saveBattery",false));
        // Ne jamais supprimer la géométrie du GLB original : même silhouette que 0.6.9.
        model3D.setNaturalModel(selected!=0
                &&AlienData.prefs(this).getBoolean("naturalModel",true));
    }
    boolean foreground(){return resumed&&!isFinishing()&&!isDestroyed();}
    boolean speaking(){return voiceRequested&&voice.isRunning();}
    void showAvatar(){setLive(true);}
    void setSceneVoice(boolean enabled){
        lipOnlyRequested=false;
        voiceRequested=enabled;
        startVoice();
    }
    private void openStudio(){
        startActivityForResult(new Intent(this,VoiceActivity.class),VOICE_STUDIO);
    }
    void openPanel(){
        if(panel==null)panel=new LivePanel(this,voice);
        if(foreground())panel.open();
    }
    LivePanel panelForTest(){return panel;}
    void saveLiveClip(LiveVoiceClip clip){
        if(clip==null||!clip.done()||clip.frames()==0)return;
        setSceneVoice(false);
        pendingSave=clip;
        Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("audio/wav").putExtra(Intent.EXTRA_TITLE,"Pluthor-Direct.wav");
        try{startActivityForResult(save,SAVE_LIVE_CLIP);}
        catch(android.content.ActivityNotFoundException e){
            pendingSave=null;
            Toast.makeText(this,"Aucun sélecteur de fichiers disponible.",Toast.LENGTH_LONG).show();
        }
    }
    void chooseCapture(){
        // Ne pas rouvrir le micro au retour du sélecteur de fichiers.
        setSceneVoice(false);
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*");
        try{startActivityForResult(pick,CAPTURE_FILE);}
        catch(android.content.ActivityNotFoundException e){
            Toast.makeText(this,"Aucun sélecteur vidéo disponible.",Toast.LENGTH_LONG).show();
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==VOICE_STUDIO&&result==RESULT_OK){
            voiceRequested=true;
            lipOnlyRequested=false;
            showPanel=true;
            return;
        }
        if(request==SAVE_LIVE_CLIP){
            LiveVoiceClip selected=pendingSave;
            pendingSave=null;
            if(result==RESULT_OK&&data!=null&&data.getData()!=null&&selected!=null){
                try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){
                    if(out==null)throw new java.io.IOException();
                    selected.writeWave(out);
                    Toast.makeText(this,"WAV enregistré. Tu peux le joindre à ChatGPT.",Toast.LENGTH_LONG).show();
                }catch(java.io.IOException|RuntimeException e){
                    Toast.makeText(this,"Impossible d’enregistrer le WAV.",Toast.LENGTH_LONG).show();
                }
            }
            return;
        }
        if(request!=CAPTURE_FILE)return;
        if(result!=RESULT_OK||data==null||data.getData()==null){showPanel=true;return;}
        android.net.Uri uri=data.getData();
        if(inspection!=null)inspection.interrupt();
        Toast.makeText(this,"Analyse du son sur le téléphone…",Toast.LENGTH_SHORT).show();
        inspection=new Thread(()->{
            Thread worker=Thread.currentThread();
            String report=CaptureCheck.inspect(getApplicationContext(),uri);
            runOnUiThread(()->{
                if(inspection!=worker||isDestroyed()||isFinishing())return;
                inspection=null;
                inspectionResult=report;
                presentReport();
            });
        },"Pluthor-Capture");
        inspection.start();
    }
    private void presentReport(){
        if(inspectionResult==null||!foreground())return;
        String report=inspectionResult;
        inspectionResult=null;
        new android.app.AlertDialog.Builder(this).setTitle("Son de la capture").setMessage(report)
            .setPositiveButton("Réglages LIVE",(d,b)->openPanel()).setNegativeButton("Fermer",null).show();
    }
    private void updateAudioButtons(){
        boolean mic=voice.isRunning(),fx=mic&&voiceRequested;
        voiceButton.setSelected(fx);
        voiceButton.setText(fx?"Couper la voix":"Voix alien");
        outputMeter.setVisibility(fx?View.VISIBLE:View.GONE);
        outputMeter.setProgress(0);
        lastSignal=SystemClock.uptimeMillis();
        checkedSound=0;
        audioWarning=null;
        audioStatus.setText(fx?"Parle pour tester la sortie":
            mic?"Lèvres seules · sortie audio coupée":"Son coupé · active Voix alien pour parler");
        configureSync(fx);
        voiceButton.setContentDescription(fx?"Désactiver le retour vocal":"Activer le micro et écouter la voix transformée");
        lipMicButton.setEnabled((animateLips||mic)&&!micPermissionPending);
        lipMicButton.setSelected(mic);
        lipMicButton.setText(mic?"Couper le micro":animateLips?"Lèvres seules":"Lèvres désactivées");
        lipMicButton.setContentDescription(mic?"Couper le micro et le retour vocal":"Activer le micro pour les lèvres");
        voiceButton.setEnabled(!micPermissionPending);
        if(!mic&&lastFaceMouthAt==0)status.setText("En attente du visage");
    }
    private void configureSync(boolean effect){
        int delay=AlienData.prefs(this).getInt("lipDelay",0);
        if(effect&&delay==0)delay=VoiceEngine.EFFECT_DELAY_MS;
        motion.configure(AlienData.prefs(this).getInt("lipProfile",LipMotion.NATURAL),delay);
    }
    private void startVoice(){
        if(!voiceRequested&&!lipOnlyRequested){
            if(voice.isRunning())voice.stop();
            motion.reset();
            updateAudioButtons();return;
        }
        if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            if(!micPermissionPending){
                micPermissionPending=true;
                updateAudioButtons();
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},101);
            }
            return;
        }
        android.content.SharedPreferences prefs=AlienData.prefs(this);
        boolean solo=prefs.getBoolean("voiceSolo",false);
        voice.setOutput(solo||prefs.getBoolean("voiceClear",true),prefs.getBoolean("voiceGame",true));
        voice.setAmbience(solo?0:prefs.getInt("voiceAmbience",VoiceEngine.DEFAULT_AMBIENCE)/100f);
        voice.setPreset(AlienData.prefs(this).getInt("voicePreset",0));
        voice.setDepth(solo?.50f:prefs.getInt("voiceDepth",VoiceEngine.DEFAULT_DEPTH)/100f);
        voice.setMix(solo?0:prefs.getInt("voiceMix",VoiceEngine.DEFAULT_MIX)/100f);
        if(!voice.start(voiceRequested,animateLips)){
            lipOnlyRequested=false;voiceRequested=false;
        }
        updateAudioButtons();
    }
    private void openLibrary(boolean scenes){
        Intent intent=new Intent(this,LibraryActivity.class);
        intent.putExtra("scenes",scenes);startActivity(intent);
    }
    private void setLive(boolean enabled){
        full=enabled;
        if(!enabled&&sceneryOnly){
            sceneryOnly=false;
            model3D.setVisibility(previous3DWanted?View.VISIBLE:View.GONE);
            stage.set3DMode(previous3DWanted&&model3DReady);
        }

        controls.setVisibility(enabled?View.GONE:View.VISIBLE);
        header.setVisibility(enabled?View.GONE:View.VISIBLE);
        if(enabled){
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }else{
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        applySystemUi();
    }
    private void applySystemUi(){
        int flags = full ? (View.SYSTEM_UI_FLAG_FULLSCREEN
            |View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            |View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            |View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            |View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            |View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN) : 0;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }
    @Override public void onWindowFocusChanged(boolean hasFocus){
        super.onWindowFocusChanged(hasFocus);
        if(hasFocus)applySystemUi();
    }
    @Override protected void onResume(){
        super.onResume();resumed=true;
        UpdateManager.resumeInstall(this);stage.reload();
        animateLips=AlienData.prefs(this).getBoolean("animateMouth",true);
        activeCalibration=FaceCalibration.load(this);
        model3D.setFaceCalibration(activeCalibration);
        model3D.refreshFaceRig();
        faceDiagnostics.setVisibility(AlienData.prefs(this).getBoolean("faceDiagnostics",false)?View.VISIBLE:View.GONE);

        lipValue.setText(animateLips?"0 %":"—");
        lipMeter.setProgress(0);
        lastFrame=0;
        stage.removeCallbacks(lipTicker);
        stage.postOnAnimation(lipTicker);
        sync3DMode();
        model3D.onResume();
        saver=AlienData.prefs(this).getBoolean("saveBattery",false);
        tracker.setSaver(saver);
        if(!animateLips)lipOnlyRequested=false;
        if(voiceRequested||lipOnlyRequested)startVoice();
        else updateAudioButtons();
        if(showPanel){showPanel=false;openPanel();}
        else if(panel!=null)panel.resumeChecks();
        presentReport();
        if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            if(!cameraPermissionPending&&!micPermissionPending
                    &&!AlienData.prefs(this).getBoolean("cameraRefused",false)){
                cameraPermissionPending=true;
                requestPermissions(new String[]{Manifest.permission.CAMERA},100);
            }else if(!cameraPermissionPending)status.setText("Caméra coupée · Calibrer pour autoriser");

        }else{tracker.start();}
        long now=System.currentTimeMillis();
        long previousCheck=AlienData.prefs(this).getLong("lastUpdateCheck",0L);
        if(AlienData.prefs(this).getBoolean("autoUpdate",true)&&now-previousCheck>900000L){
            AlienData.prefs(this).edit().putLong("lastUpdateCheck",now).apply();
            UpdateManager.check(this,false);
        }
    }
    @Override public void onRequestPermissionsResult(int request,String[] perms,int[] results){
        super.onRequestPermissionsResult(request,perms,results);
        if(request==100){
            cameraPermissionPending=false;
            boolean granted=results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED;
            AlienData.prefs(this).edit().putBoolean("cameraRefused",!granted).apply();
            if(granted){if(resumed)tracker.start();}
            else status.setText("Caméra coupée · Calibrer pour autoriser");
        }else if(request==101){
            micPermissionPending=false;
            if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED&&(voiceRequested||lipOnlyRequested)){
                if(resumed)startVoice();
            }
            else {voiceRequested=false;lipOnlyRequested=false;updateAudioButtons();status.setText("Autorise le micro pour la synchronisation vocale");}
        }
    }
    @Override protected void onPause(){
        resumed=false;stage.removeCallbacks(lipTicker);
        if(panel!=null)panel.pauseChecks();
        tracker.stop();motion.reset();clearFace();
        stage.setMouth(0f,0f,0f);
        model3D.setLivePose(.5f,.5f,0f,0f,0f,0f);
        model3D.onPause();voice.stop();super.onPause();
    }
    @Override protected void onDestroy(){
        if(panel!=null){panel.pauseChecks();panel.dismiss();}
        if(inspection!=null){inspection.interrupt();inspection=null;}
        if(voice!=null)voice.stop();
        super.onDestroy();
    }
    @Override public void onBackPressed(){if(full)setLive(false);else super.onBackPressed();}
}
