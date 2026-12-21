package fr.chk.alienlive;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** GLB 2.0 autonome. Toutes les lectures sont bornées par le BIN ET la vue déclarée. */
final class GlbData {
    final JSONObject json;
    final JSONArray views,accessors;
    final ByteBuffer bin;
    private static final String[] TYPES={"","SCALAR","VEC2","VEC3","VEC4"};

    GlbData(ByteBuffer source)throws Exception{
        source=source.slice().order(ByteOrder.LITTLE_ENDIAN);
        if(source.limit()<36||source.getInt()!=0x46546c67||source.getInt()!=2||
            source.getInt()!=source.limit())throw invalid("entête GLB 2.0");
        int length=source.getInt();
        if(source.getInt()!=0x4e4f534a||length<10||length>3145728||length>source.remaining()-8)
            throw invalid("bloc JSON");
        byte[] text=new byte[length];
        source.get(text);
        json=new JSONObject(new String(text,StandardCharsets.UTF_8));
        int size=source.getInt();
        int bufferLength=json.getJSONArray("buffers").getJSONObject(0).getInt("byteLength");
        if(source.getInt()!=0x004e4942||size<bufferLength||size>source.remaining()||bufferLength<1)
            throw invalid("bloc binaire");
        bin=source.slice().order(ByteOrder.LITTLE_ENDIAN);
        bin.limit(bufferLength);
        views=json.getJSONArray("bufferViews");
        accessors=json.getJSONArray("accessors");
    }
    static IllegalArgumentException invalid(String field){
        return new IllegalArgumentException("GLB invalide — "+field);
    }
    static float checked(float value){
        if(Float.isNaN(value)||Float.isInfinite(value))throw invalid("valeur non finie");
        return value;
    }
    private int start(JSONObject view,int offset,long size)throws Exception{
        int origin=view.optInt("byteOffset",0),length=view.getInt("byteLength");
        if(view.optInt("buffer",0)!=0||origin<0||offset<0||size<=0||size+offset>length||
            (long)origin+length>bin.limit())throw invalid("vue binaire hors limites");
        return origin+offset;
    }
    byte[] image(int id)throws Exception{
        JSONObject view=views.getJSONObject(id);
        int size=view.getInt("byteLength"),offset=start(view,0,size);
        if(size>32*1024*1024)throw invalid("texture trop volumineuse");
        byte[] result=new byte[size];
        ByteBuffer copy=bin.duplicate();
        copy.position(offset);copy.get(result);
        return result;
    }
    private static int bytes(int type){
        return switch(type){
            case 5120,5121->1;
            case 5122,5123->2;
            case 5125,5126->4;
            default->throw invalid("type de composante");
        };
    }
    private int index(int p,int type){
        return switch(type){
            case 5121->bin.get(p)&255;
            case 5123->bin.getShort(p)&65535;
            case 5125->bin.getInt(p);
            default->throw invalid("type d’index");
        };
    }
    private float number(int pos,int type,boolean normalized){
        if(type==5126)return checked(bin.getFloat(pos));
        int value=switch(type){
            case 5120->bin.get(pos);
            case 5122->bin.getShort(pos);
            default->index(pos,type);
        };
        if(!normalized)return value;
        return switch(type){
            case 5120->Math.max(-1f,value/127f);
            case 5121->value/255f;
            case 5122->Math.max(-1f,value/32767f);
            case 5123->value/65535f;
            default->throw invalid("normalisation");
        };
    }
    int count(int accessor)throws Exception{
        return accessors.getJSONObject(accessor).getInt("count");
    }
    float[] read(int id,int dim,int n)throws Exception{
        if(n<1||n>600000)throw invalid("nombre de sommets");
        float[] dst=new float[dim*n];
        unpack(id,dim,n,dst,null);
        return dst;
    }
    private void unpack(int id,int dim,int n,float[] dst,int[] idx)throws Exception{
        JSONObject a=accessors.getJSONObject(id);
        if(a.getInt("count")!=n||!(dim==16?"MAT4":TYPES[dim]).equals(a.getString("type")))
            throw invalid("taille de l’attribut");
        int type=a.getInt("componentType"),width=bytes(type),elem=width*dim;
        boolean normalized=a.optBoolean("normalized",false);
        if(idx!=null&&normalized)throw invalid("indices normalisés");
        if(a.has("bufferView")){
            JSONObject view=views.getJSONObject(a.getInt("bufferView"));
            int stride=view.optInt("byteStride",elem);
            if(stride<elem||stride>252)throw invalid("pas de lecture");
            int offset=start(view,a.optInt("byteOffset",0),(long)(n-1)*stride+elem);
            for(int i=0;i<n;i++,offset+=stride){
                if(idx!=null)idx[i]=index(offset,type);
                else for(int j=0;j<dim;j++)dst[dim*i+j]=number(offset+j*width,type,normalized);
            }
        }
        JSONObject sparse=a.optJSONObject("sparse");
        if(sparse==null)return;
        int m=sparse.getInt("count");
        if(m<=0||m>n)throw invalid("taille sparse");
        JSONObject ids=sparse.getJSONObject("indices"),values=sparse.getJSONObject("values");
        int code=ids.getInt("componentType"),step=bytes(code);
        int ip=start(views.getJSONObject(ids.getInt("bufferView")),ids.optInt("byteOffset",0),(long)m*step);
        int vp=start(views.getJSONObject(values.getInt("bufferView")),values.optInt("byteOffset",0),(long)m*elem);
        int previous=-1;
        for(int i=0;i<m;i++){
            int at=index(ip+i*step,code);
            if(at<=previous||at>=n)throw invalid("ordre sparse");
            if(idx!=null)idx[at]=index(vp+i*elem,type);
            else for(int j=0;j<dim;j++)dst[dim*at+j]=number(vp+i*elem+j*width,type,normalized);
            previous=at;
        }
    }
    int[] triangles(JSONObject primitive,int n)throws Exception{
        int id=primitive.optInt("indices",-1),mode=primitive.optInt("mode",4);
        int length=id<0?n:count(id);
        if(length<3||length>3000000||(mode!=4&&length>1000002))throw invalid("nombre d’indices");
        int[] raw=new int[length];
        if(id>=0)unpack(id,1,length,null,raw);
        else for(int i=0;i<length;i++)raw[i]=i;
        for(int i:raw)if(i<0||i>=n)throw invalid("index hors maillage");
        if(mode==4&&length%3==0)return raw;
        if(mode!=5&&mode!=6)throw invalid("triangles attendus");
        int[] out=new int[(length-2)*3];
        for(int k=0;k<length-2;k++){
            out[3*k]=raw[mode==6?0:k+(k&1)];
            out[3*k+1]=raw[mode==6?k+1:k+1-(k&1)];
            out[3*k+2]=raw[k+2];
        }
        return out;
    }
}
