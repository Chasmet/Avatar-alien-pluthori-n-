package fr.chk.alienlive;

/**
 * Vocodeur à porteuse synthétique, PCM mono 44,1 kHz.
 * Seule l'énergie par bande du micro sert à la synthèse. Ni ses échantillons,
 * ni sa phase, ni une piste de contrôle ne sont mélangés à la sortie.
 * Fenêtres de Hann superposées à 75 %, sans allocation sur le chemin audio.
 */
final class AlienVoiceProcessor {
    static final int RATE=44100;
    private static final int N=1024, HOP=N/4, HALF=N/2, MASK=N-1;
    static final int LATENCY_SAMPLES=N;
    private static final float[] FUNDAMENTAL={110,140,134,182,156,98,123,128};
    private static final float[] SCALE={.85f,.91f,1.10f,1.16f,.98f,.80f,.88f,.94f};
    private static final float[] PULSE_MOD={23,12,53,7,37,29,44,5};
    private static final float[] METAL={.25f,.14f,.66f,.28f,.55f,.29f,.51f,.35f};
    private static final double TAU=2*Math.PI;
    private final float[] mic=new float[N], pulse=new float[N], breath=new float[N], sum=new float[N];
    private final float[] real=new float[N],imag=new float[N],cr=new float[N],ci=new float[N];
    private final float[] window=new float[N],cos=new float[HALF],sin=new float[HALF];
    private final int[] reverse=new int[N];
    private final float[] spectrum=new float[HALF+1],smooth=new float[HALF+1];
    // Énergie répartie dans le cycle pour réduire le facteur de crête des impulsions.
    private static final int TABLE=2048;
    private static final float[] WAVE=makeTable();
    private static float[] makeTable(){
        float[] wave=new float[TABLE];
        for(int k=1;k<=92;k++){
            double phase=k*k*.024;
            for(int i=0;i<TABLE;i++)wave[i]+=(float)(Math.sin(TAU*k*i/TABLE+phase)*.147);
        }
        return wave;
    }
    private int index,random=930125;
    private float old,hp,rms2,drive,gain=2f,pitch,shift,texture,lfo,mod;
    private double phase;
    AlienVoiceProcessor(){
        for(int i=0;i<N;i++){
            reverse[i]=Integer.reverse(i)>>>22;
            window[i]=(float)(.5-.5*Math.cos(TAU*i/N));
            if(i<HALF){
                cos[i]=(float)Math.cos(TAU*i/N);
                sin[i]=(float)Math.sin(TAU*i/N);
            }
        }
    }

    private static float unit(float x){return x>0?Math.min(x,1f):0;}
    void process(short[] input,short[] output,int count,int preset,float depth,float mix){
        int mode=Math.min(FUNDAMENTAL.length-1,Math.max(0,preset));
        float d=unit(depth),t=unit(mix);
        float target=FUNDAMENTAL[mode]*(1f-.23f*(d-.45f));
        float warp=1f+(SCALE[mode]-1f)*(.58f+.62f*d);
        if(pitch==0){pitch=target;shift=warp;texture=t;}
        for(int i=0;i<count;i++){
            float x=input[i]/32768f;
            hp=x-old+.989f*hp;
            old=x;
            mic[index]=hp;
            rms2+=.002f*(hp*hp-rms2);
            // Intonation issue de l'intensité de la phrase, hauteur indépendante du locuteur.
            if((index&63)==0){
                float energy=unit((float)Math.sqrt(rms2)*10);
                drive+=(energy-drive)*.048f;
                pitch+=.05f*(target*(.958f+.117f*drive+.017f*(float)Math.sin(lfo))-pitch);
                shift+=.055f*(warp-shift);
                texture+=.055f*(t-texture);
                lfo+=.0105f;
                if(lfo>=TAU)lfo-=TAU;
            }
            phase+=pitch*TABLE/RATE;
            if(phase>=TABLE)phase-=TABLE;
            int k=(int)phase;
            float v=WAVE[k]+(WAVE[(k+1)&(TABLE-1)]-WAVE[k])*(float)(phase-k);
            mod+=PULSE_MOD[mode]*TABLE/RATE;
            if(mod>=TABLE)mod-=TABLE;
            int m=(int)mod;
            float oscillation=sin[(m>>>1)&(HALF-1)]*(m<1024?1f:-1f);
            pulse[index]=v*(1f+METAL[mode]*texture*oscillation);
            random^=random<<13;random^=random>>>17;random^=random<<5;
            breath[index]=random*8.06549e-10f; // uniforme, variance unitaire
            float y=sum[index];
            sum[index]=0;
            index=(index+1)&MASK;
            if((index&(HOP-1))==0)synthesize();
            float peak=Math.abs(y);
            // Coude doux au-dessus de -5 dBFS, avec réserve pour l'encodage.
            if(peak>.56f)y=Math.copySign(.56f+.38f*(peak-.56f)/(.38f+peak-.56f),y);
            output[i]=(short)(y*32767f);
        }
    }

    private void synthesize(){
        float power=0;
        for(int i=0;i<N;i++){
            int p=(index+i)&MASK;
            float w=window[i];
            real[i]=mic[p]*w;imag[i]=0;power+=real[i]*real[i];
            // Une seule transformée pour les deux excitations réelles.
            cr[i]=pulse[p]*w;ci[i]=breath[p]*w;
        }
        float rms=(float)Math.sqrt(power/(N*.375f));
        float gate=unit((rms-.00030f)/.0020f);
        float desired=Math.min(9f,.143f/(.016f+rms));
        gain+=(desired-gain)*(desired<gain?.62f:.045f);
        if(gate==0)return;
        fft(real,imag,false);
        fft(cr,ci,false);
        float low=0,high=0;
        for(int i=0;i<=HALF;i++){
            float e=real[i]*real[i]+imag[i]*imag[i];
            spectrum[i]=e;
            if(i<45)low+=e;
            else if(i<200)high+=e;
        }
        // Lisser l'espacement des harmoniques et garder les pics des voyelles.
        for(int i=0;i<=280;i++){
            int width=3+Math.min(7,i/25);
            float e=0;
            for(int j=-width;j<=width;j++)
                e+=spectrum[Math.abs(i+j)]*(width+1-Math.abs(j));
            smooth[i]=e/((width+1)*(width+1));
        }
        float fricative=unit((high/(high+low+1e-10f)-.15f)*1.8f);
        // Une voix plus grave garde des consonnes dans leur bande de présence.
        float level=gain*gate/((float)Math.sqrt(N*.375f)*1.5f);
        for(int i=1;i<240;i++){
            float hz=i*(RATE/(float)N);
            float presence=unit((hz-900)/1600);
            float source=i/(shift+(1-shift)*unit((hz-1800)/3600)*.89f);
            int k=(int)source;
            float e=smooth[k]+(smooth[k+1]-smooth[k])*(source-k);
            float amplitude=(float)Math.sqrt(e)*level*(.93f+.47f*presence)
                *unit((hz-50)/115)*unit((9900-hz)/1800);
            float noise=unit(.005f+.027f*(1-texture)+unit((hz-2000)/2200)*.90f+fricative*.88f);
            float p=(float)Math.sqrt(1-noise),b=(float)Math.sqrt(noise);
            int mirror=N-i;
            float re=.5f*((cr[i]+cr[mirror])*p+(ci[i]+ci[mirror])*b)*amplitude;
            float im=.5f*((ci[i]-ci[mirror])*p+(cr[mirror]-cr[i])*b)*amplitude;
            real[i]=real[mirror]=re;
            imag[i]=im;imag[mirror]=-im;
        }
        real[0]=imag[0]=0;
        for(int i=240;i<=N-240;i++)real[i]=imag[i]=0;
        fft(real,imag,true);
        for(int i=0;i<N;i++)sum[(index+i)&MASK]+=real[i]*window[i]/N;
    }

    private void fft(float[] re,float[] im,boolean inverse){
        for(int i=0;i<N;i++){
            int j=reverse[i];
            if(j>i){
                float x=re[i],y=im[i];
                re[i]=re[j];im[i]=im[j];re[j]=x;im[j]=y;
            }
        }
        for(int half=1;half<N;half<<=1){
            int stride=HALF/half;
            for(int base=0;base<N;base+=half*2){
                for(int j=base,k=0;j<base+half;j++,k+=stride){
                    int q=j+half;
                    float c=cos[k],s=inverse?sin[k]:-sin[k];
                    float x=c*re[q]-s*im[q],y=c*im[q]+s*re[q];
                    re[q]=re[j]-x;im[q]=im[j]-y;
                    re[j]+=x;im[j]+=y;
                }
            }
        }
    }
}
