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

/** Réglages par avatar. L'assistant lèvres ne change ni les repères ni le mode 3D. */
public final class FaceCalibrationActivity extends Activity {
    private FaceCalibration current;
    private TextureView camera;
    private Alien3DView glb;
    private PortraitPreview portrait;
    private FaceTracker tracker;
    private FacePointsOverlay overlay;
    private TextView diagnostics,note,openingLabel,zoomStatus,pointInfo;
    private ProgressBar opening;
    private FrameLayout workspace;
    private View titleView,instructionsView,optionsView,precisionTools;
    private boolean focused,quickLips,permissionAsked,resumed,lipContours,frontal=true;
    private boolean freezeMotion=true;
    private float step=.005f;
    private final Handler updateHandler=new Handler(Looper.getMainLooper());
    private final Runnable reloadFace=()->{if(glb!=null)glb.refreshFaceRig();};
    private final LipCalibrationCapture capture=new LipCalibrationCapture();
    private final Runnable timeout=()->showResult(capture.timeout());
    private final Runnable expired=()->clearFace("Visage perdu. Regarde la caméra.");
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
        openingLabel=findViewById(R.id.calOpeningLabel);
        camera=findViewById(R.id.calCamera);
        camera.setScaleX(-1f);

        int slot=AlienData.character(this);
        boolean custom=slot==AlienData.CUSTOM_CHARACTER;
        GlbCollection.Model imported=custom?GlbCollection.selected(this):null;
        String name=imported==null?AlienData.NAMES[slot]:imported.name;
        quickLips=getIntent().getBooleanExtra("quickLips",false) || (custom&&imported==null);
        boolean liveGlb=AlienData.prefs(this).getBoolean("useModel3D",true)
            &&(imported!=null || slot==0 || (!custom && (AlienData.prefs(this).getBoolean("experimental3D",false)
                    || AlienData.prefs(this).getBoolean("model3d_"+slot,false))));
        title.setText(quickLips?"Calibrer les lèvres":"Calibration du visage");
        instructions.setText(name+(quickLips?"  ·  Mesure par caméra":"  ·  Repères du modèle 3D"));
        FrameLayout modelSlot=findViewById(R.id.calGlbFrame);
        if(quickLips){
            findViewById(R.id.calWorkspaceToolbar).setVisibility(View.GONE);
            findViewById(R.id.calAdvanced).setVisibility(View.GONE);
            workspace.getLayoutParams().height=dp(204);
            FrameLayout.LayoutParams previewParams=(FrameLayout.LayoutParams)modelSlot.getLayoutParams();
            previewParams.rightMargin=dp(128);
            FrameLayout.LayoutParams camParams=(FrameLayout.LayoutParams)findViewById(R.id.calCameraSlot).getLayoutParams();
            camParams.gravity=Gravity.CENTER_VERTICAL|Gravity.RIGHT;
        }
        if(quickLips&&!liveGlb){
            portrait=new PortraitPreview(slot);
            modelSlot.addView(portrait,new FrameLayout.LayoutParams(-1,-1));
        }else{
            glb=new Alien3DView(this,new Alien3DView.Status(){
                @Override public void onReady(){}
                @Override public void onError(String error){
                    runOnUiThread(()->Toast.makeText(FaceCalibrationActivity.this,error,Toast.LENGTH_LONG).show());
                }
            },false);
            modelSlot.addView(glb,new FrameLayout.LayoutParams(-1,-1));
            if(imported!=null)glb.setCustomModel(imported.file);
            else glb.setCharacter(slot,!AlienData.prefs(this).getBoolean("experimentalAlpha",false));
            if(!quickLips)setupPoints(modelSlot);
        }

        LinearLayout sliders=findViewById(R.id.calSliders);
        addSlider(sliders,"Sensibilité des lèvres",current.mouthSensitivity,v->current.mouthSensitivity=v);
        addSlider(sliders,"Ouverture maximale",current.mouthMax,v->current.mouthMax=v);
        if(!quickLips){
            addSlider(sliders,"Sensibilité des paupières",current.eyeSensitivity,v->current.eyeSensitivity=v);
            addSlider(sliders,"Amplitude du regard",current.gazeRange,v->current.gazeRange=v);
            addSlider(sliders,"Fluidité du suivi",current.smoothing,v->current.smoothing=v);
            addSlider(sliders,"Amplitude de la tête",current.headRange,v->current.headRange=v);
        }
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
        if(!quickLips && current.mode!=FaceCalibration.AUTO)workspace.post(()->setFocused(true));
    }

    private void setupPoints(FrameLayout modelSlot){
        overlay=new FacePointsOverlay(this);
        modelSlot.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        overlay.configure(current,new FacePointsOverlay.Listener(){
            @Override public void onMove(int which,float x,float y){
                applySettings();
                updatePointInfo();
            }
            @Override public void onRelease(){scheduleRigRefresh();}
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

    private void bindCamera(){
        tracker=new FaceTracker(this,new FaceTracker.Listener(){
            @Override public void onEngine(String name){faceStatus=name;}
            @Override public void onFrameTime(long uptimeMs){frameTime=uptimeMs;}
            @Override public void onLipWidth(float stretch){lipWidth=stretch;}
            @Override public void onGaze(float x,float y){
                if(glb!=null)glb.setGaze(x,y);
                else {portrait.gazeX=x;portrait.gazeY=y;}
            }
            @Override public void onPose(float x,float y,float roll,float mouth){
                trackedX=x;trackedY=y;trackedRoll=roll;
            }
            @Override public void onExpression(float yaw,float pitch,float leftBlink,float rightBlink){
                facePitch=pitch*28f;
                frontal=Math.abs(yaw)<.68f && Math.abs(facePitch)<20f;
                float a=current.blink(leftBlink),b=current.blink(rightBlink);
                if(!current.independentEyes){float both=(a+b)*.5f;a=both;b=both;}
                if(glb!=null)glb.setExpression(focused&&freezeMotion?0f:current.head(yaw),
                    focused&&freezeMotion?0f:current.head(pitch),a,b);
                else{
                    portrait.yaw=current.head(yaw);
                    portrait.pitch=current.head(current.reverseVertical?-pitch:pitch);
                    portrait.left=a;portrait.right=b;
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
                    if(capture.running())showResult(capture.add(now,mouth,validFace()));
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
                    if(status.startsWith("Visage non détecté"))clearFace("Visage perdu. Regarde la caméra.");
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
        findViewById(R.id.calNeutral).setEnabled(available);
        findViewById(R.id.calMouthOpen).setEnabled(available&&capture.needsOpen());
        findViewById(R.id.calCancelMeasure).setVisibility(partial?View.VISIBLE:View.GONE);
        View save=findViewById(R.id.calSave);
        save.setEnabled(!partial);
        save.setAlpha(partial?.45f:1f);
        findViewById(R.id.calPrecision).setEnabled(!partial);
        findViewById(R.id.calPrecisionDone).setEnabled(!partial);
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
        capture.reset();
        note.setText(message);
        refreshControls();
    }

    private void showResult(LipCalibrationCapture.Result result){
        if(result==LipCalibrationCapture.Result.WAITING)return;
        updateHandler.removeCallbacks(timeout);
        switch(result){
            case REST -> note.setText("Repos à "+Math.round(capture.rest()*100)+" %. Ouvre grand la bouche puis touche « Ouverte ».");
            case OPEN -> {
                // N'enregistrer qu'une paire complète de mesures, sans altérer l'ancienne en cas d'échec.
                current.neutralMouth=capture.rest();
                current.openMouthReference=capture.open();
                note.setText("Repos "+Math.round(capture.rest()*100)+" %  ·  Ouverture "+Math.round(capture.open()*100)
                    +" %. Parle pour vérifier le mouvement, puis enregistre.");
            }
            case UNSTABLE -> note.setText("La bouche a trop bougé. Recommence en gardant la pose.");
            case NOT_CLOSED -> note.setText("Rapproche les lèvres sans sourire, puis reprends la mesure au repos.");
            case NOT_OPEN -> note.setText("Ouverture trop faible. Ouvre davantage la bouche et touche de nouveau « Ouverte ».");
            case LOST -> {cancelCapture("Suivi insuffisant. Regarde la caméra et reprends au repos.");return;}
            default -> { }
        }
        refreshControls();
    }

    private void clearFace(String message){
        updateHandler.removeCallbacks(expired);
        faceStatus=message;
        lastFace=lastDiagnostics=frameTime=0L;
        trackedX=trackedY=.5f;
        trackedRoll=lipRound=lipWidth=0f;
        lipContours=false;
        detectedMouth=facePitch=0f;
        eyeLeftOpen=eyeRightOpen=-1f;
        if(capture.running()||capture.needsOpen())cancelCapture("Mesure interrompue. Recommence au repos.");
        if(glb!=null)glb.clearTracking();
        if(portrait!=null)portrait.reset();
        renderDiagnostics();
    }

    private void renderDiagnostics(){
        boolean valid=validFace();
        if(focused) return;
        if(lastFace==0L)diagnostics.setText(faceStatus);
        else if(!valid)diagnostics.setText(frontal?"Dégage tes lèvres et regarde la caméra.":"Replace ta tête face à la caméra.");
        else{
            String l=eyeLeftOpen<0?"—":Math.round(eyeLeftOpen*100f)+" %";
            String r=eyeRightOpen<0?"—":Math.round(eyeRightOpen*100f)+" %";
            diagnostics.setText(("compat".equals(BuildConfig.FLAVOR)?"Estimation simplifiée":"Visage détecté")
                +"  ·  Bouche "+Math.round(detectedMouth*100)+" %\nŒil G "+l+"  ·  Œil D "+r+"  ·  Inclinaison "+Math.round(facePitch)+"°");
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
        updateHandler.removeCallbacks(reloadFace);
        // Sur un GLB dense (Annunaki 221k sommets), reconstruire les morphs
        // une seule fois à la fin du glisser, pas à chaque pixel.
        updateHandler.postDelayed(reloadFace,260L);
    }
    private void selectPoint(int which){
        overlay.selectPoint(which);
        updatePointInfo();
    }
    private void nudge(float dx,float dy){
        overlay.nudgeSelected(dx,dy);
        scheduleRigRefresh();
    }
    private void updatePointInfo(){
        if(overlay==null||zoomStatus==null||pointInfo==null||current==null)return;
        int which=overlay.selectedPoint();
        String label=which==0?"ŒIL GAUCHE":which==1?"ŒIL DROIT":"BOUCHE";
        float[] p=current.point(which);
        zoomStatus.setText("Zoom "+Math.round(overlay.zoom()*100f)+" %");
        pointInfo.setText(label+"   X "+String.format(java.util.Locale.FRANCE,"%.1f",p[0]*100f)
            +" % · Y "+String.format(java.util.Locale.FRANCE,"%.1f",p[1]*100f)+" %");
        int[] ids={R.id.calSelectLeft,R.id.calSelectRight,R.id.calSelectMouth};
        for(int i=0;i<ids.length;i++){
            View button=findViewById(ids[i]);
            if(button!=null)button.setAlpha(which==i?1f:.65f);
        }
    }
    private void setFocused(boolean enable){
        if(workspace==null||overlay==null)return;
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
            h=Math.max((int)(350*density),
                getResources().getDisplayMetrics().heightPixels-(int)(24*density));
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
        glb.setEyeAnimations(true);
        glb.setBatterySaver(false);
    }

    @Override protected void onResume(){
        super.onResume();
        resumed=true;
        if(glb!=null)glb.onResume();
        startTracking();
    }
    private void startTracking(){
        if(!resumed||tracker==null||!camera.isAvailable())return;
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
        updateHandler.removeCallbacks(reloadFace);
        if(tracker!=null)tracker.stop();
        clearFace("Caméra en pause");
        if(glb!=null)glb.onPause();
        super.onPause();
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
