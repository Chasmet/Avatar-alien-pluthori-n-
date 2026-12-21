package fr.chk.alienlive;

/**
 * Only numeric measurements are kept between frames. Both engines use the
 * mirrored centre, upright Camera2 coordinates and angles in degrees here.
 */
final class FaceContinuity {
    static class Sample {
        float x,y,span,roll,yaw,pitch,mouth,rounded,wide,blinkLeft,blinkRight,
            smile,smileLeft,smileRight,slide,cheekLeft,cheekRight,gazeX,gazeY;
        boolean lips=true, leftKnown=true, rightKnown=true;
    }

    private long last;
    private Sample previous;
    private boolean previousMobile;

    void reset(){previous=null;last=0L;}

    /** Lower cost favours the current subject, then the largest central face. */
    float candidate(float x,float y,float span,long now){
        if(previous==null || now-last>=360L)
            return .4f*distance(x-.5f,y-.5f)-span;
        float offset=distance(x-previous.x,y-previous.y);
        float ratio=span/Math.max(.02f,previous.span);
        // Brief occlusions must not hand the face to a passer-by.
        if(offset>Math.max(.14f,previous.span*.62f)+.00036f*(now-last)
            || ratio<.48f || ratio>2.12f)return Float.POSITIVE_INFINITY;
        return offset+.08f*Math.abs(1f-ratio);
    }

    /** Returns a new immutable-by-convention sample for dispatch to the UI. */
    Sample accept(Sample f,long now,boolean mobile){
        if(f==null || now<=last || !(f.x>=0f && f.x<=1f && f.y>=0f && f.y<=1f)
            || !(f.span>.05f && f.span<1.6f)
            || !(Math.abs(f.yaw)<82f && Math.abs(f.pitch)<72f && Math.abs(f.roll)<84f)
            || !(f.mouth>=0f && f.mouth<=1f)
            || !(candidate(f.x,f.y,f.span,now)<Float.POSITIVE_INFINITY))return null;
        Sample p=previous;
        if(p!=null && now-last<450L){
            float dt=Math.min(100f,Math.max(1f,now-last));
            boolean switchEngine=mobile!=previousMobile;
            // Keep tracker jitter below a pixel or two on a phone. Relax
            // smoothing on purposeful movement. Never snap on engine handoff.
            float tau=switchEngine?115f:48f;
            f.x=step(p.x,f.x,dt,tau,.0015f,.0016f);
            f.y=step(p.y,f.y,dt,tau,.0015f,.0016f);
            f.span=step(p.span,f.span,dt,50f,0f,.003f);
            f.yaw=step(p.yaw,f.yaw,dt,tau,.24f,.27f);
            f.pitch=step(p.pitch,f.pitch,dt,tau,.22f,.22f);
            f.roll=step(p.roll,f.roll,dt,tau,.25f,.19f);
            f.gazeX=step(p.gazeX,f.gazeX,dt,52f,.025f,.012f);
            f.gazeY=step(p.gazeY,f.gazeY,dt,52f,.025f,.012f);
            // Fast closure for consonants and blinks. The display has its
            // own interpolation, so do not feed a second long jaw envelope.
            if(f.lips && p.lips && f.mouth>.014f)
                f.mouth=step(p.mouth,f.mouth,dt,switchEngine?36f:12f,.004f,.03f);
            f.blinkLeft=blinkStep(p.blinkLeft,f.blinkLeft,dt);
            f.blinkRight=blinkStep(p.blinkRight,f.blinkRight,dt);
            f.rounded=step(p.rounded,f.rounded,dt,27f,.013f,.02f);
            f.wide=step(p.wide,f.wide,dt,27f,.013f,.02f);
            f.slide=step(p.slide,f.slide,dt,58f,.02f,.009f);
            f.smileLeft=step(p.smileLeft,f.smileLeft,dt,46f,.015f,.012f);
            f.smileRight=step(p.smileRight,f.smileRight,dt,46f,.015f,.012f);
            f.smile=Math.max(f.smileLeft,f.smileRight);
            f.cheekLeft=step(p.cheekLeft,f.cheekLeft,dt,46f,.015f,.012f);
            f.cheekRight=step(p.cheekRight,f.cheekRight,dt,46f,.015f,.012f);
        }
        last=now;
        previousMobile=mobile;
        previous=f;
        return f;
    }

    // Open eyes can report a partial blink when looking down at the phone.
    // The projected eye gap distinguishes this from a true lid closure.
    static float blink(float score,float ratio){
        float shape=unit((score-.24f)/.58f);
        if(!(ratio>=0f && ratio<.9f))return shape;
        float narrow=unit((.22f-ratio)/.145f);
        return unit(shape*(.35f+.65f*narrow)+.27f*narrow*unit((score-.20f)/.40f));
    }

    static float jaw(float normalizedGap,float jawOpen,float close){
        // A signed gap ignores inverted landmarks when lips seal. Let the
        // learned jaw score assist a small opening, never force a closed one.
        float visible=unit((normalizedGap-.006f)*5.35f);
        return Math.min(1.95f*visible,Math.max(visible,unit(jawOpen)*(1f-unit(close))));
    }

    private static float blinkStep(float from,float to,float dt){
        if(to<.02f && from<.10f)return 0f;
        return step(from,to,dt,to>.60f?10f:24f,.019f,.05f);
    }

    private static float step(float a,float b,float dt,float tau,float band,float speed){
        float diff=b-a;
        if(Math.abs(diff)<=band)return b==0f?0f:a;
        float limit=speed*dt;
        float k=(float)-Math.expm1(-dt/tau);
        return a+Math.max(-limit,Math.min(limit,k*diff));
    }
    private static float distance(float x,float y){return (float)Math.hypot(x,y);}
    private static float unit(float x){return x>0f?Math.min(x,1f):0f;}
}
