package fr.chk.alienlive;

public final class TestLiveFraming {
    public static void main(String[] args) {
        float[] r=new float[4];
        int tested=0;
        for(int scene=11;scene<=40;scene++){
            float min=0,max=-Float.MAX_VALUE;
            for(int h:new int[]{410,720,1280,1600}){
                for(long ms=0;ms<22000;ms+=151){
                    for(int edge=0;edge<=1;edge++){
                        LiveFraming.place(720,h,502,1016,scene,ms,edge,1-edge,true,r);
                        if(!(r[0]<=.01f&&r[1]<=.01f&&r[2]>=719.99f&&r[3]>=h-.01f))
                            throw new AssertionError("Bord vide "+scene);
                        if(Math.abs((r[2]-r[0])/(r[3]-r[1])-502f/1016f)>.0001f)
                            throw new AssertionError("Image déformée");
                        if(h==1280&&edge==0){min=Math.min(min,r[0]);max=Math.max(max,r[0]);}
                        tested++;
                    }
                }
            }
            if(max-min<17)throw new AssertionError("Travelling invisible "+scene);
            LiveFraming.place(720,1280,502,1016,scene,0,0,1,false,r);
            float x=r[0],y=r[1];
            LiveFraming.place(720,1280,502,1016,scene,1900,1,0,false,r);
            if(x!=r[0]||y!=r[1])throw new AssertionError("Mode fixe");
        }
        System.out.println("OK "+tested+" cadrages · 30 scènes et 4 formats");
    }
}
