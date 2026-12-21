package fr.chk.alienlive;

import android.content.Context;
import android.media.Image;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult;
import com.google.mediapipe.tasks.components.containers.Category;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import java.util.List;

/** One video-mode graph per camera session. Synchronous inference on the
 * camera worker provides backpressure and guarantees buffer lifetimes. */
final class MediaPipeTracker implements AutoCloseable {
    private final FaceLandmarker landmarker;
    private final UprightCameraFrame rgb = new UprightCameraFrame();

    MediaPipeTracker(Context context) {
        FaceLandmarker.FaceLandmarkerOptions options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
            .setRunningMode(RunningMode.VIDEO).setNumFaces(1)
            .setMinFaceDetectionConfidence(.40f).setMinFacePresenceConfidence(.46f)
            .setMinTrackingConfidence(.45f)
            .setOutputFaceBlendshapes(true).setOutputFacialTransformationMatrixes(true).build();
        landmarker = FaceLandmarker.createFromOptions(context, options);
    }

    Frame detect(Image image, int rotation, long timestamp) {
        return detect(image,rotation,timestamp,false);
    }

    Frame detect(Image image,int rotation,long timestamp,boolean centered) {
        try (MPImage input=rgb.convert(image,rotation,centered)) {
            Frame frame=detect(input,timestamp);
            if(frame!=null && centered){
                // Restore coordinates to the whole preview after the centre crop.
                frame.x=.5f+(frame.x-.5f)*rgb.fractionX;
                frame.y=.5f+(frame.y-.5f)*rgb.fractionY;
                frame.span*=rgb.fractionX;
            }
            return frame;
        }
    }

    Frame detect(MPImage input, long timestamp) {
        FaceLandmarkerResult result = landmarker.detectForVideo(input,timestamp);
        if (result.faceLandmarks().isEmpty()) return null;
        List<NormalizedLandmark> points = result.faceLandmarks().get(0);
        if(points.size()<468)return null;
        if (!result.faceBlendshapes().isPresent() || !result.facialTransformationMatrixes().isPresent())
            throw new IllegalStateException("Résultat du modèle facial incomplet");
        Frame f = new Frame();
        // Forehead, chin and temples yield a stable head centre independent of mouth movement.
        f.x = 1f - (points.get(234).x()+points.get(454).x())*.5f;
        f.y = (points.get(10).y()+points.get(152).y())*.5f;
        float[] m = result.facialTransformationMatrixes().get().get(0);
        // Column-major, OpenGL space (Y up, +Z towards viewer).
        f.yaw = degrees(Math.atan2(m[8],m[10]));
        f.pitch = degrees(Math.atan2(m[9],Math.hypot(m[8],m[10])));
        f.roll = -degrees(Math.atan2(m[1],m[0]));
        float close = 0f, squintL = 0f, squintR = 0f;
        float inner=0f,outerL=0f,outerR=0f,downL=0f,downR=0f;
        FaceSignals.Frame upper=f.upper;
        for (Category c : result.faceBlendshapes().get().get(0)) {
            float score = c.score();
            switch (c.categoryName()) {
                case "jawOpen" -> f.mouth = score;
                case "mouthClose" -> close = score;
                case "mouthPucker", "mouthFunnel" -> f.rounded = Math.max(f.rounded,score);
                case "mouthStretchLeft", "mouthStretchRight" -> f.wide += score*.5f;
                case "mouthSmileLeft" -> f.smileLeft = score;
                case "mouthSmileRight" -> f.smileRight = score;
                case "mouthLeft" -> f.slide += score;
                case "mouthRight" -> f.slide -= score;
                case "browInnerUp" -> inner=score;
                case "browOuterUpLeft" -> outerL=score;
                case "browOuterUpRight" -> outerR=score;
                case "browDownLeft" -> downL=score;
                case "browDownRight" -> downR=score;
                case "eyeWideLeft" -> upper.wideL=score;
                case "eyeWideRight" -> upper.wideR=score;
                case "noseSneerLeft" -> upper.sneerL=score;
                case "noseSneerRight" -> upper.sneerR=score;
                case "eyeBlinkLeft" -> f.blinkLeft = score;
                case "eyeBlinkRight" -> f.blinkRight = score;
                case "cheekSquintLeft" -> squintL = score;
                case "cheekSquintRight" -> squintR = score;
                case "eyeLookInLeft", "eyeLookOutRight" -> f.gazeX -= score*.5f;
                case "eyeLookOutLeft", "eyeLookInRight" -> f.gazeX += score*.5f;
                case "eyeLookUpLeft", "eyeLookUpRight" -> f.gazeY += score*.5f;
                case "eyeLookDownLeft", "eyeLookDownRight" -> f.gazeY -= score*.5f;
                default -> { }
            }
        }
        // Inner lip separation keeps a clenched jaw with parted lips expressive
        // and prevents the avatar talking through sealed lips.
        int w=input.getWidth(), h=input.getHeight();
        float dx=(points.get(291).x()-points.get(61).x())*w;
        float dy=(points.get(291).y()-points.get(61).y())*h;
        float length=Math.max(1f,(float)Math.hypot(dx,dy));
        float nx=-dy/length, ny=dx/length;
        float gap=.5f*lipGap(points,13,14,w,h,nx,ny)
            +.25f*(lipGap(points,82,87,w,h,nx,ny)+lipGap(points,312,317,w,h,nx,ny));
        float span = separation(points.get(33),points.get(263),input.getWidth(),input.getHeight());
        // The landmark near each temple is a better scale for subject
        // continuity than the expression-dependent mouth width.
        f.span=separation(points.get(234),points.get(454),w,h)/w;
        if(!(span>=11f && length>=4f && f.span>0f))return null;
        f.mouth=FaceContinuity.jaw(gap/span,f.mouth,close);
        // Anatomical left/right in the unmirrored sensor image.
        float gapL=eyeRatio(points,362,263,385,380,386,374,w,h);
        float gapR=eyeRatio(points,33,133,160,144,159,145,w,h);
        f.blinkLeft=FaceSignals.blink(FaceContinuity.blink(f.blinkLeft,gapL),gapL,f.yaw);
        f.blinkRight=FaceSignals.blink(FaceContinuity.blink(f.blinkRight,gapR),gapR,f.yaw);
        upper.browL=FaceSignals.brow(inner,outerL,downL);
        upper.browR=FaceSignals.brow(inner,outerR,downR);
        upper.wideL=FaceSignals.widened(upper.wideL,gapL,f.blinkLeft);
        upper.wideR=FaceSignals.widened(upper.wideR,gapR,f.blinkRight);
        if(points.size()>=478){
            iris(upper,points,33,133,468,w,h,f.blinkRight);
            iris(upper,points,362,263,473,w,h,f.blinkLeft);
        }
        upper.gaze(f.gazeX,f.gazeY,f.blinkLeft,f.blinkRight);
        f.gazeX=upper.gazeX;
        f.gazeY=upper.gazeY;
        // Les coins restent stables quand les paupières se ferment. Convertir
        // la profondeur normalisée à l'échelle de la largeur de l'image.
        NormalizedLandmark a=points.get(33),b=points.get(133),c=points.get(362),d=points.get(263);
        NormalizedLandmark tip=points.get(1),left=points.get(327),right=points.get(98);
        upper.nose3D((a.x()+b.x())*w*.5f,(a.y()+b.y())*h*.5f,(a.z()+b.z())*w*.5f,
            (c.x()+d.x())*w*.5f,(c.y()+d.y())*h*.5f,(c.z()+d.z())*w*.5f,
            tip.x()*w,tip.y()*h,tip.z()*w,
            left.x()*w,left.y()*h,left.z()*w,right.x()*w,right.y()*h,right.z()*w,
            m[8],-m[9],-m[10]);
        f.cheekLeft = Math.max(squintL,f.smileLeft*.55f);
        f.cheekRight = Math.max(squintR,f.smileRight*.55f);
        f.smile = Math.max(f.smileLeft,f.smileRight);
        return f;
    }
    private static void iris(FaceSignals.Frame upper,List<NormalizedLandmark> p,
                             int first,int second,int center,int w,int h,float blink){
        NormalizedLandmark a=p.get(first),b=p.get(second),i=p.get(center);
        upper.iris(a.x()*w,a.y()*h,b.x()*w,b.y()*h,i.x()*w,i.y()*h,blink);
    }
    private static float lipGap(List<NormalizedLandmark> points,int top,int bottom,int w,int h,float nx,float ny){
        NormalizedLandmark a=points.get(top), b=points.get(bottom);
        return (b.x()-a.x())*w*nx+(b.y()-a.y())*h*ny;
    }
    private static float eyeRatio(List<NormalizedLandmark> p,int a,int b,
                                  int u,int d,int u2,int d2,int w,int h){
        float dx=(p.get(b).x()-p.get(a).x())*w,dy=(p.get(b).y()-p.get(a).y())*h;
        float len=(float)Math.hypot(dx,dy);
        if(len<5f)return -1f;
        float nX=-dy/len,nY=dx/len;
        return (.5f/len)*(Math.abs(lipGap(p,u,d,w,h,nX,nY))+Math.abs(lipGap(p,u2,d2,w,h,nX,nY)));
    }
    static float projectedGap(float dx,float dy,float nx,float ny){
        return Math.abs(dx*nx+dy*ny);
    }
    private static float separation(NormalizedLandmark a, NormalizedLandmark b,int w,int h) {
        return (float)Math.hypot((a.x()-b.x())*w,(a.y()-b.y())*h);
    }
    private static float degrees(double radians){return (float)Math.toDegrees(radians);}
    static final class Frame extends FaceTracker.TrackingSample {}
    @Override public void close(){landmarker.close();}
}
