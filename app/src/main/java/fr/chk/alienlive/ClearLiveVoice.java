package fr.chk.alienlive;

/**
 * Voix de direct en mono 44,1 kHz. Des grains synchronisés sur les périodes
 * de parole sont replacés à la hauteur voulue (TD-PSOLA). Leur vitesse de
 * lecture règle séparément la taille apparente du conduit vocal, en évitant
 * de déplacer autant les consonnes. Le micro ne rejoint jamais directement
 * la sortie. Aucun objet n'est créé pendant le traitement.
 */
final class ClearLiveVoice {
    static final int RATE=44100, LATENCY_SAMPLES=1024;
    private static final int MASK=4095;
    private static final float TWO_PI=(float)(2*Math.PI);

    private static final class Tone {
        final float pitch, size, bass, presence, modulation, metal, vibrato;
        Tone(float pitch,float size,float bass,float presence,float hz,float metal,float vibrato) {
            this.pitch=pitch; this.size=size; this.bass=bass; this.presence=presence;
            modulation=hz; this.metal=metal; this.vibrato=vibrato;
        }
    }

    // Hauteur relative, formants, graves, présence, fréquence et intensité de
    // modulation, vibrato. Les deux curseurs agissent sur la voix déjà décalée.
    private static final Tone[] TONES={
        new Tone(.74f,.883f,1.20f,1.27f, 27,.08f,.003f), // Abyssale
        new Tone(.85f,.924f,1.12f,1.21f, 22,.02f,0),     // Souverain
        new Tone(.81f,.933f,1.00f,1.34f, 55,.24f,.006f), // Annunaki
        new Tone(1.21f,1.08f,.81f,1.22f, 17,.16f,.028f), // Spectrale
        new Tone(1.16f,1.06f,.72f,1.36f, 73,.34f,0),     // Androïde
        new Tone(.69f,.845f,1.29f,1.31f, 34,.17f,.004f), // Colosse
        new Tone(.84f,1.06f,.76f,1.43f, 42,.25f,.010f),  // Reptilien
        new Tone(.87f,.907f,1.03f,1.23f, 12,.09f,.022f), // Oracle
        new Tone(.78f,.891f,1.04f,1.20f, 19,.13f,.005f), // Ombre
        new Tone(1.25f,1.10f,.92f,1.36f, 49,.28f,.031f), // Alien
        new Tone(1.33f,1.13f,1.02f,1.11f, 11,.03f,.022f),// Sirène
        new Tone(.82f,.966f,.56f,1.49f, 91,.17f,.003f),  // Sentinelle
        new Tone(.80f,.916f,1.14f,1.32f, 28,.23f,.025f), // Chaman
        new Tone(1.29f,1.14f,.78f,1.28f,112,.17f,.011f), // Cristal
        new Tone(.73f,.934f,1.11f,1.37f, 61,.29f,.015f)  // Néant
    };

    private static final class Grain {
        float offset,step,age,speed;
    }
    private final Grain[] grains={new Grain(),new Grain(),new Grain(),new Grain()};
    private final float[] source=new float[MASK+1], filtered=new float[MASK+1];
    private final float[] correlation=new float[110];
    private int index, current;
    private float old,hp,lp1,lp2,lp3,period=270,voiced,gain=2,level;
    private float next,modPhase,wavePhase,bass,presence,clarity,ring;
    private float low,body,air,metal,anchor,ahead;
    private float ratio=1,size=1;

    private static float unit(float x){return x>0?Math.min(x,1f):0f;}

    void process(short[] input,short[] output,int count,int profile,float depth,float effectMix) {
        Tone tone=TONES[Math.max(0,Math.min(TONES.length-1,profile))];
        float d=unit(depth),mix=unit(effectMix);
        for(int i=0;i<count;i++){
            // Coupe le continu et les vibrations les plus graves.
            float x=input[i]/32768f;
            hp=x-old+.991f*hp;
            old=x;
            source[index]=hp;
            lp1+=.29f*(hp-lp1);
            lp2+=.29f*(lp1-lp2);
            lp3+=.29f*(lp2-lp3);
            filtered[index]=lp3;
            if(next<=0)startGrain(tone,d,mix);
            next--;
            float sum=0,weight=0;
            for(Grain grain:grains){
                if(grain.speed==0||grain.age>=1)continue;
                int a=(int)grain.offset;
                float y=source[(index-a)&MASK];
                y+=(source[(index-a-1)&MASK]-y)*(grain.offset-a);
                // Fenêtre à pentes nulles aux deux extrémités.
                float u=1-Math.abs(grain.age);
                float w=u*u*(3-2*u);
                sum+=w*y;
                weight+=w;
                grain.age+=grain.speed;
                grain.offset+=grain.step;
            }
            float sample=sum/Math.max(.4f,weight);
            index=(index+1)&MASK;
            // Présence dans le médium, même sur les petits haut-parleurs.
            low+=.032f*(sample-low);
            body+=.168f*(sample-body);
            air+=.58f*(sample-air);
            float y=sample+(bass-1)*low+(presence-1)*(air-body)+clarity*(sample-air);
            y*=1+metal*(float)Math.sin(modPhase);
            modPhase+=ring;
            if(modPhase>=TWO_PI)modPhase-=TWO_PI;
            // La réserve de la synthèse permet de voir les attaques en avance.
            // Le retour du gain est plus lent pour ne pas gonfler les pauses.
            float future=source[(index-LATENCY_SAMPLES+320)&MASK];
            ahead+=(future*future-ahead)*(future*future>ahead?.003f:.0007f);
            level+=(y*y-level)*(y*y>level?.0025f:.00013f);
            float envelope=(float)Math.sqrt(Math.max(level,.84f*ahead));
            float target=Math.min(24f,.33f/(.009f+envelope));
            gain+=(target-gain)*(target<gain?.009f:.00014f);
            y*=gain;
            float peak=Math.abs(y);
            if(peak>.63f)y=Math.copySign(.63f+.30f*(peak-.63f)/(.30f+peak-.63f),y);
            output[i]=(short)(y*32767f);
        }
    }

    /** Recherche des répétitions dans une fenêtre centrée sur la parole
     * retardée. Les fricatives et les attaques s'écartent peu de leur durée. */
    private void findPeriod(int middle) {
        float best=0;
        int lag=0;
        for(int k=15;k<correlation.length;k++){
            float a=0,b=0,c=0;
            int delta=3*k;
            for(int j=middle-336;j<middle+336;j+=6){
                float x=filtered[(j-delta)&MASK],y=filtered[(j+delta)&MASK];
                a+=x*x;b+=y*y;c+=x*y;
            }
            correlation[k]=c/(float)Math.sqrt(a*b+1e-14f);
            if(k<17)continue;
            int p=k-1;
            if(correlation[p]<correlation[p-1]||correlation[p]<correlation[k])continue;
            float score=correlation[p]-.00145f*p-.00028f*Math.abs(p*6-period)*voiced;
            if(score>best){best=score;lag=p;}
        }
        float confidence=lag==0?0:unit((correlation[lag]-.38f)*2.1f);
        float measured=230;
        if(confidence>0){
            float a=correlation[lag-1],b=correlation[lag],c=correlation[lag+1];
            measured=6*(lag+.5f*(c-a)/Math.max(1e-7f,2*b-a-c));
        }
        voiced+=(confidence-voiced)*(confidence>voiced?.83f:.72f);
        period+=Math.max(-period*.24f,Math.min(.32f*period,(measured-period)*.89f));
    }

    // Repère la phase des impulsions d'air sur une période. Si l'énergie
    // est quasi constante, on se cale sur le fondamental à la place.
    private float pulse(int center){
        float re=0,im=0,a=0,b=0,power=0;
        int half=(int)(period*.5f);
        int delta=Math.max(0,center+half-index);
        float step=TWO_PI*2/period;
        float c=(float)Math.cos(step),s=(float)Math.sin(step);
        float cosine=(float)Math.cos(half*TWO_PI/period),sine=-(float)Math.sin(half*TWO_PI/period);
        for(int j=-half;j<half;j+=2){
            int pos=center+j-delta;
            float x=source[pos&MASK],y=x-.88f*source[(pos-1)&MASK];
            re+=y*y*cosine;
            im+=y*y*sine;
            power+=y*y;
            a+=x*cosine;
            b+=x*sine;
            float next=cosine*c-sine*s;
            sine=sine*c+cosine*s;
            cosine=next;
        }
        double angle=re*re+im*im>.0025f*power*power?Math.atan2(im,re):Math.atan2(b,a);
        float measured=(float)angle*period/TWO_PI-delta;
        return measured-period*Math.round(measured/period);
    }

    private void startGrain(Tone tone,float depth,float mix) {
        int base=index-LATENCY_SAMPLES;
        findPeriod(base+225);
        float strength=.72f+.37f*depth;
        float desired=1+(tone.pitch-1)*strength;
        float bend=(float)Math.sin(wavePhase)*tone.vibrato*mix*.54f;
        ratio+=(desired+bend-ratio)*.65f;
        size+=(1+(tone.size-1)*(.64f+.31f*mix)-size)*.72f;
        float read=1+(size-1)*(.32f+.68f*voiced);
        float pitch=read+(ratio-read)*voiced;
        float half=period/read;
        float shift=pulse(base+Math.round(half));
        // Recaler progressivement le centre au lieu de sauter d'une phase
        // à l'autre quand plusieurs harmoniques se disputent le maximum.
        float tracked=anchor-half;
        float error=shift-tracked;
        error-=period*Math.round(error/period);
        shift=tracked+error*(1-.83f*voiced);
        shift-=period*Math.round(shift/period);
        shift*=unit(voiced*3);
        Grain grain=grains[current++&3];
        grain.age=-1;
        grain.speed=1/half;
        grain.offset=LATENCY_SAMPLES+period-half-shift;
        grain.step=1-read;
        float hop=period/pitch;
        anchor=shift+half-hop;
        next+=hop;
        wavePhase+=TWO_PI*5.2f*hop/RATE;
        if(wavePhase>=TWO_PI)wavePhase-=TWO_PI;
        bass=1+(tone.bass-1)*(.6f+.4f*mix);
        presence=tone.presence;
        clarity=.15f+.08f*mix;
        // Aucun doublage ni queue de réverbération. Même au maximum, le
        // relief métallique ne module que les voyelles et reste sous 16 %.
        metal=tone.metal*(.03f+.43f*mix)*voiced;
        ring=tone.modulation*TWO_PI/RATE;
    }
}
