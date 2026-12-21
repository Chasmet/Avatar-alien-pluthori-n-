package fr.chk.alienlive;

/**
 * Espaces acoustiques des voix, en mono à 44,1 kHz. Entrée déjà transformée.
 * Les événements sont cadencés en échantillons, indépendamment de la taille
 * des blocs et du rendu de la scène. Aucun fichier ni tampon pour le micro.
 */
final class VoiceAmbience {
    private static final int RATE=44100, TABLE=4096;
    private static final float[] SINE=new float[TABLE+1];
    static {
        for(int i=0;i<TABLE;i++)SINE[i]=(float)Math.sin(2*Math.PI*i/TABLE);
    }
    private static float wave(float p) {
        float x=p*TABLE;
        int j=(int)x;
        if(x<j)j--;
        float f=x-j;
        j&=TABLE-1;
        return SINE[j]+f*(SINE[j+1]-SINE[j]);
    }
    private static float unit(float x){return x>0?Math.min(x,1f):0f;}

    // Distance des parois, absorption des aigus, réflexion et dosage du champ diffus.
    private static final class Space {
        final int length;
        final float dark, reflect, wet, level;
        Space(int frames,float dark,float reflect,float wet,float level){
            this.length=frames;
            this.dark=dark;
            this.reflect=reflect;
            this.wet=wet;
            this.level=level;
        }
    }
    private static final Space[] ROOMS={
        new Space(1667,.12f,.72f,.24f,0.084f),  // Abyssale
        new Space(2143,.30f,.78f,.31f,0.075f),  // Souverain
        new Space( 919,.41f,.59f,.16f,0.082f),  // Annunaki
        new Space(1613,.19f,.81f,.23f,0.057f),  // Spectrale
        new Space( 431,.64f,.35f,.12f,0.079f),  // Androïde
        new Space(1793,.10f,.63f,.17f,0.077f),  // Colosse
        new Space( 811,.26f,.34f,.13f,0.087f),  // Reptilien
        new Space(1297,.41f,.76f,.27f,0.090f),  // Oracle
        new Space(2309,.18f,.76f,.31f,0.079f),  // Ombre
        new Space(1117,.46f,.62f,.21f,0.114f),  // Alien
        new Space( 823,.16f,.57f,.17f,0.058f),  // Sirène
        new Space( 557,.51f,.42f,.11f,0.088f),  // Sentinelle
        new Space(1201,.16f,.57f,.19f,0.077f),  // Chaman
        new Space(1583,.49f,.65f,.24f,0.080f),  // Cristal
        new Space(2027,.08f,.82f,.24f,0.090f)   // Néant
    };

    /** Quatre retards croisés. La matrice de Hadamard normalisée conserve
     * l'énergie avant absorption. Les lignes sont réutilisées au changement. */
    private static final class Diffuse {
        private static final int MASK=4095;
        private final float[] a=new float[MASK+1],b=new float[MASK+1],
                              c=new float[MASK+1],d=new float[MASK+1];
        private int index,written,da,db,dc,dd;
        private float lpA,lpB,lpC,lpD,bass,low;
        void reset(Space space) {
            da=space.length;db=(da*121/100)|1;dc=(da*143/100)|1;dd=(da*167/100)|1;
            written=index=0;
            lpA=lpB=lpC=lpD=bass=low=0;
        }
        float next(float input,Space space) {
            // Les lignes encore vides sont lues comme zéro après un changement.
            float f=space.dark;
            lpA+=f*((written<da?0:a[(index-da)&MASK])-lpA);
            lpB+=f*((written<db?0:b[(index-db)&MASK])-lpB);
            lpC+=f*((written<dc?0:c[(index-dc)&MASK])-lpC);
            lpD+=f*((written<dd?0:d[(index-dd)&MASK])-lpD);
            float gain=space.reflect*.5f;
            bass+=.020f*(input-bass);
            low+=.51f*(input-bass-low);
            a[index]=low+gain*(lpA+lpB+lpC+lpD);
            b[index]=-low+gain*(lpA-lpB+lpC-lpD);
            c[index]=low+gain*(lpA+lpB-lpC-lpD);
            d[index]=low+gain*(lpA-lpB-lpC+lpD);
            if(written<dd)written++;
            index=(index+1)&MASK;
            return (lpA+lpB-lpC+lpD)*.40f;
        }
    }

    /** Un mode de résonance avec attaque, décroissance et glissement de hauteur. */
    private static final class Partial {
        float phase,frequency,bend,slide,volume,decay,rise,fade;
        int wait;
        void strike(float hz,float size,float attack,float life,float glide,float speed,float delay){
            wait=(int)(delay*RATE);
            phase=0;
            frequency=hz/RATE;
            bend=glide/RATE;
            slide=pole(speed);
            volume=size;
            decay=pole(life);
            rise=1;
            fade=pole(attack);
        }
        private static float pole(float seconds){
            return (float)Math.exp(-1/(seconds*RATE));
        }
        float next(){
            if(wait>0){wait--;return 0;}
            float v=wave(phase)*volume*(1-rise);
            phase+=frequency+bend;
            if(phase>=1)phase-=1;
            bend*=slide;
            volume*=decay;
            rise*=fade;
            return v;
        }
    }
    private final Diffuse room=new Diffuse();
    private final Partial[] notes=new Partial[64];
    private final float[] phases=new float[12];
    private Space space;
    private int mode=-1,random,remaining,beat,hold;
    private float slow,gust,rustle,pulse,lowBand,rumble,wind,hiss,grit,tail;
    private float inner,vibration,position,noiseA,noiseB,noiseC,noiseD,noiseE;
    private float strength,duck,transition;
    private int activeNotes;
    VoiceAmbience(){
        for(int i=0;i<notes.length;i++)notes[i]=new Partial();
    }
    private float noise(){
        random^=random<<13;
        random^=random>>>17;
        random^=random<<5;
        return random*4.656613e-10f;
    }
    private float range(float a,float b){return a+(b-a)*(.5f+.5f*noise());}
    private float osc(int slot,float hz) {
        float p=phases[slot]+hz/RATE;
        if(p>=1)p-=1;
        phases[slot]=p;
        return wave(p);
    }
    private void reset(int id){
        mode=id;
        space=ROOMS[id];
        room.reset(space);
        random=0x613a01dd+id*7151;
        for(int i=0;i<phases.length;i++)phases[i]=range(0,1);
        beat=0;
        remaining=(int)(range(.16f,.39f)*RATE);
        activeNotes=0;
        inner=position=vibration=tail=0;
        noiseA=noiseB=noiseC=noiseD=noiseE=0;
        transition=0;
    }
    private void tone(float hz,float volume,float attack,float decay,float delay){
        glide(hz,volume,attack,decay,0,.1f,delay);
    }
    private void glide(float hz,float volume,float attack,float decay,float sweep,float speed,float delay){
        if(activeNotes<notes.length)
            notes[activeNotes++].strike(hz,volume,attack,decay,sweep,speed,delay);
    }
    private void bell(float pitch,float volume,float start,float decay){
        tone(pitch,volume,.004f,decay,start);
        tone(pitch*2.013f,volume*.31f,.001f,decay*.52f,start);
        tone(pitch*2.752f,volume*.23f,.001f,decay*.34f,start);
        tone(pitch*4.10f,volume*.11f,.001f,decay*.20f,start);
    }
    private void droplet(float hz,float volume,float start){
        glide(hz,volume,.002f,.044f,-hz*.56f,.018f,start);
        glide(hz*1.93f,volume*.32f,.001f,.024f,-hz*.57f,.014f,start);
    }
    private void drum(float size,float hz,float delay){
        glide(hz,size,.001f,.158f,68,.027f,delay);
        glide(hz*1.59f,size*.51f,.001f,.085f,90,.014f,delay);
        tone(hz*4.15f,size*.39f,.0009f,.019f,delay);
    }

    /** Les événements n'emploient pas de boucle enregistrée. Les notes longues
     * se chevauchent et dérivent indépendamment des bruits de fond. */
    private void event(){
        float next;
        switch(mode){
            case 0: // Balise, puis deux retours provenant de profondeurs différentes.
                float sonar=range(590,745);
                glide(sonar,1.08f,.002f,.25f,40,.017f,0);
                tone(sonar*.993f,.37f,.018f,.41f,.35f);
                tone(sonar*.983f,.18f,.013f,.46f,.83f);
                droplet(310,.36f,.56f);
                droplet(521,.21f,1.58f);
                droplet(420,.27f,1.69f);
                next=range(3.2f,5.6f);
                break;
            case 1: // Voyelle de choeur lointain, tierce, quinte.
                float root=(beat%4==2)?146.83f:(beat%4==3)?130.81f:110f;
                for(int i=0;i<3;i++){
                    float n=root*(i==0?1:i==1?1.5f:2);
                    float offset=i*.11f;
                    tone(n,.65f,.60f,2.1f,offset);
                    tone(n*1.006f,.47f,.59f,2f,offset);
                    tone(n*3,.37f,.77f,1.9f,offset);
                    tone(n*4.002f,.23f,.86f,1.5f,offset);
                }
                next=range(3.1f,4.7f);
                break;
            case 2: // Ouverture des turbines.
                glide(96,.76f,.036f,.72f,238,.32f,0);
                glide(178,.31f,.073f,.51f,466,.32f,.04f);
                glide(71,.46f,.065f,.56f,66,.21f,.83f);
                tail=1;
                next=range(2.4f,5.6f);
                break;
            case 3: // Une rafale venue du lointain.
                glide(419,.56f,.26f,1.43f,-143,.73f,0);
                glide(417,.41f,.33f,1.35f,-121,.76f,.17f);
                glide(690,.31f,.14f,.72f,189,.29f,.95f);
                tail=1;
                next=range(2.7f,5.9f);
                break;
            case 4: // Communications très courtes sur un canal étroit.
                float channel=range(515,675);
                tone(channel,.54f,.005f,.053f,0);
                tone(channel*1.50f,.43f,.005f,.062f,.130f);
                if((beat&1)==0)tone(channel*2,.24f,.006f,.089f,.288f);
                tail=1;
                next=range(2.35f,4.45f);
                break;
            case 5: // Effondrement et petits débris.
                glide(61,1.28f,.003f,.61f,119,.042f,0);
                glide(118,.65f,.001f,.24f,61,.03f,.008f);
                for(int i=0;i<8;i++){
                    float delay=range(.045f,1.25f);
                    glide(range(145,650),.68f/(1+delay*3),.0008f,.046f,100,.012f,delay);
                }
                tail=1;
                next=range(3.25f,6.1f);
                break;
            case 6: // Grésillements et appel d'oiseau en deux phrases.
                float bird=range(1040,1650);
                glide(bird,.46f,.012f,.106f,544,.025f,0);
                glide(bird*1.33f,.34f,.008f,.12f,-370,.038f,.201f);
                glide(bird*.88f,.27f,.01f,.16f,317,.068f,.358f);
                next=range(2.5f,4.75f);
                break;
            case 7: // Cloches suspendues.
                float bellPitch=(beat%3==0)?391.995f:(beat%3==1)?329.63f:293.66f;
                bell(bellPitch,.92f,0,1.30f);
                bell(bellPitch*1.5f,.39f,range(.56f,1.1f),.97f);
                next=range(3.3f,4.35f);
                break;
            case 8: // Goutte et reflet contre la paroi.
                float drop=range(635,1450);
                droplet(drop,1.02f,0);
                droplet(drop*.98f,.3f,.21f);
                if(beat%3!=2)droplet(range(1080,1800),.55f,.52f);
                next=range(1.11f,3.8f);
                break;
            case 9: // Suite de trois réponses modulées.
                float call=range(390,543);
                glide(call*1.72f,.88f,.020f,.13f,-call,.107f,0);
                glide(call*1.98f,.59f,.014f,.073f,-call*.85f,.037f,.24f);
                glide(call*1.32f,.75f,.011f,.24f,call*1.17f,.15f,.407f);
                next=range(1.9f,4.13f);
                break;
            case 10: // Chant marin avec glissando dans le ressac.
                float chant=range(277,332);
                glide(chant,.98f,.36f,1.25f,-122,1.10f,0);
                glide(chant*2,.32f,.49f,1.11f,-240,1f,.04f);
                glide(chant*.7f,.63f,.21f,.94f,63,.88f,1.33f);
                next=range(3.9f,6.2f);
                break;
            case 11: // Servomoteur qui freine, puis retour de balayage radar.
                glide(156,.68f,.058f,.23f,717,.30f,0);
                glide(316,.20f,.065f,.21f,1414,.30f,.003f);
                tone(1245,.55f,.004f,.064f,.52f);
                tone(1245,.22f,.002f,.054f,.74f);
                tail=1;
                next=range(2.65f,3.95f);
                break;
            case 12: // Une mesure en 6/8 avec frappes décalées.
                float step=range(.275f,.308f);
                drum(1.42f,105,0);
                drum(.58f,182,2*step+.014f);
                drum(.82f,134,3*step);
                if((beat&1)!=0)drum(.39f,212,5*step-.008f);
                tail=1;
                next=6*step;
                break;
            case 13: // Partiels inharmoniques d'un cristal frotté.
                float crystal=(beat&1)==0?587.33f:440f;
                bell(crystal,.73f,0,.78f);
                tone(crystal*1.007f,.33f,.041f,1.32f,0);
                bell(crystal*1.25f,.53f,.24f,1.14f);
                bell(crystal*1.5f,.36f,.57f,.67f);
                next=range(2.56f,4.5f);
                break;
            default: // Nappe noire, passage très lent d'un accord à l'autre.
                float note=beat%3==1?103.83f:87.31f;
                glide(note,.73f,.57f,2.1f,-18,1.13f,0);
                glide(note*1.01f,.48f,.61f,2.52f,-16,1.32f,.07f);
                glide(note*1.50f,.44f,.98f,1.93f,13,1.93f,.10f);
                glide(note*3.00f,.21f,.47f,2.9f,61,1.31f,.42f);
                next=range(4.5f,6.25f);
                break;
        }
        beat++;
        remaining=(int)(next*RATE);
    }
    private float events(){
        if(--remaining<=0)event();
        float value=0;
        for(int i=activeNotes-1;i>=0;i--){
            Partial tone=notes[i];
            value+=tone.next();
            if(tone.volume<.00072f){
                notes[i]=notes[--activeNotes];
                notes[activeNotes]=tone;
            }
        }
        return value;
    }

    /** Résonance du souffle dans une cavité, à fréquence variable.
     * Le coefficient vaut environ 2πf / 44 100 et reste inférieur à 0,38. */
    private float resonance(float noise,float frequency,float resistance){
        position+=frequency*vibration;
        vibration+=frequency*(noise-position-resistance*vibration);
        return vibration;
    }

    private float atmosphere(){
        // Souffle réparti entre le grave, le vent, le frottement et le grain.
        float n=noise();
        noiseA+=.006f*(n-noiseA);
        noiseB+=.031f*(n-noiseB);
        noiseC+=.106f*(n-noiseC);
        noiseD+=.46f*(n-noiseD);
        noiseE+=.0015f*(n-noiseE);
        lowBand=(noiseA-noiseE)*40;
        rumble=(noiseB-noiseA)*18;
        wind=(noiseC-noiseB)*10;
        hiss=(noiseD-noiseC)*4.6f;
        grit=(n-noiseD)*2.8f;
        slow=osc(0,.127f);
        gust=osc(1,.29f+.04f*slow);
        rustle=osc(2,.716f+.11f*gust);
        pulse=osc(3,3.16f+.79f*rustle);
        float swell=.63f+.20f*slow+.13f*gust+.04f*rustle;
        switch(mode){
            case 0:
                return (.48f*lowBand+.24f*rumble+.063f*wind)*swell+
                    .38f*resonance(n,.037f+.009f*gust,.083f)+
                    .31f*osc(4,92+gust*3)+.19f*osc(5,184+2*slow);
            case 1:
                return (.23f*lowBand+.12f*rumble+.09f*wind)*swell+
                    .31f*resonance(n,.072f+.006f*rustle,.10f)*(.62f+.27f*gust)+
                    .24f*osc(4,165+.6f*pulse)+.21f*osc(5,220+gust)+.12f*osc(6,330+2*rustle);
            case 2:
                tail*=.99994f;
                return (.51f*lowBand+.31f*rumble+.14f*wind+.047f*hiss)*(.51f+.13f*rustle+.33f*tail)+
                    (.54f*osc(4,70+2*gust)+.21f*osc(5,141+4*gust)+.14f*osc(6,284+7*gust))*(.64f+.31f*pulse)+
                    .24f*resonance(n,.047f+.01f*slow+.038f*tail,.055f);
            case 3:
                inner+=.00010f*(tail-inner);
                tail*=.999971f;
                return (.16f*lowBand+.41f*rumble+.34f*wind)*swell+
                    (.28f*wind+.18f*hiss+.032f*grit)*inner+
                    .63f*resonance(n,.068f+.021f*gust+.004f*pulse,.085f)*swell;
            case 4:
                tail*=.99966f;
                return (.38f*rumble+.22f*wind+.12f*hiss)*swell+
                    .24f*osc(4,180+3*slow)+.14f*osc(5,360+6*slow)+(.16f*grit+.29f*hiss)*tail;
            case 5:
                tail*=.999908f;
                return (.48f*lowBand+.31f*rumble+.044f*wind)*swell+
                    (.81f*rumble+.35f*wind+.11f*hiss)*tail+.16f*osc(4,68+7*gust);
            case 6:
                float insect=unit(4*osc(4,13+gust));
                return (.22f*rumble+.25f*wind+.15f*hiss)*swell+
                    (.076f*osc(5,3843+rustle*61)+.052f*osc(6,4052+slow*109))*insect*(.56f+.43f*rustle)+
                    .16f*osc(7,231+gust*32)*unit(slow)+
                    .051f*resonance(n,.25f+.037f*rustle,.04f)*unit(pulse);
            case 7:
                return (.23f*lowBand+.18f*rumble+.101f*wind+.032f*hiss)*swell+
                    .17f*osc(4,196+.53f*rustle)+.15f*osc(5,293.66f+.61f*pulse);
            case 8:
                return (.31f*lowBand+.33f*rumble+.22f*wind)*swell+
                    (.12f+.07f*rustle)*osc(4,147+slow*6)+.11f*osc(5,73.41f+1.3f*gust)+
                    .57f*resonance(n,.032f+.001f*gust,.037f)*swell;
            case 9:
                return (.24f*rumble+.11f*wind+.055f*hiss)*swell+
                    (.32f*osc(4,191+18*rustle+6*pulse)+.17f*osc(5,287+16*pulse))*(.62f+.31f*gust);
            case 10:
                float surf=.52f+gust*.29f+.14f*slow;
                return .13f*lowBand+(.46f*rumble+.33f*wind)*surf+
                    (.27f*hiss+.08f*grit)*surf*surf+
                    .32f*resonance(n,.085f+.041f*slow,.20f)*surf;
            case 11:
                tail*=.999884f;
                return (.35f*rumble+.27f*wind+.053f*hiss)*swell+
                    (.19f*osc(4,143+gust)+.16f*osc(5,285+rustle))*(.73f+.23f*pulse)+
                    tail*(.23f*wind+.07f*hiss);
            case 12:
                tail*=.9994f;
                return (.27f*lowBand+.31f*rumble+.16f*wind+.064f*hiss)*swell+
                    tail*(.41f*wind+.31f*hiss)+.14f*osc(4,140+5*gust);
            case 13:
                return (.27f*rumble+.22f*wind+.082f*hiss)*swell+
                    (.14f*osc(4,440+3*slow)+.12f*osc(5,659+2*gust))*(.50f+.32f*rustle);
            default:
                return (.27f*lowBand+.12f*rumble+.031f*wind)*swell+
                    .33f*osc(4,65.41f+1.1f*slow)+.21f*osc(5,98+gust)+.16f*osc(6,130+rustle)+
                    .19f*osc(7,196+.5f*slow)+.17f*osc(8,261.63f+2*gust)*swell+
                    .24f*resonance(n,.027f+.005f*gust,.066f);
        }
    }
    void mix(short[] pcm,int count,int preset,float level){
        float amount=unit(level);
        if(amount==0){
            mode=-1;
            strength=duck=0;
            hold=0;
            return;
        }
        int id=Math.max(0,Math.min(ROOMS.length-1,preset));
        for(int i=0;i<count;i++){
            // Un changement de pièce passe brièvement par la voix transformée seule.
            if(id!=mode){
                if(mode<0||transition<=0)reset(id);
                else transition=Math.max(0,transition-.0023f);
            }else transition=Math.min(1,transition+.0011f);
            strength+=(amount-strength)*.002f;
            float input=pcm[i]/32768f;
            // Réagir aussi aux consonnes douces. Conserver la réduction entre deux
            // syllabes puis faire revenir le fond sur une longue expiration.
            float loud=unit((Math.abs(input)-.0025f)*72);
            if(loud>duck){duck+=.026f*(loud-duck);hold=RATE/4;}
            else if(hold>0)hold--;
            else duck*=.99995f;
            float event=events();
            float bed=(atmosphere()+event)*space.level;
            // Une seule pièce pour la voix et les événements. Le bruit permanent
            // n'entretient pas le réseau, le retour ne revient jamais à l'entrée.
            float response=room.next(input+event*space.level,space);
            // À pleine réduction, fond à -26 dB, réflexions à -18 dB.
            float wet=bed*(1-.95f*duck)+response*space.wet*(1-.875f*duck);
            float y=input+wet*strength*transition;
            float magnitude=Math.abs(y);
            if(magnitude>.82f)y=Math.copySign(.82f+.15f*(magnitude-.82f)/(.15f+magnitude-.82f),y);
            pcm[i]=(short)Math.round(y*32768f);
        }
    }
}
