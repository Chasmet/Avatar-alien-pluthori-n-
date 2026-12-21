package fr.chk.alienlive;

/** Projection du décor en mode scène, du dock carré au plein écran 20:9.
 * Conserver le point d'intérêt au-dessus de l'avatar quand la hauteur diminue. */
final class LiveFraming {
    private static final float[] ANCHOR={
        .34f,.23f,.16f, .34f,.40f,.38f, .39f,.31f,.30f, .29f,.42f,.34f,
        .39f,.37f,.25f, .24f,.46f,.20f, .36f,.25f,.31f, .27f,.40f,.33f,
        .30f,.39f,.40f, .34f,.26f,.26f
    };

    static void place(float w,float h,int bw,int bh,int scene,long millis,
                      float headX,float headY,boolean animate,float[] rect){
        int id=Math.max(0,Math.min(ANCHOR.length-1,scene-11));
        double t=millis*.001;
        double phase=id*2.399963;
        float z=animate?1.088f+.019f*(float)Math.sin(t*.284+phase):1;
        float scale=Math.max(w/bw,h/bh)*z;
        float width=bw*scale,height=bh*scale;
        float dx=0,dy=0;
        if(animate){
            dx=w*(.022f*(float)Math.sin(.347*t+phase)+.028f*(headX-.5f));
            dy=h*(.017f*(float)Math.cos(.269*t+phase)+.026f*(headY-.5f));
        }
        float x=Math.min(0,Math.max(w-width,(w-width)*.5f+dx));
        float y=Math.min(0,Math.max(h-height,(h-height)*ANCHOR[id]+dy));
        rect[0]=x;rect[1]=y;rect[2]=x+width;rect[3]=y+height;
    }
}
