package fr.chk.alienlive;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.View;
import android.content.Context;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class WeatherTest {
    @Test public void visibleMotionWithoutAnyCameraOrBitmapMovement(){
        WorldWeather weather=new WorldWeather();
        Bitmap target=Bitmap.createBitmap(180,320,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(target);
        int[] pixels=new int[180*320];
        float[] v=new float[4];
        for(int scene=11;scene<=40;scene++){
            LiveFraming.place(180,320,502,1016,scene,0,.5f,.5f,false,v);
            RectF frame=new RectF(v[0],v[1],v[2],v[3]);
            long first=0;
            boolean changed=false;
            for(int t=0;t<=4200;t+=1400){
                target.eraseColor(0xff555555);
                int depth=canvas.getSaveCount();
                weather.draw(canvas,180,320,scene,0,85,false,t,frame);
                assertEquals(depth,canvas.getSaveCount());
                assertFalse(weather.label(scene,0,t).isEmpty());
                target.getPixels(pixels,0,180,0,0,180,320);
                long hash=java.util.Arrays.hashCode(pixels);
                if(t==0)first=hash;else if(hash!=first)changed=true;
            }
            assertTrue(AlienData.SCENES[scene],changed);
            target.eraseColor(0xff123456);
            weather.draw(canvas,180,320,scene,5,0,true,9000,frame);
            assertEquals(0xff123456,target.getPixel(90,160));
        }
    }

    @Test public void previewHidesAndRestoresStageControls(){
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        int old=AlienData.scene(c);
        AlienData.prefs(c).edit().putBoolean("autoUpdate",false)
            .putBoolean("cameraRefused",true).putInt("scene",12).commit();
        try(ActivityScenario<MainActivity> live=ActivityScenario.launch(MainActivity.class)){
            live.onActivity(a->{
                a.findViewById(R.id.sceneName).performClick();
                assertEquals(View.GONE,a.findViewById(R.id.controlPanel).getVisibility());
                a.findViewById(R.id.alienStage).performClick();
                assertEquals(View.VISIBLE,a.findViewById(R.id.controlPanel).getVisibility());
                assertEquals(12,AlienData.scene(c));
            });
        }finally{AlienData.prefs(c).edit().putInt("scene",old).commit();}
    }
}
