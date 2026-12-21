package fr.chk.alienlive;

import android.view.View;
import android.widget.SeekBar;
import android.widget.Spinner;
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
                assertEquals(8,((Spinner)a.findViewById(R.id.voicePresets)).getCount());
                a.findViewById(R.id.voiceReset).performClick();
            });
            studio.recreate();
            studio.onActivity(a->{
                assertEquals(75,((SeekBar)a.findViewById(R.id.voiceDepth)).getProgress());
                assertEquals(85,((SeekBar)a.findViewById(R.id.voiceMix)).getProgress());
                assertEquals(View.GONE,a.findViewById(R.id.voiceProgress).getVisibility());
            });
        }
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
