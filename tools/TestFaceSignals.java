package fr.chk.alienlive;

/** Regression of mirrored axes, independent eyelids and nose in head space. */
public final class TestFaceSignals {
    static void require(boolean valid,String message){if(!valid)throw new AssertionError(message);}
    static void close(float a,float b){require(Math.abs(a-b)<.0001f,"Expected "+b+", got "+a);}

    // Test a head moving in space with a fixed local expression.
    private static float[] point(float x,float y,float z,float scale,float yaw,float pitch,float roll){
        double u=x*Math.cos(yaw)-z*Math.sin(yaw),v=x*Math.sin(yaw)+z*Math.cos(yaw);
        double h=y*Math.cos(pitch)+v*Math.sin(pitch),d=v*Math.cos(pitch)-y*Math.sin(pitch);
        return new float[]{(float)((u*Math.cos(roll)-h*Math.sin(roll))*scale),
                (float)((u*Math.sin(roll)+h*Math.cos(roll))*scale),(float)d*scale};
    }
    private static FaceSignals.Frame measure(float scale,float yaw,float pitch,float roll,
                                              float x,float y,float wing){
        float[] r=point(-.5f,0,0,scale,yaw,pitch,roll),l=point(.5f,0,0,scale,yaw,pitch,roll);
        float[] tip=point(x,.52f-y,-.38f,scale,yaw,pitch,roll);
        float[] a=point(x+.24f,.55f- y-wing,-.23f,scale,yaw,pitch,roll);
        float[] b=point(x-.24f,.55f-y,-.23f,scale,yaw,pitch,roll);
        float[] f=point(0,0,-1f,1f,yaw,pitch,roll);
        FaceSignals.Frame result=new FaceSignals.Frame();
        result.nose3D(130+r[0],162+r[1],r[2],130+l[0],162+l[1],l[2],
            130+tip[0],162+tip[1],tip[2],130+a[0],162+a[1],a[2],
            130+b[0],162+b[1],b[2],f[0],f[1],f[2]);
        return result;
    }

    public static void main(String[] args){
        FaceSignals follow=new FaceSignals();
        long t=1000L;
        int n=0;
        for(float angle:new float[]{0f,.2f,-.5f,.5f,-.2f})
            for(float tilt:new float[]{0f,-.26f,.39f})
                for(float roll:new float[]{0f,.42f,-.61f})
                    for(float size:new float[]{44f,72f,128f}){
                        FaceSignals.Frame m=measure(size,angle,tilt,roll,0f,0f,0f);
                        follow.accept(m,true,t+=33);
                        close(m.noseX,0);close(m.noseY,0);close(m.sneerL,0);close(m.sneerR,0);
                        n++;
                    }
        FaceSignals.Frame lifted=null;
        for(int i=0;i<4;i++){
            lifted=measure(64f,.4f,-.21f,.31f,-.065f,.07f,.065f);
            follow.accept(lifted,true,t+=33);
        }
        require(lifted.noseX>.75f&&lifted.noseY>.75f,"Nose tip should move up and mirror right");
        require(lifted.sneerL>.85f&&lifted.sneerR==0f,"Left wing only");
        FaceSignals.Frame missing=new FaceSignals.Frame();
        follow.accept(missing,true,t+=500);
        close(missing.noseX,0);close(missing.noseY,0);
        FaceSignals.Frame switched=measure(88f,0f,0f,.1f,.075f,.02f,0f);
        follow.accept(switched,false,t+=33);
        close(switched.noseX,0);close(switched.noseY,0);
        FaceSignals.Frame iris=new FaceSignals.Frame();
        iris.iris(0,0,30,0,10, -5,0);
        iris.iris(50,0,80,0,60,-5,0);
        iris.gaze(-.6f,.60f,0f,0f);
        require(iris.gazeX>.85f&&iris.gazeY>.80f,"Mirror right and up");
        FaceSignals.Frame rotated=new FaceSignals.Frame();
        rotated.iris(0,0,0,30,5,10,0);
        rotated.iris(50,0,50,30,55,10,0);
        rotated.gaze(-.6f,.60f,0f,0f);
        close(rotated.gazeX,iris.gazeX);
        close(rotated.gazeY,iris.gazeY);
        FaceSignals.Frame wink=new FaceSignals.Frame();
        wink.iris(0,0,30,0,10,-5,1);
        wink.iris(50,0,80,0,70,4,0);
        wink.gaze(.61f,-.59f,0,1);
        require(wink.gazeX<-.8f&&wink.gazeY<-.8f,"Ignore occluded iris");
        wink.gaze(.7f,-.6f,1,1);
        close(wink.gazeX,0f);close(wink.gazeY,0f);
        FaceSignals.Frame absent=new FaceSignals.Frame();
        absent.iris(0,0,0,0,0,0,0);
        absent.gaze(.44f,-.5f,0f,0f);
        require(absent.gazeX<-.6f&&absent.gazeY<-.75f,"Blend fallback");
        close(FaceSignals.blink(.10f,.29f,7f),.10f);
        close(FaceSignals.blink(.12f,.048f,0),1f);
        close(FaceSignals.blink(.12f,.048f,50),.12f);
        close(FaceSignals.widened(.95f,.50f,.95f),0);
        require(FaceSignals.widened(.65f,.38f,0f)>.96f,"Open wide");
        require(FaceSignals.brow(.12f,.76f,.0f)>.85f&&FaceSignals.brow(0f,0f,.84f)<-.95f,"Brow up/down");
        System.out.println("OK "+n+" poses · nez local, ailes, regard miroir, iris masqué, paupières, sourcils et reprise");
    }
}
