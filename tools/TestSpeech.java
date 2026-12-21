package fr.chk.alienlive;

import java.util.Arrays;
import java.util.Random;

/** Offline PCM checks. No microphone, Android runtime or network required. */
public final class TestSpeech {
    /** Band-pass filters excited by a synthetic glottal pulse train. */
    static short[] vowel(int rate, int... centers){
        double[] gain={1,.63,.29},width={90,120,160};
        double[] a1=new double[3],a2=new double[3],b0=new double[3],s1=new double[3],s2=new double[3];
        for(int k=0;k<3;k++){
            double beta=Math.tan(Math.PI*width[k]/(double)rate);
            double g=1/(1+beta);
            a1[k]=-2*g*Math.cos(2*Math.PI*centers[k]/(double)rate);
            a2[k]=2*g-1;b0[k]=1-g;
        }
        double[] raw=new double[rate/5];
        double max=0;
        for(int i=0;i<raw.length;i++){
            double impulse=i%Math.round(rate/137.8125f)==0?1:0;
            for(int k=0;k<3;k++){
                double output=b0[k]*impulse+s1[k];
                s1[k]=-a1[k]*output+s2[k];s2[k]=-b0[k]*impulse-a2[k]*output;
                raw[i]+=gain[k]*output;
            }
            max=Math.max(max,Math.abs(raw[i]));
        }
        short[] pcm=new short[raw.length];
        for(int i=0;i<raw.length;i++)pcm[i]=(short)(14000*raw[i]/max);
        return pcm;
    }

    private static void require(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }

    private static void test(int rate) {
        WLipSync lips=new WLipSync(rate);
        short[] a=vowel(rate,800,1200,2700), i=vowel(rate,320,2300,3000);
        short[] e=vowel(rate,570,2000,2700);
        short[] u=vowel(rate,350,900,2300), o=vowel(rate,530,900,2500);
        short[] silence=new short[rate/5], noise=silence.clone(), hum=silence.clone();
        Random random=new Random(82);
        for(int n=0;n<noise.length;n++){
            noise[n]=(short)(random.nextInt(2401)-1200);
            hum[n]=(short)(3200*Math.sin(2*Math.PI*60*n/rate));
        }
        String[] expected={"A","I","U","O","E"};
        int j=0;
        for(short[] signal:new short[][]{a,i,u,o,e}){
            lips.accept(signal,signal.length);
            WLipSync.Pose p=lips.pose();
            require(expected[j].equals(p.vowel),rate+" Hz expected "+expected[j]+", got "+p.vowel);
            require(p.confidence>.15f && p.confidence<=1f,"invalid confidence");
            if(j==0)require(p.open>.7f,"A must open");
            if(j==1||j==4)require(p.wide>p.open,"I/E must spread");
            if(j==2||j==3)require(p.round>.45f,"U/O must round");
            j++;
        }
        lips.accept(silence,rate*40/1000);
        require(lips.pose()==WLipSync.Pose.REST,"did not close within 40 ms of silence");
        for(short[] signal:new short[][]{silence,noise,hum}){
            lips.reset();
            for(int start=0;start<signal.length;start+=rate/100){
                int end=Math.min(signal.length,start+rate/100);
                lips.accept(Arrays.copyOfRange(signal,start,end),end-start);
                require(lips.pose()==WLipSync.Pose.REST,
                    rate+" Hz silence, noise or hum moved lips at "+start);
            }
        }
        lips.reset();
        require(!lips.acceptBlock(a,rate/100),"published before first 16 ms hop");
        lips.accept(Arrays.copyOfRange(a,rate/100,rate/25),rate/25-rate/100);
        require(lips.pose().open>.5f,"slow onset");
        lips.reset();
        require(lips.pose()==WLipSync.Pose.REST && lips.pose().confidence==0f,"stale pose after reset");
        // Reading the same PCM with different AudioRecord block sizes must agree.
        lips.accept(a,a.length);
        WLipSync.Pose ref=lips.pose();
        lips.reset();
        for(int start=0;start<a.length;){
            int end=Math.min(a.length,start+1+random.nextInt(512));
            lips.accept(Arrays.copyOfRange(a,start,end),end-start);
            start=end;
        }
        require(lips.pose().open==ref.open && lips.pose().confidence==ref.confidence,"block-size drift");
        System.out.println("OK "+rate+" Hz: A I U O E, onset, closure, noise, hum, reset, chunking");
    }
    public static void main(String[] args) {
        for(int rate:new int[]{44100,48000,16000})test(rate);
    }
}
