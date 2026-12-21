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
    /** Estimation indépendante de la période sur une portion stable du son de sortie. */
    private static double pitch(short[] x,int pos,int low,int high){
        int rate=AlienVoiceProcessor.RATE,peak=0;
        double best=0;
        for(int lag=rate/high;lag<=rate/low;lag++){
            double a=0,b=0,c=0;
            for(int i=pos;i<pos+4000;i+=4){
                double u=x[i],v=x[i+lag];
                a+=u*u;b+=v*v;c+=u*v;
            }
            double score=c/(Math.sqrt(a*b)+1);
            if(score>best){best=score;peak=lag;}
        }
        require(best>.55,"Période vocale instable");
        return rate/(double)peak;
    }
    private static void contour(){
        int rate=AlienVoiceProcessor.RATE;
        short[] phrase=new short[rate];
        // Un même locuteur monte de 125 à 164 Hz, à puissance constante.
        for(int i=0;i<rate;i++){
            double t=i/(double)rate,phase=2*Math.PI*(t<.5?125*t:62.5+164*(t-.5));
            phrase[i]=(short)(4700*Math.cos(phase)+3600*Math.sin(phase*3)+2300*Math.cos(phase*9));
        }
        short[] abyss=run(phrase,0,.75f,.85f,441),android=run(phrase,4,.75f,.85f,441);
        short[] siren=run(phrase,10,.75f,.85f,441);
        double bass=pitch(abyss,13200,65,112);
        double bassRise=pitch(abyss,35200,65,120)/bass;
        double autoRise=pitch(android,35200,130,180)/pitch(android,13200,130,180);
        require(bass<100 && bassRise>1.10,"La voix grave doit suivre la mélodie");
        require(autoRise<bassRise-.04,"La voix androïde doit limiter la mélodie");
        require(pitch(siren,13200,170,250)>bass*2,"Registre aigu trop proche du grave");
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
        short[][] results=new short[15][];
        for(int p=0;p<15;p++){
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
        contour();
        System.out.println("OK 15 timbres · mélodie, registres, parole faible, consonnes, crêtes, silence, polarité et tailles de bloc");
    }
}
