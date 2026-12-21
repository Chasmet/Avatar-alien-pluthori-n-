package fr.chk.alienlive;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/** Composition locale du décor, de ses effets et du portrait animé. */
public final class AlienStageView extends View {
    private Bitmap characterBitmap, sceneBitmap;
    private final PortraitAnimator portraitAnimator=new PortraitAnimator();
    private volatile float mouthOpen=0f, headYaw=0f, headPitch=0f, eyeLeft=0f, eyeRight=0f;
    private float cheekLeft,cheekRight,rounded,smileLeft,smileRight,lipSlide;
    public void setCheeksAndLips(float left,float right,float pucker,boolean lipContours){
        cheekLeft=left;cheekRight=right;rounded=pucker;
    }
    private float gazeX,gazeY;
    public void setGaze(float x,float y){gazeX=x;gazeY=y;}
    private float noseX,noseY,sneerL,sneerR,browL,browR,wideL,wideR;
    public void setUpperFace(float nx,float ny,float sl,float sr,float bl,float br,float wl,float wr){
        noseX=nx;noseY=ny;sneerL=sl;sneerR=sr;
        browL=bl;browR=br;wideL=wl;wideR=wr;
        if(!show3D)postInvalidateOnAnimation();
    }
    private volatile float spokenRound,spokenWide;
    public void setLipCorners(float left,float right,float slide){
        smileLeft=left;smileRight=right;lipSlide=slide;
    }
    public void clearTracking(){
        faceFound=false;
        headX=headY=.5f;headRoll=headPitch=headYaw=eyeLeft=eyeRight=mouthOpen=0f;
        setUpperFace(0,0,0,0,0,0,0,0);
        setGaze(0f,0f);setLipCorners(0f,0f,0f);setCheeksAndLips(0f,0f,0f,false);
        postInvalidateOnAnimation();
    }
    private volatile long lastFaceAt=0L;
    private boolean animateMouth=true, animateEyes=true, followHead=true;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF area=new RectF();
    private final AtmosphereRenderer atmosphere;
    private final WorldWeather weather=new WorldWeather();
    private final float[] projection=new float[4];
    private long started=SystemClock.uptimeMillis();
    private volatile float headX=.5f,headY=.5f,headRoll=0f;
    private volatile boolean faceFound=false;
    private boolean animate=true,saveBattery=true,show3D=false;
    private int selectedCharacter;
    private String selectedName;
    private int selectedScene=0, selectedMode=0,intensity=65;
    private String portraitKey,sceneKey;

    public AlienStageView(Context context,AttributeSet attrs) {
        super(context,attrs);
        setLayerType(View.LAYER_TYPE_HARDWARE,null);
        atmosphere=new AtmosphereRenderer(getResources());
        reload();
    }
    public void reload() {
        int scene=AlienData.scene(getContext());
        int character=AlienData.character(getContext());
        String newScene=key(scene,AlienData.CUSTOM_SCENE,true);
        String newPortrait=key(character,AlienData.CUSTOM_CHARACTER,false);
        if(sceneBitmap==null||!newScene.equals(sceneKey)){
            sceneBitmap=load(scene,AlienData.CUSTOM_SCENE,true,AlienData.BACKGROUNDS[scene]);
            sceneKey=newScene;
            started=SystemClock.uptimeMillis();
        }
        if(characterBitmap==null||!newPortrait.equals(portraitKey)){
            characterBitmap=load(character,AlienData.CUSTOM_CHARACTER,false,AlienData.PORTRAITS[character]);
            portraitKey=newPortrait;
        }
        selectedScene=scene;
        selectedCharacter=character;
        selectedName=character==AlienData.CUSTOM_CHARACTER&&GlbCollection.selected(getContext())!=null
            ?GlbCollection.activeName(getContext()):AlienData.NAMES[character];
        selectedMode=AlienData.prefs(getContext()).getInt("weatherMode",0);
        intensity=AlienData.prefs(getContext()).getInt("weatherIntensity",75);
        animate=AlienData.prefs(getContext()).getBoolean("animatedWeather",true);
        saveBattery=AlienData.prefs(getContext()).getBoolean("saveBattery",false);
        animateMouth=AlienData.prefs(getContext()).getBoolean("animateMouth",true);
        animateEyes=AlienData.prefs(getContext()).getBoolean("animateEyes",true);
        followHead=AlienData.prefs(getContext()).getBoolean("followHead",true);
        atmosphere.reset();
        invalidate();
    }
    private String key(int index,int custom,boolean scene){
        if(index!=custom)return String.valueOf(index);
        java.io.File file=AlienData.file(getContext(),scene);
        return index+"-"+file.lastModified()+"-"+file.length();
    }
    private Bitmap load(int index,int custom,boolean scene,int resource){
        if(index==custom){
            java.io.File file=AlienData.file(getContext(),scene);
            if(file.isFile()){
                Bitmap b=BitmapFactory.decodeFile(file.getPath());
                if(b!=null)return b;
            }
        }
        return BitmapFactory.decodeResource(getResources(),resource);
    }
    public String characterName(){return selectedName;}
    public String sceneName(){
        String name=AlienData.SCENES[selectedScene];
        if(!animate)return name+"  ·  Fixe";
        String effect=selectedScene>=AlienData.FIRST_LIVE
            ?weather.label(selectedScene,selectedMode,SystemClock.uptimeMillis()-started)
            :atmosphere.currentWeather(selectedMode,selectedScene);
        return name+"  ·  "+effect;
    }
    public void set3DMode(boolean enable){show3D=enable;postInvalidateOnAnimation();}
    public void updateHead(float x,float y,float roll) {
        headX+=(x-headX)*.34f;headY+=(y-headY)*.32f;headRoll+=(roll-headRoll)*.30f;
        lastFaceAt=SystemClock.uptimeMillis();
        faceFound=true;
        postInvalidateOnAnimation();
    }
    public void updateExpression(float yaw,float pitch,float blinkLeft,float blinkRight){
        headYaw+=(yaw-headYaw)*.35f;headPitch+=(pitch-headPitch)*.35f;
        // Un clin d’œil peut durer moins de deux mesures de caméra.
        eyeLeft+=(blinkLeft-eyeLeft)*(blinkLeft>eyeLeft?.92f:.72f);
        eyeRight+=(blinkRight-eyeRight)*(blinkRight>eyeRight?.92f:.72f);
        postInvalidateOnAnimation();
    }
    public void setMouth(float value,float round,float wide){
        if(mouthOpen==value&&spokenRound==round&&spokenWide==wide)return;
        mouthOpen=value;spokenRound=round;spokenWide=wide;
        if(!show3D)postInvalidateOnAnimation();
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w=getWidth(),h=getHeight();
        if(w<=0||h<=0)return;
        c.drawColor(Color.rgb(7,7,22));
        if(sceneBitmap!=null)drawCover(c,sceneBitmap,w,h);
        if(animate&&selectedScene<AlienData.FIRST_LIVE)atmosphere.renderBehind(c,w,h,selectedScene,selectedMode,intensity,headX,headY,saveBattery);
        if(characterBitmap!=null&&!show3D) {
            long time=SystemClock.uptimeMillis();
            boolean freshFace=faceFound&&(time-lastFaceAt)<450L;
            float breathing=(float)Math.sin(time*.00145f);
            float positionX=followHead&&freshFace?(headX-.5f):0f;
            float positionY=followHead&&freshFace?(headY-.5f):0f;
            float cx=w*.50f+positionX*w*.48f+breathing*w*.003f;
            float cy=h*.52f+positionY*h*.29f+breathing*h*.004f;
            float portraitW=w*.86f;
            float portraitH=portraitW*characterBitmap.getHeight()/characterBitmap.getWidth();
            float turn=freshFace&&followHead?Math.max(-1f,Math.min(1f,headYaw)):0f;
            float tilt=freshFace&&followHead?Math.max(-1f,Math.min(1f,headPitch)):0f;
            c.save();
            c.rotate((freshFace&&followHead?headRoll*.85f:0f)+breathing*.30f,cx,cy);
            float sizeX=1f-Math.abs(turn)*.055f;
            c.scale(sizeX,1f,cx,cy);
            paint.setAlpha(255);
            RectF portrait=area;portrait.set(cx-portraitW/2f,cy-portraitH/2f,cx+portraitW/2f,cy+portraitH/2f);
            c.translate(portrait.left,portrait.top);
            c.scale(portrait.width()/characterBitmap.getWidth(),
                    portrait.height()/characterBitmap.getHeight());
            boolean eyes=animateEyes&&freshFace;
            portraitAnimator.setUpperFace(freshFace?noseX:0f,freshFace?noseY:0f,
                freshFace?sneerL:0f,freshFace?sneerR:0f,eyes?browL:0f,eyes?browR:0f,
                eyes?wideL:0f,eyes?wideR:0f);
            portraitAnimator.draw(c,characterBitmap,selectedCharacter,
                animateMouth?mouthOpen:0f,turn,tilt,
                eyes?eyeLeft:0f,
                eyes?eyeRight:0f,
                animateMouth&&freshFace?cheekLeft:0f,animateMouth&&freshFace?cheekRight:0f,
                Math.max(animateMouth&&freshFace?rounded:0f,spokenRound),spokenWide,animateMouth&&freshFace?smileLeft:0f,
                animateMouth&&freshFace?smileRight:0f,animateMouth&&freshFace?lipSlide:0f,
                eyes?gazeX:0f,eyes?gazeY:0f,
                animateMouth||animateEyes||followHead||freshFace);
            c.restore();
        }
        if(animate&&selectedScene<AlienData.FIRST_LIVE)atmosphere.renderFront(c,w,h,selectedScene,selectedMode,intensity,saveBattery);
        if(animate && isShown() && getWindowVisibility()==VISIBLE) postInvalidateDelayed(saveBattery?50L:33L);
    }
    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        // No persistent render loop once the Activity is no longer visible.
    }
    private void drawCover(Canvas c,Bitmap b,float w,float h){
        if(selectedScene>=AlienData.FIRST_LIVE){
            long millis=SystemClock.uptimeMillis()-started;
            LiveFraming.place(w,h,b.getWidth(),b.getHeight(),selectedScene,millis,headX,headY,animate,projection);
            area.set(projection[0],projection[1],projection[2],projection[3]);
            paint.setAlpha(255);
            c.drawBitmap(b,null,area,paint);
            if(animate)weather.draw(c,w,h,selectedScene,selectedMode,intensity,saveBattery,millis,area);
            return;
        }
        boolean world=animate && AlienData.hasWorldLayer(selectedScene);
        float scale=Math.max(w/b.getWidth(),h/b.getHeight());
        if(world)scale*=1.04f; // Marge de mouvement, même en portrait 9:16.
        float sw=b.getWidth()*scale,sh=b.getHeight()*scale;
        double time=SystemClock.uptimeMillis()*.00013;
        float sway=animate ? (float)Math.sin(time)*w*.012f+(headX-.5f)*w*.018f : 0f;
        sway=Math.max((w-sw)*.5f,Math.min((sw-w)*.5f,sway));
        float rise=world ? h*((float)Math.cos(time*.67)*.005f+(headY-.5f)*.012f) : 0f;
        rise=Math.max((h-sh)*.5f,Math.min((sh-h)*.5f,rise));
        paint.setAlpha(255);
        area.set((w-sw)/2f+sway,(h-sh)/2f+rise,(w+sw)/2f+sway,(h+sh)/2f+rise);
        c.drawBitmap(b,null,area,paint);
        if(world)atmosphere.renderWorld(c,area,selectedScene,intensity,saveBattery);
    }
}
