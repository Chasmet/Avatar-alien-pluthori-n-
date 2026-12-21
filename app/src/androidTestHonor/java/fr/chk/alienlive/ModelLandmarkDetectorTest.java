package fr.chk.alienlive;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Looper;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

/** Vérifie la restitution dans le repère du GLB et le refus des faux points. */
@RunWith(AndroidJUnit4.class)
public class ModelLandmarkDetectorTest {
    @Test public void stableGeometryAndEmptyRender() throws Exception {
        float[] p={12,26,54,30,31,66};
        assertTrue(ModelLandmarkDetector.plausible(p));
        assertTrue(ModelLandmarkDetector.agree(p,new float[]{13,26,53,31,32,65}));
        assertFalse(ModelLandmarkDetector.agree(p,new float[]{13,26,53,31,32,89}));
        assertFalse(ModelLandmarkDetector.plausible(new float[]{12,26,54,30,31,21}));
        assertFalse(ModelLandmarkDetector.plausible(new float[]{12,26,54,30,72,65}));
        assertNull(runDetector(Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888)));
    }

    @Test public void offCenterPortraitUsesOriginalPixelCoordinates() throws Exception {
        Bitmap portrait;
        try(InputStream input=InstrumentationRegistry.getInstrumentation()
                .getContext().getAssets().open("face-test.jpg")){
            portrait=BitmapFactory.decodeStream(input);
        }
        Bitmap frame=Bitmap.createBitmap(800,720,Bitmap.Config.ARGB_8888);
        RectF spot=new RectF(300,42,570,402);
        new Canvas(frame).drawBitmap(portrait,null,spot,new Paint(Paint.FILTER_BITMAP_FLAG));
        portrait.recycle();
        float[] result=runDetector(frame);
        assertNotNull("Portrait de test dans un rendu GLB transparent",result);
        assertEquals(6,result.length);
        assertTrue(result[0]<result[2]);
        assertTrue(result[5]>Math.max(result[1],result[3]));
        for(int i=0;i<6;i+=2)assertTrue(spot.contains(result[i],result[i+1]));
    }

    private static float[] runDetector(Bitmap source) throws Exception {
        CountDownLatch returned=new CountDownLatch(1);
        AtomicReference<float[]> result=new AtomicReference<>();
        AtomicInteger calls=new AtomicInteger();
        AtomicBoolean main=new AtomicBoolean();
        ModelLandmarkDetector.detect(InstrumentationRegistry.getInstrumentation().getTargetContext(),source,points->{
            calls.incrementAndGet();
            main.set(Looper.myLooper()==Looper.getMainLooper());
            result.set(points);
            returned.countDown();
        });
        assertTrue(returned.await(25,TimeUnit.SECONDS));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        assertTrue(main.get());
        assertEquals(1,calls.get());
        assertTrue(source.isRecycled());
        return result.get();
    }
}
