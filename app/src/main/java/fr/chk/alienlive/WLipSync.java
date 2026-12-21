package fr.chk.alienlive;

import java.util.Arrays;

/**
 * Android/Java port of wLipSync's 16 kHz MFCC and cosine profile classifier.
 * Upstream github.com/mrxz/wLipSync, MIT, see assets/licenses/wLipSync.txt.
 * Works on the original mono PCM stream before the voice effect. All FFT and
 * filter workspaces are allocated once. Only published poses cross threads.
 */
final class WLipSync {
    private static final int RATE=16000, WINDOW=1024, BANDS=30, MFCC=12, TAPS=48;
    private static final int HOP=256, PHASES=32; // 16 ms hop, 64 ms spectral window
    private static final String LABELS="AIUEOS";
    private static final String[] NAMES={"A","I","U","E","O","S"};
    static final class Pose {
        static final Pose REST=new Pose(0f,0f,0f,"",0f);
        final float open,round,wide;
        final String vowel;
        /** Heuristic reliability of the current sound, not a phoneme probability. */
        final float confidence;
        Pose(float open,float round,float wide,String vowel){
            this(open,round,wide,vowel,vowel.isEmpty()?0f:1f);
        }
        Pose(float open,float round,float wide,String vowel,float confidence){
            this.open=open; this.round=round; this.wide=wide; this.vowel=vowel;
            this.confidence=confidence;
        }
    }

    private final int sampleRate;
    // Keep an extra copy of the input delay line for contiguous FIR reads.
    private final float[] history=new float[TAPS*2], ring=new float[WINDOW];
    private final float[][] lowPass=new float[PHASES][TAPS];
    private final float[] hamming=new float[WINDOW], undoEmphasis=new float[WINDOW/2+1];
    private final float[] power=new float[WINDOW/2+1], smoothed=new float[NAMES.length];
    private final float dcPole;
    private float rawPrevious, filtered, hopEnergy, noiseRms=.0015f, voiceRms=.045f;
    private int historyAt, resamplePhase, voicedTail;
    private final float[] real=new float[WINDOW], imaginary=new float[WINDOW];
    private final float[] cos=new float[WINDOW/2],sin=new float[WINDOW/2];
    private final int[] reversed=new int[WINDOW];
    private final float[][] mel=new float[BANDS][WINDOW/2+1], dct=new float[MFCC][BANDS];
    private final int[] firstBin=new int[BANDS],lastBin=new int[BANDS];
    private final float[] bands=new float[BANDS], features=new float[MFCC], weights=new float[6];
    private final float[] referenceNorm=new float[LipProfile.CENTERS.length];
    private int write,since;
    private volatile Pose latest=Pose.REST;

    WLipSync(int sampleRate){
        if(sampleRate<RATE)throw new IllegalArgumentException("Expected 16 kHz or higher");
        this.sampleRate=sampleRate;
        dcPole=(float)Math.exp(-2*Math.PI*65/sampleRate);
        // Anti-alias once when a new 16 kHz sample arrives. A fractional delay
        // avoids the timing jitter of rounding each 44.1 kHz position down.
        double cutoff=7500d/sampleRate;
        for(int p=0;p<PHASES;p++){
            double sum=0;
            for(int i=0;i<TAPS;i++){
                double x=i-(TAPS-1)*.5+p/(double)PHASES;
                double sinc=x==0?2*cutoff:Math.sin(2*Math.PI*cutoff*x)/(Math.PI*x);
                lowPass[p][i]=(float)(sinc*(.54-.46*Math.cos(2*Math.PI*i/(TAPS-1))));
                sum+=lowPass[p][i];
            }
            for(int i=0;i<TAPS;i++)lowPass[p][i]/=sum;
        }
        for(int k=0;k<undoEmphasis.length;k++){
            undoEmphasis[k]=(float)(1/(1+.97*.97-1.94*Math.cos(2*Math.PI*k/WINDOW)));
        }
        for(int i=0;i<WINDOW;i++){
            reversed[i]=Integer.reverse(i) >>> (32-10);
            hamming[i]=(float)(.54-.46*Math.cos(2*Math.PI*i/(WINDOW-1)));
        }
        for(int i=0;i<WINDOW/2;i++){
            cos[i]=(float)Math.cos(-2*Math.PI*i/WINDOW);
            sin[i]=(float)Math.sin(-2*Math.PI*i/WINDOW);
        }
        double melStep=Math.log1p(RATE/1400d)/(BANDS+1);
        for(int b=0;b<BANDS;b++){
            double lo=700*Math.expm1(b*melStep), mid=700*Math.expm1((b+1)*melStep);
            double hi=700*Math.expm1((b+2)*melStep);
            firstBin[b]=(int)Math.ceil(lo*WINDOW/RATE)+1;
            lastBin[b]=Math.min(WINDOW/2,(int)Math.floor(hi*WINDOW/RATE));
            for(int k=firstBin[b];k<=lastBin[b];k++){
                double hz=k*(double)RATE/WINDOW;
                mel[b][k]=(float)(2*Math.min((hz-lo)/(mid-lo),(hi-hz)/(hi-mid))/(hi-lo));
            }
            for(int c=0;c<MFCC;c++)dct[c][b]=(float)Math.cos(Math.PI*(b+.5)*(c+1)/BANDS);
        }
        for(int i=0;i<referenceNorm.length;i++){
            double squared=0;
            for(float v:LipProfile.CENTERS[i])squared+=v*v;
            referenceNorm[i]=(float)Math.sqrt(squared);
        }
    }
    Pose pose(){return latest;}
    void accept(short[] pcm,int count){acceptBlock(pcm,count);}
    /** Returns true only if this block completed a new analysis hop. */
    boolean acceptBlock(short[] pcm,int count){
        boolean updated=false;
        for(int i=0;i<count;i++){
            float raw=pcm[i]/32768f;
            filtered=raw-rawPrevious+dcPole*filtered;
            rawPrevious=raw;
            history[historyAt]=history[historyAt+TAPS]=filtered;
            if(++historyAt==TAPS)historyAt=0;
            resamplePhase+=RATE;
            if(resamplePhase<sampleRate)continue;
            resamplePhase-=sampleRate;
            float[] taps=lowPass[resamplePhase*PHASES/RATE];
            float sample=0;
            for(int j=0;j<TAPS;j++)sample+=taps[j]*history[historyAt+j];
            ring[write]=sample;
            write=(write+1)&(WINDOW-1);
            hopEnergy+=sample*sample;
            if(++since==HOP){
                analyze((float)Math.sqrt(hopEnergy/HOP));
                since=0;hopEnergy=0f;updated=true;
            }
        }
        return updated;
    }

    void reset(){
        Arrays.fill(history,0f);Arrays.fill(ring,0f);
        write=since=historyAt=resamplePhase=voicedTail=0;
        rawPrevious=filtered=hopEnergy=0f;
        noiseRms=.0015f;voiceRms=.045f;
        latest=Pose.REST;
    }
    private void quiet(float rms){
        float target=Math.min(.012f,rms);
        noiseRms+=(target-noiseRms)*(target<noiseRms?.22f:.06f);
        latest=Pose.REST;
    }

    private void analyze(float rms){
        // The last 16 ms, not the whole FFT, determine closure at a syllable end.
        float gate=Math.max(.0028f,noiseRms*(latest==Pose.REST?2.1f:1.55f));
        if(voicedTail>0)voicedTail--;
        if(rms<=gate){quiet(rms);return;}
        float previous=0f;
        for(int i=0;i<WINDOW;i++){
            float sample=ring[(write+i)&(WINDOW-1)];
            real[reversed[i]]=(sample-.97f*previous)*hamming[i];
            previous=sample;
        }
        fft();
        // Undo pre-emphasis for the energy tests only. MFCC still uses the
        // calibrated pre-emphasized spectrum from the original profile.
        float sumPower=0, voicePower=0, low=0, mid=0, second=0, upper=0;
        int strongest=0;
        for(int k=0;k<=WINDOW/2;k++){
            float mag2=real[k]*real[k]+imaginary[k]*imaginary[k];
            real[k]=(float)Math.sqrt(mag2);
            float v=power[k]=mag2*undoEmphasis[k];
            sumPower+=v;
            if(v>power[strongest])strongest=k;
            int hz=k*RATE/WINDOW;
            if(hz<155 || hz>4100)continue;
            voicePower+=v;
            if(hz<450)low+=v;
            else if(hz<670)mid+=v;
            else if(hz<1080)second+=v;
            else if(hz>1650)upper+=v;
        }
        float dominant=0f;
        for(int k=Math.max(0,strongest-2);k<=Math.min(WINDOW/2,strongest+2);k++)
            dominant+=power[k];
        // Reject low rumble, an isolated pure tone and broad stationary hiss.
        // A brief fricative may follow a voiced sound without reopening the jaw.
        if(voicePower<=.05f*sumPower || dominant>.985f*sumPower){quiet(rms);return;}
        boolean diffuse=power[strongest]<.045f*sumPower;
        if(diffuse && voicedTail==0){quiet(rms);return;}
        for(int b=0;b<BANDS;b++){
            double total=0;
            for(int k=firstBin[b];k<=lastBin[b];k++)total+=mel[b][k]*real[k];
            bands[b]=(float)(10*Math.log10(Math.max(1e-12,total)));
        }
        double norm=0;
        for(int c=0;c<MFCC;c++){
            float sum=0;
            for(int b=0;b<BANDS;b++)sum+=dct[c][b]*bands[b];
            features[c]=sum;norm+=sum*sum;
        }
        norm=Math.sqrt(norm);
        Arrays.fill(weights,0);
        for(int row=0;row<referenceNorm.length;row++){
            double dot=0;
            for(int c=0;c<MFCC;c++)dot+=features[c]*LipProfile.CENTERS[row][c];
            double similarity=Math.max(0, dot/Math.max(1e-9,norm*referenceNorm[row]));
            int label=LABELS.indexOf(LipProfile.LABELS.charAt(row));
            weights[label]=Math.max(weights[label],(float)similarity);
        }
        float peak=0f;
        for(float weight:weights)peak=Math.max(peak,weight);
        if(peak<.25f){quiet(rms);return;}
        float total=0f;
        // Less winner-takes-all at boundaries between two vowel profiles.
        for(int i=0;i<weights.length;i++){
            weights[i]=(float)Math.pow(weights[i]/peak,32);
            total+=weights[i];
        }
        for(int i=0;i<weights.length;i++)weights[i]/=total;
        // Low first and second formants support rounded vowels. Only correct
        // the template when both bands are strong and upper energy is low.
        float rounded=clamp(((low+mid)/voicePower-.22f)*6f)
            *clamp((second/voicePower-.10f)*9f)*clamp((.36f-upper/voicePower)*10f);
        if(rounded>0f){
            float uShare=clamp((low/(low+mid)-.23f)*1.85f);
            float blend=.84f*rounded;
            for(int i=0;i<weights.length;i++)weights[i]*=1f-blend;
            weights[2]+=blend*uShare;
            weights[4]+=blend*(1f-uShare);
        }
        // A high second formant instead favours spread vowels (I, E).
        float spread=clamp(((low+mid)/voicePower-.22f)*6f)
            *clamp((.20f-second/voicePower)*10f)*clamp((upper/voicePower-.27f)*9f);
        if(spread>0f){
            float iShare=clamp((low/(low+mid)-.23f)*1.85f);
            float blend=.84f*spread;
            for(int i=0;i<weights.length;i++)weights[i]*=1f-blend;
            weights[1]+=blend*iShare;
            weights[3]+=blend*(1f-iShare);
        }
        if((diffuse && weights[5]<.5f)||(weights[5]>=.5f && voicedTail==0)){
            quiet(rms);return;
        }
        if(!diffuse && weights[5]<.5f)voicedTail=4;
        voiceRms=Math.max(.032f,Math.max(voiceRms*.982f,Math.min(.10f,rms)));
        float volume=(float)Math.sqrt(clamp((rms-gate)/Math.max(.008f,voiceRms-gate)));
        int best=0;
        float hold=latest==Pose.REST?0f:.22f;
        for(int k=0;k<weights.length;k++){
            smoothed[k]=hold*smoothed[k]+(1f-hold)*weights[k];
            if(smoothed[k]>smoothed[best])best=k;
        }
        float certainty=clamp((peak-.20f)*1.8f)*(.52f+.48f*smoothed[best])
            *clamp((rms-gate)/(gate*2f));
        float a=smoothed[0],i=smoothed[1],u=smoothed[2],e=smoothed[3],o=smoothed[4];
        latest=new Pose(volume*(a+.22f*i+.28f*u+.49f*e+.67f*o+.075f*smoothed[5]),
            volume*(u+.78f*o),volume*(i+.68f*e),NAMES[best],certainty);
    }
    private static float clamp(float v){return Math.max(0f,Math.min(1f,v));}
    private void fft(){
        Arrays.fill(imaginary,0);
        for(int half=1;half<WINDOW;half*=2){
            int stride=WINDOW/(2*half);
            for(int start=0;start<WINDOW;start+=2*half){
                for(int j=0;j<half;j++){
                    int a=start+j,b=a+half,k=j*stride;
                    float re=real[b]*cos[k]-imaginary[b]*sin[k], im=real[b]*sin[k]+imaginary[b]*cos[k];
                    real[b]=real[a]-re;imaginary[b]=imaginary[a]-im;
                    real[a]+=re;imaginary[a]+=im;
                }
            }
        }
    }
}
