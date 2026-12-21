package fr.chk.alienlive;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Mesure caméra et réglage des trois repères sur le modèle importé, indépendants par avatar. */
public final class FaceCalibrationActivity extends Activity {
    private FaceCalibration current;
    private TextureView camera;
    private Alien3DView glb;
    private PortraitPreview portrait;
    private FaceTracker tracker;
    private FacePointsOverlay overlay;
    private TextView diagnostics,note,openingLabel,zoomStatus,pointInfo;
    private ProgressBar opening,guideProgress;
    private FrameLayout workspace;
    private View titleView,instructionsView,optionsView,precisionTools;
    private boolean focused,quickLips,permissionAsked,resumed,lipContours,frontal=true;
    private boolean freezeMotion=true;
    private boolean importedGlb,modelReady,rigSearching;
    private int pointMask,nosePercent;
    private long previewStart;
    private final Runnable previewFrame=this::previewFrame;
    private final Runnable detectionTimeout=()->{rigSearching=false;updateRigStatus();};
    private float step=.005f;
    private final Handler updateHandler=new Handler(Looper.getMainLooper());
    private final Runnable reloadFace=()->{if(glb!=null)glb.refreshFaceRig();};
    private final LipCalibrationCapture capture=new LipCalibrationCapture();
    private final Runnable timeout=()->showResult(capture.timeout());
    private final Runnable interrupted=()->{
        if(capture.guiding())cancelCapture("Suivi interrompu. Éclaire ton visage et relance le guide.");
    };
    private final Runnable expired=()->clearFace("Visage perdu. Regarde la caméra.",true);
    private long lastFace,lastDiagnostics,frameTime;
    private float trackedX=.5f,trackedY=.5f,trackedRoll,lipWidth,lipRound;
    private float detectedMouth,eyeLeftOpen=-1f,eyeRightOpen=-1f,facePitch;
    private String faceStatus="Ouverture de la caméra…";

    private interface ValueChange{void apply(int value);}
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        setContentView(R.layout.activity_face_calibration);
        current=FaceCalibration.load(this);
        TextView title=findViewById(R.id.calTitle);
        titleView=title;
        TextView instructions=findViewById(R.id.calInstructions);
        instructionsView=instructions;
        optionsView=findViewById(R.id.calOptions);
        precisionTools=findViewById(R.id.calPrecisionTools);
        workspace=findViewById(R.id.calWorkspace);
        zoomStatus=findViewById(R.id.calZoomStatus);
        pointInfo=findViewById(R.id.calPointInfo);
        diagnostics=findViewById(R.id.calDiagnostics);
        note=findViewById(R.id.calCaptureNote);
        opening=findViewById(R.id.calOpening);
        guideProgress=findViewById(R.id.calGuideProgress);
        openingLabel=findViewById(R.id.calOpeningLabel);
        camera=findViewById(R.id.calCamera);
        camera.setScaleX(-1f);

        int slot=AlienData.character(this);
        boolean custom=slot==AlienData.CUSTOM_CHARACTER;
        GlbCollection.Model imported=custom?GlbCollection.selected(this):null;
        importedGlb=imported!=null;
        String name=imported==null?AlienData.NAMES[slot]:imported.name;
        quickLips=getIntent().getBooleanExtra("quickLips",false) || (custom&&imported==null);
        boolean liveGlb=AlienData.prefs(this).getBoolean("useModel3D",true)
            &&(imported!=null || slot==0 || (!custom && (AlienData.prefs(this).getBoolean("experimental3D",false)
                    || AlienData.prefs(this).getBoolean("model3d_"+slot,false))));
        title.setText("Calibrer le visage");
        instructions.setText(name+(quickLips?"  ·  Mesure par caméra":"  ·  Repères du modèle 3D"));
        FrameLayout modelSlot=findViewById(R.id.calGlbFrame);
        if(quickLips||importedGlb){
            findViewById(R.id.calWorkspaceToolbar).setVisibility(View.GONE);
            if(!importedGlb)findViewById(R.id.calAdvanced).setVisibility(View.GONE);
            workspace.getLayoutParams().height=dp(204);
            FrameLayout.LayoutParams previewParams=(FrameLayout.LayoutParams)modelSlot.getLayoutParams();
            previewParams.rightMargin=dp(128);
            FrameLayout.LayoutParams camParams=(FrameLayout.LayoutParams)findViewById(R.id.calCameraSlot).getLayoutParams();
            camParams.gravity=Gravity.CENTER_VERTICAL|Gravity.RIGHT;
        }
        if(quickLips&&!liveGlb&&!importedGlb){
            portrait=new PortraitPreview(slot);
            modelSlot.addView(portrait,new FrameLayout.LayoutParams(-1,-1));
        }else{
            glb=new Alien3DView(this,new Alien3DView.Status(){
                @Override public void onReady(){
                    if(!importedGlb || isFinishing() || isDestroyed())return;
                    modelReady=true;
                    overlay.setModelAspect(glb.modelAspect());
                    overlay.setVisibility(focused&&previewStart==0?View.VISIBLE:View.INVISIBLE);
                    if(current.hasRig())overlay.post(FaceCalibrationActivity.this::frameModelFace);
                    updateRigStatus();
                }
                @Override public void onError(String error){
                    if(importedGlb){
                        modelReady=false;
                        rigSearching=false;
                        updateRigStatus();
                        ((TextView)findViewById(R.id.calRigStatus)).setText(error);
                    }
                    Toast.makeText(FaceCalibrationActivity.this,error,Toast.LENGTH_LONG).show();
                }
            },false);
            modelSlot.addView(glb,new FrameLayout.LayoutParams(-1,-1));
            glb.setFaceCalibration(current);
            if(!quickLips||importedGlb)setupPoints(modelSlot);
            if(imported!=null){
                setupImportedModel();
                glb.setCustomModel(imported.file);
            }else glb.setCharacter(slot,!AlienData.prefs(this).getBoolean("experimentalAlpha",false));
        }

        LinearLayout sliders=findViewById(R.id.calSliders);
        addSlider(sliders,"Sensibilité des lèvres",current.mouthSensitivity,v->current.mouthSensitivity=v);
        addSlider(sliders,"Ouverture maximale",current.mouthMax,v->current.mouthMax=v);
        addSlider(sliders,"Mouvements du nez",current.noseRange,v->current.noseRange=v);
        addSlider(sliders,"Mouvements des sourcils",current.browRange,v->current.browRange=v);
        addSlider(sliders,"Sensibilité des paupières",current.eyeSensitivity,v->current.eyeSensitivity=v);
        addSlider(sliders,"Amplitude du regard",current.gazeRange,v->current.gazeRange=v);
        if(!quickLips||importedGlb){
            addSlider(sliders,"Fluidité du suivi",current.smoothing,v->current.smoothing=v);
            addSlider(sliders,"Amplitude de la tête",current.headRange,v->current.headRange=v);
        }
        findViewById(R.id.calGuided).setOnClickListener(v->{
            if(capture.running()||capture.needsOpen())return;
            capture.beginGuided(SystemClock.uptimeMillis());
            guideStep("1 / 3   •   Ferme les lèvres sans les serrer.");
            ((ScrollView)findViewById(R.id.calScroll)).smoothScrollTo(0,workspace.getTop());
        });
        findViewById(R.id.calNeutral).setOnClickListener(v->beginCapture(false));
        findViewById(R.id.calMouthOpen).setOnClickListener(v->beginCapture(true));
        findViewById(R.id.calCancelMeasure).setOnClickListener(v->cancelCapture("Mesure annulée. Les réglages précédents sont conservés."));
        findViewById(R.id.calBlinkTest).setOnClickListener(v->{
            String report=eyeLeftOpen<0 || eyeRightOpen<0
                ?"Aucune mesure des yeux dans ce mode."
                :"Œil gauche ouvert à "+Math.round(eyeLeftOpen*100f)+" % · Droit à "+Math.round(eyeRightOpen*100f)+" %";
            Toast.makeText(this,report,Toast.LENGTH_LONG).show();
        });
        findViewById(R.id.calReset).setOnClickListener(v->new AlertDialog.Builder(this)
            .setTitle(quickLips?"Réinitialiser les lèvres ?":"Réinitialiser cet avatar ?")
            .setMessage(quickLips?"Le repos et l’ouverture retrouveront leurs valeurs de départ. Enregistre pour les conserver."
                                 :"Tous les réglages du visage seront effacés pour cet avatar uniquement.")
            .setNegativeButton("Annuler",null)
            .setPositiveButton("Réinitialiser",(dialog,which)->{
                if(quickLips){
                    current.neutralMouth=0f;
                    current.openMouthReference=1f;
                    cancelCapture("Valeurs par défaut rétablies. Enregistre pour confirmer.");
                }else{
                    FaceCalibration.reset(this);
                    recreate();
                }
            }).show());
        if(quickLips)((Button)findViewById(R.id.calReset)).setText("Réinitialiser les mesures");
        findViewById(R.id.calSave).setOnClickListener(v->{
            if(capture.running()||capture.needsOpen())return;
            if(importedGlb&&pointMask!=0&&rigProblem()!=null){
                Toast.makeText(this,rigProblem(),Toast.LENGTH_LONG).show();
                if(!focused)setFocused(true);
                return;
            }
            current.save(this);
            Toast.makeText(this,"Réglages enregistrés pour cet avatar",Toast.LENGTH_SHORT).show();
            finish();
        });
        findViewById(R.id.calAllowCamera).setOnClickListener(v->{
            if(Build.VERSION.SDK_INT>=23 && shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)){
                permissionAsked=false;
                startTracking();
            }else{
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
            }
        });
        bindCamera();
        applySettings();
        refreshControls();
        if(importedGlb)setFocused(!quickLips);
        else if(!quickLips && current.mode!=FaceCalibration.AUTO)workspace.post(()->setFocused(true));
    }

    private void setupPoints(FrameLayout modelSlot){
        overlay=new FacePointsOverlay(this);
        modelSlot.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        overlay.configure(current,new FacePointsOverlay.Listener(){
            @Override public void onMove(int which,float x,float y){
                if(importedGlb){
                    if(which<3)pointMask|=1<<which;
                    rigSearching=false;
                    updateHandler.removeCallbacks(detectionTimeout);
                    updateRigStatus();
                }
                applySettings();
                updatePointInfo();
            }
            @Override public void onRelease(){scheduleRigRefresh();}
            @Override public void onSelect(){updatePointInfo();}
            @Override public void onViewport(float zoom,float dx,float dy){
                glb.setCalibrationViewport(zoom,dx,dy);
                updatePointInfo();
            }
        });
        setupPrecisionUi();
        RadioGroup modes=findViewById(R.id.calMode);
        modes.check(current.mode==FaceCalibration.AUTO?R.id.calAuto
            :current.mode==FaceCalibration.MANUAL?R.id.calManual:R.id.calHybrid);
        modes.setOnCheckedChangeListener((group,id)->{
            current.mode=id==R.id.calAuto?FaceCalibration.AUTO:
                id==R.id.calManual?FaceCalibration.MANUAL:FaceCalibration.HYBRID;
            overlay.setVisibility(current.mode==FaceCalibration.AUTO?View.INVISIBLE:View.VISIBLE);
            applySettings();
            glb.refreshFaceRig();
        });
        overlay.setVisibility(current.mode==FaceCalibration.AUTO?View.INVISIBLE:View.VISIBLE);
        Switch independent=findViewById(R.id.calIndependent);
        independent.setChecked(current.independentEyes);
        independent.setOnCheckedChangeListener((v,checked)->{current.independentEyes=checked;applySettings();});
        Switch invert=findViewById(R.id.calReverse);
        invert.setChecked(current.reverseVertical);
        invert.setOnCheckedChangeListener((v,checked)->{current.reverseVertical=checked;applySettings();});
    }

    private void setupImportedModel(){
        View tabs=findViewById(R.id.calRigTabs);
        tabs.setVisibility(View.VISIBLE);
        findViewById(R.id.calRigActions).setVisibility(View.VISIBLE);
        findViewById(R.id.calPrecisionDone).setVisibility(View.GONE);
        findViewById(R.id.calMode).setVisibility(View.GONE);
        ((TextView)findViewById(R.id.calAdvancedTitle)).setText("Regard et mouvements");
        findViewById(R.id.calRigTab).setOnClickListener(v->{if(!focused)setFocused(true);});
        findViewById(R.id.calLipTab).setOnClickListener(v->{if(focused)setFocused(false);});
        findViewById(R.id.calRigDetect).setOnClickListener(v->{
            stopPreview();
            overlay.resetViewport();
            rigSearching=true;
            updateRigStatus();
            updateHandler.removeCallbacks(detectionTimeout);
            updateHandler.postDelayed(detectionTimeout,10000L);
            glb.detectRigAgain();
        });
        findViewById(R.id.calRigPreview).setOnClickListener(v->{
            if(previewStart!=0){stopPreview();return;}
            if(!modelReady || !focused || !resumed)return;
            glb.clearTracking();
            glb.setEyeAnimations(true);
            previewStart=SystemClock.uptimeMillis();
            overlay.setVisibility(View.INVISIBLE);
            ((Button)v).setText("Arrêter le test");
            previewFrame();
        });
        if(current.hasRig())pointMask=7;
        rigSearching=!current.hasRig();
        if(rigSearching)updateHandler.postDelayed(detectionTimeout,10000L);
        glb.setRigListener(()->{
            if(isDestroyed() || isFinishing())return;
            updateHandler.removeCallbacks(detectionTimeout);
            rigSearching=false;
            if(current.autoRig){
                pointMask=7;
                overlay.post(this::frameModelFace);
            }
            overlay.invalidate();
            updatePointInfo();
            updateRigStatus();
        });
        View.OnLayoutChangeListener resize=(v,l,t,r,b,ol,ot,or,ob)->{
            if(focused&&b-t!=ob-ot)workspace.post(this::fitEditor);
        };
        tabs.addOnLayoutChangeListener(resize);
        precisionTools.addOnLayoutChangeListener(resize);
        findViewById(R.id.calScroll).addOnLayoutChangeListener(resize);
        overlay.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(r-l!=or-ol||b-t!=ob-ot)frameModelFace();
        });
    }

    private void frameModelFace(){
        // En mode lèvres, cadrer le visage même quand les repères sont masqués.
        if(modelReady&&current.hasRig()&&pointMask==7&&(focused||rigProblem()==null))overlay.frameFace();
    }

    private void fitEditor(){
        if(!focused||!importedGlb)return;
        // Réserver la place des commandes au lieu de les superposer au modèle.
        int room=findViewById(R.id.calScroll).getHeight()-findViewById(R.id.calRigTabs).getHeight()
            -precisionTools.getHeight()-dp(16);
        int h=Math.max(dp(210),room);
        if(workspace.getLayoutParams().height!=h){
            workspace.getLayoutParams().height=h;
            workspace.requestLayout();
        }
    }

    private void showRigEditor(boolean enable){
        stopPreview();
        focused=enable;
        if(enable){
            tracker.stop();
            clearFace("Caméra en pause");
        }
        titleView.setVisibility(enable?View.GONE:View.VISIBLE);
        instructionsView.setVisibility(enable?View.GONE:View.VISIBLE);
        optionsView.setVisibility(enable?View.GONE:View.VISIBLE);
        precisionTools.setVisibility(enable?View.VISIBLE:View.GONE);
        findViewById(R.id.calRigTab).setSelected(enable);
        findViewById(R.id.calLipTab).setSelected(!enable);
        findViewById(R.id.calCameraSlot).setVisibility(enable?View.GONE:View.VISIBLE);
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)findViewById(R.id.calGlbFrame).getLayoutParams();
        lp.rightMargin=enable?0:dp(128);
        findViewById(R.id.calGlbFrame).setLayoutParams(lp);
        overlay.setVisibility(enable&&modelReady?View.VISIBLE:View.INVISIBLE);
        overlay.setPrecision(enable);
        glb.setEditingRig(enable);
        glb.setEyeAnimations(!enable);
        overlay.resetViewport();
        if(enable){
            workspace.post(this::fitEditor);
            overlay.post(this::frameModelFace);
        }else{
            workspace.getLayoutParams().height=dp(204);
            workspace.requestLayout();
            overlay.post(this::frameModelFace);
            startTracking();
            renderDiagnostics();
        }
        ((ScrollView)findViewById(R.id.calScroll)).scrollTo(0,0);
        updateRigStatus();
    }

    /** Un GLB non reconnu ne doit pas être animé avec des valeurs arbitraires. */
    private String rigProblem(){
        if(pointMask!=7){
            if(pointMask==0)return "Place les deux yeux et le centre des lèvres.";
            if((pointMask&1)==0)return "Place G sur l’œil à gauche de l’écran.";
            if((pointMask&2)==0)return "Place D sur l’œil à droite de l’écran.";
            return "Place B au centre des lèvres.";
        }
        if(current.invalidNose())return "Place N entre les yeux et la bouche, sur la pointe du nez.";
        if(current.leftX>=current.rightX)return "Place G à gauche de l’écran et D à droite.";
        if(current.mouthY>=Math.min(current.leftY,current.rightY))return "Place la bouche sous les deux yeux.";
        if(modelReady&&!ModelRig.plausible(current.leftX,current.leftY,current.rightX,current.rightY,
                current.mouthX,current.mouthY,glb.modelAspect()))
            return "Vérifie l’écart des yeux et le centre des lèvres.";
        return null;
    }

    private void updateRigStatus(){
        if(!importedGlb)return;
        TextView status=findViewById(R.id.calRigStatus);
        String problem=rigProblem();
        String message;
        if(!modelReady)message="Chargement du modèle…";
        else if(rigSearching)message="Recherche des yeux et de la bouche sur le modèle…";
        else if(pointMask==0&&glb.hasNativeMouth())
            message=focused?"Bouche intégrée au GLB. Place les trois repères pour le suivi complet.":"Bouche intégrée au GLB.";
        else if(problem!=null)message=focused?problem:"Vérifie les yeux et la bouche dans « Repères du GLB ».";
        else message=current.autoRig?"Repères détectés sur le modèle. Vérifie leur position.":"Repères ajustés sur ce modèle.";
        if(!message.contentEquals(status.getText()))status.setText(message);
        boolean noseReady=modelReady&&pointMask==7&&!rigSearching;
        overlay.setNoseVisible(noseReady);
        findViewById(R.id.calSelectNose).setEnabled(noseReady);
        findViewById(R.id.calRigDetect).setEnabled(modelReady&&!rigSearching);
        boolean nativeOnly=pointMask==0&&glb.hasNativeMouth();
        findViewById(R.id.calRigPreview).setEnabled(modelReady&&!rigSearching&&(problem==null||nativeOnly));
        if(previewStart==0)((Button)findViewById(R.id.calRigPreview)).setText(
            nativeOnly?"Tester la bouche":"Tester le visage");
    }

    /** Séquence locale sans caméra. Les mêmes entrées animent l'avatar en direct. */
    private void previewFrame(){
        if(previewStart==0||!focused||!resumed){stopPreview();return;}
        float sec=(SystemClock.uptimeMillis()-previewStart)*.001f;
        if(sec>=5.4f){stopPreview();return;}
        float blink=pulse(sec,.36f,.20f);
        float wink=current.independentEyes?pulse(sec,3.54f,.22f):0f;
        glb.setExpression(0f,0f,current.blink(blink),current.blink(blink+wink));
        glb.setGaze(pulse(sec,1.08f,.52f)-pulse(sec,2.1f,.50f),.72f*pulse(sec,2.78f,.36f));
        float wrinkle=current.nose(pulse(sec,4.52f,.63f)),brow=current.brow(pulse(sec,2.9f,.51f));
        glb.setUpperFace(0f,.65f*wrinkle,wrinkle,wrinkle,brow,brow,.82f*brow,.82f*brow);
        float a=pulse(sec,1.05f,.45f),o=pulse(sec,1.82f,.35f),i=pulse(sec,2.29f,.26f);
        glb.setLivePose(.5f,.5f,0f,current.audioMouth(a+.64f*o+.32f*i),o,i);
        updateHandler.postDelayed(previewFrame,24L);
    }
    private static float pulse(float t,float center,float width){
        return .5f+.5f*(float)Math.cos(Math.PI*Math.min(1f,Math.abs(t-center)/width));
    }
    private void stopPreview(){
        if(previewStart==0L)return;
        updateHandler.removeCallbacks(previewFrame);
        previewStart=0L;
        glb.clearTracking();
        glb.setEyeAnimations(!focused);
        overlay.setVisibility(focused&&modelReady?View.VISIBLE:View.INVISIBLE);
        updateRigStatus();
    }

    private void bindCamera(){
        tracker=new FaceTracker(this,new FaceTracker.Listener(){
            @Override public void onEngine(String name){faceStatus=name;}
            @Override public void onFrameTime(long uptimeMs){frameTime=uptimeMs;}
            @Override public void onLipWidth(float stretch){lipWidth=stretch;}
            @Override public void onGaze(float x,float y){
                if(glb!=null)glb.setGaze(x,y);
                else {portrait.gazeX=x;portrait.gazeY=y;}
            }
            @Override public void onUpperFace(float nx,float ny,float sl,float sr,float bl,float br,float wl,float wr){
                if(!resumed||previewStart!=0L)return;
                float x=current.nose(nx),y=current.nose(ny),l=current.nose(sl),r=current.nose(sr);
                nosePercent=Math.round(100f*Math.max(Math.max(Math.abs(x),Math.abs(y)),Math.max(l,r)));
                if(!current.independentEyes){float v=(wl+wr)*.5f;wl=v;wr=v;}
                if(glb!=null)glb.setUpperFace(x,y,r,l,current.brow(br),current.brow(bl),wr,wl);
                else portrait.animator.setUpperFace(x,y,r,l,current.brow(br),current.brow(bl),wr,wl);
            }
            @Override public void onPose(float x,float y,float roll,float mouth){
                trackedX=x;trackedY=y;trackedRoll=roll;
            }
            @Override public void onExpression(float yaw,float pitch,float leftBlink,float rightBlink){
                facePitch=pitch*28f;
                frontal=Math.abs(yaw)<.72f && Math.abs(facePitch)<24f;
                float a=current.blink(leftBlink),b=current.blink(rightBlink);
                if(!current.independentEyes){float both=(a+b)*.5f;a=both;b=both;}
                if(glb!=null)glb.setExpression(focused&&freezeMotion?0f:current.head(yaw),
                    focused&&freezeMotion?0f:current.head(pitch),b,a);
                else{
                    portrait.yaw=current.head(yaw);
                    portrait.pitch=current.head(current.reverseVertical?-pitch:pitch);
                    portrait.left=b;portrait.right=a;
                }
            }
            @Override public void onCheeksAndLips(float left,float right,float pucker,boolean contours){
                lipContours=contours;
                lipRound=pucker;
                if(glb!=null)glb.setCheeksAndLips(left,right,0f);
                else {portrait.cheekL=left;portrait.cheekR=right;}
            }
            @Override public void onLipCorners(float left,float right,float slide){
                if(glb!=null)glb.setLipCorners(left,right,slide);
                else {portrait.smileL=left;portrait.smileR=right;portrait.slide=slide;}
            }
            @Override public void onFacialMeasurements(float left,float right,float mouth,float smile){
                long now=frameTime>0L?frameTime:SystemClock.uptimeMillis();
                runOnUiThread(()->{
                    if(!resumed || now<=lastFace || SystemClock.uptimeMillis()-now>400L)return;
                    eyeLeftOpen=left;eyeRightOpen=right;
                    lastFace=now;
                    detectedMouth=mouth;
                    updateHandler.removeCallbacks(expired);
                    updateHandler.postAtTime(expired,now+450L);
                    if(capture.running()){
                        boolean valid=validFace();
                        if(valid)updateHandler.removeCallbacks(interrupted);
                        showResult(capture.add(now,mouth,valid));
                        if(capture.guiding())guideProgress.setProgress(capture.progress());
                    }
                    renderPose();
                    if(now-lastDiagnostics>=100L){
                        lastDiagnostics=now;
                        renderDiagnostics();
                    }
                });
            }
            @Override public void onStatus(String status){
                runOnUiThread(()->{
                    if(!resumed)return;
                    if(status.startsWith("Visage non détecté"))expired.run();
                    else {faceStatus=status;renderDiagnostics();}
                });
            }
        },camera);
        camera.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            @Override public void onSurfaceTextureAvailable(SurfaceTexture surface,int width,int height){startTracking();}
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture,int width,int height){}
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture){
                tracker.stop();
                clearFace("Caméra en pause");
                return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture texture){}
        });
    }

    private void renderPose(){
        if(glb==null){portrait.postInvalidateOnAnimation();return;}
        boolean freeze=focused&&freezeMotion;
        glb.setLivePose(freeze?.5f:trackedX,freeze?.5f:trackedY,freeze?0f:trackedRoll,
                current.mouth(detectedMouth),lipRound,lipWidth);
    }

    private boolean validFace(){
        return lastFace!=0L && SystemClock.uptimeMillis()-lastFace<400L && frontal
            && (lipContours || "compat".equals(BuildConfig.FLAVOR));
    }

    private void refreshControls(){
        boolean busy=capture.running();
        boolean partial=busy||capture.needsOpen();
        boolean available=!busy&&validFace();
        View guide=findViewById(R.id.calGuided);
        guide.setVisibility(partial?View.GONE:View.VISIBLE);
        guide.setEnabled(findViewById(R.id.calAllowCamera).getVisibility()!=View.VISIBLE);
        guideProgress.setVisibility(capture.guiding()?View.VISIBLE:View.GONE);
        findViewById(R.id.calManualMeasures).setVisibility(capture.guiding()?View.GONE:View.VISIBLE);
        findViewById(R.id.calNeutral).setEnabled(available);
        findViewById(R.id.calMouthOpen).setEnabled(available&&capture.needsOpen());
        findViewById(R.id.calCancelMeasure).setVisibility(partial?View.VISIBLE:View.GONE);
        View save=findViewById(R.id.calSave);
        save.setEnabled(!partial);
        save.setAlpha(partial?.45f:1f);
        findViewById(R.id.calPrecision).setEnabled(!partial);
        findViewById(R.id.calRigTab).setEnabled(!partial);
        findViewById(R.id.calPrecisionDone).setEnabled(!partial);
    }

    private void guideStep(String message){
        note.setText(message);
        guideProgress.setProgress(capture.progress());
        updateHandler.removeCallbacks(timeout);
        updateHandler.postDelayed(timeout,LipCalibrationCapture.GUIDE_STEP_MS);
        renderDiagnostics();
    }

    private void beginCapture(boolean opening){
        if(!validFace()){
            note.setText("Regarde la caméra et garde ta bouche visible.");
            return;
        }
        capture.begin(opening,SystemClock.uptimeMillis());
        note.setText(opening?"Garde la bouche ouverte…":"Garde les lèvres fermées…");
        updateHandler.removeCallbacks(timeout);
        updateHandler.postDelayed(timeout,LipCalibrationCapture.TIMEOUT_MS);
        refreshControls();
    }

    private void cancelCapture(String message){
        updateHandler.removeCallbacks(timeout);
        updateHandler.removeCallbacks(interrupted);
        capture.reset();
        note.setText(message);
        renderDiagnostics();
    }

    private void showResult(LipCalibrationCapture.Result result){
        if(result==LipCalibrationCapture.Result.WAITING)return;
        updateHandler.removeCallbacks(timeout);
        switch(result){
            case REST -> {
                if(capture.guiding())guideStep("2 / 3   •   Dis « aaa » et garde la bouche ouverte.");
                else note.setText("Repos à "+Math.round(capture.rest()*100)+" %. Ouvre la bouche puis touche « Ouverte ».");
            }
            case CHECK_RETURN -> guideStep("3 / 3   •   Referme doucement les lèvres et reste immobile.");
            case OPEN -> {
                // N'enregistrer qu'une paire complète de mesures, sans altérer l'ancienne en cas d'échec.
                current.neutralMouth=capture.rest();
                current.openMouthReference=capture.open();
                note.setText("Repos "+Math.round(capture.rest()*100)+" %  ·  Ouverture "+Math.round(capture.open()*100)
                    +" %. Dis « Papa, oui, maman » pour vérifier les lèvres, puis enregistre.");
                renderDiagnostics();
            }
            case UNSTABLE -> note.setText("La bouche a trop bougé. Recommence en gardant la pose.");
            case NOT_CLOSED -> note.setText("Rapproche les lèvres sans sourire, puis reprends la mesure au repos.");
            case NOT_OPEN -> note.setText("Ouverture trop faible. Ouvre davantage la bouche et touche de nouveau « Ouverte ».");
            case LOST -> {cancelCapture("Suivi insuffisant. Regarde la caméra et reprends au repos.");return;}
            default -> { }
        }
        refreshControls();
    }

    private void clearFace(String message){clearFace(message,false);}

    private void clearFace(String message,boolean trackingLost){
        updateHandler.removeCallbacks(expired);
        faceStatus=message;
        lastFace=lastDiagnostics=frameTime=0L;
        trackedX=trackedY=.5f;
        trackedRoll=lipRound=lipWidth=0f;
        lipContours=false;
        detectedMouth=facePitch=0f;
        eyeLeftOpen=eyeRightOpen=-1f;
        if(capture.guiding()&&trackingLost&&resumed&&camera.isAvailable()&&!focused){
            // Le délai de perte part de la dernière image valide. Avant la
            // première détection, laisser le moteur démarrer pendant l'étape.
            updateHandler.removeCallbacks(interrupted);
            if(capture.lossDeadline()>0)updateHandler.postAtTime(interrupted,capture.lossDeadline());
        }else if(capture.running()||capture.needsOpen())cancelCapture("Mesure interrompue. Recommence au repos.");
        if(glb!=null&&previewStart==0L)glb.clearTracking();
        if(portrait!=null)portrait.reset();
        renderDiagnostics();
    }

    private void renderDiagnostics(){
        boolean valid=validFace();
        if(focused) return;
        if(lastFace==0L)diagnostics.setText(capture.guiding()
                ?"Place le téléphone à hauteur des yeux et éclaire ton visage de face.":faceStatus);
        else if(!valid)diagnostics.setText(frontal?"Dégage tes lèvres et regarde la caméra.":"Replace ta tête face à la caméra.");
        else{
            String l=eyeLeftOpen<0?"—":Math.round(eyeLeftOpen*100f)+" %";
            String r=eyeRightOpen<0?"—":Math.round(eyeRightOpen*100f)+" %";
            diagnostics.setText(("compat".equals(BuildConfig.FLAVOR)?"Estimation simplifiée":"Visage détecté")
                +"  ·  Bouche "+Math.round(detectedMouth*100)+" %\nŒil G "+l+"  ·  Œil D "+r+"  ·  Nez "+nosePercent+" %  ·  Inclinaison "+Math.round(facePitch)+"°");
        }
        int percent=valid?Math.round(current.mouth(detectedMouth)*100):0;
        opening.setProgress(percent);
        openingLabel.setText("Ouverture de l’avatar  ·  "+(valid?percent+" %":"—"));
        refreshControls();
    }
    private void setupPrecisionUi(){
        findViewById(R.id.calPrecision).setOnClickListener(v->{
            if(!focused && current.mode==FaceCalibration.AUTO){
                new AlertDialog.Builder(this).setTitle("Modifier les repères ?")
                    .setMessage("Pour les déplacer, passe en mode hybride. Les changements seront conservés seulement après enregistrement.")
                    .setNegativeButton("Garder le mode auto",null)
                    .setPositiveButton("Passer en hybride",(dialog,which)->{
                        ((RadioGroup)findViewById(R.id.calMode)).check(R.id.calHybrid);
                        setFocused(true);
                    }).show();
                return;
            }
            setFocused(!focused);
        });
        findViewById(R.id.calFreezeMotion).setOnClickListener(v->{
            freezeMotion=!freezeMotion;
            ((Button)findViewById(R.id.calFreezeMotion)).setText(
                freezeMotion?"Tête fixe":"Tête libre");
            if(freezeMotion){
                glb.setPose(.5f,.5f,0f,current.mouth(detectedMouth));
                glb.setExpression(0f,0f,0f,0f);
            }
        });
        findViewById(R.id.calPrecisionDone).setOnClickListener(v->{
            current.save(this);
            scheduleRigRefresh();
            setFocused(false);
            Toast.makeText(this,"Points sauvegardés pour ce GLB",Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.calSelectLeft).setOnClickListener(v->selectPoint(0));
        findViewById(R.id.calSelectRight).setOnClickListener(v->selectPoint(1));
        findViewById(R.id.calSelectMouth).setOnClickListener(v->selectPoint(2));
        View nose=findViewById(R.id.calSelectNose);
        nose.setVisibility(importedGlb?View.VISIBLE:View.GONE);
        nose.setOnClickListener(v->selectPoint(3));
        nose.setOnLongClickListener(v->{
            stopPreview();
            current.resetNose();
            selectPoint(3);
            updateRigStatus();
            glb.requestRender();
            Toast.makeText(this,"Nez replacé automatiquement",Toast.LENGTH_SHORT).show();
            return true;
        });
        findViewById(R.id.calZoomPlus).setOnClickListener(v->overlay.zoomBy(1.35f));
        findViewById(R.id.calZoomMinus).setOnClickListener(v->overlay.zoomBy(1f/1.35f));
        findViewById(R.id.calCenterView).setOnClickListener(v->overlay.resetViewport());
        findViewById(R.id.calNudgeLeft).setOnClickListener(v->nudge(-step,0f));
        findViewById(R.id.calNudgeRight).setOnClickListener(v->nudge(step,0f));
        findViewById(R.id.calNudgeUp).setOnClickListener(v->nudge(0f,step));
        findViewById(R.id.calNudgeDown).setOnClickListener(v->nudge(0f,-step));
        findViewById(R.id.calStepToggle).setOnClickListener(v->{
            step=step>.002f?.001f:.005f;
            ((TextView)findViewById(R.id.calFineStep)).setText(step>.002f?"Pas 0,5 %":"Pas 0,1 %");
            updatePointInfo();
        });
        updatePointInfo();
    }
    private void scheduleRigRefresh(){
        if(importedGlb){glb.requestRender();return;}
        updateHandler.removeCallbacks(reloadFace);
        // Sur un GLB dense (Annunaki 221k sommets), reconstruire les morphs
        // une seule fois à la fin du glisser, pas à chaque pixel.
        updateHandler.postDelayed(reloadFace,260L);
    }
    private void selectPoint(int which){
        stopPreview();
        overlay.selectPoint(which);
        updatePointInfo();
    }
    private void nudge(float dx,float dy){
        stopPreview();
        overlay.nudgeSelected(dx,dy);
        scheduleRigRefresh();
    }
    private void updatePointInfo(){
        if(overlay==null||zoomStatus==null||pointInfo==null||current==null)return;
        int which=overlay.selectedPoint();
        String label=which==0?"ŒIL GAUCHE":which==1?"ŒIL DROIT":which==3?"NEZ":"BOUCHE";
        float[] p=current.point(which);
        zoomStatus.setText("Zoom "+Math.round(overlay.zoom()*100f)+" %");
        pointInfo.setText(String.format(java.util.Locale.FRANCE,"%s  ·  %.1f %% / %.1f %%  ·  ×%.1f",
            label,p[0]*100f,p[1]*100f,overlay.zoom()));
        int[] ids={R.id.calSelectLeft,R.id.calSelectRight,R.id.calSelectMouth,R.id.calSelectNose};
        for(int i=0;i<ids.length;i++){
            View button=findViewById(ids[i]);
            if(button!=null)button.setSelected(which==i);
        }
    }
    private void setFocused(boolean enable){
        if(workspace==null||overlay==null)return;
        if(importedGlb){showRigEditor(enable);return;}
        focused=enable;
        titleView.setVisibility(enable?View.GONE:View.VISIBLE);
        instructionsView.setVisibility(enable?View.GONE:View.VISIBLE);
        optionsView.setVisibility(enable?View.GONE:View.VISIBLE);
        findViewById(R.id.calSave).setVisibility(enable?View.GONE:View.VISIBLE);
        precisionTools.setVisibility(enable?View.VISIBLE:View.GONE);
        findViewById(R.id.calFreezeMotion).setVisibility(enable?View.VISIBLE:View.GONE);
        ((Button)findViewById(R.id.calPrecision)).setText(enable?"Réglages":"Agrandir");
        overlay.setVisibility(current.mode==FaceCalibration.AUTO&&!enable?View.INVISIBLE:View.VISIBLE);
        overlay.setPrecision(enable);
        int h;
        if(enable){
            int flags=View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                |View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                |View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            getWindow().getDecorView().setSystemUiVisibility(flags);
            float density=getResources().getDisplayMetrics().density;
            h=Math.max((int)(260*density),
                getResources().getDisplayMetrics().heightPixels-(int)(250*density));
            if(overlay.zoom()<1.25f)overlay.zoomBy(1.6f);
        }else{
            getWindow().getDecorView().setSystemUiVisibility(0);
            h=(int)(335*getResources().getDisplayMetrics().density);
            overlay.resetViewport();
        }
        android.view.ViewGroup.LayoutParams params=workspace.getLayoutParams();
        params.height=h;
        workspace.setLayoutParams(params);
        ((ScrollView)findViewById(R.id.calScroll)).smoothScrollTo(0,0);
        updatePointInfo();
        if(!focused)renderDiagnostics();
    }
    @Override public void onBackPressed(){
        if(focused){setFocused(false);return;}
        if(capture.running()||capture.needsOpen()){
            cancelCapture("Mesure annulée. Les réglages précédents sont conservés.");
            return;
        }
        super.onBackPressed();
    }
    private void addSlider(LinearLayout parent,String title,int initial,ValueChange changed){
        TextView label=new TextView(this);
        label.setTextColor(getResources().getColor(R.color.studio_text));
        label.setTextSize(14f);
        label.setPadding(dp(2),dp(10),dp(2),dp(2));
        label.setText(title+"  ·  "+initial+" %");
        parent.addView(label,new LinearLayout.LayoutParams(-1,-2));
        SeekBar bar=new SeekBar(this);
        bar.setMax(100);bar.setProgress(initial);bar.setContentDescription(title);
        parent.addView(bar,new LinearLayout.LayoutParams(-1,dp(48)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(SeekBar seek,int value,boolean fromUser){
                label.setText(title+"  ·  "+value+" %");
                if(fromUser){changed.apply(value);applySettings();renderDiagnostics();}
            }
            @Override public void onStartTrackingTouch(SeekBar seek){}
            @Override public void onStopTrackingTouch(SeekBar seek){}
        });
    }
    private void applySettings(){
        if(lastFace!=0L)renderPose();
        if(glb==null)return;
        glb.setFaceCalibration(current);
        glb.setReverseVertical(current.reverseVertical);
        glb.setHeadTracking(true);
        glb.setEyeAnimations(!importedGlb||!focused||previewStart!=0);
        glb.setBatterySaver(false);
    }

    @Override protected void onResume(){
        super.onResume();
        resumed=true;
        if(glb!=null)glb.onResume();
        startTracking();
    }
    private void startTracking(){
        if(!resumed||tracker==null||!camera.isAvailable()||(focused&&importedGlb))return;
        if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            if(!permissionAsked){
                permissionAsked=true;
                requestPermissions(new String[]{Manifest.permission.CAMERA},903);
            }else{
                findViewById(R.id.calAllowCamera).setVisibility(View.VISIBLE);
                clearFace("La caméra est nécessaire pour mesurer tes lèvres.");
            }
            return;
        }
        findViewById(R.id.calAllowCamera).setVisibility(View.GONE);
        faceStatus="Regarde la caméra…";
        renderDiagnostics();
        tracker.start();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==903)startTracking();
    }
    @Override protected void onPause(){
        resumed=false;
        stopPreview();
        updateHandler.removeCallbacks(reloadFace);
        if(tracker!=null)tracker.stop();
        clearFace("Caméra en pause");
        if(glb!=null)glb.onPause();
        super.onPause();
    }

    @Override protected void onDestroy(){
        updateHandler.removeCallbacksAndMessages(null);
        if(importedGlb&&glb!=null)glb.setRigListener(null);
        super.onDestroy();
    }

    /** Le portrait sélectionné remplace l'aperçu GLB lorsqu'il n'y a pas de modèle actif. */
    private final class PortraitPreview extends View {
        final PortraitAnimator animator=new PortraitAnimator();
        final Bitmap image;
        final int slot;
        float yaw,pitch,left,right,cheekL,cheekR,smileL,smileR,slide,gazeX,gazeY;
        PortraitPreview(int slot){
            super(FaceCalibrationActivity.this);
            this.slot=slot;
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inSampleSize=2;
            if(slot==AlienData.CUSTOM_CHARACTER){
                image=BitmapFactory.decodeFile(AlienData.file(getContext(),false).getPath(),options);
            }else{
                image=BitmapFactory.decodeResource(getResources(),AlienData.PORTRAITS[slot],options);
            }
            setContentDescription("Aperçu de l’avatar");
        }
        void reset(){
            animator.setUpperFace(0,0,0,0,0,0,0,0);
            yaw=pitch=left=right=cheekL=cheekR=smileL=smileR=slide=gazeX=gazeY=0f;
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            if(image==null)return;
            float scale=Math.min(getWidth()/(float)image.getWidth(),getHeight()/(float)image.getHeight());
            canvas.save();
            canvas.translate((getWidth()-scale*image.getWidth())*.5f,(getHeight()-scale*image.getHeight())*.5f);
            canvas.scale(scale,scale);
            animator.draw(canvas,image,slot,current.mouth(detectedMouth),yaw,pitch,left,right,
                cheekL,cheekR,lipRound,lipWidth,smileL,smileR,slide,current.gaze(gazeX),current.gaze(gazeY),true);
            canvas.restore();
        }
    }
}
