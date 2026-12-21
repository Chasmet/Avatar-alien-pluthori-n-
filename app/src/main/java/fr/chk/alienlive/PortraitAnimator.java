package fr.chk.alienlive;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

/** Animation locale du portrait. Les paupières, les iris, les arcades et le
 * nez suivent les mesures caméra sur la texture originale. */
public final class PortraitAnimator {
    private static final int COLS=44, ROWS=60;
    private final float[] vertices=new float[(COLS+1)*(ROWS+1)*2];
    private final Paint image=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Paint cavity=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint enamel=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path opening=new Path();
    // Coordonnées relevées sur les cinq textures embarquées. Les visages de
    // trois quarts sont nettement décalés vers le bord droit des portraits.
    private static final float[] MOUTH_X={.497f,.672f,.753f,.665f,.489f,.50f};
    private static final float[] MOUTH_Y={.581f,.549f,.585f,.685f,.494f,.60f};
    private static final float[] RADIUS={.072f,.104f,.109f,.093f,.079f,.078f};
    // Inclinaison et courbure du pli au repos en fractions de demi-largeur.
    // Les commissures du Sage et du Gardien sont plus basses que le centre.
    private static final float[] CURVE={.00f,.19f,.17f,.065f,.025f,0f};
    private static final float[] SLOPE={.024f,-.044f,-.021f,.005f,.068f,0f};
    // Repères dans chaque image (origine en haut à gauche). Les deux
    // pupilles sont à des hauteurs différentes sur les visages de trois quarts.
    private static final float[] FIRST_X={.383f,.553f,.623f,.530f,.392f,.365f};
    private static final float[] FIRST_Y={.446f,.340f,.383f,.464f,.377f,.46f};
    private static final float[] SECOND_X={.628f,.787f,.863f,.793f,.615f,.635f};
    private static final float[] SECOND_Y={.453f,.357f,.413f,.466f,.391f,.46f};
    private static final float[] NOSE_X={.500f,.72f,.80f,.69f,.50f,.50f};
    private static final float[] NOSE_Y={.529f,.452f,.493f,.588f,.443f,.546f};
    private static final float[] EYES_Y={.450f,.345f,.385f,.465f,.385f,.46f};

    public PortraitAnimator(){
        // Même éclairage que le relief GLB, dans le repère local de la bouche.
        cavity.setShader(new LinearGradient(0f,0f,0f,1f,
            new int[]{0xff230f19,0xff0f070c,0xff15070d,0xff3d1521},
            new float[]{0f,.32f,.63f,1f},Shader.TileMode.CLAMP));
        enamel.setShader(new LinearGradient(-.77f,0f,.77f,0f,
            new int[]{0x00504646,0xffa89a90,0x00504646},
            null,Shader.TileMode.CLAMP));
    }
    private static float clamp(float x){return Math.max(0f,Math.min(1f,x));}
    private static float gauss(float x,float sigma){float z=x/sigma;return (float)Math.exp(-z*z*1.55f);}
    private int maskSlot=-1;
    private final float[] horizontalMask=new float[COLS+1],
        cheekAtRightMask=new float[COLS+1],
        cheekAtLeftMask=new float[COLS+1];
    private final float[] jawMask=new float[ROWS+1],
        cheekBandMask=new float[ROWS+1],
        lipBandYMask=new float[ROWS+1],
        faceMask=new float[ROWS+1];
    private void prepareMasks(int slot,float mx,float my,float eyeY){
        if(slot==maskSlot)return;
        for(int i=0;i<=COLS;i++){
            float u=i/(float)COLS;
            horizontalMask[i]=gauss(u-mx,.20f);
            cheekAtRightMask[i]=gauss(u-(mx-.13f),.09f);
            cheekAtLeftMask[i]=gauss(u-(mx+.13f),.09f);
        }
        for(int j=0;j<=ROWS;j++){
            float v=j/(float)ROWS;
            // Le pli s'ouvre en une bande de deux rangs. Les deux lèvres
            // gardent leur épaisseur, le menton suit avec une course réduite.
            float lower=clamp(.5f+(v-my)*ROWS*.65f);
            lower=lower*lower*(3f-2f*lower);
            jawMask[j]=(.57f*lower-.08f)*gauss(v-my,.145f)
                      +.16f*gauss(v-(my+.125f),.122f);
            cheekBandMask[j]=gauss(v-(my+eyeY)*.5f,.064f);
            lipBandYMask[j]=gauss(v-my,.042f);
            faceMask[j]=gauss(v-.48f,.29f);
        }
        maskSlot=slot;
    }
    // Le maillage de la mâchoire et ses points de contrôle restent intacts.
    // Les triangles sont subdivisés sans recalculer la courbe des lèvres.
    private static final int SUB=3,DETAIL_X=COLS*SUB,DETAIL_Y=ROWS*SUB;
    private final float[] detail=new float[(DETAIL_X+1)*(DETAIL_Y+1)*2];
    private float noseX,noseY,sneerL,sneerR,browL,browR,wideL,wideR,upperMotion;
    private static float signed(float x){return Math.max(-1f,Math.min(1f,x));}
    public void setUpperFace(float nx,float ny,float sl,float sr,float bl,float br,float wl,float wr){
        noseX=signed(nx);noseY=signed(ny);
        sneerL=clamp(sl);sneerR=clamp(sr);
        browL=signed(bl);browR=signed(br);wideL=clamp(wl);wideR=clamp(wr);
        upperMotion=Math.abs(noseX)+Math.abs(noseY)+sneerL+sneerR+Math.abs(browL)+Math.abs(browR)+wideL+wideR;
    }
    private void subdivide(){
        int stride=2*(COLS+1),p=0;
        for(int j=0;j<=DETAIL_Y;j++){
            int row=Math.min(ROWS-1,j/SUB);
            float fy=(j-row*SUB)/(float)SUB;
            for(int i=0;i<=DETAIL_X;i++){
                int col=Math.min(COLS-1,i/SUB);
                float fx=(i-col*SUB)/(float)SUB;
                int a=row*stride+2*col,b=a+(fx>=fy?2:stride),c=a+stride+2;
                float high=Math.max(fx,fy),low=Math.min(fx,fy);
                detail[p++]=vertices[a]*(1-high)+vertices[b]*(high-low)+vertices[c]*low;
                detail[p++]=vertices[a+1]*(1-high)+vertices[b+1]*(high-low)+vertices[c+1]*low;
            }
        }
    }
    private static float band(float distance,float inner,float outer){
        float t=clamp((outer-Math.abs(distance))/(outer-inner));
        return t*t*(3-2*t);
    }
    private static int first(float center,float radius,int steps){
        return Math.max(0,(int)((center-radius)*steps));
    }
    private static int last(float center,float radius,int steps){
        return Math.min(steps,(int)((center+radius)*steps));
    }
    // Chacun des masques est calculé dans le repère local de l’œil en unités
    // d’écart pupillaire. Une fermeture suspend le regard et le soulèvement.
    private void eye(int w,int h,float cx,float cy,float dx,float dy,float blink,
                     float brow,float wide,float gx,float gy){
        int lo=first(cx,dx*.38f,DETAIL_X),hi=last(cx,dx*.38f,DETAIL_X);
        int end=last(cy,dy*.26f,DETAIL_Y);
        float open=1f-blink;
        wide*=open;
        float moveX=signed(gx)*.068f*open;
        float moveY=-signed(gy)*.035f*open;
        for(int j=first(cy,dy*.52f,DETAIL_Y);j<=end;j++){
            float y=(j/(float)DETAIL_Y-cy)/dy;
            float lid=band(y,.071f,.252f)*((.015f-y)*.90f*blink+(y-.024f)*.29f*wide);
            float iris=band(y,.023f,.153f);
            float arch=-(brow<0?.045f:.077f)*brow*band(y+.301f,.041f,.186f);
            int k=(j*(DETAIL_X+1)+lo)*2;
            for(int i=lo;i<=hi;i++,k+=2){
                float x=(i/(float)DETAIL_X-cx)/dx;
                float focus=iris*band(x,.025f,.24f);
                float lids=lid*band(x,.097f,.274f);
                float forehead=arch*band(x,.11f,.38f);
                detail[k]+=dx*w*moveX*focus;
                detail[k+1]+=dy*h*(lids+moveY*focus+forehead);
            }
        }
    }
    private void nose(int w,int h,int slot,float dx,float dy){
        if(Math.abs(noseX)+Math.abs(noseY)+sneerL+sneerR<.0001f)return;
        float cx=NOSE_X[slot],cy=NOSE_Y[slot];
        int lo=first(cx,.41f*dx,DETAIL_X),hi=last(cx,.41f*dx,DETAIL_X);
        // Une bande fixe au-dessus des lèvres empêche tout mouvement parasite
        // du dessin de la bouche, même pendant un sourire ou un retroussement.
        float stop=MOUTH_Y[slot]-.020f;
        int end=last(cy,Math.min(dy*.30f,stop-cy),DETAIL_Y);
        for(int j=first(cy,dy*.272f,DETAIL_Y);j<=end;j++){
            float v=j/(float)DETAIL_Y,y=(v-cy)/dy;
            float cut=clamp((stop-v)/(.17f*dy));
            cut*=cut*(3-2*cut);
            float bridge=band(y,.038f,y<0?.272f:.30f)*cut;
            float wing=band(y-.012f,.02f,.21f)*cut;
            int k=(j*(DETAIL_X+1)+lo)*2;
            for(int i=lo;i<=hi;i++,k+=2){
                float x=(i/(float)DETAIL_X-cx)/dx;
                float nose=bridge*band(x,.09f,.39f);
                float l=sneerL*wing*band(x-.15f,.024f,.21f);
                float r=sneerR*wing*band(x+.15f,.024f,.21f);
                detail[k]+=w*dx*(.061f*noseX*nose+.026f*(l-r));
                detail[k+1]-=h*dy*(.049f*noseY*nose+.044f*(l+r));
            }
        }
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
        // L'écart suit la largeur physique des lèvres, indépendamment du
        // cadrage (visage seul, buste) ou de la hauteur du fichier importé.
        float radius=RADIUS[slot],travel=radius*w*m;
        float jaw=travel/h;
        int p=0;
        for(int j=0;j<=ROWS;j++){
            float v=j/(float)ROWS;
            for(int i=0;i<=COLS;i++){
                float u=i/(float)COLS;
                float x=u,y=v;
                float horizontal=horizontalMask[i];
                y+=jaw*horizontal*jawMask[j];
                float cheekBand=cheekBandMask[j];
                float lift=cheekBand*(cheekR*cheekAtRightMask[i]+cheekL*cheekAtLeftMask[i]);
                float lipBand=horizontal*lipBandYMask[j];
                float side=clamp(.5f+(u-mx)/.09f);
                float smile=smileRight+(smileLeft-smileRight)*side;
                x+=.035f*slide*lipBand;
                y-=.020f*lift+.007f*smile*lipBand;
                x+=(u-mx)*lipBand*(.19f*smile-.42f*pucker+.34f*wide*(1f-pucker));
                // Perspective 2.5D subtile, impossible de remplacer une vraie tete 3D.
                float face=faceMask[j];
                x+=headYaw*face*(.020f+(u-.5f)*.040f);
                y+=headPitch*face*.015f;
                vertices[p++]=x*w;vertices[p++]=y*h;
            }
        }
        if(left+right+Math.abs(gazeX)+Math.abs(gazeY)+upperMotion>.0001f){
            subdivide();
            float spacing=SECOND_X[slot]-FIRST_X[slot];
            float vertical=Math.min(.30f,spacing*w/h);
            // À gauche de l’image, l’œil droit du personnage.
            eye(w,h,FIRST_X[slot],FIRST_Y[slot],spacing,vertical,right,browR,wideR,gazeX,gazeY);
            eye(w,h,SECOND_X[slot],SECOND_Y[slot],spacing,vertical,left,browL,wideL,gazeX,gazeY);
            nose(w,h,slot,spacing,vertical);
            canvas.drawBitmapMesh(bitmap,DETAIL_X,DETAIL_Y,detail,0,null,0,image);
        }else canvas.drawBitmapMesh(bitmap,COLS,ROWS,vertices,0,null,0,image);

        // Ancrer l'ombre sur le maillage déjà déformé, même en rotation,
        // sans créer de Paint, dégradé ou tableau à chaque image.
        if(m>.015f){
            float x=at(mx,my,0), y=at(mx,my,1);
            // Mesurer l'étirement sur le maillage au lieu de cumuler deux
            // fois l'arrondi ou de figer les commissures pendant un sourire.
            float span=radius*(.91f-.17f*pucker+.045f*wide);
            float rx=.5f*(at(mx+span,my,0)-at(mx-span,my,0));
            float ry=travel*(.52f+.055f*pucker);
            float tilt=(.5f*(at(mx+span,my,1)-at(mx-span,my,1))+SLOPE[slot]*rx)/ry;
            float bend=CURVE[slot]*rx/ry;
            float leftEdge=bend-tilt, rightEdge=bend+tilt;
            float fade=clamp((m-.015f)/.175f);
            canvas.save();
            canvas.translate(x,y-.56f*ry);
            canvas.scale(rx,ry);
            opening.rewind();
            opening.moveTo(-1,.22f+leftEdge);
            opening.cubicTo(-.66f,.14f+(bend-2f*tilt)/3f,-.33f,-.08f-tilt/3f,0,.03f);
            opening.cubicTo(.33f,-.08f+tilt/3f,.66f,.14f+(bend+2f*tilt)/3f,1,.22f+rightEdge);
            float drop=.72f+.19f*pucker;
            opening.cubicTo(.66f,drop+(bend+2f*tilt)/3f,.33f,1f+tilt/3f,0,1f);
            opening.cubicTo(-.33f,1f-tilt/3f,-.66f,drop+(bend-2f*tilt)/3f,-1,.22f+leftEdge);
            opening.close();
            cavity.setAlpha(Math.round(199f*fade));
            canvas.drawPath(opening,cavity);
            float light=clamp((m-.10f)/.36f)*(1f-.94f*clamp(pucker));
            if(light>0f){
                opening.rewind();
                float l=.15f+.49f*bend-.70f*tilt,r=.15f+.49f*bend+.70f*tilt;
                float a=-.163f*bend-.233f*tilt,b=-.163f*bend+.233f*tilt;
                opening.moveTo(-.70f,l);
                opening.cubicTo(-.233f,.02f+a,.233f,.02f+b,.70f,r);
                opening.cubicTo(.233f,.34f+b,-.233f,.34f+a,-.70f,l);
                opening.close();
                enamel.setAlpha(Math.round(175f*light));
                canvas.drawPath(opening,enamel);
            }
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
