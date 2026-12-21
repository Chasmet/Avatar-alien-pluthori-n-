package fr.chk.alienlive;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Conversion locale et remplacement atomique de l’image personnalisée. */
public final class AssetImporter {
    private AssetImporter(){}

    private static int sampleSize(int width,int height){
        if(width<32||height<32||width>20000||height>20000)
            throw new IllegalArgumentException("Choisis une image de 32 à 20 000 pixels par côté.");
        int sample=1;
        while(Math.max(width,height)/sample>1600)sample*=2;
        return sample;
    }

    private static Bitmap decode(Context context,Uri uri)throws Exception{
        if(Build.VERSION.SDK_INT>=28){
            // ImageDecoder tient compte de l’orientation EXIF des photos prises au téléphone.
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.getContentResolver(),uri),
                (decoder,info,source)->{
                    int sample=sampleSize(info.getSize().getWidth(),info.getSize().getHeight());
                    decoder.setTargetSampleSize(sample);
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
        }
        BitmapFactory.Options opt=new BitmapFactory.Options();
        opt.inJustDecodeBounds=true;
        try(InputStream in=context.getContentResolver().openInputStream(uri)){
            if(in==null)throw new Exception("Impossible d’ouvrir l’image.");
            BitmapFactory.decodeStream(in,null,opt);
        }
        opt.inJustDecodeBounds=false;
        opt.inPreferredConfig=Bitmap.Config.ARGB_8888;
        opt.inSampleSize=sampleSize(opt.outWidth,opt.outHeight);
        try(InputStream in=context.getContentResolver().openInputStream(uri)){
            if(in==null)throw new Exception("Fichier inaccessible.");
            return BitmapFactory.decodeStream(in,null,opt);
        }
    }

    public static void save(Context context,Uri uri,boolean scene)throws Exception {
        File dest=AlienData.file(context,scene);
        File temp=File.createTempFile(dest.getName(),".tmp",dest.getParentFile());
        try{
            Bitmap loaded=decode(context,uri);
            if(loaded==null)throw new Exception("Image invalide ou non prise en charge.");
            try(FileOutputStream out=new FileOutputStream(temp)){
                if(!loaded.compress(Bitmap.CompressFormat.WEBP,90,out))
                    throw new Exception("Impossible de convertir l’image.");
                out.getFD().sync();
            }finally{loaded.recycle();}
            // Même dossier et même volume. En cas d’échec, le portrait précédent reste intact.
            android.system.Os.rename(temp.getAbsolutePath(),dest.getAbsolutePath());
        }finally{if(temp.exists())temp.delete();}
    }
}
