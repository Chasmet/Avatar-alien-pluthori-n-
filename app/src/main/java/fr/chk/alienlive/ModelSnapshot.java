package fr.chk.alienlive;

import android.graphics.Bitmap;
import android.opengl.GLES20;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Read the first neutral draw once, before swap. No camera, no wallpaper, no storage. */
final class ModelSnapshot {
    private ModelSnapshot(){}
    static Bitmap read(int width,int height){
        ByteBuffer colors=ByteBuffer.allocateDirect(width*height*4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0,0,width,height,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,colors);
        if(GLES20.glGetError()!=GLES20.GL_NO_ERROR)return null;
        final int step=Math.max(1,(Math.max(width,height)+1199)/1200);
        int w=(width+step-1)/step,h=(height+step-1)/step;
        Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        int[] row=new int[w];
        for(int y=0;y<h;y++){
            int i=(height-1-y*step)*width*4;
            for(int x=0;x<w;x++,i+=4*step){
                row[x]=(colors.get(i+3)&255)<<24|(colors.get(i)&255)<<16|
                        (colors.get(i+1)&255)<<8|(colors.get(i+2)&255);
            }
            image.setPixels(row,0,w,0,y,w,1);
        }
        return image;
    }
}
