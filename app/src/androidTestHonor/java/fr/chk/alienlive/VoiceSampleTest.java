package fr.chk.alienlive;

import android.view.View;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class VoiceSampleTest {
    @Test public void studioStartsSilentAndPreservesSliders(){
        try(ActivityScenario<VoiceActivity> studio=ActivityScenario.launch(VoiceActivity.class)){
            studio.onActivity(a->{
                assertTrue(a.findViewById(R.id.voiceRecord).isEnabled());
                assertTrue(a.findViewById(R.id.voiceToggle).isEnabled());
                assertEquals(View.GONE,a.findViewById(R.id.voiceSamplePanel).getVisibility());
                assertEquals(15,((Spinner)a.findViewById(R.id.voicePresets)).getCount());
                assertEquals(VoiceEngine.PRESETS.length,VoiceEngine.AMBIENCES.length);
                a.findViewById(R.id.voiceReset).performClick();
            });
            studio.recreate();
            studio.onActivity(a->{
                assertEquals(VoiceEngine.DEFAULT_DEPTH,((SeekBar)a.findViewById(R.id.voiceDepth)).getProgress());
                assertEquals(VoiceEngine.DEFAULT_MIX,((SeekBar)a.findViewById(R.id.voiceMix)).getProgress());
                assertEquals(VoiceEngine.DEFAULT_AMBIENCE,((SeekBar)a.findViewById(R.id.voiceAmbience)).getProgress());
                assertEquals(View.GONE,a.findViewById(R.id.voiceProgress).getVisibility());
            });
        }
    }

    @Test public void ambienceCanBeAuditionedChangedAndMutedWithoutRecording(){
        try(ActivityScenario<VoiceActivity> studio=ActivityScenario.launch(VoiceActivity.class)){
            studio.onActivity(a->{
                Spinner spinner=a.findViewById(R.id.voicePresets);
                TextView name=a.findViewById(R.id.voiceAmbienceName);
                SeekBar volume=a.findViewById(R.id.voiceAmbience);
                View preview=a.findViewById(R.id.voicePreview);
                int initial=spinner.getSelectedItemPosition();
                for(int i=0;i<VoiceEngine.PRESETS.length;i++){
                    int pos=(initial+i)%VoiceEngine.PRESETS.length;
                    assertEquals(VoiceEngine.AMBIENCES[pos],name.getText().toString());
                    TextView row=(TextView)spinner.getAdapter().getDropDownView(pos,null,spinner);
                    assertTrue(row.getText().toString().contains(VoiceEngine.PRESETS[pos]));
                    assertTrue(row.getText().toString().contains(VoiceEngine.AMBIENCES[pos]));
                    a.findViewById(R.id.voiceNext).performClick();
                }
                assertEquals(initial,spinner.getSelectedItemPosition());
                volume.setProgress(37);
                assertTrue(preview.isEnabled());
                preview.performClick();
                assertTrue(preview.isSelected());
                assertEquals(View.VISIBLE,a.findViewById(R.id.voiceProgress).getVisibility());
                a.findViewById(R.id.voicePrevious).performClick();
                assertTrue(preview.isSelected());
                assertEquals("Coupé",((TextView)a.findViewById(R.id.voiceDb)).getText().toString());
                a.findViewById(R.id.voiceMute).performClick();
                assertEquals(0,volume.getProgress());
                assertFalse(preview.isEnabled());
                assertFalse(preview.isSelected());
                assertEquals(View.GONE,a.findViewById(R.id.voiceSamplePanel).getVisibility());
                a.findViewById(R.id.voiceMute).performClick();
                assertEquals(37,volume.getProgress());
                assertTrue(preview.isEnabled());
                a.findViewById(R.id.voiceNext).performClick();
            });
            studio.recreate();
            studio.onActivity(a->{
                assertEquals(37,((SeekBar)a.findViewById(R.id.voiceAmbience)).getProgress());
                assertFalse(a.findViewById(R.id.voicePreview).isSelected());
                assertEquals(View.GONE,a.findViewById(R.id.voiceProgress).getVisibility());
                a.findViewById(R.id.voiceReset).performClick();
            });
        }
    }

    @Test public void twoPreviewsHaveDistinctSoundAndEndInSilence(){
        VoiceSample depths=VoiceActivity.renderAmbience(0);
        VoiceSample shadow=VoiceActivity.renderAmbience(8);
        assertEquals(6*44100,depths.pcm.length);
        assertTrue(depths.loudest()>.005f);
        assertTrue(shadow.loudest()>.005f);
        assertEquals(0,depths.pcm[depths.pcm.length-1]);
        assertFalse(java.util.Arrays.equals(depths.pcm,shadow.pcm));
    }

    @Test public void littleEndianWaveContainsExactlySixSeconds()throws Exception{
        VoiceSample sample=new VoiceSample("Pluthor");
        assertEquals(0f,sample.loudest(),0f);
        for(int i=0;i<sample.pcm.length;i++)sample.pcm[i]=(short)((i&1)==0?-8192:8192);
        assertEquals(.25f,sample.loudest(),.00001f);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        sample.writeWave(out);
        byte[] wav=out.toByteArray();
        ByteBuffer b=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(44+6*2*44100,wav.length);
        assertEquals("RIFF",new String(wav,0,4,StandardCharsets.US_ASCII));
        assertEquals(wav.length-8,b.getInt(4));
        assertEquals("WAVEfmt ",new String(wav,8,8,StandardCharsets.US_ASCII));
        assertEquals(1,b.getShort(20));
        assertEquals(1,b.getShort(22));
        assertEquals(44100,b.getInt(24));
        assertEquals(16,b.getShort(34));
        assertEquals("data",new String(wav,36,4,StandardCharsets.US_ASCII));
        assertEquals(wav.length-44,b.getInt(40));
        assertEquals(-8192,b.getShort(44));
        assertEquals(8192,b.getShort(wav.length-2));
    }
}
