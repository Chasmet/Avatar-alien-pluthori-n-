package fr.chk.alienlive;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class GlbImportTest {
    private static GlbData container(String extra,byte[] bytes)throws Exception{
        String json="{asset:{version:'2.0'},buffers:[{byteLength:"+bytes.length+"}],"+extra+"}";
        while(json.length()%4!=0)json+=" ";
        ByteBuffer b=ByteBuffer.allocate(28+json.length()+bytes.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546c67).putInt(2).putInt(b.capacity()).putInt(json.length()).putInt(0x4e4f534a);
        b.put(json.getBytes(StandardCharsets.UTF_8)).putInt(bytes.length).putInt(0x004e4942).put(bytes);
        b.rewind();
        return new GlbData(b);
    }

    @Test public void activeSceneAndParentTransformMovePointsButNotDeltas()throws Exception{
        GlbData data=container("nodes:[{mesh:1},{translation:[7,3,2],children:[2]},"+
            "{mesh:0,scale:[2,3,4],rotation:[0,0,1,0]}],scene:1,scenes:[{nodes:[0]},{nodes:[1]}],"+
            "bufferViews:[],accessors:[]",new byte[8]);
        GlbScene scene=new GlbScene(data.json);
        assertEquals(1,scene.visible.size());
        assertEquals(2,scene.visible.get(0).intValue());
        float[] p={1,2,3},mouth={0,1,0};
        scene.apply(data,2,new JSONObject(),p,mouth);
        assertArrayEquals(new float[]{5,-3,14},p,1e-5f);
        assertArrayEquals(new float[]{0,-3,0},mouth,1e-5f);
    }

    @Test public void normalizedUvColorWebpAndStripRemainLinked()throws Exception{
        GlbData data=container("bufferViews:[{byteLength:20}],accessors:["+
            "{bufferView:0,componentType:5121,count:4,type:'VEC2',normalized:true},"+
            "{bufferView:0,byteOffset:8,componentType:5121,count:4,type:'VEC3',normalized:true}],"+
            "materials:[{pbrMetallicRoughness:{baseColorTexture:{index:1,extensions:"+
            "{KHR_texture_transform:{texCoord:1,offset:[0.5,0],scale:[0.5,1]}}}}}],"+
            "textures:[{source:2},{extensions:{EXT_texture_webp:{source:0}}}]",
            new byte[]{0,0,-1,0,0,-1,-1,-1, -1,0,0,0,-1,0,0,0,-1,-1,-1,-1});
        JSONObject pr=new JSONObject("{mode:5,material:0}"),attrs=new JSONObject("{TEXCOORD_1:0,COLOR_0:1}");
        GlbMaterial mat=new GlbMaterial(data.json,pr);
        assertEquals(0,GlbMaterial.source(data.json.getJSONArray("textures").getJSONObject(mat.texture)));
        assertArrayEquals(new float[]{.5f,0,1,0,.5f,1,1,1},mat.uv(data,attrs,4),0f);
        assertArrayEquals(new float[]{1,0,0,1,0,1,0,1,0,0,1,1,1,1,1,1},
            GlbMaterial.colors(data,attrs,4),0f);
        assertArrayEquals(new int[]{0,1,2,2,1,3},data.triangles(pr,4));
    }

    @Test public void corruptMeshCannotReadPastItsOwnView()throws Exception{
        GlbData data=container("bufferViews:[{byteLength:8}],accessors:["+
            "{bufferView:0,componentType:5126,count:1,type:'VEC3'}]",new byte[64]);
        try{
            data.read(0,3,1);
            fail("Lecture hors vue acceptée");
        }catch(IllegalArgumentException expected){
            assertTrue(expected.getMessage().contains("hors limites"));
        }
    }
}
