package fr.chk.alienlive;

import android.graphics.PointF;
import java.util.List;

/** Mesures dans un repère lié aux yeux, indépendantes du roulis et de la distance caméra. */
final class ContourExpressions {
    private float ux, uy, scale, originX, originY;
    private float neutralWidth, neutralLeft, neutralRight;
    private boolean hasLeft, hasRight, eyesAligned;
    private float restBrowL,restBrowR,gapL,gapR;
    private long previous;
    boolean lipContours;
    float mouth, rounded, cheekLeft, cheekRight;
    float eyeLeft = -1f, eyeRight = -1f;

    void reset() {
        previous = 0;
        neutralWidth = mouth = rounded = cheekLeft = cheekRight = 0f;
        hasLeft = hasRight = eyesAligned = false;
        restBrowL=restBrowR=gapL=gapR=0f;
        eyeLeft = eyeRight = -1f;
    }

    void update(List<PointF> leftEye, List<PointF> rightEye, List<PointF> upper,
                List<PointF> lower, List<PointF> leftCheek, List<PointF> rightCheek,
                List<PointF> nose, Float leftProbability, Float rightProbability,
                float yaw, float pitch, float smile, long now) {
        if (previous != 0 && now - previous > 450) reset();
        float dt = previous == 0 ? 50f : Math.max(1f, Math.min(150f, now - previous));
        previous = now;
        boolean aligned = align(leftEye, rightEye);
        eyesAligned=aligned;
        gapL=gapR=0f;
        eyeLeft = openness(leftEye, leftProbability, aligned, yaw,true);
        eyeRight = openness(rightEye, rightProbability, aligned, yaw,false);
        float opening = 0f, pucker = 0f, liftL = 0f, liftR = 0f;
        boolean frontal = aligned && Math.abs(yaw) < 24f && Math.abs(pitch) < 22f;
        lipContours = false;
        if (aligned && upper.size() >= 3 && lower.size() >= 3) {
            float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
            for (PointF p : upper) {
                float x = along(p);
                min = Math.min(min, x);
                max = Math.max(max, x);
            }
            float width = max - min;
            if (width > .15f) {
                lipContours = true;
                float center = (min + max) * .5f;
                float gap = depthAtCenter(lower, center, width) - depthAtCenter(upper, center, width);
                opening = clamp((gap - .008f) / .32f);
                if (frontal) {
                    if (neutralWidth == 0f && opening < .18f && smile < .4f) neutralWidth = width;
                    float reference = neutralWidth > 0f ? neutralWidth : .76f;
                    pucker = clamp((1f - width / reference - .035f) / .30f);
                    if (opening < .12f && smile < .30f && Math.abs(width / reference - 1f) < .055f)
                        neutralWidth = reference + (width - reference) * gain(dt, 3500f);
                }
            }
        }
        // La pointe du nez fournit une origine verticale commune aux deux pommettes.
        if (frontal && !nose.isEmpty()) {
            float noseY = down(nose.get(nose.size() / 2));
            boolean resting = smile < .38f && opening < .20f && pucker < .25f;
            if (!leftCheek.isEmpty()) {
                float y = down(leftCheek.get(0)) - noseY;
                if (!hasLeft && resting) { neutralLeft = y; hasLeft = true; }
                if (hasLeft) liftL = clamp((neutralLeft - y - .012f) / .12f);
            }
            if (!rightCheek.isEmpty()) {
                float y = down(rightCheek.get(0)) - noseY;
                if (!hasRight && resting) { neutralRight = y; hasRight = true; }
                if (hasRight) liftR = clamp((neutralRight - y - .012f) / .12f);
            }
        }
        mouth += (opening - mouth) * gain(dt, opening > mouth ? 25f : 32f);
        rounded += (pucker - rounded) * gain(dt, 50f);
        cheekLeft += (liftL - cheekLeft) * gain(dt, 65f);
        cheekRight += (liftR - cheekRight) * gain(dt, 65f);
    }

    // Aucun centre d'iris fourni par ML Kit : conserver un regard centré.
    // Les contours permettent néanmoins de suivre les paupières et le nez.
    void upperFace(FaceSignals.Frame result,List<PointF> leftBrow,List<PointF> rightBrow,
                   List<PointF> bottom,float yaw,float pitch,float blinkL,float blinkR){
        if(!eyesAligned||Math.abs(yaw)>26f||Math.abs(pitch)>24f)return;
        result.wideL=FaceSignals.widened(0f,gapL,blinkL);
        result.wideR=FaceSignals.widened(0f,gapR,blinkR);
        if(!leftBrow.isEmpty()){
            float lift=-down(leftBrow.get(leftBrow.size()/2));
            if(restBrowL==0f)restBrowL=lift;
            result.browL=brow(lift-restBrowL);
        }
        if(!rightBrow.isEmpty()){
            float lift=-down(rightBrow.get(rightBrow.size()/2));
            if(restBrowR==0f)restBrowR=lift;
            result.browR=brow(lift-restBrowR);
        }
        if(bottom.size()<3||scale<22f)return;
        // NOSE_BOTTOM fournit le centre en premier, puis les deux ailes.
        PointF center=bottom.get(0),a=bottom.get(1),b=bottom.get(2);
        PointF left=along(a)>along(b)?a:b,right=left==a?b:a;
        float y=down(center);
        // Compensation de premier ordre de la saillie du nez en projection 2D.
        result.nose(-along(center)+.31f*(float)Math.tan(Math.toRadians(yaw)),
            -y-.31f*(float)Math.sin(Math.toRadians(pitch)),y-down(left),y-down(right));
    }
    private static float brow(float lift){
        return Math.copySign(clamp((Math.abs(lift)-.014f)/.10f),lift);
    }

    private boolean align(List<PointF> a, List<PointF> b) {
        if (a.size() < 4 || b.size() < 4) return false;
        float ax = 0, ay = 0, bx = 0, by = 0;
        for (PointF p : a) { ax += p.x; ay += p.y; }
        for (PointF p : b) { bx += p.x; by += p.y; }
        ax /= a.size(); ay /= a.size(); bx /= b.size(); by /= b.size();
        float dx = bx - ax, dy = by - ay;
        scale = (float)Math.hypot(dx, dy);
        if (scale < 12f) return false;
        float sign = dx < 0f ? -1f : 1f;
        ux = sign * dx / scale; uy = sign * dy / scale;
        originX = (ax + bx) * .5f; originY = (ay + by) * .5f;
        return true;
    }
    private float along(PointF p) { return ((p.x-originX)*ux + (p.y-originY)*uy)/scale; }
    private float down(PointF p) { return ((p.y-originY)*ux - (p.x-originX)*uy)/scale; }
    private float depthAtCenter(List<PointF> points, float center, float width) {
        float sum = 0f, weight = 0f, nearest = Float.MAX_VALUE, fallback = 0f;
        for (PointF p : points) {
            float dx = Math.abs(along(p) - center);
            if (dx < nearest) { nearest = dx; fallback = down(p); }
            float w = Math.max(0f, 1f - dx / (width * .34f));
            sum += w * down(p); weight += w;
        }
        return weight > 0f ? sum / weight : fallback;
    }
    private float openness(List<PointF> points, Float probability, boolean aligned, float yaw,boolean left) {
        boolean classified = probability != null && probability >= 0f;
        if (!aligned || points.size() < 4 || Math.abs(yaw) > 35f)
            return classified ? clamp(probability) : -1f;
        float l = Float.MAX_VALUE, r = -l, top = l, bottom = -l;
        for (PointF p : points) {
            float x = along(p), y = down(p);
            l = Math.min(l,x); r = Math.max(r,x); top = Math.min(top,y); bottom = Math.max(bottom,y);
        }
        float gap=(bottom-top)/Math.max(.01f,r-l);
        if(left)gapL=gap;else gapR=gap;
        float geometry = clamp((gap - .09f)/.24f);
        return classified ? geometry*.45f + clamp(probability)*.55f : geometry;
    }
    private static float gain(float dt, float tau) { return (float)-Math.expm1(-dt/tau); }
    private static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }
}
