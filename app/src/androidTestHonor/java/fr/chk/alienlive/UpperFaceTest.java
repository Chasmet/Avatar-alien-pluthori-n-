package fr.chk.alienlive;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class UpperFaceTest {
    @Test public void nosePinRoundTripsWithoutChangingMouthOrEyes(){
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        String key="import_test_upper";
        try {
            FaceCalibration f=FaceCalibration.loadFor(c,key);
            f.detected(new float[]{.37f,.70f,.63f,.70f,.50f,.53f});
            f.neutralMouth=.12f;
            f.openMouthReference=.83f;
            f.save(c);
            float[] automatic=f.point(3);
            assertArrayEquals(new float[]{.5f,.5963f},automatic,.00001f);
            assertFalse(f.hasNose());
            float mouth=f.mouth(.46f);
            f.setPoint(3,.51f,.604f);
            f.noseRange=91;
            f.browRange=36;
            f.save(c);
            FaceCalibration restored=FaceCalibration.loadFor(c,key);
            assertTrue(restored.hasNose());
            assertTrue(restored.autoRig);
            assertArrayEquals(new float[]{.51f,.604f},restored.effectivePoint(3),.00001f);
            for(int i=0;i<3;i++)assertArrayEquals(f.point(i),restored.effectivePoint(i),.00001f);
            assertEquals(91,restored.noseRange);
            assertEquals(36,restored.browRange);
            assertEquals(mouth,restored.mouth(.46f),.00001f);
            restored.setPoint(3,.6f,.46f);
            assertTrue(restored.invalidNose());
            restored.resetNose();
            restored.save(c);
            FaceCalibration reset=FaceCalibration.loadFor(c,key);
            assertFalse(reset.invalidNose());
            assertArrayEquals(automatic,reset.point(3),.00001f);
            assertEquals(mouth,reset.mouth(.46f),.00001f);
        } finally {
            AlienData.prefs(c).edit().remove("face_cal_v1_"+key).commit();
        }
    }

    @Test public void unmarkedModelAndIndependentRanges(){
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        FaceCalibration f=FaceCalibration.loadFor(c,"import_unmarked_test_upper");
        f.setPoint(3,.5f,.62f);
        assertFalse(f.hasRig());
        assertFalse(f.hasNose());
        f.noseRange=0;
        f.browRange=0;
        assertEquals(0f,f.nose(.7f),0f);
        assertEquals(0f,f.brow(-.8f),0f);
        assertTrue(f.blink(.8f)>0f);
        assertTrue(f.gaze(-.5f)<0f);
    }
}
