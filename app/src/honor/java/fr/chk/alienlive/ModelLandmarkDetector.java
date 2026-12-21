package fr.chk.alienlive;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceContour;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;
import com.google.mlkit.vision.face.FaceLandmark;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Repérage ponctuel sur la projection neutre du GLB. Aucune image caméra ici.
 * Prend possession du bitmap et renvoie les positions en pixels dans ce même cadre. */
final class ModelLandmarkDetector {
    interface Result { void done(float[] points); }
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private static final ThreadPoolExecutor WORKER=new ThreadPoolExecutor(0,1,15L,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(2),r -> new Thread(r,"Pluthor-GLB-face"));
    private static final int SIZE=640;
    private ModelLandmarkDetector(){}

    static void detect(Context context,Bitmap bitmap,Result callback){
        try {
            WORKER.execute(()->{
                float[] points=null;
                try {
                    if(bitmap!=null&&!bitmap.isRecycled())points=locate(context,bitmap);
                }catch(Exception|LinkageError|OutOfMemoryError unavailable){
                    // Les repères manuels restent accessibles sans détecteur.
                }finally{
                    finish(bitmap,callback,points);
                }
            });
        }catch(java.util.concurrent.RejectedExecutionException busy){
            finish(bitmap,callback,null);
        }
    }

    private static void finish(Bitmap bitmap,Result callback,float[] points){
        if(bitmap!=null&&!bitmap.isRecycled())bitmap.recycle();
        UI.post(()->callback.done(points));
    }

    private static float[] locate(Context context,Bitmap src) throws Exception {
        RectF frame=silhouette(src);
        if(frame==null)return null;
        if(android.os.Build.VERSION.SDK_INT>=24){
            try{
                float[] points=landmarks(context,src,frame);
                if(points!=null)return points;
            }catch(RuntimeException|LinkageError unavailable){
                // The independent ML Kit detector below is available on API 23 too.
            }
        }
        FaceDetectorOptions options=new FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
            .setMinFaceSize(.09f).build();
        FaceDetector detector=FaceDetection.getClient(options);
        try {
            // Un GLB peut ne représenter qu'une tête, un buste ou un corps entier.
            // Le recadrage est centré sur la silhouette, pas sur les UV des matériaux.
            float h=frame.height(),x=frame.centerX();
            for(int i=0;i<3;i++){
                float side=i==0?Math.max(frame.width(),h)*1.12f:h*(i==1?.56f:.27f);
                float y=i==0?frame.centerY():frame.top+side*.39f;
                float[] raw=scan(detector,src,x,y,side,i!=0);
                if(raw==null||raw[1]>frame.top+h*.79f||raw[3]>frame.top+h*.79f)continue;
                // Une seconde lecture à une autre échelle évite de confondre
                // des ornements du vêtement ou des motifs de cheveux avec les yeux.
                float eyes=raw[2]-raw[0];
                float[] fine=scan(detector,src,(raw[0]+raw[2])*.5f,
                    (raw[1]+raw[3]+raw[5]*2f)*.25f,eyes*3.65f,i==0);
                if(fine!=null&&agree(raw,fine))return fine;
            }
            return null;
        }finally{detector.close();}
    }

    /** A separate image graph keeps a still GLB out of the user's live tracking history. */
    private static float[] landmarks(Context context,Bitmap src,RectF box){
        FaceLandmarker.FaceLandmarkerOptions options=FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
            .setRunningMode(RunningMode.IMAGE).setNumFaces(1)
            .setMinFaceDetectionConfidence(.52f).setMinFacePresenceConfidence(.62f).build();
        FaceLandmarker model=FaceLandmarker.createFromOptions(context.getApplicationContext(),options);
        try{
            float[] previous=null;
            for(int i=0;i<4;i++){
                RectF window=new RectF(box);
                if(i==1)window.inset(-.08f*box.width(),-.06f*box.height());
                if(i>=2){
                    float size=box.height()*(i==2?.59f:.29f);
                    window.set(box.centerX()-.5f*size,box.top-.07f*size,
                        box.centerX()+.5f*size,box.top+.93f*size);
                }
                float[] p=project(model,src,window);
                if(p==null||p[1]>box.top+.80f*box.height())continue;
                if(previous!=null&&agree(previous,p))return p;
                previous=p;
                float side=(p[2]-p[0])*3.6f;
                float x=(p[0]+p[2])*.5f,y=(p[1]+p[3]+p[5]*2f)*.25f;
                float[] fine=project(model,src,new RectF(x-side*.5f,y-side*.5f,x+side*.5f,y+side*.5f));
                if(fine!=null&&agree(p,fine))return fine;
            }
            return null;
        }finally{model.close();}
    }

    private static float[] project(FaceLandmarker model,Bitmap src,RectF window){
        float scale=480f/Math.max(window.width(),window.height());
        int w=Math.round(scale*window.width()),h=Math.round(scale*window.height());
        if(w<64||h<64)return null;
        Bitmap rgb=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        try{
            Canvas c=new Canvas(rgb);
            c.drawColor(0xff17191c);
            c.scale(w/window.width(),h/window.height());
            c.translate(-window.left,-window.top);
            c.drawBitmap(src,null,new RectF(0,0,src.getWidth(),src.getHeight()),new Paint(Paint.FILTER_BITMAP_FLAG));
            try(MPImage input=new BitmapImageBuilder(rgb).build()){
                var faces=model.detect(input).faceLandmarks();
                if(faces.size()!=1||faces.get(0).size()<468)return null;
                List<NormalizedLandmark> m=faces.get(0);
                int[] ends={33,133,362,263,13,14};
                float[] p=new float[6];
                for(int i=0;i<6;i+=2){
                    NormalizedLandmark a=m.get(ends[i]),b=m.get(ends[i+1]);
                    p[i]=window.left+(a.x()+b.x())*.5f*window.width();
                    p[i+1]=window.top+(a.y()+b.y())*.5f*window.height();
                    if(!(p[i]>0&&p[i]<src.getWidth()&&p[i+1]>0&&p[i+1]<src.getHeight()))return null;
                }
                return plausible(p)?p:null;
            }
        }finally{if(!rgb.isRecycled())rgb.recycle();}
    }

    // Le fond peut être transparent ou noir. Ne pas supposer que le modèle
    // remplit le framebuffer, notamment sur une tablette en mode paysage.
    private static RectF silhouette(Bitmap src){
        final int n=144;
        Bitmap tiny=Bitmap.createBitmap(n,n,Bitmap.Config.ARGB_8888);
        new Canvas(tiny).drawBitmap(src,null,new RectF(0,0,n,n),new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] pixels=new int[n*n];
        tiny.getPixels(pixels,0,n,0,0,n,n);
        tiny.recycle();
        int left=n,right=-1,top=n,bottom=-1;
        for(int y=0;y<n;y++){
            int first=n,last=-1,count=0;
            for(int x=0;x<n;x++){
                int c=pixels[y*n+x];
                if((c>>>24)<64||((c>>16)&255)+((c>>8)&255)+(c&255)<28)continue;
                first=Math.min(first,x);last=x;count++;
            }
            if(count<3)continue;
            left=Math.min(left,first);right=Math.max(right,last);
            top=Math.min(top,y);bottom=y;
        }
        if(right-left<5||bottom-top<5)return null;
        float sx=src.getWidth()/(float)n,sy=src.getHeight()/(float)n;
        return new RectF(left*sx,top*sy,(right+1)*sx,(bottom+1)*sy);
    }

    private static float[] scan(FaceDetector detector,Bitmap src,float cx,float cy,float side,
                                boolean brighten) throws Exception {
        if(!(side>24f))return null;
        float scale=SIZE/side,left=cx-side*.5f,top=cy-side*.5f;
        Bitmap crop=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(crop);
        canvas.drawColor(0xff141414);
        Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
        if(brighten)paint.setColorFilter(new ColorMatrixColorFilter(new float[]{
            1.24f,0,0,0,8, 0,1.24f,0,0,8, 0,0,1.24f,0,8, 0,0,0,1,0}));
        canvas.drawBitmap(src,null,new RectF(-left*scale,-top*scale,(src.getWidth()-left)*scale,
            (src.getHeight()-top)*scale),paint);
        // En cas de délai dépassé, ML Kit peut encore référencer le bitmap :
        // seul le chemin terminé le libère explicitement.
        List<Face> faces=Tasks.await(detector.process(InputImage.fromBitmap(crop,0)),5,TimeUnit.SECONDS);
        crop.recycle();
        if(faces.size()!=1)return null;
        Face f=faces.get(0);
        if(Math.abs(f.getHeadEulerAngleY())>33f||Math.abs(f.getHeadEulerAngleX())>32f)return null;
        PointF a=eye(f,FaceContour.LEFT_EYE,FaceLandmark.LEFT_EYE);
        PointF b=eye(f,FaceContour.RIGHT_EYE,FaceLandmark.RIGHT_EYE);
        PointF upper=middle(f,FaceContour.UPPER_LIP_BOTTOM);
        PointF lower=middle(f,FaceContour.LOWER_LIP_TOP);
        if(a==null||b==null||upper==null||lower==null)return null;
        if(a.x>b.x){PointF swap=a;a=b;b=swap;}
        float[] p={a.x,a.y,b.x,b.y,(upper.x+lower.x)*.5f,(upper.y+lower.y)*.5f};
        for(int i=0;i<p.length;i+=2){
            if(!(p[i]>1&&p[i]<SIZE-1&&p[i+1]>1&&p[i+1]<SIZE-1))return null;
            p[i]=left+p[i]/scale;p[i+1]=top+p[i+1]/scale;
            if(!(p[i]>=0&&p[i]<src.getWidth()&&p[i+1]>=0&&p[i+1]<src.getHeight()))return null;
        }
        return plausible(p)?p:null;
    }

    private static PointF eye(Face face,int type,int landmark){
        FaceContour contour=face.getContour(type);
        if(contour!=null&&contour.getPoints().size()>=4){
            float x=0,y=0;
            List<PointF> pts=contour.getPoints();
            for(PointF point:pts){x+=point.x;y+=point.y;}
            return new PointF(x/pts.size(),y/pts.size());
        }
        FaceLandmark mark=face.getLandmark(landmark);
        return mark==null?null:mark.getPosition();
    }

    private static PointF middle(Face f,int type){
        FaceContour contour=f.getContour(type);
        if(contour==null)return null;
        List<PointF> pts=contour.getPoints();
        if(pts.size()<3)return null;
        PointF a=pts.get((pts.size()-1)/2),b=pts.get(pts.size()/2);
        return new PointF((a.x+b.x)*.5f,(a.y+b.y)*.5f);
    }

    static boolean plausible(float[] p){
        float dx=p[2]-p[0],dy=p[3]-p[1],span2=dx*dx+dy*dy;
        float mx=p[4]-(p[0]+p[2])*.5f,my=p[5]-(p[1]+p[3])*.5f;
        float down=(my*dx-mx*dy)/span2,across=(mx*dx+my*dy)/span2;
        return dx>=10f&&Math.abs(dy)<.48f*dx&&down>.35f&&down<1.6f&&Math.abs(across)<.42f;
    }

    static boolean agree(float[] a,float[] b){
        float tolerance=Math.max(2.5f,(a[2]-a[0])*.145f);
        for(int i=0;i<6;i+=2)if(Math.hypot(a[i]-b[i],a[i+1]-b[i+1])>tolerance)return false;
        return true;
    }
}
