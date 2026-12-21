package fr.chk.alienlive;

import java.util.Arrays;

/** Geometry in model space. Normalised X grows rightward, Y grows upwards. */
final class ModelRig {
    private ModelRig(){}

    static boolean plausible(float lx,float ly,float rx,float ry,float mx,float my,float aspect){
        if(!(aspect>0 && aspect<1000 && lx>=0 && lx<rx && rx<=1 &&
             ly>=0 && ly<=1 && ry>=0 && ry<=1 && mx>=0 && mx<=1 && my>=0 && my<=1))return false;
        float separation=(rx-lx)*aspect;
        // Reject shuffled landmarks and features too small to animate reliably.
        if(separation<.013f || separation>.81f || Math.abs(ly-ry)>separation*.45f)return false;
        float vertical=((ly+ry)*.5f-my)/separation;
        return vertical>.36f && vertical<1.96f && Math.abs(mx-(lx+rx)*.5f)<.50f*(rx-lx);
    }

    /** Inverse of the orthographic, centred projection used for the neutral frame. */
    static float[] normalise(float[] pixels,float w,float h,float aspect){
        if(pixels==null || pixels.length!=6 || w<=0 || h<=0 || !(aspect>0))return null;
        float[] p=new float[6];
        float height=.90f*Math.min(w/aspect,h);
        for(int i=0;i<6;i+=2){
            p[i]=.5f+(pixels[i]-.5f*w)/(height*aspect);
            p[i+1]=.5f-(pixels[i+1]-.5f*h)/height;
        }
        return plausible(p[0],p[1],p[2],p[3],p[4],p[5],aspect)?p:null;
    }

    /** Hand-checked landmark presets. Match geometry, never filenames or user IDs.
     * The static and articulated exports with identical geometry share the same points. */
    static float[] reference(int vertices,float width,float height,float depth){
        float a=width/height,b=depth/height;
        if(vertices==221599 && close(a,.78103f)&&close(b,.46315f))
            return new float[]{.406f,.674f,.595f,.673f,.502f,.535f};
        if(vertices==202469 && close(a,1.39258f)&&close(b,.93441f))
            return new float[]{.382f,.665f,.591f,.657f,.495f,.383f};
        if(vertices==201950 && close(a,.58061f)&&close(b,.51333f))
            return new float[]{.444f,.841f,.603f,.838f,.529f,.752f};
        if(vertices==233373 && close(a,.62957f)&&close(b,.71863f))
            return new float[]{.356f,.724f,.724f,.724f,.541f,.536f};
        return null;
    }
    private static boolean close(float a,float b){return Math.abs(a-b)<.0008f;}

    // Estimate a common pivot from the visible surface of all primitives.
    // Avoid binding the head to the origin of a CAD/Blender scene.
    static final class Depth {
        private static final int N=128;
        private final float[] z=new float[N*N],sample=new float[N*N];
        void clear(){Arrays.fill(z,Float.NEGATIVE_INFINITY);}
        private int index(float f){return Math.max(0,Math.min(N-1,(int)(N*f)));}
        void add(float x,float y,float depth){
            int i=index(x)+N*index(y);
            if(depth>z[i])z[i]=depth;
        }
        float median(float x,float y,float radiusX,float radiusY,float defaultZ){
            int count=0,x0=index(x-radiusX),x1=index(x+radiusX);
            int y0=index(y-radiusY),y1=index(y+radiusY);
            for(int j=y0;j<=y1;j++)for(int i=x0;i<=x1;i++){
                float value=z[i+j*N];
                if(value!=Float.NEGATIVE_INFINITY)sample[count++]=value;
            }
            if(count==0)return defaultZ;
            Arrays.sort(sample,0,count);
            return sample[count/2];
        }
    }
}
