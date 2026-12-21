package fr.chk.alienlive;

import java.util.Arrays;

/** Tests sans micro, fichier son, réseau ni SDK Android. */
public final class TestAmbience {
    private static final int RATE=44100;
    private static void require(boolean good,String text){
        if(!good)throw new AssertionError(text);
    }
    private static short[] render(short[] voice,int id,float amount,int block){
        short[] out=new short[voice.length],work=new short[block];
        VoiceAmbience room=new VoiceAmbience();
        for(int p=0;p<voice.length;p+=block){
            int n=Math.min(block,voice.length-p);
            System.arraycopy(voice,p,work,0,n);
            room.mix(work,n,id,amount);
            System.arraycopy(work,0,out,p,n);
        }
        return out;
    }
    public static void main(String[] args){
        short[] silence=new short[3*RATE],signal=new short[silence.length],inverse=signal.clone();
        int stop=2*RATE;
        for(int i=RATE/2;i<stop;i++){
            // Le signal représente la voix déjà transformée.
            double phase=2*Math.PI*179*i/RATE;
            signal[i]=(short)(6900*Math.sin(phase)+3600*Math.sin(phase*5.2));
            inverse[i]=(short)-signal[i];
        }
        int[] hashes=new int[15];
        for(int id=0;id<hashes.length;id++){
            short[] bed=render(silence,id,.52f,441);
            require(Arrays.equals(bed,render(silence,id,.52f,317)),"Découpage des blocs "+id);
            hashes[id]=Arrays.hashCode(bed);
            for(int j=0;j<id;j++)require(hashes[id]!=hashes[j],"Espace identique "+id);
            double energy=0;
            for(short v:bed)energy+=(double)v*v;
            double rms=Math.sqrt(energy/bed.length)/32768;
            require(rms>.007&&rms<.052,"Niveau du fond "+id+" = "+rms);

            short[] a=render(signal,id,.52f,256);
            short[] b=render(inverse,id,.52f,512);
            double mixed=0,quiet=0,late=0,voice=0,added=0;
            for(int i=RATE;i<stop;i++){
                // Le fond est commun aux deux polarités. Leur demi-somme
                // isole le niveau du fond pendant la parole.
                double background=.5*(a[i]+b[i]);
                mixed+=background*background;
                quiet+=(double)bed[i]*bed[i];
                added+=(double)(a[i]-signal[i])*(a[i]-signal[i]);
                voice+=(double)signal[i]*signal[i];
            }
            for(int i=stop;i<stop+RATE/6;i++)late+=Math.abs(a[i]-b[i]);
            require(mixed<quiet*.006,"Fond trop présent pendant la parole "+id);
            require(added<voice*.003,"Parole masquée "+id);
            require(late>40000,"Réflexions de la voix absentes "+id);
        }
        VoiceAmbience room=new VoiceAmbience();
        short[] loud=new short[2601];
        for(int id=0;id<15;id++){
            Arrays.fill(loud,(id&1)==0?Short.MAX_VALUE:Short.MIN_VALUE);
            room.mix(loud,loud.length,id,1);
            for(short v:loud)require(Math.abs((int)v)<31800&&((id&1)==0?v>0:v<0),"Saturation "+id);
            short[] bypass=signal.clone();
            room.mix(bypass,bypass.length,id,0);
            require(Arrays.equals(signal,bypass),"Le curseur zéro a modifié la voix");
        }
        short[] guard={3,4,5,6};
        room.mix(guard,2,14,.62f);
        require(guard[2]==5&&guard[3]==6,"Écriture hors bloc");
        System.out.println("OK 15 ambiances · niveaux, parole prioritaire, réflexions, limites, blocs et désactivation");
    }
}
