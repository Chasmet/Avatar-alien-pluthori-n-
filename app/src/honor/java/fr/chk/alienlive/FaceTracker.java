package fr.chk.alienlive;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.PointF;
import android.graphics.Rect;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.graphics.SurfaceTexture;
import android.view.TextureView;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Size;
import android.view.Surface;
import android.view.WindowManager;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceContour;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetectorOptions;
import android.os.Build;
import android.os.Looper;
import android.util.Log;
import com.google.android.gms.tasks.Tasks;
import java.util.List;


/** Suivi facial local pour le live et la calibration sur smartphone. */
public final class FaceTracker {
    public interface Listener {
        void onPose(float x,float y,float roll,float mouth);
        void onStatus(String status);
        default void onGaze(float x,float y){}
        default void onEngine(String name){}
        default void onExpression(float yaw,float pitch,float blinkLeft,float blinkRight){}
        default void onCheeksAndLips(float left,float right,float rounded,boolean lipContours){}
        default void onUpperFace(float noseX,float noseY,float sneerL,float sneerR,
                                 float browL,float browR,float wideL,float wideR){}
        default void onLipWidth(float stretch){}
        default void onFrameTime(long uptimeMs){}
        default void onLipCorners(float left,float right,float slide){}
        default void onFacialMeasurements(float leftEyeOpen,float rightEyeOpen,float mouth,float smile){}
    }
    static class TrackingSample extends FaceContinuity.Sample {
        final FaceSignals.Frame upper=new FaceSignals.Frame();
    }
    private final Context context;
    private final Listener listener;
    private final TextureView preview;
    private Surface previewSurface;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Pipeline pipeline;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private HandlerThread cameraThread;
    private Handler cameraHandler;
    private int rotation=90;
    private volatile int intervalMs=25;
    private boolean continuousFocus,autoBanding;

    private volatile int generation;

    private volatile boolean stopped=true;
    private long lastFrame;


    public FaceTracker(Context ctx,Listener callback){this(ctx,callback,null);}
    public FaceTracker(Context ctx,Listener callback,TextureView previewView) {
        context=ctx; listener=callback;preview=previewView;
    }
    // Owned by one camera handler, including initialization, inference and release.
    private final class Pipeline {
        final int id;
        final ContourExpressions contours=new ContourExpressions();
        com.google.mlkit.vision.face.FaceDetector fallback;
        MediaPipeTracker mobile;
        final FaceContinuity filter=new FaceContinuity();
        final FaceSignals expressions=new FaceSignals();
        boolean preferMobile, announced, centered, reportedMissing;
        String activeEngine="";
        long lastFound,firstMissing,probeAt,failedFallbackUntil;
        int misses;
        Pipeline(int id){
            this.id=id;
            preferMobile=Build.VERSION.SDK_INT>=24 && AlienData.prefs(context).getBoolean("mediaPipeFace",true);
        }
        void publish(Runnable update){
            ui.post(()->{if(!stopped && generation==id)update.run();});
        }
        void process(Image img,long now) throws Exception {
            if(preferMobile && now>=probeAt){
                try{
                    if(mobile==null)mobile=new MediaPipeTracker(context);
                    TrackingSample f=mobile.detect(img,rotation,now,centered);
                    if(dispatch(f,now,true)){
                        misses=0;
                        if(centered && (f.span>.46f || Math.abs(f.x-.5f)>.19f ||
                                Math.abs(f.y-.5f)>.20f))centered=false;
                        return;
                    }
                    // Search both the wide and the enlarged view. Change only
                    // after multiple misses so a single blink cannot force a crop.
                    if(++misses%2==0)centered=!centered;
                    if(misses<3 && !"ML Kit".equals(activeEngine)){
                        missing(now);
                        return;
                    }
                    // While ML Kit is tracking, probe MediaPipe periodically,
                    // rather than paying for two full detectors on every frame.
                    probeAt=now+("ML Kit".equals(activeEngine)?260L:105L);
                }catch(RuntimeException | LinkageError error){
                    Log.w("CHK-Face","MediaPipe indisponible, passage au suivi local ML Kit",error);
                    preferMobile=false;
                    if(mobile!=null){mobile.close();mobile=null;}
                }
            }
            if(now<failedFallbackUntil){missing(now);return;}
            try{
                if(!dispatch(mlKit(img,now),now,false))missing(now);
            }catch(Exception e){
                failedFallbackUntil=now+850L;
                probeAt=0L;
                throw e;
            }
        }

        TrackingSample mlKit(Image img,long now) throws Exception {
            if(fallback==null){
                FaceDetectorOptions opts=new FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                    .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
                    .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                    .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                    .setMinFaceSize(.09f).build();
                fallback=FaceDetection.getClient(opts);
            }
            List<Face> faces=Tasks.await(fallback.process(InputImage.fromMediaImage(img,rotation)));
            boolean rotate=rotation==90||rotation==270;
            float w=rotate?img.getHeight():img.getWidth(),h=rotate?img.getWidth():img.getHeight();
            Face f=null;
            float best=Float.POSITIVE_INFINITY;
            for(Face item:faces){
                Rect b=item.getBoundingBox();
                float cost=filter.candidate(1f-b.exactCenterX()/w,b.exactCenterY()/h,b.width()/w,now);
                if(cost<best){best=cost;f=item;}
            }
            if(f==null)return null;
            Rect bounds=f.getBoundingBox();
            TrackingSample frame=new TrackingSample();
            frame.x=clamp(1f-bounds.exactCenterX()/w);
            frame.y=clamp(bounds.exactCenterY()/h);
            frame.span=bounds.width()/w;
            frame.yaw=f.getHeadEulerAngleY();
            frame.pitch=f.getHeadEulerAngleX();
            frame.roll=-f.getHeadEulerAngleZ();
            Float probability=f.getSmilingProbability();
            float smile=probability==null?0f:clamp(probability);
            contours.update(points(f,FaceContour.LEFT_EYE),points(f,FaceContour.RIGHT_EYE),
                points(f,FaceContour.UPPER_LIP_BOTTOM),points(f,FaceContour.LOWER_LIP_TOP),
                points(f,FaceContour.LEFT_CHEEK),points(f,FaceContour.RIGHT_CHEEK),points(f,FaceContour.NOSE_BOTTOM),
                f.getLeftEyeOpenProbability(),f.getRightEyeOpenProbability(),frame.yaw,frame.pitch,smile,now);
            frame.blinkLeft=eyeClosed(contours.eyeLeft);
            frame.blinkRight=eyeClosed(contours.eyeRight);
            contours.upperFace(frame.upper,points(f,FaceContour.LEFT_EYEBROW_TOP),
                points(f,FaceContour.RIGHT_EYEBROW_TOP),points(f,FaceContour.NOSE_BOTTOM),
                frame.yaw,frame.pitch,frame.blinkLeft,frame.blinkRight);
            frame.leftKnown=contours.eyeLeft>=0f;
            frame.rightKnown=contours.eyeRight>=0f;
            frame.mouth=contours.mouth;
            frame.cheekLeft=contours.cheekLeft;
            frame.cheekRight=contours.cheekRight;
            frame.rounded=contours.rounded;
            frame.lips=contours.lipContours;
            frame.smileLeft=frame.smileRight=frame.smile=smile;
            return frame;
        }

        boolean dispatch(TrackingSample input,long now,boolean mobileEngine){
            // A cold model load may outlive the camera frame it was given.
            if(input==null || SystemClock.uptimeMillis()-now>350L)return false;
            FaceContinuity.Sample f=filter.accept(input,now,mobileEngine);
            if(f==null)return false;
            FaceSignals.Frame upper=input.upper;
            expressions.accept(upper,mobileEngine,now);
            String engine=mobileEngine?"MediaPipe":"ML Kit";
            boolean announce=!announced || !engine.equals(activeEngine);
            lastFound=now;
            firstMissing=0L;
            reportedMissing=false;
            activeEngine=engine;
            announced=true;
            publish(()->{
                if(announce){
                    listener.onEngine(engine);
                    listener.onStatus("Visage suivi • "+engine);
                }
                listener.onFrameTime(now);
                listener.onLipWidth(f.wide);
                listener.onExpression(clampAngle(f.yaw,36f),clampAngle(f.pitch,28f),f.blinkLeft,f.blinkRight);
                listener.onGaze(f.gazeX,f.gazeY);
                listener.onUpperFace(upper.noseX,upper.noseY,upper.sneerL,upper.sneerR,
                    upper.browL,upper.browR,upper.wideL,upper.wideR);
                listener.onPose(clamp(f.x),clamp(f.y),f.roll,f.mouth);
                listener.onCheeksAndLips(f.cheekLeft,f.cheekRight,f.rounded,f.lips);
                listener.onLipCorners(f.smileLeft,f.smileRight,f.slide);
                listener.onFacialMeasurements(f.leftKnown?1f-f.blinkLeft:-1f,
                        f.rightKnown?1f-f.blinkRight:-1f,f.mouth,f.smile);
            });
            return true;
        }

        void missing(long now){
            if(firstMissing==0)firstMissing=now;
            if(!reportedMissing && now-(announced?lastFound:firstMissing)>=450L){
                announced=false;
                reportedMissing=true;
                activeEngine="";
                contours.reset();
                filter.reset();
                expressions.reset();
                publish(()->{
                    listener.onCheeksAndLips(0f,0f,0f,false);
                    listener.onGaze(0f,0f);
                    listener.onUpperFace(0f,0f,0f,0f,0f,0f,0f,0f);
                    listener.onStatus("Visage non détecté · Place-toi au centre, face à la lumière");
                });
            }
        }
        void close(){
            if(mobile!=null)mobile.close();
            if(fallback!=null)fallback.close();
        }
    }
    public void setSaver(boolean saver) {intervalMs=saver?82:25;}
    private static boolean supports(int[] modes,int requested){
        if(modes!=null)for(int mode:modes)if(mode==requested)return true;
        return false;
    }
    @SuppressLint("MissingPermission")
    public synchronized void start(){
        if(!stopped)return;
        stopped=false;
        lastFrame=0L;
        final int activeGeneration=++generation;
        final Pipeline tracking=new Pipeline(activeGeneration);
        pipeline=tracking;
        cameraThread=new HandlerThread("chk-face-camera");
        cameraThread.start();
        cameraHandler=new Handler(cameraThread.getLooper());
        try{
            CameraManager mgr=(CameraManager)context.getSystemService(Context.CAMERA_SERVICE);
            String front=null;
            Size size=new Size(640,480);
            for(String id:mgr.getCameraIdList()){
                CameraCharacteristics ch=mgr.getCameraCharacteristics(id);
                if(ch.get(CameraCharacteristics.LENS_FACING)!=null&&
                   ch.get(CameraCharacteristics.LENS_FACING)==CameraCharacteristics.LENS_FACING_FRONT){
                    front=id;
                    continuousFocus=supports(ch.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES),
                            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                    autoBanding=supports(ch.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES),
                            CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO);
                    Integer orient=ch.get(CameraCharacteristics.SENSOR_ORIENTATION);
                    int sensor=orient==null?90:orient;
                    int d=((WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation();
                    int degree=d==Surface.ROTATION_90?90:d==Surface.ROTATION_180?180:d==Surface.ROTATION_270?270:0;
                    rotation=(sensor+degree)%360;
                    StreamConfigurationMap map=ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                    if(map!=null){
                        Size[] sizes=map.getOutputSizes(ImageFormat.YUV_420_888);
                        if(sizes!=null&&sizes.length>0){
                            long best=Long.MAX_VALUE;
                            for(Size s:sizes){
                                if(s.getWidth()<480||s.getHeight()<360)continue;
                                // 4:3 keeps the full camera area. Prefer a little
                                // more detail on small faces without decoding HD.
                                int target=intervalMs>60?640:800;
                                long score=Math.abs(s.getWidth()-target)*3L+Math.abs(s.getHeight()-target*3/4)*3L
                                    +Math.abs(3L*s.getWidth()-4L*s.getHeight());
                                if(score<best){best=score;size=s;}
                            }
                            if(best==Long.MAX_VALUE)size=sizes[0];
                        }
                    }
                    break;
                }
            }
            if(front==null){listener.onStatus("Caméra avant absente");stop();return;}
            reader=ImageReader.newInstance(size.getWidth(),size.getHeight(),ImageFormat.YUV_420_888,3);
            reader.setOnImageAvailableListener(r->{
                if(stopped || generation!=activeGeneration)return;
                try(Image img=r.acquireLatestImage()){
                    if(img==null)return;
                    long now=SystemClock.uptimeMillis();
                    if(now-lastFrame<intervalMs)return;
                    lastFrame=now;
                    tracking.process(img,now);
                }catch(Exception e){
                    Log.w("CHK-Face","Image caméra indisponible",e);
                    tracking.missing(SystemClock.uptimeMillis());
                }
            },cameraHandler);
            mgr.openCamera(front,new CameraDevice.StateCallback(){
                @Override public void onOpened(CameraDevice c){if(stopped||activeGeneration!=generation){c.close();return;}camera=c;configure(activeGeneration);}
                @Override public void onDisconnected(CameraDevice c){c.close();listener.onStatus("Caméra déconnectée");}
                @Override public void onError(CameraDevice c,int code){c.close();listener.onStatus("Erreur caméra : "+code);}
            },cameraHandler);
            listener.onStatus("Initialisation suivi facial local…");
        }catch(Exception e){listener.onStatus("Caméra indisponible : "+e.getClass().getSimpleName());stop();}
    }
    private void configure(int activeGeneration){
        if(stopped||camera==null||reader==null)return;
        try{
            java.util.List<Surface> surfaces=new java.util.ArrayList<>();
            surfaces.add(reader.getSurface());
            if(preview!=null&&preview.isAvailable()){
                SurfaceTexture tex=preview.getSurfaceTexture();
                if(tex!=null){
                    tex.setDefaultBufferSize(reader.getWidth(),reader.getHeight());
                    previewSurface=new Surface(tex);
                    surfaces.add(previewSurface);
                }
            }
            camera.createCaptureSession(surfaces,new CameraCaptureSession.StateCallback(){
                @Override public void onConfigured(CameraCaptureSession s){
                    if(stopped||activeGeneration!=generation){s.close();return;}
                    session=s;
                    try{
                        CaptureRequest.Builder b=camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        b.addTarget(reader.getSurface());
                        if(previewSurface!=null)b.addTarget(previewSurface);
                        if(continuousFocus)b.set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                        b.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_ON);
                        if(autoBanding)b.set(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE,CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_AUTO);
                        s.setRepeatingRequest(b.build(),null,cameraHandler);
                    }catch(Exception e){listener.onStatus("Démarrage caméra refusé");}
                }
                @Override public void onConfigureFailed(CameraCaptureSession s){listener.onStatus("Session caméra refusée");}
            },cameraHandler);
        }catch(Exception e){listener.onStatus("Erreur configuration caméra");}
    }
    private static float clamp(float x){return Math.max(0f,Math.min(1f,x));}
    private static float clampAngle(float angle,float magnitude){
        return Math.max(-1f,Math.min(1f,angle/magnitude));
    }
    private static float eyeClosed(Float probability){
        if(probability==null||probability<0f)return 0f;
        return clamp((.73f-probability)*1.65f);
    }
    private static List<PointF> points(Face face,int type){
        FaceContour contour=face.getContour(type);
        return contour==null?java.util.Collections.emptyList():contour.getPoints();
    }
    public synchronized void stop(){
        stopped=true;
        try{if(session!=null)session.close();}catch(Exception ignore){}
        session=null;
        try{if(camera!=null)camera.close();}catch(Exception ignore){}
        camera=null;
        ImageReader previousReader=reader;
        Pipeline previousPipeline=pipeline;
        if(cameraHandler!=null)cameraHandler.post(()->{
            try{if(previousPipeline!=null)previousPipeline.close();}
            finally{if(previousReader!=null)previousReader.close();}
        });
        pipeline=null;
        try{if(previewSurface!=null)previewSurface.release();}catch(Exception ignore){}
        previewSurface=null;
        reader=null;
        if(cameraThread!=null){cameraThread.quitSafely();cameraThread=null;cameraHandler=null;}

    }
}