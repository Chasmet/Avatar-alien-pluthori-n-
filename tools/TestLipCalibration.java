package fr.chk.alienlive;

import static fr.chk.alienlive.LipCalibrationCapture.Result.*;

public final class TestLipCalibration {
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    private static LipCalibrationCapture.Result pose(LipCalibrationCapture c, long t, boolean open, float... s) {
        c.begin(open,t);
        for (int i=0;i<4;i++) require(c.add(t+i*90,s[i],true)==WAITING);
        return c.add(t+360,s[4],true);
    }
    public static void main(String[] args) {
        LipCalibrationCapture c=new LipCalibrationCapture();
        c.begin(false,100);
        for (int i=0;i<8;i++) require(c.add(100+i*100,.01f,false)==WAITING);
        require(c.add(2300,0f,true)==LOST && !c.needsOpen());
        require(pose(c,3000,false,.33f,.34f,.33f,.35f,.31f)==NOT_CLOSED);
        require(pose(c,4000,false,.02f,.01f,.25f,.31f,.16f)==UNSTABLE);
        require(pose(c,5000,false,.02f,.04f,.03f,.99f,.03f)==REST);
        require(c.needsOpen() && c.rest()==.03f);
        require(pose(c,6000,true,.13f,.12f,.15f,.14f,.15f)==NOT_OPEN);
        require(c.needsOpen() && c.open()<0f);
        require(pose(c,7000,true,.61f,.63f,.60f,.62f,.60f)==OPEN);
        require(!c.needsOpen() && c.open()==.61f && !c.running());
        c.reset();
        c.begin(false,8000);
        for(int i=0;i<4;i++) require(c.add(8000+i*90,.02f,true)==WAITING);
        require(c.add(8370,Float.NaN,true)==WAITING);
        require(c.add(8390,0f,true)==WAITING);
        require(c.add(8890,0f,true)==WAITING);
        require(c.add(8970,0f,true)==WAITING);
        require(c.add(8920,.5f,true)==WAITING);
        c.reset();
        require(!c.needsOpen() && !c.running() && c.add(9000,.5f,true)==WAITING);
        c.begin(false,10000);
        for(int i=0;i<350;i++) require(c.add(10000+i,.02f,true)==WAITING);
        require(c.add(10352,.01f,true)==REST);
        System.out.println("OK calibration : médiane, stabilité, amplitude, perte de suivi et reprise");
    }
}
