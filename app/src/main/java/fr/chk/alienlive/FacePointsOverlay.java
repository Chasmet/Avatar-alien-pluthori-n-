package fr.chk.alienlive;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Repères visuels sur le GLB. Mode précis : zoom 100–500 %, panoramique à deux
 * doigts, placement au doigt et ajustement fin jusqu'à 0,1 %.
 * Le viewport est partagé avec Alien3DView pour garder les repères alignés.
 */
public final class FacePointsOverlay extends View {
    public interface Listener {
        void onMove(int point,float x,float y);
        default void onRelease(){}
        default void onSelect(){}
        default void onViewport(float zoom,float offsetX,float offsetY){}
    }
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private FaceCalibration settings;
    private Listener listener;
    private final float density;
    private int dragging=-1, selected=2;
    private float zoom=1f,offsetX=0f,offsetY=0f;
    private float pointerDistance=0f,lastCenterX=0f,lastCenterY=0f;
    private float modelAspect,downX,downY,grabX,grabY;
    private boolean pressedHandle,moving,placeSelected;
    private boolean precision=false,pinching=false;
    private static final int[] COLORS={0xFF67E8F9,0xFF67E8F9,0xFFFFA5D4,0xFFFFCD82};
    private static final String[] LABELS={"G","D","B","N"};

    public FacePointsOverlay(Context context){
        super(context);
        density=getResources().getDisplayMetrics().density;
        setLayerType(View.LAYER_TYPE_SOFTWARE,null);
    }
    public void configure(FaceCalibration cal,Listener changed){
        settings=cal;listener=changed;invalidate();
    }
    public void setPrecision(boolean enabled){
        precision=enabled;dragging=-1;pinching=false;invalidate();
    }
    public boolean isPrecision(){return precision;}
    public int selectedPoint(){return selected;}
    public float zoom(){return zoom;}
    private boolean showNose;
    void setNoseVisible(boolean enabled){
        if(showNose==enabled)return;
        showNose=enabled;
        if(!enabled&&selected==3){selected=2;placeSelected=false;dragging=-1;}
        invalidate();
    }
    private int pointCount(){return showNose&&modelAspect>0f&&settings!=null&&settings.hasRig()?4:3;}
    public void selectPoint(int point){
        if(point>=0&&point<pointCount()){selected=point;placeSelected=true;invalidate();}
    }
    /** L'aspect est celui des sommets transformés de la scène, pas celui de l'écran. */
    public void setModelAspect(float aspect){
        modelAspect=aspect>0 && aspect<Float.POSITIVE_INFINITY?aspect:0f;
        invalidate();
    }
    public void zoomBy(float factor){
        if(modelAspect>0f)centerOnSelected(zoom*factor);
        else setViewport(zoom*factor,offsetX,offsetY);
    }
    private void centerOnSelected(float z){
        if(settings==null)return;
        float[] p=settings.point(selected);
        center(z,p[0],p[1]);
    }
    /** Cadre les trois points, y compris si le visage n'occupe qu'une petite
     * partie d'un personnage en pied. Les coordonnées Y augmentent vers le haut. */
    public void frameFace(){
        if(modelAspect<=0 || settings==null || getWidth()==0 || getHeight()==0)return;
        float[] l=settings.point(0),r=settings.point(1),m=settings.point(2);
        float spanX=Math.abs(r[0]-l[0])*modelW();
        float spanY=Math.abs(Math.max(l[1],r[1])-m[1])*modelH();
        float z=Math.min(.39f*getWidth()/Math.max(1f,spanX),.36f*getHeight()/Math.max(1f,spanY));
        center(z,.5f*(l[0]+r[0]),.5f*(Math.max(l[1],r[1])+m[1]));
    }
    private void center(float requested,float x,float y){
        float z=limit(requested,1f,5f);
        if(z<=1f){resetViewport();return;}
        centerViewport(z,(.5f-x)*modelW()*z,(y-.5f)*modelH()*z);
    }
    private void centerViewport(float z,float dx,float dy){
        setViewport(z,dx/Math.max(1,getWidth()),dy/Math.max(1,getHeight()));
    }
    public void resetViewport(){setViewport(1f,0f,0f);}
    private static float limit(float v,float min,float max){return Math.max(min,Math.min(max,v));}
    private void setViewport(float z,float dx,float dy){
        zoom=limit(z,1f,5f);
        float maxX=modelAspect>0?.5f*modelW()*zoom/Math.max(1,getWidth()):1.5f;
        float maxY=modelAspect>0?.5f*modelH()*zoom/Math.max(1,getHeight()):1.5f;
        offsetX=limit(dx,-maxX,maxX);
        offsetY=limit(dy,-maxY,maxY);
        if(listener!=null)listener.onViewport(zoom,offsetX,offsetY);
        invalidate();
    }
    // Les GLB importés suivent la projection orthographique de la scène.
    // Les modèles intégrés gardent le cadrage d'origine et leurs UV propres.
    private float modelW(){
        return modelAspect>0f?.90f*Math.min(getWidth(),getHeight()*modelAspect):.74f*getWidth();
    }
    private float modelH(){
        return modelAspect>0f?.90f*Math.min(getHeight(),getWidth()/modelAspect):.89f*getHeight();
    }
    private float screenX(float n){
        return getWidth()*(.5f+offsetX)+(n-.5f)*modelW()*zoom;
    }
    private float screenY(float n){
        return getHeight()*(.5f+offsetY)+(.5f-n)*modelH()*zoom;
    }
    private float normalizedX(float x){
        return FaceCalibration.clamp(.5f+(x-getWidth()*(.5f+offsetX))/Math.max(.001f,modelW()*zoom));
    }
    private float normalizedY(float y){
        return FaceCalibration.clamp(.5f-(y-getHeight()*(.5f+offsetY))/Math.max(.001f,modelH()*zoom));
    }
    public void nudgeSelected(float dx,float dy){
        if(settings==null)return;
        placeSelected=false;
        float[] point=settings.point(selected);
        float x=FaceCalibration.clamp(point[0]+dx);
        float y=FaceCalibration.clamp(point[1]+dy);
        settings.setPoint(selected,x,y);
        if(listener!=null)listener.onMove(selected,x,y);
        invalidate();
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        if(settings==null)return;
        float[] l=settings.point(0),rPoint=settings.point(1);
        float separation=Math.abs(l[0]-rPoint[0])*modelW()*zoom;
        for(int i=0;i<pointCount();i++){
            float[] point=settings.point(i);
            float px=screenX(point[0]),py=screenY(point[1]);
            boolean active=precision&&selected==i;
            float r=limit(separation*(i==3?.115f:.19f),6f*density,(active?15f:11f)*density);
            // Contour noir pour que les repères soient visibles sur une peau claire.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3.5f*density);paint.setColor(0xE9000015);
            canvas.drawCircle(px,py,r,paint);
            paint.setStrokeWidth((active?2.2f:1.3f)*density);
            paint.setColor(COLORS[i]);canvas.drawCircle(px,py,r,paint);
            // Le centre reste libre pour voir l'iris ou la ligne des lèvres.
            canvas.drawLine(px-r*1.35f,py,px-r*.55f,py,paint);
            canvas.drawLine(px+r*.55f,py,px+r*1.35f,py,paint);
            canvas.drawLine(px,py-r*1.35f,px,py-r*.55f,paint);
            canvas.drawLine(px,py+r*.55f,px,py+r*1.35f,paint);
            if(!active&&separation<60f*density)continue;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xE9000015);
            float lx=px+(i==0?-1f:1f)*(r+6f*density);
            float ly=py+(i==3?0f:i==2?1f:-1f)*(r+6f*density);
            canvas.drawCircle(lx,ly,9f*density,paint);
            paint.setColor(active?0xFF62E7C3:Color.WHITE);
            paint.setTextSize(11f*density);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(LABELS[i],lx,ly+3.5f*density,paint);
        }
        if(!precision){
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTextSize(11f*density);paint.setColor(0xFFE6D6FF);
            canvas.drawText(pointCount()==4?"GLISSER LES POINTS G / D / N / B":"GLISSER LES POINTS G / D / B",8f*density,
                getHeight()-12f*density,paint);
        }
    }
    private static float span(MotionEvent event){
        if(event.getPointerCount()<2)return 0f;
        float x=event.getX(0)-event.getX(1),y=event.getY(0)-event.getY(1);
        return (float)Math.hypot(x,y);
    }
    private static float midX(MotionEvent event){return (event.getX(0)+event.getX(1))*.5f;}
    private static float midY(MotionEvent event){return (event.getY(0)+event.getY(1))*.5f;}
    @Override public boolean onTouchEvent(MotionEvent event){
        if(settings==null||listener==null)return false;
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            dragging=-1;pinching=false;moving=false;
            downX=event.getX();downY=event.getY();
            grabX=grabY=0f;
            float min=Float.MAX_VALUE;
            int nearest=-1;
            for(int i=0;i<pointCount();i++){
                float[] p=settings.point(i);
                float dx=event.getX()-screenX(p[0]),dy=event.getY()-screenY(p[1]);
                float dist=dx*dx+dy*dy;
                if(dist<min){min=dist;nearest=i;}
            }
            // Sur un personnage en pied, les yeux peuvent être distants de
            // moins de 20 dp. Le choix explicite prime sur la proximité.
            pressedHandle=!placeSelected&&min<Math.pow((precision?22f:30f)*density,2);
            if(pressedHandle){
                selected=nearest;dragging=selected;
                // Garder le décalage entre le doigt et le viseur, notamment
                // quand on saisit le bord pour ne pas cacher la bouche.
                float[] p=settings.point(selected);
                grabX=screenX(p[0])-downX;
                grabY=screenY(p[1])-downY;
                listener.onSelect();
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();return true;
            }
            if(precision){
                // Appui libre : place directement le repère déjà sélectionné.
                dragging=selected;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            return false;
        }
        if(action==MotionEvent.ACTION_POINTER_DOWN&&event.getPointerCount()>=2){
            pinching=true;dragging=-1;
            pointerDistance=Math.max(10f,span(event));
            lastCenterX=midX(event);lastCenterY=midY(event);
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if(action==MotionEvent.ACTION_MOVE){
            if(pinching&&event.getPointerCount()>=2){
                float nextDistance=Math.max(10f,span(event));
                float cx=midX(event),cy=midY(event);
                float previousZoom=zoom;
                float nextZoom=limit(zoom*nextDistance/pointerDistance,1f,5f);
                float ratio=nextZoom/previousZoom;
                float w=Math.max(1f,getWidth()),h=Math.max(1f,getHeight());
                float nx=offsetX+(lastCenterX/w-.5f-offsetX)*(1f-ratio)
                    +(cx-lastCenterX)/w;
                float ny=offsetY+(lastCenterY/h-.5f-offsetY)*(1f-ratio)
                    +(cy-lastCenterY)/h;
                setViewport(nextZoom,nx,ny);
                pointerDistance=nextDistance;
                lastCenterX=cx;lastCenterY=cy;
                return true;
            }
            if(dragging>=0&&!pinching){
                if(!moving&&Math.hypot(event.getX()-downX,event.getY()-downY)<4f*density)return true;
                moving=true;
                float x=normalizedX(event.getX()+grabX),y=normalizedY(event.getY()+grabY);
                settings.setPoint(dragging,x,y);
                listener.onMove(dragging,x,y);
                invalidate();return true;
            }
            return true;
        }
        if(action==MotionEvent.ACTION_POINTER_UP){
            pinching=true;dragging=-1;return true;
        }
        if(action==MotionEvent.ACTION_UP){
            if(dragging>=0&&!pinching&&(moving||!pressedHandle)){
                float x=normalizedX(event.getX()+grabX),y=normalizedY(event.getY()+grabY);
                settings.setPoint(dragging,x,y);
                listener.onMove(dragging,x,y);
                listener.onRelease();
                placeSelected=false;
                performClick();
            }
            dragging=-1;pinching=false;
            invalidate();return true;
        }
        if(action==MotionEvent.ACTION_CANCEL){
            dragging=-1;pinching=false;invalidate();return true;
        }
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
