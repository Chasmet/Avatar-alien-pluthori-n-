package fr.chk.alienlive;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;

/** Réglages faciaux indépendants pour chaque GLB, conservés lors des MAJ APK.
 * Toutes les coordonnées sont normalisées de 0 à 1 sur la silhouette avant.
 */
public final class FaceCalibration {
    public static final int AUTO=0, MANUAL=1, HYBRID=2;
    public int mode=HYBRID;
    public int mouthSensitivity=75,mouthMax=65,eyeSensitivity=80,gazeRange=55,smoothing=70,headRange=65;
    public boolean independentEyes=true,reverseVertical=false;
    public float neutralMouth=0f,openMouthReference=1f;
    // Les positions sont normalisées X gauche->droite et Y bas->haut.
    public float leftX=.375f,leftY=.705f,rightX=.625f,rightY=.705f,mouthX=.50f,mouthY=.54f;
    // Repère facultatif. Les anciens GLB restent animés avec les trois points
    // historiques. Déplacer le nez ne doit jamais recréer la calibration orale.
    float noseX,noseY;
    private boolean nosePinned;
    public int noseRange=65, browRange=65;
    boolean hasNose(){
        return nosePinned && noseX>leftX && noseX<rightX &&
            noseY>mouthY && noseY<Math.min(leftY,rightY);
    }
    boolean invalidNose(){return nosePinned&&!hasNose();}
    void resetNose(){nosePinned=false;pointRevision++;}
    float nose(float value){return Math.max(-1f,Math.min(1f,value*noseRange/65f));}
    float brow(float value){return Math.max(-1f,Math.min(1f,value*browRange/65f));}
    private final String key;
    public volatile boolean autoRig;
    private volatile boolean manualRig;
    volatile int pointRevision;
    public boolean hasRig(){return autoRig || manualRig;}
    boolean isForModel(String id){return key.equals("face_cal_v1_import_"+id);}
    boolean manualPoints(){return manualRig;}
    void detected(float[] values){
        leftX=values[0];leftY=values[1];rightX=values[2];rightY=values[3];
        mouthX=values[4];mouthY=values[5];
        manualRig=false;autoRig=true;nosePinned=false;pointRevision++;
    }
    private void writePoints(JSONObject j)throws Exception{
        j.put("nosePinned",nosePinned).put("noseX",noseX).put("noseY",noseY);
        j.put("leftX",leftX).put("leftY",leftY).put("rightX",rightX).put("rightY",rightY)
            .put("mouthX",mouthX).put("mouthY",mouthY).put("autoRig",autoRig).put("manualRig",manualRig);
    }
    // A background recognition must never commit pending slider changes.
    void saveAutoPoints(Context context){
        if(!autoRig)return;
        try{
            SharedPreferences prefs=AlienData.prefs(context);
            JSONObject j=new JSONObject(prefs.getString(key,"{}"));
            if(j.optBoolean("manualRig",false))return;
            writePoints(j);
            prefs.edit().putString(key,j.toString()).apply();
        }catch(Exception ignored){}
    }
    private FaceCalibration(String key){this.key=key;}
    public static String keyFor(Context context){
        int character=AlienData.character(context);
        if(character==AlienData.CUSTOM_CHARACTER){
            GlbCollection.Model custom=GlbCollection.selected(context);
            if(custom!=null)return "import_"+custom.id;
        }
        return "preset_"+character;
    }
    public static FaceCalibration load(Context context){return loadFor(context,keyFor(context));}
    static FaceCalibration loadFor(Context context,String modelKey){
        FaceCalibration f=new FaceCalibration("face_cal_v1_"+modelKey);
        SharedPreferences prefs=AlienData.prefs(context);
        f.reverseVertical=prefs.getBoolean("reverseVertical",false);
        f.mouthSensitivity=prefs.getInt("mouthSensitivity",75);
        try{
            JSONObject j=new JSONObject(prefs.getString(f.key,"{}"));
            f.mode=limit(j.optInt("mode",HYBRID),0,2);
            f.mouthSensitivity=limit(j.optInt("mouthSensitivity",f.mouthSensitivity),0,100);
            f.mouthMax=limit(j.optInt("mouthMax",65),0,100);
            f.eyeSensitivity=limit(j.optInt("eyeSensitivity",80),0,100);
            f.gazeRange=limit(j.optInt("gazeRange",55),0,100);
            f.noseRange=limit(j.optInt("noseRange",65),0,100);
            f.browRange=limit(j.optInt("browRange",65),0,100);
            f.noseX=clamp((float)j.optDouble("noseX",.5));
            f.noseY=clamp((float)j.optDouble("noseY",.6));
            f.nosePinned=j.optBoolean("nosePinned",false);
            f.smoothing=limit(j.optInt("smoothing",70),0,100);
            f.headRange=limit(j.optInt("headRange",65),0,100);
            f.independentEyes=j.optBoolean("independentEyes",true);
            f.reverseVertical=j.optBoolean("reverseVertical",f.reverseVertical);
            f.leftX=clamp((float)j.optDouble("leftX",.375));
            f.leftY=clamp((float)j.optDouble("leftY",.705));
            f.rightX=clamp((float)j.optDouble("rightX",.625));
            f.rightY=clamp((float)j.optDouble("rightY",.705));
            f.mouthX=clamp((float)j.optDouble("mouthX",.50));
            f.neutralMouth=clamp((float)j.optDouble("neutralMouth",0));
            f.openMouthReference=clamp((float)j.optDouble("openMouthReference",1));
            f.mouthY=clamp((float)j.optDouble("mouthY",.54));
            f.autoRig=j.optBoolean("autoRig",false);
            boolean moved=f.leftX!=.375f||f.leftY!=.705f||f.rightX!=.625f||f.rightY!=.705f||
                f.mouthX!=.5f||f.mouthY!=.54f;
            f.manualRig=j.optBoolean("manualRig",!f.autoRig&&moved&&f.mode!=AUTO);
        }catch(Exception ignored){}
        return f;
    }
    public void save(Context context){
        try{
            JSONObject j=new JSONObject();
            j.put("mode",mode).put("mouthSensitivity",mouthSensitivity).put("mouthMax",mouthMax)
                .put("eyeSensitivity",eyeSensitivity).put("gazeRange",gazeRange)
                .put("noseRange",noseRange).put("browRange",browRange)
                .put("smoothing",smoothing).put("headRange",headRange)
                .put("independentEyes",independentEyes).put("reverseVertical",reverseVertical)
                .put("leftX",leftX).put("leftY",leftY)
                .put("rightX",rightX).put("rightY",rightY)
                .put("mouthX",mouthX).put("mouthY",mouthY)
                .put("neutralMouth",neutralMouth).put("openMouthReference",openMouthReference);
            writePoints(j);
            AlienData.prefs(context).edit().putString(key,j.toString()).apply();
        }catch(Exception e){throw new IllegalStateException("Impossible de sauvegarder la calibration",e);}
    }
    public static FaceCalibration reset(Context c){
        AlienData.prefs(c).edit().remove("face_cal_v1_"+keyFor(c)).apply();
        return load(c);
    }
    public float mouth(float detected){
        float openRange=Math.max(.10f,openMouthReference-neutralMouth);
        float level=Math.max(0f,detected-neutralMouth)/openRange;
        // Réserver la fin de course pour les voyelles fortes. Une sensibilité
        // élevée accentue les petites ouvertures sans saturer avant la référence.
        float gain=.35f+mouthSensitivity/80f;
        if(gain<=1f)return amplitude(level);
        float x=clamp(level);
        return (x+(gain-1f)*x*(1f-x))*mouthMax/100f;
    }
    // Une mesure caméra de bouche au repos ne doit jamais écraser une voyelle du micro.
    public float audioMouth(float detected){return amplitude(detected);}
    private float amplitude(float normalized){
        return clamp(normalized*(.35f+mouthSensitivity/80f))*mouthMax/100f;
    }
    public float blink(float closure){
        return clamp(closure*eyeSensitivity/80f);
    }
    public float head(float angle){
        return Math.max(-1f,Math.min(1f,angle*(headRange/65f)));
    }
    public float gaze(float value){return value*gazeRange/55f;}
    public float smoothingFactor(){
        // Plus de fluidité = interpolation lente, jamais figée.
        return Math.max(.07f,Math.min(.65f,.65f-smoothing*.0054f));
    }
    public float[] point(int which){
        if(which==0)return new float[]{leftX,leftY};
        if(which==1)return new float[]{rightX,rightY};
        if(which==3)return nosePinned?new float[]{noseX,noseY}:new float[]{
            .195f*(leftX+rightX)+.61f*mouthX,.195f*(leftY+rightY)+.61f*mouthY};
        return new float[]{mouthX,mouthY};
    }
    public float[] effectivePoint(int which){
        float[] result=new float[2];
        fillEffectivePoint(which,result);
        return result;
    }
    public void fillEffectivePoint(int which,float[] result){
        if(which==3){
            float[] n=point(3);
            result[0]=n[0];result[1]=n[1];return;
        }
        float cx=which==0?leftX:which==1?rightX:mouthX;
        float cy=which==0?leftY:which==1?rightY:mouthY;
        float dx=which==0?.375f:which==1?.625f:.50f;
        float dy=which==2?.54f:.705f;
        float weight=key.startsWith("face_cal_v1_import_")&&hasRig()?1f:mode==AUTO?0f:mode==MANUAL?1f:.8f;
        result[0]=dx+(cx-dx)*weight;result[1]=dy+(cy-dy)*weight;
    }
    public void setPoint(int which,float x,float y){
        x=clamp(x);y=clamp(y);
        if(which==3){
            if(!hasRig())return;
            nosePinned=true;noseX=x;noseY=y;pointRevision++;
            return;
        }
        if(key.startsWith("face_cal_v1_import_")){
            autoRig=false;manualRig=true;mode=MANUAL;pointRevision++;
        }
        if(which==0){leftX=x;leftY=y;}
        else if(which==1){rightX=x;rightY=y;}
        else {mouthX=x;mouthY=y;}
    }
    public static int limit(int value,int min,int max){return Math.max(min,Math.min(max,value));}
    public static float clamp(float value){return Math.max(0f,Math.min(1f,value));}
}
