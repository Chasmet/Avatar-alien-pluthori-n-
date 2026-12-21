package fr.chk.alienlive;

/**
 * Une pose commune pour les portraits et les GLB. Toutes les mesures utilisent
 * la même horloge monotone. Les valeurs d'ouverture sont déjà calibrées.
 */
final class LipMotion {
    static final int NATURAL=0, FAST=1, SOFT=2;
    static final int FACE_TIMEOUT=450;
    private static final int SLOTS=32;
    private final long[] times=new long[SLOTS];
    private final float[] openings=new float[SLOTS], rounds=new float[SLOTS], widths=new float[SLOTS];
    private int profile, delayMs, next, count;
    private long previous;
    private float jaw, funnel, stretch;
    float open, round, wide;

    void configure(int mode,int delay){
        profile=mode==FAST||mode==SOFT?mode:NATURAL;
        delayMs=Math.min(200,Math.max(0,delay));
        reset();
    }
    void reset(){
        previous=0;next=count=0;
        open=round=wide=jaw=funnel=stretch=0f;
    }
    private static float unit(float n){return n>0f?Math.min(n,1f):0f;}
    private static float smooth(float value,float target,float dt,float tau){
        float v=value+(target-value)*(float)-Math.expm1(-dt/tau);
        return v<.003f&&target==0f?0f:unit(v);
    }

    void update(long now,long faceAt,boolean contours,float face,float cameraRound,float cameraWide,
                long audioAt,float speech,float audioRound,float audioWide,float confidence){
        if(previous!=0&&(now<previous||now-previous>500))reset();
        float dt=previous==0?16f:Math.max(1f,Math.min(90f,now-previous));
        previous=now;
        long age=faceAt==0||faceAt>now?Long.MAX_VALUE:now-faceAt;
        boolean seen=age<FACE_TIMEOUT;
        // Réduire progressivement le poids d'une pose ancienne avant de la perdre.
        float fresh=seen?unit(((contours?285f:450f)-age)/(contours?140f:160f)):0f;
        float sound=audioAt>0&&now>=audioAt?unit((165f-(now-audioAt))/85f)*unit(confidence):0f;
        float voice=unit(speech)*sound;
        float camera=unit(face);
        boolean sealed=contours&&camera<.022f&&fresh>=.999f;
        // La caméra a priorité sur les consonnes fermées. Le micro précise
        // une voyelle déjà visible et prend le relais quand le visage sort du cadre.
        float mix=contours?unit(camera*6f)*sound*.32f:sound*.82f;
        float observed=contours?camera+(unit(speech)-camera)*mix:
                Math.max(camera*(1f-mix),voice);
        float wanted=sealed?0f:observed*fresh+voice*(1f-fresh);
        float detail=sealed?0f:sound*(1f-(contours?.34f:0f)*fresh);
        float r=Math.max(unit(cameraRound)*fresh,unit(audioRound)*detail);
        float w=Math.max(unit(cameraWide)*fresh,unit(audioWide)*detail);
        // Éviter les tiraillements entre contraction et étirement.
        float overlap=Math.min(r,w)*.72f;
        r-=overlap;w-=overlap;
        float speed=profile==FAST?.58f:profile==SOFT?1.65f:1f;
        jaw=smooth(jaw,wanted,dt,sealed?8f:(wanted>jaw?18f:22f)*speed);
        funnel=smooth(funnel,r,dt,24f*speed);
        stretch=smooth(stretch,w,dt,22f*speed);
        if(delayMs==0){open=jaw;round=funnel;wide=stretch;return;}
        times[next]=now;openings[next]=jaw;rounds[next]=funnel;widths[next]=stretch;
        next=(next+1)%SLOTS;count=Math.min(SLOTS,count+1);
        // Retard facultatif pour une sortie audio lente. Interpolation entre
        // deux instants réels pour rester indépendant de la cadence de rendu.
        long at=now-delayMs;
        for(int i=1;i<=count;i++){
            int a=(next+SLOTS-i)%SLOTS;
            if(times[a]>at)continue;
            int b=i==1?a:(a+1)%SLOTS;
            float t=unit((at-times[a])/(float)Math.max(1L,times[b]-times[a]));
            open=openings[a]+(openings[b]-openings[a])*t;
            round=rounds[a]+(rounds[b]-rounds[a])*t;
            wide=widths[a]+(widths[b]-widths[a])*t;
            return;
        }
        open=round=wide=0f;
    }
}
