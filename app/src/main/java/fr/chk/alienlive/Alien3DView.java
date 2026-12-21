package fr.chk.alienlive;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** Lightweight local glTF 2.0 GLB viewer for the model shipped with the APK.
 * OpenGL ES 2.0, API 21+, no account, server or runtime downloads.
 * Uses real mesh rotation and the GLB's separately modeled jaw; this is not
 * full facial rigging or phoneme-level lip sync.
 */
public final class Alien3DView extends GLSurfaceView {
    public interface Status { void onReady(); void onError(String message); }
    private final StageRenderer renderer;
    private final boolean liveStage;
    private volatile float yaw,pitch,blinkLeft,blinkRight;
    private final Object poseLock=new Object();
    private float roll,mouth,x=.5f,y=.5f,spokenRound,spokenWide;
    // Repères projetés en coordonnées uFace, d'après les UV de chaque
    // texture d'origine. Les coupes des mâchoires ne passent pas par les lèvres.
    // œil gauche x/y, œil droit x/y, centre labial x/y, demi-largeur
    private static final float[][] LANDMARKS={
        {.310f,.471f,.718f,.460f,.497f,.124f,.121f}, // Alpha historique
        {.325f,.606f,.689f,.599f,.488f,.335f,.110f}, // Alpha HD
        {.558f,.726f,.855f,.692f,.722f,.423f,.138f}, // Sage
        {.634f,.660f,.978f,.619f,.817f,.361f,.149f}, // Gardien
        {.544f,.540f,.862f,.534f,.685f,.233f,.107f}, // Ombre
        {.133f,.735f,.613f,.703f,.325f,.456f,.177f}  // Annunaki
    };
    private static float[] landmarksFor(String asset){
        for(int i=0;i<AlienData.MODEL_FILES.length&&i+1<LANDMARKS.length;i++)
            if(AlienData.MODEL_FILES[i].equals(asset))return LANDMARKS[i+1];
        return LANDMARKS[0];
    }
    private volatile float smileLeft,smileRight,lipSlide,cheekLeft, cheekRight, rounded;
    private volatile long expressionTime;
    public void setCheeksAndLips(float left,float right,float pucker){
        cheekLeft=left; cheekRight=right; rounded=pucker;
    }
    private volatile boolean reverseVertical=false;
    private volatile FaceCalibration faceCalibration=null;
    private volatile float calibrationZoom=1f,calibrationPanX=0f,calibrationPanY=0f;
    
    private volatile boolean saver=false;
    private volatile boolean eyesEnabled=true;
    private volatile boolean naturalModel=true;
    // Charge d'abord le véritable modèle historique, non sa reconstruction basse résolution.
    private volatile String activeAsset="pluthorien_alpha.glb";
    private volatile File activeCustomFile=null;
    private volatile boolean reloadModel=false;
    private volatile boolean framesActive=false,editingRig;
    private volatile int modelRevision,rigRequest;
    private volatile Runnable rigListener;
    private volatile boolean manualRequest;
    public void setEditingRig(boolean edit){editingRig=edit;requestRender();}
    public float modelAspect(){return renderer.aspect;}
    public boolean isShowingCustom(File source){
        return source!=null&&source.equals(activeCustomFile)&&source.equals(renderer.shown)
            && !reloadModel&&renderer.loaded;
    }
    public void setRigListener(Runnable action){rigListener=action;}
    public void detectRigAgain(){
        if(activeCustomFile==null)return;
        manualRequest=true;rigRequest++;requestRender();
    }
    public boolean hasNativeMouth(){return renderer.nativeMouth;}
    private void reportRig(){Runnable listener=rigListener;if(listener!=null)listener.run();}
    private final Runnable frameTicker=new Runnable(){
        @Override public void run(){
            if(!framesActive)return;
            if(isShown())requestRender();
            postDelayed(this,saver?50L:33L);
        }
    };
    private volatile boolean useHead=true;

    public Alien3DView(Context context,Status status){this(context,status,true,true);}
    public Alien3DView(Context context, Status status,boolean aboveWindow){
        this(context,status,aboveWindow,false);
    }
    private Alien3DView(Context context,Status status,boolean aboveWindow,boolean stage){
        super(context);
        liveStage=stage;
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8,8,8,8,16,0);
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        setZOrderOnTop(aboveWindow);
        if(!aboveWindow)setZOrderMediaOverlay(false);
        renderer=new StageRenderer(context,status);
        setRenderer(renderer);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        setClickable(true);
    }
    public void setPose(float x,float y,float roll,float mouth){
        setLivePose(x,y,roll,mouth,0f,0f);
    }
    /** Ouverture et forme sont produites au même instant par le moteur de parole. */
    public void setLivePose(float x,float y,float roll,float mouth,float round,float wide){
        synchronized(poseLock){
            this.x=x;this.y=y;this.roll=roll;this.mouth=unit(mouth);
            spokenRound=unit(round);spokenWide=unit(wide);
        }
    }
    private static float unit(float value){
        return value>0f?Math.min(value,1f):0f;
    }
    public void setExpression(float yaw,float pitch,float leftBlink,float rightBlink){
        this.yaw=yaw;this.pitch=pitch;
        expressionTime=android.os.SystemClock.uptimeMillis();
        this.blinkLeft=leftBlink;this.blinkRight=rightBlink;
    }
    private volatile float gazeX,gazeY;
    private final float[] upper=new float[8];
    public void setUpperFace(float nx,float ny,float sl,float sr,float bl,float br,float wl,float wr){
        synchronized(poseLock){
            upper[0]=nx;upper[1]=ny;upper[2]=sl;upper[3]=sr;
            upper[4]=bl;upper[5]=br;upper[6]=wl;upper[7]=wr;
        }
    }
    public void setGaze(float x,float y){gazeX=x;gazeY=y;}
    public void setLipCorners(float left,float right,float slide){
        smileLeft=left;smileRight=right;lipSlide=slide;
    }
    public void clearTracking(){
        setPose(.5f,.5f,0f,0f);
        yaw=pitch=blinkLeft=blinkRight=0f;
        setLipCorners(0f,0f,0f);
        setCheeksAndLips(0f,0f,0f);
        setGaze(0f,0f);
        setUpperFace(0,0,0,0,0,0,0,0);
        expressionTime=-450L;
    }
    public void setReverseVertical(boolean enabled){reverseVertical=enabled;}
    public void setFaceCalibration(FaceCalibration cal){faceCalibration=cal;requestRender();}
    /** Partage le même zoom/panoramique que FacePointsOverlay pendant la calibration.
     * Ce réglage n'agit pas sur la taille des GLB en LIVE.
     */
    public void setCalibrationViewport(float zoom,float offsetX,float offsetY){

        calibrationZoom=Math.max(1f,Math.min(5f,zoom));
        calibrationPanX=Math.max(-2.25f,Math.min(2.25f,offsetX));
        calibrationPanY=Math.max(-2.25f,Math.min(2.25f,offsetY));
        requestRender();
    }
    public void refreshFaceRig(){requestRender();}
    public void setBatterySaver(boolean enable){saver=enable;}
    public void setEyeAnimations(boolean enabled){eyesEnabled=enabled;}
    public void setNaturalModel(boolean enable){naturalModel=enable;}
    public void setCharacter(int index,boolean originalAlpha){
        if(index<0||index>=AlienData.MODEL_FILES.length)return;
        String asset=index==0&&originalAlpha?"pluthorien_alpha.glb":AlienData.MODEL_FILES[index];
        boolean wasCustom=activeCustomFile!=null;
        activeCustomFile=null;
        if(wasCustom||!asset.equals(activeAsset)){
            activeAsset=asset;modelRevision++;manualRequest=false;
            reloadModel=true;
            requestRender();
        }else if(renderer.loaded){
            // Après un retour du mode portrait, restaurer la vue 3D déjà chargée.
            post(()->renderer.callback.onReady());
        }
    }
    /** Affiche un GLB local importé par l'utilisateur, sans remplacer les avatars intégrés. */
    public void setCustomModel(File source){
        if(source==null||!source.isFile())return;
        File previous=activeCustomFile;
        if(isShowingCustom(source)){
            post(()->{if(isShowingCustom(source))renderer.callback.onReady();});return;
        }
        modelRevision++;manualRequest=false;
        activeCustomFile=source;
        reloadModel=true;
        requestRender();
    }
    @Override public void onResume(){
        super.onResume();framesActive=true;
        removeCallbacks(frameTicker);post(frameTicker);
    }
    @Override public void onPause(){
        framesActive=false;removeCallbacks(frameTicker);
        super.onPause();
    }
    public void setHeadTracking(boolean enable){useHead=enable;}

    private final class StageRenderer implements GLSurfaceView.Renderer {
        private volatile float aspect=1f;
        private volatile File shown;
        private volatile boolean nativeMouth;
        private boolean nativeRound,nativeWide;
        private int viewportW,viewportH,knownVertices,scannedRequest=-1,loadedRevision;
        private FaceCalibration attempted,depthOwner;
        private int depthRevision=-1;
        private final ModelRig.Depth depthMap=new ModelRig.Depth();
        private float surfaceDepth,leftEyeDepth,rightEyeDepth;
        private int noseLoc,lidsLoc,nosePointLoc,eyeDepthLoc;
        private final float[] smoothUpper=new float[8];
        private float smoothLookX,smoothLookY;
        private float[] reference;
        private long previousTick;
        private final float[] ortho=new float[16];
        private final Context context;
        private final Status callback;
        private final float[] projection=new float[16],view=new float[16],root=new float[16],tmp=new float[16],mvp=new float[16],local=new float[16],vm=new float[16];
        private final float[] le=new float[2],re=new float[2],mo=new float[2];
        private final List<Mesh> meshes=new ArrayList<>();
        private int program,positionLoc,uvLoc,mvpLoc,baseLoc,texLoc,useTexLoc,lightLoc,lipLoc;
        private int mouthMorphLoc,blinkMorphLoc,mouthMorphWeightLoc,blinkMorphWeightLoc;
        private int smileLoc,roundMorphLoc,wideMorphLoc,shapeMaskLoc,jawLoc;
        private int eyePointsLoc,mouthPointLoc,rigLoc;
        private int importedLoc,faceLoc,gazeLoc,headMotionLoc;
        private final GlbTextures textures=new GlbTextures();
        private int tintLoc,cutoffLoc;
        private float centerX=0f,centerY=0f,centerZ=0f,customScale=1f;
        private float faceMinY=0f,faceWidth=1f,faceHeight=1f;
        private volatile boolean loaded;
        private float easedYaw,easedPitch,easedRoll,easedBlinkL,easedBlinkR,easedSmileL,easedSmileR,easedSlide,easedX=.5f,easedY=.5f;
        private int detailLoc, surfaceLoc, frontZLoc;
        private final String VERTEX="""
            attribute vec3 aPos;
            attribute vec2 aUv;
            attribute vec4 aTint;
            varying lowp vec4 vTint;
            attribute vec3 aMouthMorph;
            attribute vec3 aBlinkMorph;
            attribute vec3 aRoundMorph, aWideMorph;
            uniform mat4 uMvp;
            uniform float uLip, uMouthWeight, uImported, uFrontZ;
            uniform vec2 uBlinkWeight;
            uniform vec2 uEyeDepth,uNosePoint;
            uniform vec4 uNose,uLids;
            uniform vec3 uCorners;
            uniform vec2 uGaze, uHeadMotion, uMouthPoint;
            uniform vec4 uFace, uEyePoints, uDetail, uSurface, uJaw;
            uniform vec4 uRig; // eye separation, pivot depth, roll, valid
            uniform vec2 uShapeMask;
            varying mediump vec2 vUv;
            varying mediump float vLight;
            varying mediump vec4 vInnerLip;
            float region(vec2 d,vec2 radius) {
                vec2 t=d/radius;
                return exp(-dot(t,t));
            }
            // All distances below use the eye separation as unit. A separate
            // surface for each socket keeps recessed eyes moving on deep faces.
            vec3 upperMotion(vec2 uv,vec2 scale,float d,float side){
                float oralGap=(uv.y-uMouthPoint.y)*scale.y/d;
                vec2 eye=(uv-mix(uEyePoints.xy,uEyePoints.zw,step(.5,side)))*scale/d;
                if(oralGap<=.13 || eye.y>.85 || abs(eye.x)>1.05)return vec3(0.);
                float eyeZ=mix(uEyeDepth.x,uEyeDepth.y,side);
                float front=uImported>.5?smoothstep(-.31,-.085,(aPos.z-eyeZ)/d):1.;
                float blink=mix(uBlinkWeight.y,uBlinkWeight.x,side);
                float brow=mix(uLids.y,uLids.x,side);
                float wide=mix(uLids.w,uLids.z,side)*(1.-blink);
                vec3 delta=vec3(0.);
                if(abs(eye.x)<.54 && abs(eye.y)<.8){
                    float across=1.-smoothstep(.115,.305,abs(eye.x));
                    float lid=across*(1.-smoothstep(.099,.235,abs(eye.y)));
                    // The upper eyelid travels farther. Keep the corners fixed
                    // and let the two lids meet a little below the iris centre.
                    float close=blink*lid*uSurface.y;
                    delta.y-=(eye.y+.022)*close*.986;
                    delta.z+=.021*close;
                    float open=wide*lid;
                    delta.y+=open*(.024*smoothstep(-.055,.052,eye.y)+.11*eye.y);
                    float iris=region(eye,vec2(.144,.112))*(1.-blink);
                    vec2 look=clamp(uGaze,vec2(-1.),vec2(1.));
                    delta.xy+=look*vec2(.076,.046)*iris;
                    delta.z-=.016*iris*dot(look,look);
                    // Isolate the eyebrow from the moving eyelid.
                    float arch=region(eye-vec2(0.,.276),vec2(.292,.135))*smoothstep(.08,.207,eye.y);
                    delta.y+=arch*(.095*brow+.024*wide);
                    delta.x+=arch*max(-brow,0.)*(1.-2.*side)*.033;
                    delta.z+=arch*.018*abs(brow);
                }
                vec2 n=(uv-uNosePoint)*scale/d;
                if(abs(n.x)<.55 && abs(n.y)<.68){
                    float tip=region(n,vec2(.17,.175));
                    float bridge=region(n-vec2(0.,.145),vec2(.120,.235));
                    float wing=region(vec2(abs(n.x)-.146,n.y+.043),vec2(.088,.098));
                    float flare=mix(uNose.w,uNose.z,smoothstep(-.07,.07,n.x));
                    float raise=.5*(uNose.z+uNose.w);
                    float dx=uNose.x*(.044*tip+.018*bridge+.020*wing);
                    float dy=uNose.y*(.045*tip+.016*bridge+.019*wing);
                    dx+=wing*flare*.034*clamp(n.x*12.,-1.,1.);
                    dy+=.053*wing*flare+.033*tip*raise+.020*bridge*raise;
                    delta+=vec3(dx,dy,.020*tip*uNose.y+.024*wing*flare+.012*tip*raise);
                }
                return delta*(d*front*smoothstep(.13,.25,oralGap)*uSurface.x);
            }
            void main(){
                vec2 scale=max(uFace.zw,vec2(.001));
                vec2 uv=(aPos.xy-uFace.xy)/scale+vec2(.5,0.);
                uv.y+=uSurface.z;
                float side=smoothstep(-.025,.025,uv.x-.5*(uEyePoints.x+uEyePoints.z));
                float eyeBlink=mix(uBlinkWeight.y,uBlinkWeight.x,side);
                if(uImported>.5){
                    // One coordinate system for all the meshes of a character.
                    // Eye distance is a physical length, independent of body height.
                    float d=max(.00001,uRig.x);
                    vec3 q=aPos+aMouthMorph*uMouthWeight+aBlinkMorph*eyeBlink;
                    q+=aRoundMorph*uDetail.z+aWideMorph*uDetail.w;
                    vInnerLip=vec4(0.);
                    if(uRig.w>.5){
                        vec2 lips=(uv-uMouthPoint)*scale/d;
                        vec2 eyesL=(uv-uEyePoints.xy)*scale/d;
                        vec2 eyesR=(uv-uEyePoints.zw)*scale/d;
                        vec2 mid=(uEyePoints.xy+uEyePoints.zw)*.5;
                        vec2 head=(uv-mid)*scale/d;
                        float plane=smoothstep(-.30,-.04,(aPos.z-uFrontZ)/d);
                        float face=plane*uSurface.x;
                        float oral=region(lips,vec2(.45,.225))*face;
                        float smile=mix(uCorners.y,uCorners.x,smoothstep(-.2,.2,lips.x));
                        float corner=smoothstep(.04,.40,abs(lips.x));
                        vec2 shape=uDetail.zw*uShapeMask;
                        // Never drive a fallback jaw on top of a native morph.
                        // A continuous field prevents a tear between the two lips.
                        float jaw=uLip*uSurface.w;
                        // The jaw carries the chin, but the corners stay attached
                        // to the cheeks. Compression at the seam restores lip volume.
                        float lower=1.-smoothstep(-.044,.034,lips.y);
                        float chin=region(lips+vec2(0.,.135),vec2(.43,.39))*face;
                        float hinge=1.-smoothstep(.08,.47,abs(lips.x));
                        float part=jaw*(.025*(1.-lower)*oral*hinge-
                                             .186*lower*chin*mix(.25,1.,hinge));
                        q.y+=d*(part+.064*smile*corner*oral);
                        float rim=region(lips,vec2(.32,.09))*face;
                        q.z+=d*(.063*shape.x*oral-.046*jaw*lower*chin+
                                  .020*rim*jaw*(1.-4.*lower*(1.-lower)));
                        q.x+=d*oral*(lips.x*(.10*smile-.43*shape.x+.29*shape.y)+.043*uCorners.z);
                        // Measure distance AFTER jaw motion. Interpolating this
                        // on the triangles avoids painting an elongated black spot
                        // across stretched UVs. Other expressions move with the skin.
                        float aperture=.318*(1.-.29*uDetail.z+.06*uDetail.w);
                        vInnerLip=vec4(clamp(vec2(lips.x/aperture,lips.y+part),
                                             vec2(-4.),vec2(4.)),jaw*face,uDetail.z);
                        q+=upperMotion(uv,scale,d,side);
                        float cheek=face*(uDetail.x*region(eyesR+vec2(0.,.41),vec2(.26,.26))
                                         +uDetail.y*region(eyesL+vec2(0.,.41),vec2(.26,.26)));
                        q.y+=d*.034*cheek;
                        q.z+=d*.022*cheek;
                        // Pivot below the jaw, not halfway up the export or at world Z=0.
                        float gap=(mid.y-uMouthPoint.y)*scale.y/d;
                        float neck=smoothstep(-.83,-.17,lips.y)*(1.-smoothstep(1.11,1.93,abs(head.x)));
                        float turn=uHeadMotion.x*neck, tilt=uHeadMotion.y*neck;
                        float roll=uRig.z*neck;
                        vec3 pivot=vec3(uFace.x+(mid.x-.5)*scale.x,
                            uFace.y+mid.y*scale.y-(gap+.47)*d,uRig.y);
                        vec3 v=q-pivot;
                        float c=cos(turn),sn=sin(turn);
                        v=vec3(v.x*c+v.z*sn,v.y,-v.x*sn+v.z*c);
                        c=cos(tilt);sn=sin(tilt);
                        v=vec3(v.x,v.y*c-v.z*sn,v.y*sn+v.z*c);
                        c=cos(roll);sn=sin(roll);
                        q=pivot+vec3(v.x*c-v.y*sn,v.x*sn+v.y*c,v.z);
                    }
                    vUv=aUv;vTint=aTint;
                    vLight=1.;
                    gl_Position=uMvp*vec4(q,1.);
                    return;
                }
                vec2 lip=uv-uMouthPoint;
                float smile=mix(uCorners.y,uCorners.x,smoothstep(-.045,.045,lip.x));
                float lipMask=region(lip,vec2(uJaw.w*1.35,.055));
                float lower=1.-smoothstep(-.011,.010,lip.y);
                // Imported deltas use the complete native rig. The generated
                // heads need a local mask because their targets share a template.
                float nativeWeight=.28*lipMask*smoothstep(.004,.030,uv.y-uJaw.z);
                vec3 pos=aPos+aMouthMorph*uMouthWeight*(nativeWeight*lower);
                pos+=nativeWeight*(aRoundMorph*uDetail.z+aWideMorph*uDetail.w);
                vec2 shape=uDetail.zw*uShapeMask;
                float front=uSurface.x;
                float leftWeight=region(uv-mix(uEyePoints.zw,uMouthPoint,.48)-vec2(.055,0.),vec2(.10,.080));
                float rightWeight=region(uv-mix(uEyePoints.xy,uMouthPoint,.48)+vec2(.055,0.),vec2(.10,.080));
                float cheek=uDetail.x*leftWeight+uDetail.y*rightWeight;
                float lateral=abs(lip.x)/uJaw.w;
                float corner=smoothstep(.15,.80,lateral);
                pos.y+=front*scale.y*(.025*cheek+.022*smile*lipMask*corner);
                pos.z+=front*scale.x*(.012*cheek+.033*shape.x*lipMask);
                pos.x+=front*scale.x*lip.x*lipMask*(.18*smile-.48*shape.x+.36*shape.y);
                pos.x+=front*scale.x*.038*uCorners.z*lipMask;
                float spanEyes=max(.0001,(uEyePoints.z-uEyePoints.x)*scale.x);
                pos+=upperMotion(uv,scale,spanEyes,side);
                if(uLip>0.){
                    // Apply the same hinge to the two pieces. At positive Z,
                    // a positive X rotation lowers the chin. Weights taper at
                    // the cheeks and above the mouth, independently of the nose.
                    float aperture=1.-smoothstep(.10,1.08,lateral);
                    float chin=(1.-smoothstep(-.16,-.02,lip.y))*(1.-smoothstep(.8,2.1,lateral));
                    float weight=lower*mix(.56*aperture,.21*chin,smoothstep(.045,.22,-lip.y));
                    vec2 d=vec2((uv.y-uJaw.z)*scale.y,aPos.z);
                    pos.yz+=weight*(d*uJaw.y+vec2(-d.y,d.x)*uJaw.x);
                    pos.y+=uLip*scale.y*.008*(1.-lower)*lipMask;
                }
                float span=max(.001,uJaw.w);
                vInnerLip=vec4(lip.x/(span*(1.-.27*uDetail.z+.06*uDetail.w)),
                               (lip.y+(pos.y-aPos.y)/scale.y)*.30/span,uLip*front,uDetail.z);
                vUv=aUv;vTint=aTint;
                vLight=.86+.14*max(0.,pos.z);
                gl_Position=uMvp*vec4(pos,1.);
            }
            """;
        private final String FRAGMENT="""
            precision mediump float;
            varying vec2 vUv;
            varying float vLight;
            varying vec4 vInnerLip;
            uniform sampler2D uTexture;
            uniform vec4 uBase;
            uniform float uUseTexture;
            uniform float uCutoff;
            varying lowp vec4 vTint;
            void main(){
                vec4 c=uBase*vTint;
                if(uUseTexture>0.5)c*=texture2D(uTexture,vUv);
                if(uCutoff<0.)c.a=1.;
                else if(c.a<uCutoff)discard;
                else if(uCutoff>.001)c.a=1.;
                // Local lip coordinates in units of eye spacing. Native rigs
                // and closed mouths bypass all inner-mouth lighting.
                float jaw=vInnerLip.z;
                float x=abs(vInnerLip.x),y=vInnerLip.y;
                if(jaw>.015 && x<1.04 && y>-.24 && y<.065){
                    float roundness=vInnerLip.w;
                    float arch=max(0.,1.-x*x);
                    float band=arch*(1.+(.52+.35*roundness)*x*x);
                    float upper=jaw*band*(.018+.013*smoothstep(.03,.31,x)-.037*x*x);
                    float lower=-jaw*band*(.153+.017*roundness);
                    float edge=min(upper-y,y-lower);
                    float fade=smoothstep(.015,.19,jaw)*(1.-smoothstep(.77,1.02,x));
                    float inside=smoothstep(-.007,.010,edge)*fade;
                    // Recessed palate, soft reflected light on the tongue and
                    // a narrow curved enamel edge in shadow just below the top lip.
                    float base=(y-lower)/max(.001,upper-lower);
                    float tongue=(1.-smoothstep(.07,.38,base))*arch;
                    vec3 shade=vec3(.059,.026,.046)+vec3(.164,.051,.056)*tongue;
                    float gum=upper-y;
                    float groove=smoothstep(.37,.51,abs(fract(x*(3.25+x*1.1))-.5));
                    float enamel=min(.042,(upper-lower)*.32)*(1.-.10*groove)*arch;
                    float teeth=smoothstep(-.004,.012,gum)*
                                (1.-smoothstep(enamel-.008,enamel+.004,gum));
                    teeth*=smoothstep(.09,.46,jaw)*(1.-.94*roundness)*(1.-.15*groove);
                    shade=mix(shade,vec3(.58,.52,.49),teeth*arch);
                    float gloss=(1.-smoothstep(.004,.022,abs(y-lower+.019)))*arch;
                    c.rgb=mix(c.rgb*(1.+.14*gloss*fade),shade,inside);
                }
                gl_FragColor=vec4(c.rgb*vLight,c.a);
            }
            """;
        StageRenderer(Context ctx,Status status){context=ctx.getApplicationContext();callback=status;}
        @Override public void onSurfaceCreated(GL10 ignored,EGLConfig cfg){
            GLES20.glClearColor(0f,0f,0f,0f);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            GLES20.glDisable(GLES20.GL_CULL_FACE);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFuncSeparate(GLES20.GL_SRC_ALPHA,GLES20.GL_ONE_MINUS_SRC_ALPHA,
                GLES20.GL_ONE,GLES20.GL_ONE_MINUS_SRC_ALPHA);
            textures.clear(true);
            try{
                program=link(VERTEX,FRAGMENT);
                positionLoc=GLES20.glGetAttribLocation(program,"aPos");
                uvLoc=GLES20.glGetAttribLocation(program,"aUv");
                tintLoc=GLES20.glGetAttribLocation(program,"aTint");
                cutoffLoc=GLES20.glGetUniformLocation(program,"uCutoff");
                mvpLoc=GLES20.glGetUniformLocation(program,"uMvp");
                baseLoc=GLES20.glGetUniformLocation(program,"uBase");
                texLoc=GLES20.glGetUniformLocation(program,"uTexture");
                useTexLoc=GLES20.glGetUniformLocation(program,"uUseTexture");
                lipLoc=GLES20.glGetUniformLocation(program,"uLip");
                importedLoc=GLES20.glGetUniformLocation(program,"uImported");
                faceLoc=GLES20.glGetUniformLocation(program,"uFace");
                gazeLoc=GLES20.glGetUniformLocation(program,"uGaze");
                noseLoc=GLES20.glGetUniformLocation(program,"uNose");
                lidsLoc=GLES20.glGetUniformLocation(program,"uLids");
                nosePointLoc=GLES20.glGetUniformLocation(program,"uNosePoint");
                eyeDepthLoc=GLES20.glGetUniformLocation(program,"uEyeDepth");
                headMotionLoc=GLES20.glGetUniformLocation(program,"uHeadMotion");
                mouthMorphLoc=GLES20.glGetAttribLocation(program,"aMouthMorph");
                roundMorphLoc=GLES20.glGetAttribLocation(program,"aRoundMorph");
                wideMorphLoc=GLES20.glGetAttribLocation(program,"aWideMorph");
                shapeMaskLoc=GLES20.glGetUniformLocation(program,"uShapeMask");
                jawLoc=GLES20.glGetUniformLocation(program,"uJaw");
                blinkMorphLoc=GLES20.glGetAttribLocation(program,"aBlinkMorph");
                mouthMorphWeightLoc=GLES20.glGetUniformLocation(program,"uMouthWeight");
                blinkMorphWeightLoc=GLES20.glGetUniformLocation(program,"uBlinkWeight");
                detailLoc=GLES20.glGetUniformLocation(program,"uDetail");
                surfaceLoc=GLES20.glGetUniformLocation(program,"uSurface");
                frontZLoc=GLES20.glGetUniformLocation(program,"uFrontZ");
                smileLoc=GLES20.glGetUniformLocation(program,"uCorners");
                rigLoc=GLES20.glGetUniformLocation(program,"uRig");
                eyePointsLoc=GLES20.glGetUniformLocation(program,"uEyePoints");
                mouthPointLoc=GLES20.glGetUniformLocation(program,"uMouthPoint");
                lightLoc=0;
                reloadModel=false;
                readModel();
                loaded=!meshes.isEmpty();
                if(loaded)post(()->{if(loadedRevision==modelRevision&&!reloadModel)callback.onReady();});
                else post(()->callback.onError("GLB sans géométrie"));
            }catch(Exception | OutOfMemoryError e){
                meshes.clear();textures.clear(false);
                loaded=false;Log.e("CHK-GLB","Impossible de charger le modèle",e);
                post(()->callback.onError(loadError(e)));
            }
        }
        @Override public void onSurfaceChanged(GL10 gl,int width,int height){
            viewportW=width;viewportH=height;
            GLES20.glViewport(0,0,width,height);
            float ratio=Math.max(.1f,width/(float)Math.max(1,height));
            Matrix.perspectiveM(projection,0,48f,ratio,.1f,80f);
        }
        @Override public void onDrawFrame(GL10 gl){
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);
            if(reloadModel){
                reloadModel=false;
                try{
                    readModel();
                    loaded=!meshes.isEmpty();
                    if(loaded)post(()->{if(loadedRevision==modelRevision&&!reloadModel)callback.onReady();});
                    else post(()->callback.onError("Modèle 3D vide"));
                }catch(Exception | OutOfMemoryError error){
                    meshes.clear();textures.clear(false);
                    loaded=false;
                    Log.e("CHK-GLB","Chargement de "+activeAsset,error);
                    post(()->callback.onError(loadError(error)));
                }
            }
            if(!loaded||reloadModel||loadedRevision!=modelRevision)return;
            FaceCalibration cal=faceCalibration;
            boolean imported=shown!=null;
            boolean scan=imported && cal!=null && framesActive && viewportW>0 && viewportH>0
                    && (attempted!=cal || scannedRequest!=rigRequest);
            boolean neutral=false,explicitRequest=false;
            if(scan){
                String fileName=shown.getName();
                if(!cal.isForModel(fileName.substring(0,fileName.length()-4)))return;
                attempted=cal;scannedRequest=rigRequest;
                boolean explicit=manualRequest;explicitRequest=explicit;manualRequest=false;
                if(explicit||!cal.hasRig()){
                    neutral=true;
                    if(reference!=null)submitRig(cal,reference.clone(),explicit);
                }else post(Alien3DView.this::reportRig);
            }
            float blend=cal==null?.16f:cal.smoothingFactor();
            long tick=android.os.SystemClock.uptimeMillis();
            float frame=previousTick==0?1f:Math.max(.15f,Math.min(3f,(tick-previousTick)/33.333f));
            previousTick=tick;
            blend=1f-(float)Math.pow(1f-blend,frame);
            easedYaw+=(yaw-easedYaw)*blend;
            easedPitch+=(pitch-easedPitch)*blend;
            float jawOpen,round,wide;
            synchronized(poseLock){
                easedRoll+=(roll-easedRoll)*blend;
                easedX+=(x-easedX)*blend;
                easedY+=(y-easedY)*blend;
                // La pose live est déjà lissée. Un second filtre retarde les
                // fermetures P/B/M et les rend dépendantes de la cadence GPU.
                jawOpen=mouth;
                round=spokenRound;
                wide=spokenWide;
            }
            float t=android.os.SystemClock.uptimeMillis()*.001f;
            boolean tracking=android.os.SystemClock.uptimeMillis()-expressionTime<450L;
            float blinkPulse=!tracking && (t%4.9f)>4.71f?(float)Math.sin(((t%4.9f)-4.71f)/.19f*3.1415927f):0f;
            boolean eyes=eyesEnabled&&!neutral;
            float targetL=eyes?(tracking?blinkLeft:blinkPulse*.93f):0f;
            float targetR=eyes?(tracking?blinkRight:blinkPulse*.93f):0f;
            // Keep one-frame winks visible at 20–30 FPS. Ease the reopening.
            easedBlinkL+=(targetL-easedBlinkL)*(1f-(float)Math.pow(targetL>easedBlinkL?.045f:.29f,frame));
            easedBlinkR+=(targetR-easedBlinkR)*(1f-(float)Math.pow(targetR>easedBlinkR?.045f:.29f,frame));
            float follow=1f-(float)Math.pow(.25f,frame);
            synchronized(poseLock){
                for(int k=0;k<8;k++){
                    float goal=tracking&&!neutral&&(k<4||eyes)?upper[k]:0;
                    smoothUpper[k]+=(goal-smoothUpper[k])*follow;
                }
            }
            smoothLookX+=((tracking?gazeX:0f)-smoothLookX)*follow;
            smoothLookY+=((tracking?gazeY:0f)-smoothLookY)*follow;
            easedSmileL+=((tracking?smileLeft:0f)-easedSmileL)*.40f;
            easedSmileR+=((tracking?smileRight:0f)-easedSmileR)*.40f;
            easedSlide+=((tracking?lipSlide:0f)-easedSlide)*.50f;
            Matrix.setIdentityM(root,0);
            float vertical=reverseVertical?-easedPitch:easedPitch;
            boolean still=editingRig||neutral;
            if(imported){
                // Fit the true bounding box in both axes. Preserve aspect ratio even
                // for a bust selected after a full-body character. No breathing of the root.
                float halfW=.5f*viewportW,halfH=.5f*viewportH;
                float zoom=neutral?1f:calibrationZoom;
                customScale=.90f*Math.min(viewportW/faceWidth,viewportH/faceHeight)*zoom;
                float far=Math.max(2f,customScale*(maxPZ-minPZ+faceWidth+faceHeight)*2f);
                Matrix.orthoM(ortho,0,-halfW,halfW,-halfH,halfH,-far,far);
                Matrix.setIdentityM(view,0);
                if(!neutral)Matrix.translateM(root,0,calibrationPanX*viewportW,-calibrationPanY*viewportH,0f);
                if(neutral)jawOpen=round=wide=0f;
            }else{
                Matrix.setLookAtM(view,0,0f,0f,3.7f,0f,-.13f,0f,0f,1f,0f);
                if(calibrationZoom>1f||calibrationPanX!=0f||calibrationPanY!=0f){
                    float worldHeight=3.7f*2f*.4452287f;
                    float ratio=Math.max(.1f,getWidth()/(float)Math.max(1,getHeight()));
                    Matrix.translateM(root,0,calibrationPanX*worldHeight*ratio,-calibrationPanY*worldHeight,0f);
                    Matrix.scaleM(root,0,calibrationZoom,calibrationZoom,calibrationZoom);
                }
                if(!still)Matrix.translateM(root,0,(easedX-.5f)*.34f,(.5f-easedY)*.23f,0f);
                if(useHead&&!still){
                    Matrix.rotateM(root,0,-easedRoll*.75f,0f,0f,1f);
                    Matrix.rotateM(root,0,-easedYaw*27f,0f,1f,0f);
                    Matrix.rotateM(root,0,-vertical*20f,1f,0f,0f);
                }
            }
            GLES20.glUseProgram(program);
            GLES20.glUniform1f(importedLoc,imported?1f:0f);
            boolean classicAlpha="pluthorien_alpha.glb".equals(activeAsset);
            float basisW=imported?faceWidth:classicAlpha?.90f:1.46f;
            float basisH=imported?faceHeight:1.50f;
            GLES20.glUniform4f(faceLoc,imported?centerX:0f,imported?faceMinY:-.64f,basisW,basisH);
            if(neutral)tracking=false;
            if(tracking)round=Math.max(round,unit(rounded));
            GLES20.glUniform4f(detailLoc,tracking?cheekLeft:0f,tracking?cheekRight:0f,round,wide*(1f-round));
            if(cal!=null){
                cal.fillEffectivePoint(0,le);cal.fillEffectivePoint(1,re);cal.fillEffectivePoint(2,mo);
            }else{
                le[0]=.375f;re[0]=.625f;le[1]=re[1]=.705f;mo[0]=.5f;mo[1]=.54f;
            }
            float radius=.125f;
            if(!imported){
                float[] points=landmarksFor(activeAsset);
                le[0]+=points[0]-.375f;le[1]+=points[1]-.705f;
                re[0]+=points[2]-.625f;re[1]+=points[3]-.705f;
                mo[0]+=points[4]-.50f;mo[1]+=points[5]-.54f;
                radius=points[6];
            }
            boolean valid=imported&&!neutral&&cal!=null&&cal.hasRig()&&
                ModelRig.plausible(le[0],le[1],re[0],re[1],mo[0],mo[1],aspect);
            // A bust has the mouth and both eyes in the top third. Anchor
            // the cut edge to the stage floor. Recognition, point editing and
            // all calibration previews retain their centred inverse projection.
            if(liveStage&&valid&&!still&&mo[1]>.67f&&aspect<1f){
                float margin=Math.max(0f,(viewportH-customScale*faceHeight)*.5f);
                Matrix.translateM(root,0,0f,-margin,0f);
            }
            float distance=valid?(re[0]-le[0])*faceWidth:1f;
            if(valid&&(depthOwner!=cal||depthRevision!=cal.pointRevision)){
                depthOwner=cal;depthRevision=cal.pointRevision;
                surfaceDepth=depthMap.median(mo[0],mo[1],.26f*distance/faceWidth,
                        .14f*distance/faceHeight,maxPZ);
                leftEyeDepth=depthMap.median(le[0],le[1],.155f*distance/faceWidth,
                        .10f*distance/faceHeight,surfaceDepth-.115f*distance);
                rightEyeDepth=depthMap.median(re[0],re[1],.155f*distance/faceWidth,
                        .10f*distance/faceHeight,surfaceDepth-.115f*distance);
            }
            float joint=Math.max(minPZ,surfaceDepth-.85f*distance);
            float rollRad=useHead&&!still?(float)Math.toRadians(Math.max(-12f,Math.min(12f,-easedRoll*.60f))):0f;
            GLES20.glUniform1f(frontZLoc,valid?surfaceDepth:centerZ);
            GLES20.glUniform4f(rigLoc,distance,joint,rollRad,valid?1f:0f);
            GLES20.glUniform4f(eyePointsLoc,le[0],le[1],re[0],re[1]);
            GLES20.glUniform2f(mouthPointLoc,mo[0],mo[1]);
            double angle=Math.toRadians(jawOpen*(classicAlpha?23f:21f));
            float pivot=((classicAlpha?-.3166667f:-.300f)+.64f)/basisH;
            GLES20.glUniform4f(jawLoc,(float)Math.sin(angle),(float)Math.cos(angle)-1f,pivot,radius);
            float gazeGain=eyes?(cal==null?1f:cal.gazeRange/55f):0f;
            GLES20.glUniform2f(gazeLoc,gazeGain*smoothLookX,gazeGain*smoothLookY);
            GLES20.glUniform2f(eyeDepthLoc,leftEyeDepth,rightEyeDepth);
            float nx=.195f*(le[0]+re[0])+.61f*mo[0],ny=.195f*(le[1]+re[1])+.61f*mo[1];
            if(valid&&cal.hasNose()){nx=cal.noseX;ny=cal.noseY;}
            GLES20.glUniform2f(nosePointLoc,nx,ny);
            if(neutral||(editingRig&&!eyesEnabled))GLES20.glUniform4f(noseLoc,0,0,0,0);
            else GLES20.glUniform4fv(noseLoc,1,smoothUpper,0);
            if(eyes)GLES20.glUniform4fv(lidsLoc,1,smoothUpper,4);
            else GLES20.glUniform4f(lidsLoc,0,0,0,0);

            // Fade angular movement in the jaw-to-neck band, keep the torso still.
            boolean moving=valid&&useHead&&!still;
            GLES20.glUniform2f(headMotionLoc,moving?-easedYaw*.275f:0f,moving?-vertical*.20f:0f);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            int boundTexture=-1;
            GLES20.glUniform1i(texLoc,0);
            for(Mesh mesh:meshes){
                boolean classic=!imported&&"pluthorien_alpha.glb".equals(activeAsset);
                // Tous les volumes d'origine sont préservés dans le mode fidèle.
                if(!imported&&!classic&&naturalModel&&!mesh.textured&&!mesh.jaw&&!mesh.volume)continue;
                Matrix.setIdentityM(local,0);
                // Le GLB historique encode les positions de la mâchoire
                // relativement à sa charnière. Le shader applique la rotation.
                if(classic&&mesh.jaw)Matrix.translateM(local,0,0f,-.3166667f,0f);
                if(imported){
                    // Centre la géométrie réelle du GLB, sans l'étirer ou l'aplatir.
                    Matrix.translateM(local,0,-centerX*customScale,-centerY*customScale,-centerZ*customScale);
                    Matrix.scaleM(local,0,customScale,customScale,customScale);
                }
                Matrix.multiplyMM(tmp,0,root,0,local,0);
                Matrix.multiplyMM(vm,0,view,0,tmp,0);
                Matrix.multiplyMM(mvp,0,imported?ortho:projection,0,vm,0);
                GLES20.glUniformMatrix4fv(mvpLoc,1,false,mvp,0);
                GLES20.glUniform4fv(baseLoc,1,mesh.color,0);
                if(boundTexture!=mesh.texture){
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,mesh.texture);
                    boundTexture=mesh.texture;
                }
                GLES20.glUniform1f(cutoffLoc,mesh.cutoff);
                GLES20.glUniform1f(useTexLoc,mesh.textured?1f:0f);
                if(mesh.colors!=null){
                    mesh.colors.position(0);
                    GLES20.glEnableVertexAttribArray(tintLoc);
                    GLES20.glVertexAttribPointer(tintLoc,4,GLES20.GL_FLOAT,false,0,mesh.colors);
                }else{
                    GLES20.glDisableVertexAttribArray(tintLoc);
                    GLES20.glVertexAttrib4f(tintLoc,1f,1f,1f,1f);
                }
                boolean face=imported||mesh.facial;
                GLES20.glUniform1f(lipLoc,face?jawOpen:0f);
                GLES20.glUniform1f(mouthMorphWeightLoc,mesh.openMorph!=null?jawOpen:0f);
                GLES20.glUniform2f(blinkMorphWeightLoc,eyes?easedBlinkL:0f,eyes?easedBlinkR:0f);
                GLES20.glUniform4f(surfaceLoc,face?1f:0f,!imported||mesh.blinkMorph==null?1f:0f,
                    classic&&mesh.jaw?-.3166667f/basisH:0f,imported&&!nativeMouth?1f:0f);
                GLES20.glUniform2f(shapeMaskLoc,imported&&nativeRound?0f:1f,
                    imported&&nativeWide?0f:1f);
                GLES20.glUniform3f(smileLoc,easedSmileL,easedSmileR,easedSlide);
                bindMorph(mouthMorphLoc,mesh.openMorph);
                bindMorph(blinkMorphLoc,mesh.blinkMorph);
                bindMorph(roundMorphLoc,mesh.roundMorph);
                bindMorph(wideMorphLoc,mesh.wideMorph);
                mesh.positions.position(0);
                GLES20.glEnableVertexAttribArray(positionLoc);
                GLES20.glVertexAttribPointer(positionLoc,3,GLES20.GL_FLOAT,false,0,mesh.positions);
                if(mesh.uvs!=null){
                    mesh.uvs.position(0);
                    GLES20.glEnableVertexAttribArray(uvLoc);
                    GLES20.glVertexAttribPointer(uvLoc,2,GLES20.GL_FLOAT,false,0,mesh.uvs);
                } else {
                    GLES20.glDisableVertexAttribArray(uvLoc);
                    GLES20.glVertexAttrib2f(uvLoc,0f,0f);
                }
                mesh.indices.position(0);
                GLES20.glDrawElements(GLES20.GL_TRIANGLES,mesh.count,GLES20.GL_UNSIGNED_SHORT,mesh.indices);
            }
            GLES20.glDisableVertexAttribArray(tintLoc);
            GLES20.glDisableVertexAttribArray(positionLoc);
            GLES20.glDisableVertexAttribArray(uvLoc);
            GLES20.glDisableVertexAttribArray(mouthMorphLoc);
            GLES20.glDisableVertexAttribArray(blinkMorphLoc);
            GLES20.glDisableVertexAttribArray(roundMorphLoc);
            GLES20.glDisableVertexAttribArray(wideMorphLoc);
            if(neutral&&reference==null)recognise(cal,explicitRequest);
        }
        private void bindMorph(int attribute,FloatBuffer buffer){
            if(buffer==null){
                GLES20.glDisableVertexAttribArray(attribute);
                GLES20.glVertexAttrib3f(attribute,0f,0f,0f);
            }else{
                buffer.position(0);
                GLES20.glEnableVertexAttribArray(attribute);
                GLES20.glVertexAttribPointer(attribute,3,GLES20.GL_FLOAT,false,0,buffer);
            }
        }
        private String loadError(Throwable error){
            if(error instanceof OutOfMemoryError)return "GLB trop lourd pour la mémoire disponible";
            if(error instanceof IllegalArgumentException&&error.getMessage()!=null)return error.getMessage();
            return "GLB illisible. Vérifie la géométrie et les textures intégrées.";
        }
        private void readModel() throws Exception {
            loaded=false;shown=null;attempted=depthOwner=null;
            loadedRevision=modelRevision;
            knownVertices=0;nativeMouth=nativeRound=nativeWide=false;
            java.util.Arrays.fill(smoothUpper,0f);
            smoothLookX=smoothLookY=0f;
            depthOwner=null;
            easedYaw=easedPitch=easedRoll=easedBlinkL=easedBlinkR=easedSlide=easedSmileL=easedSmileR=0f;
            reference=null;
            meshes.clear();
            textures.clear(false);
            File custom=activeCustomFile;
            boolean imported=custom!=null;
            centerX=centerY=centerZ=0f;customScale=1f;faceMinY=0f;faceWidth=faceHeight=1f;
            ByteBuffer source;
            if(imported){
                // Le fichier privé reste lisible par pages, sans copie complète sur le tas Java.
                try(FileInputStream in=new FileInputStream(custom)){
                    long size=in.getChannel().size();
                    if(size<36||size>65L*1024*1024)throw GlbData.invalid("taille du fichier");
                    source=in.getChannel().map(java.nio.channels.FileChannel.MapMode.READ_ONLY,0,size);
                }
            }else try(InputStream in=context.getAssets().open(activeAsset)){
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                byte[] block=new byte[32768];int n;
                while((n=in.read(block))>=0){
                    out.write(block,0,n);
                    if(out.size()>65L*1024*1024)throw GlbData.invalid("taille de la ressource");
                }
                source=ByteBuffer.wrap(out.toByteArray());
            }
            GlbData data=new GlbData(source);
            GlbScene scene=new GlbScene(data.json);
            // Old procedural exports contain discontinuous lip deltas and eyebrow
            // deltas labelled as blink. Keep their smooth funnel and the source GLB.
            boolean legacyFace=imported && "CHK Alien Live user GLB mobile animation v1".equals(
                    data.json.getJSONObject("asset").optString("generator",""));
            JSONArray nodes=data.json.getJSONArray("nodes");
            JSONArray originalMeshes=data.json.getJSONArray("meshes");
            if(imported)resetCustomBounds();
            int vertexBudget=1200000,indexBudget=6000000,primitiveBudget=1024;
            int expandedVertices=0;
            List<Mesh> transparent=new ArrayList<>();
            for(int i:scene.visible){
                JSONObject node=nodes.getJSONObject(i);
                JSONObject glbMesh=originalMeshes.getJSONObject(node.getInt("mesh"));
                String name=node.optString("name","");
                boolean jaw=name.startsWith("Jaw_");
                boolean volume=name.startsWith("Sculpt_");
                JSONArray primitives=glbMesh.getJSONArray("primitives");
                for(int j=0;j<primitives.length();j++){
                    JSONObject primitive=primitives.getJSONObject(j);
                    int mode=primitive.optInt("mode",4);
                    if(mode<4||mode>6)continue;
                    JSONObject attrs=primitive.getJSONObject("attributes");
                    int id=attrs.getInt("POSITION"),vertexCount=data.count(id);
                    if(vertexCount<3||(vertexBudget-=vertexCount)<0||--primitiveBudget<0)
                        throw GlbData.invalid("trop de surfaces ou de sommets");
                    float[] positions=data.read(id,3,vertexCount);
                    int[] indices=data.triangles(primitive,vertexCount);
                    if((indexBudget-=indices.length)<0)throw GlbData.invalid("trop de triangles");
                    GlbMaterial mat=new GlbMaterial(data.json,primitive);
                    float[] uv=mat.uv(data,attrs,vertexCount);
                    float[] colors=GlbMaterial.colors(data,attrs,vertexCount);
                    int texture=textures.bind(data,mat.texture);
                    boolean facial=texture!=0&&(jaw||name.startsWith("Head_")||name.startsWith("HeadFront"));
                    float[] lipDelta=null,blinkDelta=null,roundDelta=null,wideDelta=null;
                    if(imported||name.startsWith("Head_")){
                        if(!legacyFace)lipDelta=GlbFaceTargets.read(glbMesh,primitive,true,data.bin,0,data.views,data.accessors,vertexCount);
                        if(!legacyFace)blinkDelta=GlbFaceTargets.read(glbMesh,primitive,false,data.bin,0,data.views,data.accessors,vertexCount);
                        roundDelta=GlbFaceTargets.read(glbMesh,primitive,GlbFaceTargets.Shape.ROUND,
                            data.bin,0,data.views,data.accessors,vertexCount);
                        wideDelta=GlbFaceTargets.read(glbMesh,primitive,GlbFaceTargets.Shape.WIDE,
                            data.bin,0,data.views,data.accessors,vertexCount);
                    }
                    knownVertices+=vertexCount;
                    nativeMouth|=lipDelta!=null;
                    if(blinkDelta!=null&&!hasMovement(blinkDelta))blinkDelta=null;
                    nativeRound|=roundDelta!=null;nativeWide|=wideDelta!=null;
                    // Les modèles intégrés utilisent déjà leurs pivots historiques dans le shader.
                    if(imported)scene.apply(data,i,attrs,positions,lipDelta,blinkDelta,roundDelta,wideDelta);
                    boolean defer=imported&&mat.blend;
                    for(GlbMeshChunker.Chunk chunk:GlbMeshChunker.split(positions,uv,indices,lipDelta,
                            blinkDelta,roundDelta!=null||wideDelta!=null||colors!=null)){
                        if((expandedVertices+=chunk.points.length/3)>1800000)
                            throw GlbData.invalid("trop de sommets après découpe");
                        // Les sommets non référencés ne doivent pas affecter le cadrage.
                        if(imported)updateCustomBounds(chunk.points);
                        (defer?transparent:meshes).add(new Mesh(chunk.points,chunk.uv,chunk.indices,mat.factor,
                            jaw,texture,volume,facial,chunk.lip,chunk.blink,chunk.remap(roundDelta),
                            chunk.remap(wideDelta),chunk.remap(colors,4),imported?mat.cutoff:.001f,defer));
                    }
                }
            }
            meshes.addAll(transparent);
            if(meshes.isEmpty())throw GlbData.invalid("aucune surface triangulaire");
            if(imported)finishCustomBounds();
            shown=custom;
        }
        private float minPX,maxPX,minPY,maxPY,minPZ,maxPZ;
        private boolean hasMovement(float[] deltas){
            for(float value:deltas)if(Math.abs(value)>1e-8f)return true;
            return false;
        }
        private void resetCustomBounds(){
            minPX=minPY=minPZ=Float.POSITIVE_INFINITY;
            maxPX=maxPY=maxPZ=Float.NEGATIVE_INFINITY;
        }
        private void updateCustomBounds(float[] p){
            for(int i=0;i<p.length;i+=3){
                minPX=Math.min(minPX,p[i]);maxPX=Math.max(maxPX,p[i]);
                minPY=Math.min(minPY,p[i+1]);maxPY=Math.max(maxPY,p[i+1]);
                minPZ=Math.min(minPZ,p[i+2]);maxPZ=Math.max(maxPZ,p[i+2]);
            }
        }
        private void finishCustomBounds(){
            centerX=(minPX+maxPX)*.5f;
            centerY=(minPY+maxPY)*.5f;
            centerZ=(minPZ+maxPZ)*.5f;
            faceMinY=minPY;
            faceWidth=Math.max(.001f,maxPX-minPX);
            faceHeight=Math.max(.001f,maxPY-minPY);
            aspect=faceWidth/faceHeight;
            reference=ModelRig.reference(knownVertices,faceWidth,faceHeight,maxPZ-minPZ);
            depthMap.clear();
            for(Mesh mesh:meshes){
                FloatBuffer xyz=mesh.positions;
                for(int i=0;i<xyz.limit();i+=3){
                    depthMap.add((xyz.get(i)-minPX)/faceWidth,(xyz.get(i+1)-minPY)/faceHeight,xyz.get(i+2));
                }
            }
        }
        private void submitRig(FaceCalibration cal,float[] points,boolean explicit){
            final int revision=cal.pointRevision,model=loadedRevision,request=scannedRequest;
            post(()->deliver(cal,points,explicit,revision,model,request));
        }
        private void deliver(FaceCalibration cal,float[] points,boolean explicit,int revision,int model,int request){
            if(!framesActive||model!=modelRevision||cal!=faceCalibration||request!=rigRequest
                    ||revision!=cal.pointRevision||!isShowingCustom(shown))return;
            if(points!=null&&(explicit||!cal.hasRig())){
                cal.detected(points);
                if(!explicit)cal.saveAutoPoints(context);
                requestRender();
            }
            reportRig();
        }
        private void recognise(FaceCalibration cal,boolean explicit){
            final int revision=cal.pointRevision,model=loadedRevision,request=scannedRequest;
            final int w=viewportW,h=viewportH;
            final float ratio=aspect;
            Bitmap image=null;
            try{
                if((long)w*h<=5000000L)image=ModelSnapshot.read(w,h);
            }catch(RuntimeException|OutOfMemoryError unavailable){
                Log.w("CHK-GLB","Repères manuels disponibles");
            }
            if(image==null){
                post(()->deliver(cal,null,explicit,revision,model,request));
                return;
            }
            final int width=image.getWidth(),height=image.getHeight();
            ModelLandmarkDetector.detect(context,image,points->deliver(cal,ModelRig.normalise(points,width,height,ratio),
                    explicit,revision,model,request));
        }
        private int compile(int shaderType,String source){
            int shader=GLES20.glCreateShader(shaderType);
            GLES20.glShaderSource(shader,source);GLES20.glCompileShader(shader);
            int[] ok=new int[1];GLES20.glGetShaderiv(shader,GLES20.GL_COMPILE_STATUS,ok,0);
            if(ok[0]==0)throw new IllegalStateException(GLES20.glGetShaderInfoLog(shader));
            return shader;
        }
        private int link(String vs,String fs){
            int vert=compile(GLES20.GL_VERTEX_SHADER,vs),frag=compile(GLES20.GL_FRAGMENT_SHADER,fs);
            int p=GLES20.glCreateProgram();GLES20.glAttachShader(p,vert);GLES20.glAttachShader(p,frag);GLES20.glLinkProgram(p);
            int[] ok=new int[1];GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,ok,0);
            if(ok[0]==0)throw new IllegalStateException(GLES20.glGetProgramInfoLog(p));
            GLES20.glDeleteShader(vert);GLES20.glDeleteShader(frag);return p;
        }
    }
    private static final class Mesh {
        final FloatBuffer positions,uvs;
        final ShortBuffer indices;
        final float[] color;
        final boolean jaw,textured,volume,facial,blend;
        final FloatBuffer colors;
        final int texture;
        final float cutoff;
        final FloatBuffer openMorph,blinkMorph,roundMorph,wideMorph;
        final int count;
        Mesh(float[] pos,float[] uv,short[] index,float[] rgba,boolean jaw,int texture,
             boolean volume,boolean facial,float[] lipDelta,float[] blinkDelta,float[] round,float[] wide,
             float[] colors,float cutoff,boolean blend){
            positions=ByteBuffer.allocateDirect(pos.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();positions.put(pos);positions.position(0);
            if(uv!=null){uvs=ByteBuffer.allocateDirect(uv.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();uvs.put(uv);uvs.position(0);}else uvs=null;
            indices=ByteBuffer.allocateDirect(index.length*2).order(ByteOrder.nativeOrder()).asShortBuffer();indices.put(index);indices.position(0);
            count=index.length;color=rgba;this.jaw=jaw;this.textured=texture!=0;this.volume=volume;
            this.texture=texture;this.colors=makeBuffer(colors);this.cutoff=cutoff;this.blend=blend;
            this.facial=facial;
            roundMorph=makeBuffer(round);
            wideMorph=makeBuffer(wide);
            openMorph=makeBuffer(lipDelta);
            blinkMorph=makeBuffer(blinkDelta);
        }
    }
    private static FloatBuffer makeBuffer(float[] src){
        if(src==null)return null;
        FloatBuffer b=ByteBuffer.allocateDirect(src.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(src);b.position(0);return b;
    }
}