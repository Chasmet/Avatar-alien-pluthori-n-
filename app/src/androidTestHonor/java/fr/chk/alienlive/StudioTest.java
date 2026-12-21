package fr.chk.alienlive;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.graphics.BitmapFactory;
import java.util.HashSet;
import java.util.Set;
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
                assertNotNull(a.panelForTest());
                assertTrue(a.panelForTest().isShowing());
                assertFalse(a.findViewById(R.id.buttonVoice).isSelected());
                assertFalse(a.panelForTest().findViewById(R.id.shareRecord).isEnabled());
                a.panelForTest().findViewById(R.id.shareFull).performClick();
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

    private static ActivityScenario<LibraryActivity> openScenes(Context c){
        Intent intent=new Intent(c,LibraryActivity.class).putExtra("scenes",true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return ActivityScenario.launch(intent);
    }

    @Test public void everyWorldHasAnImageAndOneCategory(){
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        int old=AlienData.scene(c);
        assertEquals(11,AlienData.FIRST_LIVE);
        assertEquals(41,AlienData.SCENES.length);
        assertEquals(AlienData.SCENES.length,AlienData.BACKGROUNDS.length);
        Set<Integer> images=new HashSet<>();
        for(int id=AlienData.FIRST_LIVE;id<AlienData.SCENES.length;id++){
            assertTrue(images.add(AlienData.BACKGROUNDS[id]));
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inJustDecodeBounds=true;
            BitmapFactory.decodeResource(c.getResources(),AlienData.BACKGROUNDS[id],options);
            assertTrue(options.outHeight>options.outWidth&&options.outWidth>0);
            assertTrue(AlienData.hasWorldLayer(id));
            assertFalse(WorldWeather.effect(id).isEmpty());
        }
        try(ActivityScenario<LibraryActivity> lib=openScenes(c)){
            lib.onActivity(a->{
                GridView grid=a.findViewById(R.id.gallery);
                LinearLayout row=a.findViewById(R.id.sceneFilters);
                assertEquals(7,row.getChildCount());
                assertEquals(AlienData.SCENES.length,grid.getCount());
                for(int pos=0;pos<grid.getCount();pos++){
                    int id=(11+pos)%41;
                    assertEquals(id,grid.getItemIdAtPosition(pos));
                    assertEquals(AlienData.SCENES[id],grid.getItemAtPosition(pos));
                }
                Set<Integer> seen=new HashSet<>();
                for(int choice=1;choice<row.getChildCount();choice++){
                    row.getChildAt(choice).performClick();
                    assertTrue(row.getChildAt(choice).isSelected());
                    assertTrue(grid.getCount()>0);
                    for(int pos=0;pos<grid.getCount();pos++){
                        int id=(int)grid.getItemIdAtPosition(pos);
                        assertTrue(seen.add(id));
                        assertEquals(choice==6,id<AlienData.FIRST_LIVE);
                        assertEquals(AlienData.SCENES[id],grid.getItemAtPosition(pos));
                    }
                }
                assertEquals(AlienData.SCENES.length,seen.size());
                assertEquals(AlienData.CUSTOM_SCENE,grid.getItemIdAtPosition(3));
                assertEquals(old,AlienData.scene(c));
            });
            lib.recreate();
            lib.onActivity(a->{
                GridView grid=a.findViewById(R.id.gallery);
                assertEquals(11,grid.getCount());
                assertEquals("Passerelle de Pluthor",grid.getItemAtPosition(0));
                a.findViewById(R.id.findScene).performClick();
                assertEquals(41,grid.getCount());
                assertEquals(old,AlienData.scene(c));
            });
        }
    }

    @Test public void worldsCanBeSelectedWithoutChangingStoredSceneIds(){
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        int old=AlienData.scene(c);
        try{
            // Choix depuis Tout, Espace, puis Classiques. Le 3 reste l'import personnel.
            for(int[] step:new int[][]{{0,0,11},{2,0,12},{2,1,13},{2,5,40},{6,0,0},{6,8,8}}){
                try(ActivityScenario<LibraryActivity> lib=openScenes(c)){
                    lib.onActivity(a->{
                        GridView grid=a.findViewById(R.id.gallery);
                        LinearLayout row=a.findViewById(R.id.sceneFilters);
                        row.getChildAt(step[0]).performClick();
                        assertEquals(AlienData.SCENES[step[2]],grid.getItemAtPosition(step[1]));
                        grid.performItemClick(grid.getAdapter().getView(step[1],null,grid),step[1],
                            grid.getItemIdAtPosition(step[1]));
                    });
                }
                assertEquals(step[2],AlienData.scene(c));
            }
        }finally{AlienData.prefs(c).edit().putInt("scene",old).commit();}
    }
}
