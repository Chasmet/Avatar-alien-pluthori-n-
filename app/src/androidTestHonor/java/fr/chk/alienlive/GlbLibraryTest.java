package fr.chk.alienlive;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.widget.GridView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class GlbLibraryTest {
    @Test public void multiPickerAcceptsClipOnlyAndDeduplicatesData(){
        Uri a=Uri.parse("content://documents/1"),b=Uri.parse("content://documents/2");
        ClipData clips=ClipData.newRawUri("GLB",a);
        clips.addItem(new ClipData.Item(b));
        Intent intent=new Intent();
        intent.setClipData(clips);
        assertEquals(Arrays.asList(a,b),LibraryActivity.pickedUris(intent,true));
        intent.setData(a);
        assertEquals(Arrays.asList(a,b),LibraryActivity.pickedUris(intent,true));
        assertEquals(Collections.singletonList(a),LibraryActivity.pickedUris(intent,false));
    }

    @Test public void importsShareGalleryAndKeepIndividualFiles()throws Exception{
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences prefs=AlienData.prefs(c);
        int before=GlbCollection.list(c).size();
        int character=AlienData.character(c);
        boolean use3D=prefs.getBoolean("useModel3D",true);
        String previous=prefs.getString("activeCustomGlbId",null);
        File original=File.createTempFile("modele",".glb (1)",c.getCacheDir());
        File invalid=File.createTempFile("invalide",".glb",c.getCacheDir());
        GlbCollection.Model first=null,second=null;
        try{
            try(InputStream in=c.getAssets().open("pluthorien_alpha.glb");
                FileOutputStream out=new FileOutputStream(original)){
                byte[] buffer=new byte[32768];
                int n;
                while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            }
            Uri uri=Uri.fromFile(original);
            String name=GlbCollection.displayName(c,uri);
            assertFalse(name.contains(".glb"));
            first=GlbCollection.importFile(c,uri);
            second=GlbCollection.importFile(c,uri,"Seconde copie",false);
            assertNotEquals(first.id,second.id);
            assertEquals(first.id,GlbCollection.selected(c).id);
            try{
                GlbCollection.importFile(c,Uri.fromFile(invalid));
                fail("Un fichier vide doit être refusé");
            }catch(Exception expected){assertEquals(first.id,GlbCollection.selected(c).id);}
            assertEquals(before+2,GlbCollection.list(c).size());
            String key=FaceCalibration.keyFor(c);
            GlbCollection.rename(c,first.id,"Mon modèle");
            assertEquals("Mon modèle",GlbCollection.selected(c).name);
            assertEquals(key,FaceCalibration.keyFor(c));

            Bitmap preview=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);
            assertFalse(GlbThumbnail.save(first.file,preview));
            preview.setPixel(10,12,Color.WHITE);
            preview.setPixel(39,51,Color.WHITE);
            assertTrue(GlbThumbnail.save(first.file,preview));
            Bitmap saved=BitmapFactory.decodeFile(GlbThumbnail.file(first.file).getPath());
            assertNotNull(saved);
            assertEquals(30,saved.getWidth());
            assertEquals(40,saved.getHeight());
            saved.recycle();preview.recycle();
            String newest=second.id;
            try(ActivityScenario<LibraryActivity> activity=ActivityScenario.launch(LibraryActivity.class)){
                activity.onActivity(a->{
                    GridView grid=a.findViewById(R.id.gallery);
                    assertEquals(AlienData.NAMES.length+before+2,grid.getCount());
                    assertEquals(newest,((GlbCollection.Model)grid.getItemAtPosition(0)).id);
                    assertEquals(AlienData.NAMES[0],grid.getItemAtPosition(before+2));
                });
            }
            // The currently selected imported model opens in the editor without
            // camera permission. Manually positioned lips survive a UI restart.
            FaceCalibration cal=FaceCalibration.load(c);
            cal.setPoint(0,.37f,.70f);cal.setPoint(1,.63f,.70f);cal.setPoint(2,.50f,.53f);
            cal.save(c);
            try(ActivityScenario<FaceCalibrationActivity> editor=ActivityScenario.launch(FaceCalibrationActivity.class)){
                editor.onActivity(a->{
                    assertTrue(a.findViewById(R.id.calRigTab).isSelected());
                    assertEquals(android.view.View.GONE,a.findViewById(R.id.calCameraSlot).getVisibility());
                    assertEquals(android.view.View.VISIBLE,a.findViewById(R.id.calRigActions).getVisibility());
                });
                editor.recreate();
                editor.onActivity(a->{
                    assertTrue(FaceCalibration.load(a).hasRig());
                    assertEquals(.53f,FaceCalibration.load(a).effectivePoint(2)[1],.0001f);
                });
            }finally{prefs.edit().remove("face_cal_v1_"+key).commit();}
            GlbCollection.delete(c,second.id);
            assertTrue(first.file.isFile());
            assertEquals(first.id,GlbCollection.selected(c).id);
            assertFalse(second.file.exists());
            second=null;
        }finally{
            if(second!=null)GlbCollection.delete(c,second.id);
            if(first!=null)GlbCollection.delete(c,first.id);
            prefs.edit().putInt("character",character).putBoolean("useModel3D",use3D)
                .putString("activeCustomGlbId",previous).commit();
            original.delete();invalid.delete();
        }
        assertEquals(before,GlbCollection.list(c).size());
    }
}
