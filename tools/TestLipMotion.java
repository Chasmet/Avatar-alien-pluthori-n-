package fr.chk.alienlive;

public final class TestLipMotion {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static void tick(LipMotion m,long now,long faceAt,float face,long soundAt,float sound){
        m.update(now,faceAt,true,face,0,0,soundAt,sound,.88f,0,1);
    }
    public static void main(String[] args){
        LipMotion m=new LipMotion();
        for(int i=0;i<20;i++)tick(m,100+i*16,100+i*16,0,100+i*16,1);
        check(m.open==0 && m.round==0,"son ambiant et lèvres fermées");
        tick(m,420,420,.8f,420,1f);
        check(m.open>.45f&&m.round>.2f,"attaque hybride");
        tick(m,436,436,0,436,1f);tick(m,452,436,0,452,1f);
        check(m.open<.02f,"occlusion rapide");
        for(int i=0;i<25;i++)tick(m,468+i*16,436,0,468+i*16,.65f);
        check(Math.abs(m.open-.65f)<.01f,"relais micro");
        for(int i=0;i<20;i++)tick(m,868+i*16,436,.9f,844,.65f);
        check(m.open==0 && m.round==0,"mesures périmées");
        m.configure(LipMotion.FAST,80);
        for(int i=0;i<5;i++)tick(m,1300+i*16,1300+i*16,.8f,0,0);
        check(m.open==0,"retard de sortie");
        tick(m,1380,1380,.8f,0,0);
        check(m.open>.55f&&m.open<.8f,"première pose décalée");
        m.reset();tick(m,1400,0,0,0,0);check(m.open==0,"pause");
        m.configure(LipMotion.NATURAL,0);
        m.update(1500,0,false,0,0,0,1500,.9f,1,1,0);
        check(m.open==0&&m.wide==0&&m.round==0,"bruit sans confiance");
        m.update(1516,1516,true,.8f,0,.7f,0,0,0,0,0);
        check(m.wide>.3f&&m.open>.4f,"caméra seule");
        float natural=m.open;
        m.configure(LipMotion.SOFT,0);tick(m,1550,1550,.8f,0,0);
        check(m.open<natural,"profil doux");
        m.configure(LipMotion.FAST,0);tick(m,1550,1550,.8f,0,0);
        check(m.open>natural,"profil rapide");
        for(int i=0;i<200;i++){
            long now=1600+i*17L;
            m.update(now,now,false,1.5f,-1,Float.NaN,now,1.3f,1f,1f,2);
            check(m.open>=0&&m.open<=1&&m.round+m.wide<=1.01f,"limites de déformation");
        }
        System.out.println("OK — caméra, voix, fermeture, reprise, bruit, profils, décalage et pause");
    }
}
