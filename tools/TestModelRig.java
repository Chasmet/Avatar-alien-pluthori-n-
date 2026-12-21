package fr.chk.alienlive;

public final class TestModelRig {
    private static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        float[][] meshes={{221599,.900232f,1.152620f,.533834f},{202469,1.136598f,.816188f,.762662f},
            {201950,.675228f,1.162941f,.596947f},{233373,.719158f,1.142299f,.820921f}};
        for(float[] m:meshes){
            float[] p=ModelRig.reference((int)m[0],m[1],m[2],m[3]);
            float a=m[1]/m[2];
            check(p!=null&&ModelRig.plausible(p[0],p[1],p[2],p[3],p[4],p[5],a));
            for(float w:new float[]{240,640,1080})for(float h:new float[]{640,1080,1920}){
                float scale=.90f*Math.min(w/m[1],h/m[2]);
                float[] screen=new float[6];
                for(int i=0;i<6;i+=2){
                    screen[i]=w*.5f+(p[i]-.5f)*m[1]*scale;
                    screen[i+1]=h*.5f+(.5f-p[i+1])*m[2]*scale;
                }
                float[] reprojected=ModelRig.normalise(screen,w,h,a);
                for(int k=0;k<6;k++)check(Math.abs(p[k]-reprojected[k])<.00001f);
            }
        }
        check(ModelRig.reference(221599,.900f,1.15f,1.2f)==null);
        check(!ModelRig.plausible(.5f,.5f,.5f,.5f,.5f,.4f,1));
        check(!ModelRig.plausible(.4f,.5f,.6f,.5f,.5f,.6f,1));
        check(ModelRig.normalise(new float[]{1,2,3,4,Float.NaN,6},500,500,1)==null);
        ModelRig.Depth depth=new ModelRig.Depth();
        depth.clear();
        depth.add(.5f,.6f,4f);depth.add(.5f,.6f,3f);
        depth.add(.52f,.61f,3.98f);depth.add(.49f,.59f,6f);
        check(depth.median(.5f,.6f,.03f,.03f,0f)==4f);
        check(depth.median(.1f,.1f,.02f,.02f,2f)==2f);
        System.out.println("OK calibrationGLB: head, bust, full body and depth");
    }
}
