package fr.chk.alienlive;

import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;

/** Local offline voice effect: granular two-tap pitch shifter and subtle robotic texture.
 *  Plays through the Android media output. It does NOT replace another app's microphone.
 *  Audio output remains within this app; Android does not replace other apps' microphone.
 */
public final class VoiceEngine {
    public interface Listener { void onState(String message); }
    public static final int SAMPLE_RATE = 44100;
    private static final float[] PITCH={.68f,.82f,1.18f,1.28f,1f,.53f,.91f,.76f};
    private static final int RING = 1 << 15;
    private final Listener listener;
    private static final int BLOCK=SAMPLE_RATE/100;
    private static final long STALE_MS=180L;
    private volatile Session active;
    private volatile int preset = 0;
    private volatile float depth=0.75f, effectMix=0.85f;
    public static final String[] PRESETS = {
        "Pluthor — voix abyssale","Pluthor — souverain","Annunaki — métal",
        "Spectral — aigu","Voix normale (contrôle)","Colosse — très grave",
        "Reptilien — rauque","Oracle — mystérieux"
    };
    public void setDepth(float v){depth=Math.max(0f,Math.min(1f,v));}
    public void setMix(float v){effectMix=Math.max(0f,Math.min(1f,v));}
    public float getLevel(){Session s=active;return s!=null&&s.running?s.level:0f;}

    long lastLipAt(){
        Session s=active;
        return s!=null&&s.running?s.lastAudioAt:0L;
    }
    WLipSync.Pose lipPose(){
        Session s=active;
        if(s==null||!s.running||s.analyzer==null)return WLipSync.Pose.REST;
        long at=s.lastAudioAt;
        return at>0L && SystemClock.uptimeMillis()-at<STALE_MS?s.analyzer.pose():WLipSync.Pose.REST;
    }
    public VoiceEngine(Listener listener) { this.listener = listener; }
    public boolean isRunning() { Session s=active;return s!=null&&s.running; }
    public void setPreset(int p) { preset = Math.max(0,Math.min(PRESETS.length-1,p)); }
    private void state(String s) { if(listener!=null)listener.onState(s); }

    /** Caller must have requested and received RECORD_AUDIO runtime permission. */
    @SuppressWarnings("MissingPermission")
    public synchronized boolean start() { return start(true,false); }

    @SuppressWarnings("MissingPermission")
    synchronized boolean start(boolean playback,boolean analyzeLips) {
        Session s=active;
        if(s!=null && s.running && (s.player!=null)==playback && (s.analyzer!=null)==analyzeLips)return true;
        if(s!=null)stop(false);
        AudioRecord input=null;
        AudioTrack output=null;
        try {
            int minIn = AudioRecord.getMinBufferSize(SAMPLE_RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            int minOut = playback?AudioTrack.getMinBufferSize(SAMPLE_RATE,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT):0;
            if(minIn<=0 || (playback && minOut<=0)) {state("Audio non pris en charge par ce téléphone");return false;}
            input = new AudioRecord(MediaRecorder.AudioSource.MIC,SAMPLE_RATE,AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(8192,minIn*2));
            if(input.getState()!=AudioRecord.STATE_INITIALIZED){close(input,output);state("Microphone indisponible");return false;}
            if(playback){
                AudioAttributes.Builder a = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH);
                if(Build.VERSION.SDK_INT>=29) a.setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL);
                AudioFormat fmt = new AudioFormat.Builder().setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
                output = new AudioTrack(a.build(),fmt,Math.max(BLOCK*4,minOut),AudioTrack.MODE_STREAM,AudioManager.AUDIO_SESSION_ID_GENERATE);
                if(output.getState()!=AudioTrack.STATE_INITIALIZED){close(input,output);state("Sortie audio indisponible");return false;}
            }
            Session next=new Session(input,output,analyzeLips);
            input.startRecording();
            if(input.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING){
                close(input,output);state("Microphone indisponible");return false;
            }
            if(playback)output.play();
            active=next;
            next.start();
        } catch (RuntimeException e) {
            active=null;
            close(input,output);
            state(e instanceof SecurityException?"Autorisation microphone refusée":
                "Audio non initialisé ("+e.getClass().getSimpleName()+")");
            return false;
        }
        state(playback?"Voix activée dans CHK":"wLipSync actif • micro seul");
        return true;
    }

    /** Each capture owns its buffers. A delayed read from a previous session
     * cannot overwrite the next session's pose, level, effects or time stamp. */
    private final class Session extends Thread {
        final AudioRecord recorder;
        final AudioTrack player;
        final WLipSync analyzer;
        volatile boolean running=true;
        volatile long lastAudioAt;
        volatile float level;
        final float[] history,echoHistory;
        long wrote;
        int echoAt;
        float phase,previousInput,highPassed,noiseEnvelope;

        Session(AudioRecord input,AudioTrack output,boolean analyzeLips){
            super("CHK-Voice-FX");
            recorder=input;player=output;
            analyzer=analyzeLips?new WLipSync(SAMPLE_RATE):null;
            history=player==null?null:new float[RING];
            echoHistory=player==null?null:new float[4096];
        }

        @Override public void run(){
            String error="Enregistrement interrompu";
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
                short[] in=new short[BLOCK];
                short[] out=player==null?null:new short[BLOCK];
                long silentSamples=0L;
                while(running){
                    error="Enregistrement interrompu";
                    int count=recorder.read(in,0,in.length);
                    if(!running||count<=0)break;
                    if(analyzer!=null){
                        long now=SystemClock.uptimeMillis();
                        if(lastAudioAt!=0L && now-lastAudioAt>=STALE_MS){
                            lastAudioAt=0L;
                            analyzer.reset();
                        }
                        if(analyzer.acceptBlock(in,count))lastAudioAt=now;
                    }
                    float energy=0f;
                    for(int i=0;i<count;i++){
                        float sample=in[i]/32768f;
                        energy+=sample*sample;
                        if(player!=null)out[i]=transform(in[i]);
                    }
                    float measured=(float)Math.sqrt(energy/count);
                    level+=(measured-level)*(measured>level?.52f:.18f);
                    silentSamples=energy<1e-7f?silentSamples+count:0L;
                    if(silentSamples>=SAMPLE_RATE*4L && silentSamples-count<SAMPLE_RATE*4L)
                        state("Aucun son du micro. Vérifie si une autre application l'utilise.");
                    if(player!=null){
                        error="Lecture audio interrompue";
                        int written=0;
                        while(written<count&&running){
                            int n=player.write(out,written,count-written);
                            if(n<=0)return;
                            written+=n;
                        }
                    }
                }
            } catch(RuntimeException ignored){
                // Record and playback errors share the same cleanup below.
            } finally {
                boolean interrupted=running;
                running=false;
                close(recorder,player);
                if(interrupted&&active==this)state(error);
            }
        }
        private float read(float delay) {
            // Only convert the bounded circular index to float. A long LIVE
            // otherwise loses fractional sample precision after a few minutes.
            float index = (wrote&(RING-1))-delay;
            int lo=(int)Math.floor(index);
            float sub=index-lo;
            float a=history[lo&(RING-1)];
            float b=history[(lo+1)&(RING-1)];
            return a+(b-a)*sub;
        }
        private short transform(short sample) {
            float inputSample=sample/32768f;
            // Filtrage passe-haut et réduction du souffle, sans latence supplémentaire.
            highPassed=inputSample-previousInput+.995f*highPassed;
            previousInput=inputSample;
            float filtered=highPassed;
            noiseEnvelope+=((Math.abs(filtered)>noiseEnvelope)?.10f:.003f)*(Math.abs(filtered)-noiseEnvelope);
            if(noiseEnvelope<.002f)filtered*=.30f;
            history[(int)(wrote&(RING-1))]=filtered;
            int mode=preset;
            float pitch=1f+(PITCH[Math.min(mode,PITCH.length-1)]-1f)*(.45f+depth*.9f);
            float v;
            if(mode==4 || wrote<SAMPLE_RATE*8/100){v=filtered;}
            else {
                float sweep=SAMPLE_RATE*.066f;
                phase+=(1f-pitch)/sweep;
                if(phase>=1f)phase-=1f;
                if(phase<0f)phase+=1f;
                float other=phase+.5f;
                if(other>=1f)other-=1f;
                float w=.5f-.5f*(float)Math.cos(2f*Math.PI*phase);
                float a=read(SAMPLE_RATE*.012f+sweep*phase);
                float b=read(SAMPLE_RATE*.012f+sweep*other);
                float fade=Math.min(1f,(wrote-SAMPLE_RATE*8/100)/(SAMPLE_RATE*.012f));
                v=filtered+fade*(w*a+(1f-w)*b-filtered);
            }
            if(mode!=4) {
                int delay=mode==7?3308:(mode==2?1544:2425);
                float old=echoHistory[(echoAt-delay)&(echoHistory.length-1)];
                echoHistory[echoAt]=v;
                echoAt=(echoAt+1)&(echoHistory.length-1);
                float mix=mode==2?0.09f:(mode==7?.30f:.17f);
                v=v*(1f-Math.min(.25f,mix*.35f))+old*mix;
                if(mode==1 || mode==6) v+=.10f*v*(float)Math.sin(2*Math.PI*120*wrote/SAMPLE_RATE);
                if(mode==2) v+=.07f*v*(float)Math.sin(2*Math.PI*48*wrote/SAMPLE_RATE);
            }
            wrote++;
            v=filtered*(1f-effectMix)+v*effectMix;
            float clipped = v*1.3f;
            clipped=clipped/(1f+Math.abs(clipped)*.4f);
            return (short)(Math.max(-1,Math.min(1,clipped))*32767f);
        }
    }

    public synchronized void stop() { stop(true); }
    private void stop(boolean announce) {
        Session s=active;
        active=null;
        if(s==null)return;
        s.running=false;
        try{s.recorder.stop();}catch(RuntimeException ignored){}
        if(s.player!=null)try{s.player.pause();s.player.flush();}catch(RuntimeException ignored){}
        if(s!=Thread.currentThread()){
            try{s.join(200);}catch(InterruptedException e){Thread.currentThread().interrupt();}
        }
        if(announce)state("Microphone arrêté");
    }
    private static void close(AudioRecord recorder,AudioTrack player){
        if(recorder!=null)try{recorder.release();}catch(RuntimeException ignored){}
        if(player!=null)try{player.release();}catch(RuntimeException ignored){}
    }
}
