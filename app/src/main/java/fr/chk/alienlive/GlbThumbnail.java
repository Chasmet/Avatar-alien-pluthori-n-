package fr.chk.alienlive;

import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Aperçu créé sur la seule surface du modèle, sans caméra, décor ni capture de l'écran. */
final class GlbThumbnail {
    private static final ExecutorService writer=Executors.newSingleThreadExecutor();
    private GlbThumbnail(){}
    static File file(File source){return new File(source.getParentFile(),source.getName()+".webp");}

    static void capture(Alien3DView view,File source){
        if(Build.VERSION.SDK_INT<24||view==null||source==null||file(source).exists())return;
        // onReady peut précéder la première image effectivement présentée par le GPU.
        view.postDelayed(()->copy(view,source,3),180L);
    }

    private static void copy(Alien3DView view,File source,int attempts){
        if(Build.VERSION.SDK_INT<24||!view.isAttachedToWindow()||!view.isShowingCustom(source)
                ||file(source).exists())return;
        int w=view.getWidth(),h=view.getHeight();
        if(!view.isShown()||w<1||h<1||!view.getHolder().getSurface().isValid()){
            retry(view,source,attempts);return;
        }
        float scale=400f/Math.max(w,h);
        Bitmap pixels=Bitmap.createBitmap(Math.max(1,Math.round(w*scale)),
            Math.max(1,Math.round(h*scale)),Bitmap.Config.ARGB_8888);
        try{
            PixelCopy.request(view,pixels,result->{
                if(!view.isAttachedToWindow()||!view.isShowingCustom(source)){
                    pixels.recycle();return;
                }
                if(result!=PixelCopy.SUCCESS){
                    pixels.recycle();retry(view,source,attempts);return;
                }
                writer.execute(()->{
                    try{
                        if(!save(source,pixels))retry(view,source,attempts);
                    }finally{pixels.recycle();}
                });
            },new Handler(Looper.getMainLooper()));
        }catch(IllegalArgumentException|IllegalStateException unavailable){
            pixels.recycle();retry(view,source,attempts);
        }
    }

    private static void retry(Alien3DView view,File source,int attempts){
        if(attempts>1)view.postDelayed(()->copy(view,source,attempts-1),250L);
    }

    /** Recadrage du modèle sur fond transparent, sans étirer les bustes ni les corps entiers. */
    static boolean save(File source,Bitmap pixels){
        int w=pixels.getWidth(),h=pixels.getHeight();
        int left=w,right=-1,top=h,bottom=-1;
        int[] row=new int[w];
        for(int y=0;y<h;y++){
            pixels.getPixels(row,0,w,0,y,w,1);
            for(int x=0;x<w;x++){
                if((row[x]>>>24)<24)continue;
                left=Math.min(left,x);right=Math.max(right,x);
                top=Math.min(top,y);bottom=y;
            }
        }
        if(right<=left||bottom<=top)return false;
        Bitmap crop=Bitmap.createBitmap(pixels,left,top,right-left+1,bottom-top+1);
        File tmp=null;
        try{
            tmp=File.createTempFile("glb-preview-",".part",source.getParentFile());
            try(FileOutputStream output=new FileOutputStream(tmp)){
                if(!crop.compress(Bitmap.CompressFormat.WEBP,90,output))return false;
            }
            synchronized(GlbCollection.class){
                if(!source.isFile()||file(source).isFile())return true;
                return tmp.renameTo(file(source));
            }
        }catch(Exception e){return false;}
        finally{
            if(crop!=pixels)crop.recycle();
            if(tmp!=null&&tmp.exists())tmp.delete();
        }
    }
}
