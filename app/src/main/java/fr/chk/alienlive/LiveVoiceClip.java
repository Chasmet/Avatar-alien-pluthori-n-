package fr.chk.alienlive;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Instantané volontaire du mix exact du direct. Aucun enregistreur supplémentaire. */
final class LiveVoiceClip {
    static final int RATE=44100, FRAMES=RATE*15;
    private final short[] pcm=new short[FRAMES];
    private int size;
    private boolean done, speech;

    synchronized void accept(short[] mixed,int count,float spokenLevel){
        if(done)return;
        int n=Math.min(count,pcm.length-size);
        if(n<=0)return;
        System.arraycopy(mixed,0,pcm,size,n);
        size+=n;
        if(spokenLevel>.004f)speech=true;
        if(size==pcm.length)done=true;
    }
    synchronized int frames(){return size;}
    synchronized boolean done(){return done;}
    synchronized boolean speech(){return speech;}
    synchronized void finish(){done=true;}
    synchronized void writeWave(OutputStream stream)throws IOException{
        if(!done||size==0)throw new IOException("Extrait indisponible");
        writeWave(stream,pcm,size);
    }
    static void writeWave(OutputStream stream,short[] pcm,int size)throws IOException{
        ByteBuffer data=ByteBuffer.allocate(44+2*size).order(ByteOrder.LITTLE_ENDIAN);
        data.putInt(0x46464952).putInt(36+2*size).putInt(0x45564157);
        data.putInt(0x20746d66).putInt(16).putShort((short)1).putShort((short)1);
        data.putInt(RATE).putInt(2*RATE).putShort((short)2).putShort((short)16);
        data.putInt(0x61746164).putInt(2*size);
        data.asShortBuffer().put(pcm,0,size);
        stream.write(data.array());
    }
}
