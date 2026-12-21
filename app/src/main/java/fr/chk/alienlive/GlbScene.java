package fr.chk.alienlive;

import android.opengl.Matrix;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONObject;

/** Position de repos de la scène sélectionnée. Les deltas reçoivent uniquement la composante linéaire. */
final class GlbScene {
    private final JSONArray nodes;
    private final float[][] world;
    final ArrayList<Integer> visible=new ArrayList<>();

    GlbScene(JSONObject gltf)throws Exception{
        nodes=gltf.getJSONArray("nodes");
        int n=nodes.length();
        if(n>16384)throw GlbData.invalid("trop de nœuds");
        world=new float[n][];
        JSONArray scenes=gltf.optJSONArray("scenes");
        if(scenes!=null&&scenes.length()>0){
            JSONArray roots=scenes.getJSONObject(gltf.optInt("scene",0)).optJSONArray("nodes");
            if(roots!=null)for(int i=0;i<roots.length();i++)visit(roots.getInt(i),null,0);
        }else{
            boolean[] child=new boolean[n];
            for(int i=0;i<n;i++){
                JSONArray ids=nodes.getJSONObject(i).optJSONArray("children");
                if(ids!=null)for(int j=0;j<ids.length();j++)child[id(ids.getInt(j))]=true;
            }
            for(int i=0;i<n;i++)if(!child[i])visit(i,null,0);
        }
        if(visible.isEmpty())throw GlbData.invalid("scène vide");
    }
    private int id(int i){
        if(i<0||i>=world.length)throw GlbData.invalid("index de nœud");
        return i;
    }
    private void visit(int i,float[] parent,int depth)throws Exception{
        if(depth>128||world[id(i)]!=null)throw GlbData.invalid("hiérarchie cyclique ou trop profonde");
        JSONObject node=nodes.getJSONObject(i);
        float[] local=local(node);
        if(parent==null)world[i]=local;
        else{
            world[i]=new float[16];
            Matrix.multiplyMM(world[i],0,parent,0,local,0);
        }
        if(node.has("mesh"))visible.add(i);
        JSONArray children=node.optJSONArray("children");
        if(children!=null)for(int j=0;j<children.length();j++)visit(children.getInt(j),world[i],depth+1);
    }
    static float get(JSONArray a,int i,float fallback)throws Exception{
        return a==null?fallback:GlbData.checked((float)a.getDouble(i));
    }
    private float[] local(JSONObject node)throws Exception{
        float[] m=new float[16];
        JSONArray matrix=node.optJSONArray("matrix");
        if(matrix!=null){
            for(int k=0;k<16;k++)m[k]=get(matrix,k,0);
            return m;
        }
        Matrix.setIdentityM(m,0);
        JSONArray q=node.optJSONArray("rotation"),s=node.optJSONArray("scale"),t=node.optJSONArray("translation");
        if(q!=null){
            float x=get(q,0,0),y=get(q,1,0),z=get(q,2,0),w=get(q,3,1);
            float norm=x*x+y*y+z*z+w*w;
            if(norm<1e-10f)throw GlbData.invalid("quaternion");
            float f=2f/norm;
            m[0]=1-f*(y*y+z*z); m[1]=f*(x*y+z*w); m[2]=f*(x*z-y*w);
            m[4]=f*(x*y-z*w); m[5]=1-f*(x*x+z*z); m[6]=f*(y*z+x*w);
            m[8]=f*(x*z+y*w); m[9]=f*(y*z-x*w); m[10]=1-f*(x*x+y*y);
        }
        if(s!=null)Matrix.scaleM(m,0,get(s,0,1),get(s,1,1),get(s,2,1));
        if(t!=null)for(int k=0;k<3;k++)m[12+k]=get(t,k,0);
        return m;
    }
    void apply(GlbData data,int node,JSONObject attrs,float[] positions,float[]... deltas)throws Exception{
        int skinId=nodes.getJSONObject(node).optInt("skin",-1);
        float[] matrix=world[node];
        if(skinId<0||!attrs.has("JOINTS_0")||!attrs.has("WEIGHTS_0")){
            transform(positions,matrix,true);
            for(float[] d:deltas)if(d!=null)transform(d,matrix,false);
            return;
        }
        JSONObject skin=data.json.getJSONArray("skins").getJSONObject(skinId);
        JSONArray jointIds=skin.getJSONArray("joints");
        int count=jointIds.length();
        if(count>2048||count<1)throw GlbData.invalid("squelette trop complexe");
        float[] inverse=skin.has("inverseBindMatrices")?
            data.read(skin.getInt("inverseBindMatrices"),16,count):null;
        float[][] joints=new float[count][];
        for(int k=0;k<count;k++){
            float[] bone=world[id(jointIds.getInt(k))];
            if(bone==null)throw GlbData.invalid("articulation absente de la scène");
            if(inverse==null)joints[k]=bone;
            else{
                joints[k]=new float[16];
                Matrix.multiplyMM(joints[k],0,bone,0,inverse,k*16);
            }
        }
        int n=positions.length/3;
        float[] ids=data.read(attrs.getInt("JOINTS_0"),4,n);
        float[] weights=data.read(attrs.getInt("WEIGHTS_0"),4,n);
        float[] mixed=new float[16];
        for(int v=0;v<n;v++){
            java.util.Arrays.fill(mixed,0f);
            float sum=0f;
            for(int k=4*v;k<4*v+4;k++){
                float w=weights[k];
                if(w<=0)continue;
                int index=(int)ids[k];
                if(index<0||index>=count)throw GlbData.invalid("index d’articulation");
                float[] joint=joints[index];
                sum+=w;
                for(int j=0;j<16;j++)mixed[j]+=joint[j]*w;
            }
            if(sum>0f)for(int j=0;j<16;j++)mixed[j]/=sum;
            float[] pose=sum>0f?mixed:matrix;
            one(positions,v*3,pose,true);
            for(float[] d:deltas)if(d!=null)one(d,v*3,pose,false);
        }
    }
    private static void transform(float[] a,float[] m,boolean point){
        for(int i=0;i<a.length;i+=3)one(a,i,m,point);
    }
    private static void one(float[] a,int i,float[] m,boolean point){
        float x=a[i],y=a[i+1],z=a[i+2];
        for(int j=0;j<3;j++)
            a[i+j]=GlbData.checked(m[j]*x+m[j+4]*y+m[j+8]*z+(point?m[j+12]:0f));
    }
}
