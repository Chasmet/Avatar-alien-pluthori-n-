package fr.chk.alienlive;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Path;
import android.graphics.Shader;

/**
 * Deformation 2D locale du visage, sans API externe.
 * Un portrait fixe ne possede pas de rig facial : le maillage restitue une
 * ouverture de machoire et un clignement approximes. Ce n'est pas du
 * lip-sync phoneme par phoneme ni un avatar 3D.
 */
public final class PortraitAnimator {
    private static final int COLS=44, ROWS=60;
    private final float[] vertices=new float[(COLS+1)*(ROWS+1)*2];
    private final Paint image=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Paint cavity=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path opening=new Path();
    // Coordonnées relevées sur les cinq textures embarquées. Les visages de
    // trois quarts sont nettement décalés vers le bord droit des portraits.
    private static final float[] MOUTH_X={.497f,.672f,.753f,.665f,.489f,.50f};
    private static final float[] MOUTH_Y={.581f,.551f,.586f,.684f,.495f,.60f};
    private static final float[] RADIUS={.072f,.104f,.109f,.093f,.079f,.078f};
    private static final float[] EYE_L={.392f,.552f,.621f,.538f,.389f,.365f};
    private static final float[] EYE_R={.626f,.787f,.874f,.797f,.621f,.635f};
    private static final float[] EYES_Y={.450f,.345f,.385f,.465f,.385f,.46f};

    public PortraitAnimator(){
        cavity.setShader(new RadialGradient(0f,0f,1.08f,
            new int[]{0xff0d060c,0xef200e18,0x001d0a11},
            new float[]{0f,.68f,1f},Shader.TileMode.CLAMP));
    }
    private static float clamp(float x){return Math.max(0f,Math.min(1f,x));}
    private static float gauss(float x,float sigma){float z=x/sigma;return (float)Math.exp(-z*z*1.55f);}
    private int maskSlot=-1;
    private final float[] horizontalMask=new float[COLS+1],
        cheekAtRightMask=new float[COLS+1],
        cheekAtLeftMask=new float[COLS+1],
        leftEyeMask=new float[COLS+1],
        rightEyeMask=new float[COLS+1];
    private final float[] aroundMask=new float[ROWS+1],
        chinMask=new float[ROWS+1],
        cheekBandMask=new float[ROWS+1],
        lipBandYMask=new float[ROWS+1],
        eyeBandMask=new float[ROWS+1],
        faceMask=new float[ROWS+1];
    private void prepareMasks(int slot,float mx,float my,float eyeY){
        if(slot==maskSlot)return;
        for(int i=0;i<=COLS;i++){
            float u=i/(float)COLS;
            horizontalMask[i]=gauss(u-mx,.20f);
            cheekAtRightMask[i]=gauss(u-(mx-.13f),.09f);
            cheekAtLeftMask[i]=gauss(u-(mx+.13f),.09f);
            leftEyeMask[i]=gauss(u-EYE_L[slot],.078f);
            rightEyeMask[i]=gauss(u-EYE_R[slot],.078f);
        }
        for(int j=0;j<=ROWS;j++){
            float v=j/(float)ROWS;
            aroundMask[j]=gauss(v-my,.18f);
            chinMask[j]=gauss(v-(my+.17f),.13f);
            cheekBandMask[j]=gauss(v-(my+eyeY)*.5f,.064f);
            lipBandYMask[j]=gauss(v-my,.042f);
            eyeBandMask[j]=gauss(v-eyeY,.048f);
            faceMask[j]=gauss(v-.48f,.29f);
        }
        maskSlot=slot;
    }
    public void draw(Canvas canvas,Bitmap bitmap,int character,float mouth,
                     float yaw,float pitch,float leftBlink,float rightBlink,float cheekL,float cheekR,
                     float pucker,float wide,float smileLeft,float smileRight,float slide,float gazeX,float gazeY,boolean enabled) {
        if(bitmap==null||bitmap.isRecycled())return;
        int slot=Math.max(0,Math.min(MOUTH_X.length-1,character));
        if(!enabled){
            canvas.drawBitmap(bitmap,0,0,image);
            return;
        }
        int w=bitmap.getWidth(),h=bitmap.getHeight();
        float mx=MOUTH_X[slot],my=MOUTH_Y[slot],eyeY=EYES_Y[slot];
        prepareMasks(slot,mx,my,eyeY);
        float m=clamp(mouth),left=clamp(leftBlink),right=clamp(rightBlink);
        float headYaw=Math.max(-1f,Math.min(1f,yaw));
        float headPitch=Math.max(-1f,Math.min(1f,pitch));
        int p=0;
        for(int j=0;j<=ROWS;j++){
            float v=j/(float)ROWS;
            for(int i=0;i<=COLS;i++){
                float u=i/(float)COLS;
                float x=u,y=v;
                float horizontal=horizontalMask[i];
                // La levre superieure monte, la machoire descend.
                float below=clamp((v-my+.012f)/.045f);
                float above=clamp((my-v+.004f)/.042f);
                float around=aroundMask[j];
                y+=m*horizontal*(.046f*below*around-.014f*above*around);
                // Le menton accompagne le mouvement de machoire.
                y+=m*horizontal*.015f*chinMask[j];
                float cheekBand=cheekBandMask[j];
                float lift=cheekBand*(cheekR*cheekAtRightMask[i]+cheekL*cheekAtLeftMask[i]);
                float lipBand=horizontal*lipBandYMask[j];
                float side=clamp(.5f+(u-mx)/.09f);
                float smile=smileRight+(smileLeft-smileRight)*side;
                x+=.035f*slide*lipBand;
                y-=.020f*lift+.007f*smile*lipBand;
                x+=(u-mx)*lipBand*(.19f*smile-.42f*pucker+.34f*wide*(1f-pucker));
                // Contraction locale des paupieres avec souplesse.
                float leftEye=leftEyeMask[i];
                float rightEye=rightEyeMask[i];
                float eyeBand=eyeBandMask[j];
                float closure=eyeBand*(leftEye*right+rightEye*left);
                y+=closure*(eyeY-v)*.94f;
                float eyeMask=eyeBand*(leftEye*(1f-right)+rightEye*(1f-left));
                x+=gazeX*.010f*eyeMask;
                y-=gazeY*.007f*eyeMask;
                // Perspective 2.5D subtile, impossible de remplacer une vraie tete 3D.
                float face=faceMask[j];
                x+=headYaw*face*(.020f+(u-.5f)*.040f);
                y+=headPitch*face*.015f;
                vertices[p++]=x*w;vertices[p++]=y*h;
            }
        }
        canvas.drawBitmapMesh(bitmap,COLS,ROWS,vertices,0,null,0,image);

        // Ancrer l'ombre sur le maillage déjà déformé, même en rotation,
        // sans créer de Paint, dégradé ou tableau à chaque image.
        if(m>.055f){
            float x=at(mx,my,0), y=at(mx,my,1);
            float rx=w*RADIUS[slot]*(.78f+.16f*m)*(1f-.42f*pucker+.21f*wide);
            float ry=h*(.001f+.022f*m);
            float cornerTilt=(smileRight-smileLeft)*.22f;
            opening.rewind();
            opening.moveTo(-1,-cornerTilt);
            opening.cubicTo(-.52f,-.87f,.52f,-.87f,1,cornerTilt);
            opening.cubicTo(.48f,1.22f,-.48f,1.22f,-1,-cornerTilt);
            opening.close();
            cavity.setAlpha(Math.round(225f*clamp((m-.055f)*2.5f)));
            canvas.save();
            canvas.translate(x,y);
            canvas.scale(rx,ry);
            canvas.drawPath(opening,cavity);
            canvas.restore();
        }
    }

    private float at(float u,float v,int axis){
        float gx=u*COLS,gy=v*ROWS;
        int col=(int)gx,row=(int)gy;
        float tx=gx-col,ty=gy-row;
        int i=2*(row*(COLS+1)+col)+axis, j=i+2*(COLS+1);
        float a=vertices[i]+tx*(vertices[i+2]-vertices[i]);
        float b=vertices[j]+tx*(vertices[j+2]-vertices[j]);
        return a+(b-a)*ty;
    }
}
