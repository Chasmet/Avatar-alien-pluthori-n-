package fr.chk.alienlive;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class TestLiveVoiceClip {
    private static void require(boolean good){if(!good)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        LiveVoiceClip clip=new LiveVoiceClip();
        short[] frame={-12000,12000,222,333};
        clip.accept(frame,2,.1f);
        frame[0]=0;
        clip.accept(frame,3,.04f);
        clip.finish();
        clip.accept(frame,4,.9f);
        require(clip.done()&&clip.frames()==5&&clip.speech());
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        clip.writeWave(out);
        ByteBuffer wave=ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        require(wave.getInt(0)==0x46464952&&wave.getInt(4)==46&&wave.getInt(24)==44100&&wave.getInt(40)==10);
        require(wave.getShort(44)==-12000&&wave.getShort(46)==12000&&wave.getShort(48)==0&&wave.getShort(50)==12000&&wave.getShort(52)==222);
        LiveVoiceClip longClip=new LiveVoiceClip();
        short[] block=new short[441];
        for(int i=0;i<2000;i++)longClip.accept(block,block.length,0);
        require(longClip.done()&&longClip.frames()==15*44100&&!longClip.speech());
        System.out.println("OK prise du mix exact · fin volontaire, limite 15 s, WAV, silence");
    }
}
