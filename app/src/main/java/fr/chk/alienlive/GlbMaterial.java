package fr.chk.alienlive;

import org.json.JSONArray;
import org.json.JSONObject;

/** Albedo, jeu de coordonnées et découpe alpha de chaque primitive. */
final class GlbMaterial {
    final float[] factor={1f,1f,1f,1f};
    final int texture,texCoord;
    final float cutoff;
    final boolean blend;
    private final JSONObject transform;

    GlbMaterial(JSONObject gltf,JSONObject primitive)throws Exception{
        JSONObject material=primitive.has("material")?
            gltf.getJSONArray("materials").getJSONObject(primitive.getInt("material")):null;
        String alpha=material==null?"OPAQUE":material.optString("alphaMode","OPAQUE");
        blend="BLEND".equals(alpha);
        cutoff=blend?.001f:"MASK".equals(alpha)?(float)material.optDouble("alphaCutoff",.5d):-1f;
        JSONObject pbr=material==null?null:material.optJSONObject("pbrMetallicRoughness");
        JSONArray rgba=pbr==null?null:pbr.optJSONArray("baseColorFactor");
        if(rgba!=null)for(int i=0;i<4;i++)factor[i]=GlbScene.get(rgba,i,1f);
        JSONObject info=pbr==null?null:pbr.optJSONObject("baseColorTexture");
        JSONObject extensions=info==null?null:info.optJSONObject("extensions");
        transform=extensions==null?null:extensions.optJSONObject("KHR_texture_transform");
        texture=info==null?-1:info.getInt("index");
        int set=info==null?0:info.optInt("texCoord",0);
        texCoord=transform==null?set:transform.optInt("texCoord",set);
    }

    float[] uv(GlbData data,JSONObject attrs,int n)throws Exception{
        if(texture<0)return null;
        String key="TEXCOORD_"+texCoord;
        if(!attrs.has(key))throw GlbData.invalid("coordonnées de texture manquantes");
        float[] uv=data.read(attrs.getInt(key),2,n);
        if(transform==null)return uv;
        JSONArray scale=transform.optJSONArray("scale"),offset=transform.optJSONArray("offset");
        float sx=GlbScene.get(scale,0,1f),sy=GlbScene.get(scale,1,1f);
        float tx=GlbScene.get(offset,0,0f),ty=GlbScene.get(offset,1,0f);
        double angle=transform.optDouble("rotation",0);
        float c=(float)Math.cos(angle),s=(float)Math.sin(angle);
        for(int i=0;i<uv.length;i+=2){
            float x=uv[i]*sx,y=uv[i+1]*sy;
            uv[i]=GlbData.checked(c*x-s*y+tx);uv[i+1]=GlbData.checked(s*x+c*y+ty);
        }
        return uv;
    }

    static int source(JSONObject texture)throws Exception{
        JSONObject ext=texture.optJSONObject("extensions");
        JSONObject webp=ext==null?null:ext.optJSONObject("EXT_texture_webp");
        return (webp!=null?webp:texture).getInt("source");
    }

    static float[] colors(GlbData data,JSONObject attrs,int n)throws Exception{
        if(!attrs.has("COLOR_0"))return null;
        int id=attrs.getInt("COLOR_0");
        if("VEC4".equals(data.accessors.getJSONObject(id).getString("type")))return data.read(id,4,n);
        float[] rgb=data.read(id,3,n),rgba=new float[4*n];
        for(int i=0;i<n;i++){
            System.arraycopy(rgb,3*i,rgba,4*i,3);
            rgba[4*i+3]=1f;
        }
        return rgba;
    }
}
