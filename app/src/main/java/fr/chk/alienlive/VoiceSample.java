package fr.chk.alienlive;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Uniquement les échantillons de sortie du moteur. L'original ne quitte pas le moteur. */
final class VoiceSample {
    static final int RATE=VoiceEngine.SAMPLE_RATE;
    static final int FRAMES=6*RATE;
    final short[] pcm=new short[FRAMES];
    final String settings;

    VoiceSample(String settings){this.settings=settings;}

    float level(int frame){
        int start=Math.max(0,frame-RATE/20);
        if(frame<=start)return 0;
        double energy=0;
        for(int i=start;i<frame;i++)energy+=(double)pcm[i]*pcm[i];
        return (float)(Math.sqrt(energy/(frame-start))/32768);
    }

    /** Retenir la meilleure fenêtre de 50 ms pour ne pas pénaliser une phrase courte. */
    float loudest(){
        float max=0;
        for(int i=RATE/20;i<=FRAMES;i+=RATE/20)max=Math.max(max,level(i));
        return max;
    }

    void writeWave(OutputStream stream)throws IOException{
        int bytes=pcm.length*2;
        ByteBuffer data=ByteBuffer.allocate(44+bytes).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x46464952).putInt(bytes+36).putInt(0x45564157); // RIFF, WAVE
        data.putInt(0x20746d66).putInt(16).putShort((short)1).putShort((short)1);
        data.putInt(RATE).putInt(2*RATE).putShort((short)2).putShort((short)16);
        data.putInt(0x61746164).putInt(bytes); // data
        data.asShortBuffer().put(pcm);
        stream.write(data.array());
    }
}
