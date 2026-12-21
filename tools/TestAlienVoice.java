package fr.chk.alienlive;

import java.util.Arrays;

public final class TestAlienVoice {
    private static void require(boolean good,String text){if(!good)throw new AssertionError(text);}
    private static double rms(short[] x,int from,int to){
        double power=0;
        for(int i=from;i<to;i++)power+=(double)x[i]*x[i];
        return Math.sqrt(power/(to-from))/32768;
    }
    private static short[] run(short[] x,int mode,float depth,float mix,int block){
        AlienVoiceProcessor synth=new AlienVoiceProcessor();
        short[] in=new short[block],out=new short[block],all=new short[x.length];
        for(int n=0;n<x.length;n+=block){
            int count=Math.min(block,x.length-n);
            System.arraycopy(x,n,in,0,count);
            synth.process(in,out,count,mode,depth,mix);
            System.arraycopy(out,0,all,n,count);
        }
        return all;
    }
    public static void main(String[] args){
        int rate=AlienVoiceProcessor.RATE;
        short[] src=new short[rate],opposite=new short[rate];
        for(int i=0;i<rate;i++){
            double angle=2*Math.PI*157*i/rate;
            if(i<11025)src[i]=(short)(290*(Math.sin(angle)+.55*Math.cos(4*angle)));
            else if(i<22050)src[i]=(short)(27500*Math.sin(angle*5));
            else if(i<33075)src[i]=(short)(6200*Math.sin(angle*32));
            opposite[i]=(short)-src[i];
        }
        short[][] results=new short[8][];
        for(int p=0;p<8;p++){
            short[] y=run(src,p,.75f,.85f,441);
            for(int i=0;i<p;i++)require(!Arrays.equals(results[i],y),"Timbre dupliqué");
            results[p]=y;
            require(rms(y,0,256)==0,"Fuite au démarrage");
            require(rms(y,3000,10500)>2*rms(src,3000,10500),"Voix faible non relevée");
            require(rms(y,14500,22000)>.045,"Voyelle absente");
            require(rms(y,25000,32500)>.02,"Consonne absente");
            require(rms(y,36000,rate)==0,"Bruit résiduel au repos");
            for(short v:y)require(Math.abs((int)v)<30810,"Sortie saturée");
            // Inverser le micro change le signe de tout retour brut mais
            // laisse intacte l'énergie de chaque bande de notre vocodeur.
            for(int extreme=0;extreme<=1;extreme++){
                short[] a=run(src,p,extreme,extreme,160);
                short[] b=run(opposite,p,extreme,extreme,701);
                require(Arrays.equals(a,b),"Dépendance à la polarité du micro ou au bloc");
                require(rms(a,3000,10500)>.005,"Signal coupé");
            }
        }
        require(rms(run(new short[rate],0,1,1,441),0,rate)==0,"Souffle à vide");
        System.out.println("OK 8 timbres · parole faible, consonnes, crêtes, silence, polarité et tailles de bloc");
    }
}
