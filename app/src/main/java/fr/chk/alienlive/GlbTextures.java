package fr.chk.alienlive;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import java.util.HashMap;
import org.json.JSONObject;

/** Une texture par référence glTF. Usage limité au thread GL. */
final class GlbTextures {
    private final HashMap<Integer,Integer> names=new HashMap<>();
    private int pixels;

    void clear(boolean lostContext){
        if(!lostContext)for(int name:names.values())GLES20.glDeleteTextures(1,new int[]{name},0);
        names.clear();
        pixels=0;
    }
    private static int wrapping(JSONObject sampler,String axis,boolean pot){
        if(!pot)return GLES20.GL_CLAMP_TO_EDGE;
        int mode=sampler==null?10497:sampler.optInt(axis,10497);
        return (mode==10497||mode==33648)?mode:GLES20.GL_CLAMP_TO_EDGE;
    }

    int bind(GlbData data,int index)throws Exception{
        if(index<0)return 0;
        Integer cached=names.get(index);
        if(cached!=null)return cached;
        if(names.size()>=64)throw GlbData.invalid("plus de 64 textures");
        JSONObject texture=data.json.getJSONArray("textures").getJSONObject(index);
        JSONObject sampler=texture.has("sampler")?
            data.json.getJSONArray("samplers").getJSONObject(texture.getInt("sampler")):null;
        JSONObject image=data.json.getJSONArray("images").getJSONObject(GlbMaterial.source(texture));
        if(!image.has("bufferView"))throw GlbData.invalid("texture externe, réexporter en GLB intégré");
        byte[] bytes=data.image(image.getInt("bufferView"));
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
        if(options.outWidth<=0||options.outHeight<=0||options.outWidth>65535||options.outHeight>65535)
            throw GlbData.invalid("format ou taille de texture");
        int[] limit=new int[1];
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE,limit,0);
        int target=Math.max(128,Math.min(limit[0],2048));
        if(pixels>=8*1024*1024)target=Math.min(target,512);
        if(pixels>=12*1024*1024)target=Math.min(target,256);
        options.inJustDecodeBounds=false;
        options.inSampleSize=1;
        options.inPremultiplied=false;
        options.inScaled=false;
        options.inPreferredConfig=Bitmap.Config.ARGB_8888;
        while(Math.max(options.outWidth,options.outHeight)>target*options.inSampleSize)
            options.inSampleSize*=2;
        Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
        if(bitmap==null)throw GlbData.invalid("texture illisible");
        int[] handle=new int[1];
        try{
            GLES20.glGenTextures(1,handle,0);
            if(handle[0]==0)throw GlbData.invalid("mémoire graphique");
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,handle[0]);
            boolean pot=Integer.bitCount(bitmap.getWidth())==1&&Integer.bitCount(bitmap.getHeight())==1;
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,wrapping(sampler,"wrapS",pot));
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,wrapping(sampler,"wrapT",pot));
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,bitmap,0);
            if(GLES20.glGetError()!=GLES20.GL_NO_ERROR)throw GlbData.invalid("chargement de texture");
            pixels+=bitmap.getWidth()*bitmap.getHeight();
            names.put(index,handle[0]);
            return handle[0];
        }finally{
            bitmap.recycle();
            if(handle[0]!=0&&!names.containsKey(index))GLES20.glDeleteTextures(1,handle,0);
        }
    }
}
