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
    private static LipCalibrationCapture.Result hold(LipCalibrationCapture c,long t,float... values) {
        for(int i=0;i<values.length-1;i++)require(c.add(t+i*90,values[i],true)==WAITING);
        return c.add(t+90*(values.length-1),values[values.length-1],true);
    }
    private static void testGuide() {
        LipCalibrationCapture c=new LipCalibrationCapture();
        c.beginGuided(100);
        require(c.guiding()&&c.progress()==0&&c.lossDeadline()==0);
        require(c.add(150,.3f,true)==WAITING&&c.progress()==0);
        // Une courte occultation et une mesure aberrante ne polluent pas le repos.
        require(c.add(200,.022f,true)==WAITING);
        require(c.add(230,.021f,true)==WAITING);
        require(c.add(240,Float.NaN,true)==WAITING);
        require(c.add(250,0f,false)==WAITING);
        require(hold(c,400,.018f,.9f,.020f)==REST&&c.progress()==100);
        require(c.add(610,.09f,true)==WAITING&&c.progress()==100);
        // Une faible amplitude stable suffit quand le niveau de bruit est bas.
        require(hold(c,700,.16f,.165f,.17f,.17f,.16f)==CHECK_RETURN);
        require(c.guiding()&&c.progress()==200&&c.open()<0f);
        require(c.add(1100,.166f,true)==WAITING&&c.progress()==200);
        require(hold(c,1200,.08f,.08f,.08f,.08f,.08f)==WAITING);
        require(c.open()<0f&&c.guiding());
        require(hold(c,1700,.02f,.025f,.02f,.021f,.02f)==OPEN);
        require(!c.running()&&!c.needsOpen()&&c.open()==.165f);
        require(c.rest()>.022f&&c.rest()<.035f);
        // Après une perte prolongée il faut une nouvelle paire complète.
        c.beginGuided(3000);
        require(hold(c,3100,.02f,.02f,.02f,.02f,.02f)==REST);
        require(c.add(3500,.2f,true)==WAITING&&c.lossDeadline()==3500+LipCalibrationCapture.LOSS_MS);
        require(c.add(5200,.2f,true)==LOST&&!c.guiding()&&c.rest()<0);
        c.beginGuided(6000);
        require(c.add(6000+LipCalibrationCapture.GUIDE_STEP_MS,.01f,true)==LOST);
        // Bruit de fond élevé, reprise à une ouverture plus nette, annulation.
        c.beginGuided(15000);
        require(hold(c,15000,.02f,.03f,.06f,.08f,.09f)==REST);
        require(hold(c,15500,.20f,.20f,.20f,.20f,.20f)==WAITING);
        require(hold(c,16000,.35f,.48f,.55f,.70f,.77f)==WAITING);
        require(hold(c,16500,.55f,.53f,.52f,.54f,.56f)==CHECK_RETURN);
        c.reset();
        require(!c.guiding()&&!c.needsOpen()&&c.open()<0f);
        System.out.println("OK guide : petite ouverture, retour obligatoire, occultation, bruit, délais");
    }
    public static void main(String[] args) {
        testGuide();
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
