package fr.chk.alienlive;

/**
 * Mesures de la moitié supérieure du visage. Les points viennent du capteur
 * non retourné. Les déplacements rendus sont positifs vers la droite miroir
 * et vers le haut. Les suffixes L/R restent les côtés anatomiques.
 */
final class FaceSignals {
    static final class Frame {
        float noseX,noseY,sneerL,sneerR,browL,browR,wideL,wideR;
        float gazeX,gazeY;
        private float irisX,irisY,weight;
        private boolean noseValid;
        private float baseX,baseY,wingL,wingR;

        /** Coins de chaque œil ordonnés de gauche à droite dans l'image brute.
         * Mesurer l'iris dans l'axe des coins pour neutraliser le roulis.
         * Ignorer les iris reconstruits derrière des paupières fermées. */
        void iris(float ax,float ay,float bx,float by,float x,float y,float blink){
            float dx=bx-ax,dy=by-ay,d2=dx*dx+dy*dy;
            if(!(d2>=64f&&blink<.65f))return;
            float px=(x-ax)*dx+(y-ay)*dy;
            float py=(y-ay)*dx-(x-ax)*dy;
            float u=px/d2-.5f, v=py/d2;
            if(!(Math.abs(u)<.38f&&Math.abs(v)<.33f))return;
            float quality=unit((.65f-blink)*2f)*unit((d2-48f)/144f);
            irisX-=u*quality;
            // Au repos le centre est légèrement au-dessus de la ligne des coins.
            irisY-=(v+.035f)*quality;
            weight+=quality;
        }

        /** Le modèle donne la direction en coordonnées du capteur, Y vers le haut.
         * Le réseau complète les iris sur un visage lointain ou partiellement caché. */
        void gaze(float cameraX,float up,float leftBlink,float rightBlink){
            if(Math.min(leftBlink,rightBlink)>.65f){gazeX=gazeY=0f;return;}
            float reliability=unit(weight*.65f);
            float dx=weight>0f?irisX/weight:0f,dy=weight>0f?irisY/weight:0f;
            float ix=direction(dx,.019f,.162f),iy=direction(dy,.026f,.141f);
            float modelX=direction(-cameraX,.045f,.64f),modelY=direction(up,.08f,.58f);
            gazeX=modelX+(ix-modelX)*(.66f*reliability);
            gazeY=modelY+(iy-modelY)*(.43f*reliability);
        }

        /**
         * Pixels et profondeur à la même échelle (Z positif vers le fond).
         * Projeter la pointe et les deux ailes dans une base liée au crâne
         * pour retirer la translation, le zoom et la rotation de tête déjà
         * appliqués par le rendu. Le produit vectoriel fournit l'axe bas.
         */
        void nose3D(float eyeRX,float eyeRY,float eyeRZ,float eyeLX,float eyeLY,float eyeLZ,
                    float tipX,float tipY,float tipZ,float leftX,float leftY,float leftZ,
                    float rightX,float rightY,float rightZ,float fx,float fy,float fz){
            float x=eyeLX-eyeRX,y=eyeLY-eyeRY,z=eyeLZ-eyeRZ;
            float d2=x*x+y*y+z*z;
            float a=y*fz-z*fy,b=z*fx-x*fz,c=x*fy-y*fx;
            float down=(float)Math.sqrt((a*a+b*b+c*c)*d2);
            if(!(d2>225f&&down>d2*.65f&&fz<-.55f))return;
            float dx=tipX-(eyeRX+eyeLX)*.5f,dy=tipY-(eyeRY+eyeLY)*.5f,dz=tipZ-(eyeRZ+eyeLZ)*.5f;
            nose(-(x*dx+y*dy+z*dz)/d2,-(a*dx+b*dy+c*dz)/down,
                 -(a*(leftX-tipX)+b*(leftY-tipY)+c*(leftZ-tipZ))/down,
                 -(a*(rightX-tipX)+b*(rightY-tipY)+c*(rightZ-tipZ))/down);
        }
        void nose(float x,float y,float leftWing,float rightWing){
            if(!(Math.abs(x)<.30f&&y<-.10f&&y>-.95f&&
                Math.abs(leftWing)<.38f&&Math.abs(rightWing)<.38f))return;
            baseX=x;baseY=y;wingL=leftWing;wingR=rightWing;
            noseValid=true;
        }
    }

    private float restX,restY,restL,restR;
    private boolean calibrated,mobile;
    private long last;
    private Frame prior;

    void reset(){calibrated=false;last=0L;prior=null;}

    /** À appeler une seule fois après acceptation de l'identité par FaceContinuity.
     * Une fermeture d'œil ne doit pas retarder une autre expression. */
    void accept(Frame f,boolean fromMobile,long now){
        if(now-last>=450L||fromMobile!=mobile)reset();
        mobile=fromMobile;
        long elapsed=prior==null?0:Math.min(120L,Math.max(1L,now-last));
        if(f.noseValid){
            if(!calibrated){
                restX=f.baseX;restY=f.baseY;restL=f.wingL;restR=f.wingR;
                calibrated=true;
            }
            float dx=f.baseX-restX,dy=f.baseY-restY;
            float dl=f.wingL-restL,dr=f.wingR-restR;
            // Les contours 2D ont une incertitude plus élevée en profondeur.
            float band=mobile?.009f:.018f;
            f.noseX=direction(dx,band,.075f);
            f.noseY=direction(dy,band,.079f);
            f.sneerL=Math.max(unit(f.sneerL*1.35f),unit((dl-band)*17f));
            f.sneerR=Math.max(unit(f.sneerR*1.35f),unit((dr-band)*17f));
            // Suivre les dérives à long terme sans annuler une grimace tenue.
            if(Math.max(f.sneerL,f.sneerR)<.18f&&Math.abs(dx)<.026f&&Math.abs(dy)<.026f){
                float k=gain(elapsed,5600f);
                restX+=k*dx;restY+=k*dy;restL+=k*dl;restR+=k*dr;
            }
        }
        if(prior!=null){
            float k=gain(elapsed,46f),fast=gain(elapsed,29f);
            f.noseX=ease(prior.noseX,f.noseX,k);
            f.noseY=ease(prior.noseY,f.noseY,k);
            f.sneerL=ease(prior.sneerL,f.sneerL,k);
            f.sneerR=ease(prior.sneerR,f.sneerR,k);
            f.browL=ease(prior.browL,f.browL,fast);
            f.browR=ease(prior.browR,f.browR,fast);
            f.wideL=ease(prior.wideL,f.wideL,fast);
            f.wideR=ease(prior.wideR,f.wideR,fast);
        }
        prior=f;last=now;
    }

    static float brow(float inner,float outer,float down){
        return direction(.60f*inner+.66f*outer-.91f*down,.055f,.64f);
    }
    static float widened(float score,float ratio,float blink){
        float shape=ratio>.33f&&ratio<.65f?unit((ratio-.33f)/.14f):0f;
        return Math.max(unit((score-.045f)*1.65f),.65f*shape)*(1f-unit(2f*blink));
    }
    static float blink(float computed,float ratio,float yaw){
        // Un œil réellement fermé peut recevoir un faible score sur une
        // paupière atypique. N'utiliser la géométrie seule que de face.
        if(!(ratio>=0f&&Math.abs(yaw)<33f))return unit(computed);
        return Math.max(unit(computed),unit((.131f-ratio)/.072f));
    }
    private static float unit(float x){return x>0?Math.min(x,1f):0f;}
    private static float direction(float value,float band,float end){
        return Math.copySign(unit((Math.abs(value)-band)/(end-band)),value);
    }
    private static float gain(long dt,float tau){return (float)-Math.expm1(-dt/tau);}
    private static float ease(float old,float next,float k){
        float v=old+(next-old)*k;
        return Math.abs(v)<.009f?0f:v;
    }
}
