package fr.chk.alienlive;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

/** Android Compat ne livre pas ML Kit. Le réglage manuel reste disponible. */
final class ModelLandmarkDetector {
    interface Result { void done(float[] points); }
    private ModelLandmarkDetector(){}
    static void detect(Context context,Bitmap bitmap,Result callback){
        if(bitmap!=null&&!bitmap.isRecycled())bitmap.recycle();
        new Handler(Looper.getMainLooper()).post(()->callback.done(null));
    }
}
