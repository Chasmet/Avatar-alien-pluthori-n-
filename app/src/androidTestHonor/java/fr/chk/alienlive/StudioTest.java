package fr.chk.alienlive;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.GridView;
import android.widget.SeekBar;
import android.widget.Switch;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Vérifie l'inflation réelle des écrans et le retour du plein écran sans audio. */
@RunWith(AndroidJUnit4.class)
public final class StudioTest {
    @Test public void studioAndFullScreen(){
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        AlienData.prefs(c).edit().putBoolean("autoUpdate",false)
            .putBoolean("cameraRefused",true).putBoolean("liveHintSeen",true)
            .putBoolean("useModel3D",false).putInt("character",1).commit();
        try(ActivityScenario<MainActivity> live=ActivityScenario.launch(MainActivity.class)){
            live.onActivity(a->{
                assertFalse(a.findViewById(R.id.buttonLipMic).isSelected());
                assertEquals(View.VISIBLE,a.findViewById(R.id.controlPanel).getVisibility());
                a.findViewById(R.id.buttonLive).performClick();
                assertEquals(View.GONE,a.findViewById(R.id.controlPanel).getVisibility());
                a.onBackPressed();
                assertEquals(View.VISIBLE,a.findViewById(R.id.header).getVisibility());
            });
        }
        try(ActivityScenario<SettingsActivity> settings=ActivityScenario.launch(SettingsActivity.class)){
            settings.onActivity(a->{
                a.findViewById(R.id.profile1).performClick();
                assertEquals(LipMotion.FAST,AlienData.prefs(a).getInt("lipProfile",-1));
                Switch animate=a.findViewById(R.id.animateMouth);
                animate.setChecked(false);
                assertFalse(a.findViewById(R.id.lipDelay).isEnabled());
                animate.setChecked(true);
                assertTrue(a.findViewById(R.id.lipDelay).isEnabled());
                assertEquals(20,((SeekBar)a.findViewById(R.id.lipDelay)).getMax());
            });
            settings.recreate();
            settings.onActivity(a->assertTrue(a.findViewById(R.id.profile1).isSelected()));
        }
        try(ActivityScenario<LibraryActivity> lib=ActivityScenario.launch(LibraryActivity.class)){
            lib.onActivity(a->assertEquals(AlienData.NAMES.length,((GridView)a.findViewById(R.id.gallery)).getCount()));
        }
        try(ActivityScenario<VoiceActivity> voice=ActivityScenario.launch(VoiceActivity.class)){
            voice.onActivity(a->assertTrue(a.findViewById(R.id.voiceToggle).isEnabled()));
        }
    }

    @Test public void acousticAmplitudeIsIndependentOfVisualRest(){
        FaceCalibration f=FaceCalibration.load(InstrumentationRegistry.getInstrumentation().getTargetContext());
        f.neutralMouth=.2f;f.openMouthReference=.4f;f.mouthMax=60;
        assertEquals(0f,f.mouth(.2f),.0001f);
        assertEquals(.6f,f.mouth(1f),.0001f);
        assertTrue(f.audioMouth(.15f)>0f);
    }

    @Test public void worldsCanBeSelectedWithoutChangingStoredSceneIds(){
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        int old=AlienData.scene(c);
        try{
            for(int index=0;index<4;index++){
                final int pos=index;
                Intent intent=new Intent(c,LibraryActivity.class).putExtra("scenes",true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try(ActivityScenario<LibraryActivity> lib=ActivityScenario.launch(intent)){
                    lib.onActivity(a->{
                        GridView grid=a.findViewById(R.id.gallery);
                        assertEquals(AlienData.SCENES.length,grid.getCount());
                        assertEquals(AlienData.SCENES[3],grid.getItemAtPosition(6));
                        assertEquals(AlienData.SCENES[pos==3?0:8+pos],grid.getItemAtPosition(pos));
                        grid.performItemClick(grid.getChildAt(pos),pos,grid.getItemIdAtPosition(pos));
                    });
                }
                assertEquals(pos==3?0:8+pos,AlienData.scene(c));
            }
        }finally{AlienData.prefs(c).edit().putInt("scene",old).commit();}
    }
}
