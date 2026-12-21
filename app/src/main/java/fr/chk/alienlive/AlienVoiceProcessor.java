package fr.chk.alienlive;

/**
 * Resynthèse source-filtre. Le micro commande l'articulation, le voisement et
 * la courbe relative de la phrase. La source sonore est toujours synthétique,
 * y compris au démarrage et quand les deux curseurs sont au minimum.
 * PCM mono à 44,1 kHz, pas de 5,8 ms. Aucun objet créé dans la boucle audio.
 */
final class AlienVoiceProcessor {
    static final int RATE=44100;
    private static final int N=1024, HOP=N/4, HALF=N/2, MASK=N-1;
    static final int LATENCY_SAMPLES=N;
    private static final double TAU=2*Math.PI;

    private static final class Timbre {
        final float hz,melody,low,mid,chest,edge,air,rough,vibrato,interval,doublet;
        Timbre(int hz, float melody, float low, float mid, float chest, float edge,
               float air, float rough, float vibrato, float interval, float doublet){
            this.hz=hz;this.melody=melody;this.low=low;this.mid=mid;this.chest=chest;
            this.edge=edge;this.air=air;this.rough=rough;this.vibrato=vibrato;
            this.interval=interval;this.doublet=doublet;
        }
    }

    // Hauteur, expressivité, deux zones de résonance, poitrine, présence,
    // souffle, alternance des plis, vibrato, intervalle et niveau du second larynx.
    private static final Timbre[] VOICES={
        new Timbre( 87,.78f,.85f,.92f,1.26f,.96f,.012f,.09f,.005f,1.495f,.12f), // Abyssale
        new Timbre(124,1.04f,.93f,.96f,1.12f,1.12f,.004f,.02f,.003f,1,0),    // Souverain
        new Timbre(108,.72f,.91f,1.05f,1.05f,1.16f,.013f,.18f,.009f,1.504f,.31f), // Annunaki
        new Timbre(169,.91f,1.05f,1.07f,.91f,1.08f,.23f,.01f,.018f,1.009f,.35f), // Spectrale
        new Timbre(141,.18f,.96f,1.01f,.91f,1.14f,.003f,0,0,1.998f,.32f), // Androïde
        new Timbre( 77,.70f,.80f,.89f,1.32f,.92f,.009f,.26f,.002f,1,0), // Colosse
        new Timbre(117,.89f,1.01f,1.10f,.92f,1.27f,.052f,.46f,.006f,1,0), // Reptilien
        new Timbre(147,1.10f,.94f,.95f,1.16f,1.03f,.021f,.02f,.014f,.752f,.22f), // Oracle
        new Timbre( 99,.62f,.90f,.94f,1.09f,.91f,.38f,.06f,.004f,1,0), // Ombre
        new Timbre(181,1.30f,.96f,1.14f,.97f,1.18f,.018f,.06f,.025f,1.339f,.26f), // Alien
        new Timbre(205,1.16f,1.07f,1.05f,1.07f,1.01f,.043f,.01f,.021f,1,0), // Sirène
        new Timbre(130,.52f,1.02f,.98f,.54f,1.32f,.008f,.12f,.002f,1,0), // Sentinelle
        new Timbre(102,1.09f,.88f,.99f,1.19f,1.10f,.007f,.34f,.023f,2.01f,.14f), // Chaman
        new Timbre(194,.83f,1.11f,1.12f,.89f,1.20f,.01f,0,.008f,1.498f,.27f), // Cristal
        new Timbre( 83,.44f,.83f,1.04f,1.23f,1.06f,.095f,.19f,.012f,1.231f,.44f) // Néant
    };

    /** Impulsions glottiques à position fractionnaire et phase continue.
     * Quelques cellules passe-tout étalent la fermeture pour adoucir les crêtes. */
    private static final class Larynx {
        private float cycle,tail,polarity=1f,flutter;
        private final float[] state=new float[7];
        float sample(float hz,float roughness,float jitter){
            float impulse=tail;
            tail=0;
            float step=hz*(1+flutter)/RATE;
            cycle+=step;
            if(cycle>=1){
                cycle-=1;
                polarity=-polarity;
                flutter=jitter;
                float a=(float)Math.sqrt(RATE/hz)*(1f+polarity*roughness);
                impulse=a*cycle/step;
                tail=a-impulse;
            }
            for(int i=0;i<state.length;i++){
                float next=state[i]-.873f*impulse;
                state[i]=impulse+.873f*next;
                impulse=next;
            }
            return impulse;
        }
    }

    private final Larynx main=new Larynx(),second=new Larynx();
    private final float[] mic=new float[N], pulse=new float[N], breath=new float[N], sum=new float[N];
    private final float[] real=new float[N],imag=new float[N],cr=new float[N],ci=new float[N];
    private final float[] window=new float[N],cos=new float[HALF],sin=new float[HALF];
    private final int[] reverse=new int[N];
    private final float[] spectrum=new float[HALF+1],smooth=new float[HALF+1];
    private final float[] signal=new float[256],corr=new float[87];
    private int index,random=930125,decimated;
    private float old,hp,lp1,lp2,lp3,gain=2f,energy,voicing,reference,fundamental;
    private float pitch,ornament,vibratoPhase,secondary,colour;
    private float low=1,mid=1,chest=1,edge=1,air,rough,mix2;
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
        Timbre voice=VOICES[Math.min(VOICES.length-1,Math.max(0,preset))];
        float d=unit(depth),t=unit(mix);
        for(int i=0;i<count;i++){
            float x=input[i]/32768f;
            hp=x-old+.991f*hp;
            old=x;
            mic[index]=hp;
            lp1+=.22f*(hp-lp1);
            lp2+=.22f*(lp1-lp2);
            lp3+=.22f*(lp2-lp3);
            if((index&7)==7)signal[decimated++&255]=lp3;
            float y=sum[index];
            sum[index]=0;
            index=(index+1)&MASK;
            if((index&(HOP-1))==0)synthesize(voice,d,t);
            float peak=Math.abs(y);
            if(peak>.56f)y=Math.copySign(.56f+.38f*(peak-.56f)/(.38f+peak-.56f),y);
            output[i]=(short)(y*32767f);
        }
    }

    // Corrélation normalisée sur le signal décimé. On préfère le premier pic
    // plausible à ses multiples et on borne les sauts d'octave en cours de mot.
    private void trackPitch(){
        int latest=decimated-1;
        float best=0;
        int lag=0;
        for(int k=12;k<corr.length;k++){
            float a=0,b=0,c=0;
            for(int j=0;j<112;j++){
                float u=signal[(latest-j)&255],v=signal[(latest-j-k)&255];
                a+=u*u;b+=v*v;c+=u*v;
            }
            corr[k]=c/(float)Math.sqrt(a*b+1e-14f);
            if(k<14)continue;
            int p=k-1;
            if(corr[p]>=corr[k]&&corr[p]>corr[p-1]){
                float score=corr[p]-.0021f*p;
                if(score>best){best=score;lag=p;}
            }
        }
        float weight=lag>0?unit((corr[lag]-.26f)*1.78f):0;
        voicing+=(weight-voicing)*(weight>voicing?.74f:.58f);
        if(weight<.42f)return;
        float delta=.5f*(corr[lag+1]-corr[lag-1])/
                Math.max(1e-7f,2*corr[lag]-corr[lag-1]-corr[lag+1]);
        float hz=(RATE/8f)/(lag+delta);
        if(fundamental==0){reference=fundamental=hz;return;}
        if(hz>1.75f*fundamental)hz*=.5f;
        else if(hz<.57f*fundamental)hz*=2f;
        fundamental+=(hz-fundamental)*.43f*weight;
        reference+=(fundamental-reference)*.006f*weight;
    }

    // L'énergie et le contour relatif guident la mélodie, jamais la hauteur
    // absolue du locuteur. Les réglages évoluent progressivement entre deux voix.
    private void excite(Timbre v,float depth,float mix,float rms){
        float speed=pitch==0?1f:.21f;
        colour+=(mix-colour)*speed;
        // Le timbre reste distinct à texture minimale. Le haut du curseur
        // renforce les résonances, le souffle et le second larynx.
        float size=(.55f+.60f*depth)*(.76f+.28f*colour);
        low+=(1+(v.low-1)*size-low)*speed;
        mid+=(1+(v.mid-1)*size-mid)*speed;
        chest+=(v.chest*(1.17f-.20f*colour)-chest)*speed;
        edge+=(v.edge*(.77f+.27f*colour)-edge)*speed;
        air+=(v.air*(.42f+.66f*colour)-air)*speed;
        rough+=(v.rough*(.23f+.82f*colour)-rough)*speed;
        mix2+=(v.doublet*(.22f+.86f*colour)-mix2)*speed;
        float bend=reference==0?0:Math.max(-.34f,Math.min(.43f,fundamental/reference-1));
        ornament+=(bend*voicing-ornament)*.29f;
        vibratoPhase+=(3.6f+v.hz*.008f)*(float)TAU*HOP/RATE;
        if(vibratoPhase>=TAU)vibratoPhase-=TAU;
        float vib=(float)Math.sin(vibratoPhase)*v.vibrato*colour;
        float target=v.hz*(1.15f-.2f*depth)*(1+v.melody*ornament+vib+.042f*unit(rms*9f));
        target=Math.max(65f,Math.min(283f,target));
        float other=target*v.interval;
        if(pitch==0){pitch=target;secondary=other;}
        float step=(target-pitch)*.27f/HOP;
        float step2=(other-secondary)*.27f/HOP;
        float instability=.0015f+.013f*rough+.001f*colour;
        for(int j=index-HOP;j<index;j++){
            pitch+=step;
            secondary+=step2;
            random^=random<<13;random^=random>>>17;random^=random<<5;
            float noise=random*8.06549e-10f; // uniforme, variance unitaire
            breath[j&MASK]=noise;
            float a=main.sample(pitch,rough,noise*instability);
            float b=mix2>.001f?second.sample(secondary,0,-noise*.003f):0;
            pulse[j&MASK]=a+b*mix2;
        }
    }

    private void synthesize(Timbre voice,float depth,float mix){
        float power=0;
        for(int i=0;i<N;i++){
            float w=window[i];
            real[i]=mic[(index+i)&MASK]*w;
            imag[i]=0;power+=real[i]*real[i];
        }
        float rms=(float)Math.sqrt(power/(N*.375f));
        float gate=unit((rms-.00055f)/.0019f);
        energy+=(rms-energy)*(rms>energy?.43f:.037f);
        float desired=Math.min(8.5f,.159f/(.015f+energy));
        gain+=(desired-gain)*(desired<gain?.49f:.07f);
        if(gate>0)trackPitch();
        else voicing*=.5f;
        excite(voice,depth,mix,rms);
        if(gate==0)return;
        // Transformation commune de l'excitation et du souffle.
        for(int i=0;i<N;i++){
            int p=(index+i)&MASK;
            cr[i]=pulse[p]*window[i];
            ci[i]=breath[p]*window[i];
        }
        fft(real,imag,false);
        fft(cr,ci,false);
        float body=0,high=0;
        for(int i=0;i<=HALF;i++){
            float e=real[i]*real[i]+imag[i]*imag[i];
            spectrum[i]=e;
            if(i<45)body+=e;
            else if(i<220)high+=e;
        }
        // Lisser sur un intervalle proche de la distance entre deux harmoniques.
        int span=Math.max(2,Math.min(6,Math.round(fundamental*.017f)));
        for(int i=0;i<=280;i++){
            int width=span+Math.min(6,i/30);
            float e=0;
            for(int j=-width;j<=width;j++)
                e+=spectrum[Math.abs(i+j)]*(width+1-Math.abs(j));
            smooth[i]=e/((width+1)*(width+1));
        }
        float hiss=unit((high/(high+body+1e-10f)-.15f)*1.85f);
        float periodic=voicing*(1-hiss);
        // Les profils radiophoniques perdent du niveau dans le bas médium.
        float trim=1f+.95f*Math.max(0,1-chest)-.25f*Math.max(0,chest-1);
        float level=gain*gate*trim/((float)Math.sqrt(N*.375f)*1.5f);
        for(int i=1;i<240;i++){
            float hz=i*(RATE/(float)N);
            float presence=unit((hz-900)/1500);
            float warp=low+(mid-low)*unit((hz-580)/780);
            float source=i/(1+(warp-1)*(1-unit((hz-1650)/2700))*periodic);
            int k=(int)source;
            float e=smooth[k]+(smooth[k+1]-smooth[k])*(source-k);
            float tone=1+(chest-1)*(1-unit((hz-200)/640))+(edge-1)*presence;
            float amplitude=(float)Math.sqrt(e)*level*tone
                    *unit((hz-30)/70)*unit((9900-hz)/1800);
            float voiced=periodic*(1-air)*(1-.92f*unit((hz-1750)/3100));
            float p=(float)Math.sqrt(voiced),b=(float)Math.sqrt(1-voiced);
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
