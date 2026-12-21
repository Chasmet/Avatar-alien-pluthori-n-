package fr.chk.alienlive;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class GlbLipShapeTest {
    @Test public void bilateralStretchAndRoundRemainIndependent() throws Exception {
        JSONObject mesh=new JSONObject("{extras:{targetNames:['mouthStretch.R','mouth_pucker','mouth-stretch-left','mouthSmile']}}");
        JSONObject primitive=new JSONObject("{targets:[{POSITION:1},{POSITION:2},{POSITION:0},{POSITION:3}]}");
        JSONArray views=new JSONArray("[{byteLength:108}]");
        JSONArray accessors=new JSONArray();
        for(int i=0;i<3;i++)accessors.put(new JSONObject().put("type","VEC3").put("count",3)
            .put("componentType",5126).put("bufferView",0).put("byteOffset",36*i));
        ByteBuffer bin=ByteBuffer.allocate(108).order(ByteOrder.LITTLE_ENDIAN);
        bin.putFloat(0,-.05f).putFloat(36+24,.04f).putFloat(72+20,.03f);
        float[] wide=GlbFaceTargets.read(mesh,primitive,GlbFaceTargets.Shape.WIDE,bin,0,views,accessors,3);
        float[] round=GlbFaceTargets.read(mesh,primitive,GlbFaceTargets.Shape.ROUND,bin,0,views,accessors,3);
        assertArrayEquals(new float[]{-.05f,0,0,0,0,0,.04f,0,0},wide,0f);
        assertArrayEquals(new float[]{0,0,0,0,0,.03f,0,0,0},round,0f);
        assertNull(GlbFaceTargets.read(mesh,primitive,true,bin,0,views,accessors,3));
    }

    @Test public void unilateralOrSmilingTargetDoesNotStretchTheWholeMouth() throws Exception {
        JSONObject mesh=new JSONObject("{extras:{targetNames:['mouthSmile','mouthStretchLeft']}}");
        JSONObject primitive=new JSONObject("{targets:[{POSITION:0},{POSITION:1}]}");
        assertNull(GlbFaceTargets.read(mesh,primitive,GlbFaceTargets.Shape.WIDE,
            ByteBuffer.allocate(0),0,new JSONArray(),new JSONArray(),3));
    }

    @Test public void invalidDeltasCannotReachTheShader() throws Exception {
        JSONObject mesh=new JSONObject("{extras:{targetNames:['mouthFunnel']}}");
        JSONObject primitive=new JSONObject("{targets:[{POSITION:0}]}");
        ByteBuffer bin=ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN).putFloat(28,Float.NaN);
        try{
            GlbFaceTargets.read(mesh,primitive,GlbFaceTargets.Shape.ROUND,bin,0,
                new JSONArray("[{byteLength:36}]"),
                new JSONArray("[{type:'VEC3',componentType:5126,count:3,bufferView:0}]"),3);
            fail("NaN accepted");
        }catch(IllegalArgumentException expected){
            assertTrue(expected.getMessage().contains("non finie"));
        }
    }
}
