package fr.chk.alienlive;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.media.Image;
import android.media.ImageReader;
import android.media.ImageWriter;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.InputStream;
import java.nio.ByteBuffer;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Exercises the actual native Android graph and Camera2 YUV/rotation path.
 * Test-only downsample of Google's mediapipe-assets/portrait.jpg. */
@RunWith(AndroidJUnit4.class)
public class MobileTrackingTest {
    @Test public void holdSubjectAndRejectFalseBlinks(){
        FaceContinuity filter=new FaceContinuity();
        FaceContinuity.Sample face=new FaceContinuity.Sample();
        face.x=.34f;face.y=.53f;face.span=.23f;
        assertNotNull(filter.accept(face,100,true));
        FaceContinuity.Sample other=new FaceContinuity.Sample();
        other.x=.81f;other.y=.53f;other.span=.26f;
        assertNull(filter.accept(other,155,false));
        assertNotNull(filter.accept(other,700,false));
        assertTrue(FaceContinuity.blink(.35f,.31f)<.10f);
        assertTrue(FaceContinuity.blink(.85f,.05f)>.90f);
        assertEquals(0f,FaceContinuity.jaw(-.05f,.75f,0f),.001f);
        assertTrue(FaceContinuity.jaw(.018f,.1f,0f)>.05f);
    }

    @Test public void portraitAndReacquisitionFromRotatedYuv() throws Exception {
        var instrumentation=InstrumentationRegistry.getInstrumentation();
        Bitmap portrait;
        try(InputStream input=instrumentation.getContext().getAssets().open("face-test.jpg")){
            portrait=BitmapFactory.decodeStream(input);
        }
        try(MediaPipeTracker tracker=new MediaPipeTracker(instrumentation.getTargetContext());
            ImageReader reader=ImageReader.newInstance(480,360,ImageFormat.YUV_420_888,2);
            ImageWriter writer=ImageWriter.newInstance(reader.getSurface(),2)){
            float regularSpan=0f;
            for(int i=0;i<7;i++){
                // Scale the test portrait down inside a dark camera frame.
                // The central-search path must restore full-frame coordinates.
                boolean distant=i>=5;
                boolean blank=i==2 || i==3;
                Image queued=writer.dequeueInputImage();
                for(int n=0;n<3;n++){
                    Image.Plane plane=queued.getPlanes()[n];
                    ByteBuffer bytes=plane.getBuffer();
                    int w=n==0?480:240,h=n==0?360:180;
                    for(int y=0;y<h;y++)for(int x=0;x<w;x++){
                        int value=128;
                        if(n==0){
                            value=16;
                            int px=distant?299-y:359-y,py=distant?x-80:x;
                            int w0=distant?240:360,h0=distant?320:480;
                            if(!blank && px>=0 && px<w0 && py>=0 && py<h0){
                                int pixel=portrait.getPixel(px*portrait.getWidth()/w0,py*portrait.getHeight()/h0);
                                int luma=((66*((pixel>>16)&255)+129*((pixel>>8)&255)+25*(pixel&255)+128)>>8);
                                value+=distant?luma*2/3:luma;
                            }
                        }
                        bytes.put(y*plane.getRowStride()+x*plane.getPixelStride(),(byte)value);
                    }
                }
                writer.queueInputImage(queued);
                Image captured=null;
                for(int retry=0;retry<100 && captured==null;retry++){
                    captured=reader.acquireNextImage();
                    if(captured==null)Thread.sleep(10);
                }
                assertNotNull("Camera2 YUV frame",captured);
                try(Image frame=captured){
                    MediaPipeTracker.Frame mapped=tracker.detect(frame,90,(i+1)*100L,distant);
                    if(blank){assertNull(mapped);continue;}
                    assertNotNull("Face on upright input",mapped);
                    assertTrue(mapped.x>.15f && mapped.x<.85f);
                    if(!distant){
                        regularSpan=mapped.span;
                        assertTrue(mapped.smile>.05f);
                    }else{
                        assertTrue("Reprojection of small face",mapped.span>.42f*regularSpan && mapped.span<.88f*regularSpan);
                    }
                    assertTrue(Float.isFinite(mapped.pitch) && Float.isFinite(mapped.gazeX));
                }
            }
        }finally{portrait.recycle();}
    }
}
