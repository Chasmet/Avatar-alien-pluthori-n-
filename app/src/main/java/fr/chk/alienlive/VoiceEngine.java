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

import android.media.audiofx.AcousticEchoCanceler;

/** Le micro alimente les lèvres et le vocodeur séparément. Le flux de sortie
 * est destiné à la piste multimédia Android ou à un court test en mémoire. */
public final class VoiceEngine {
    public interface Listener { void onState(String message); }
    public static final int SAMPLE_RATE=AlienVoiceProcessor.RATE;
    static final int EFFECT_DELAY_MS=Math.round(1000f*AlienVoiceProcessor.LATENCY_SAMPLES/SAMPLE_RATE);
    private volatile int captured;
    private final Listener listener;
    private static final int BLOCK=SAMPLE_RATE/100;
    private static final long STALE_MS=180L;
    private volatile Session active;
    private volatile int preset = 0;
    static final int DEFAULT_DEPTH=52, DEFAULT_MIX=30, DEFAULT_AMBIENCE=16;
    private volatile float depth=DEFAULT_DEPTH/100f, effectMix=DEFAULT_MIX/100f;
    private volatile float ambience=DEFAULT_AMBIENCE/100f;
    private volatile boolean hasSpeech;
    private boolean clear=true,game=true;

    // La sélection concerne la piste de lecture Android, jamais la source du micro.
    synchronized void setOutput(boolean clear,boolean game){
        this.clear=clear;
        this.game=game;
    }
    static AudioAttributes shareAttributes(boolean game){
        AudioAttributes.Builder a=new AudioAttributes.Builder()
            .setUsage(game?AudioAttributes.USAGE_GAME:AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC);
        if(Build.VERSION.SDK_INT>=29)a.setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL);
        return a.build();
    }
    LiveVoiceClip beginClip(){
        Session s=active;
        if(s==null||!s.running||s.player==null)return null;
        LiveVoiceClip clip=new LiveVoiceClip();
        s.clip=clip;
        return clip;
    }
    boolean playCheck(){
        Session s=active;
        if(s==null||!s.running||s.player==null)return false;
        s.checkRequested=true;
        return true;
    }
    // Interrogation hors du thread de rendu audio. Un niveau nul à lui seul
    // ne distingue pas un silence normal d'une capture suspendue par Android.
    boolean isSilenced(){
        Session s=active;
        if(Build.VERSION.SDK_INT>=29&&s!=null&&s.running){
            try{
                android.media.AudioRecordingConfiguration cfg=s.recorder.getActiveRecordingConfiguration();
                return cfg!=null&&cfg.isClientSilenced();
            }catch(RuntimeException ignored){ /* La session vient de se terminer. */ }
        }
        return false;
    }
    boolean missingInput(){
        Session s=active;
        return s!=null&&s.running&&s.noInput;
    }
    public static final String[] PRESETS={
        "Abyssale","Souverain","Annunaki","Spectrale","Androïde","Colosse","Reptilien",
        "Oracle","Ombre","Alien","Sirène","Sentinelle","Chaman","Cristal","Néant"
    };
    public static final String[] AMBIENCES={
        "Profondeurs et sonar","Chœur du temple","Réacteurs orbitaux","Vent spectral",
        "Passerelle radio","Roches et grondements","Jungle nocturne","Carillons du sanctuaire",
        "Grotte et gouttes","Signaux extraterrestres","Vagues lointaines","Radar et servomoteurs",
        "Percussions rituelles","Résonances de cristal","Nappes cosmiques"
    };
    public void setAmbience(float v){ambience=v>0?Math.min(1f,v):0f;}
    public boolean sampleHasSpeech(){return hasSpeech;}
    public String voiceName(){return PRESETS[preset];}
    float getSpokenLevel(){Session s=active;return s!=null&&s.running?s.spokenLevel:0f;}
    public void setDepth(float v){depth=Math.max(0f,Math.min(1f,v));}
    public void setMix(float v){effectMix=Math.max(0f,Math.min(1f,v));}
    public float getLevel(){Session s=active;return s!=null&&s.running?s.level:0f;}

    public float getOutputLevel(){Session s=active;return s!=null&&s.running?s.outputLevel:0f;}
    public int sampleCount(){return captured;}
    public synchronized boolean startSample(short[] buffer){
        if(buffer==null||buffer.length<1)throw new IllegalArgumentException("Extrait vide");
        return start(false,false,buffer);
    }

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

    synchronized boolean start(boolean playback,boolean analyzeLips) {
        return start(playback,analyzeLips,null);
    }

    @SuppressWarnings("MissingPermission")
    private boolean start(boolean playback,boolean analyzeLips,short[] sample) {
        Session s=active;
        if(sample==null && s!=null && s.sample==null && s.running && (s.player!=null)==playback && (s.analyzer!=null)==analyzeLips
                && (!playback||(s.gameOutput==game&&s.clearMode==clear)))return true;
        if(s!=null)stop(false);
        captured=0;
        hasSpeech=false;
        AcousticEchoCanceler aec=null;
        AudioRecord input=null;
        AudioTrack output=null;
        try {
            int minIn = AudioRecord.getMinBufferSize(SAMPLE_RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            int minOut = playback?AudioTrack.getMinBufferSize(SAMPLE_RATE,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT):0;
            if(minIn<=0 || (playback && minOut<=0)) {state("Audio non pris en charge par ce téléphone");return false;}
            input = new AudioRecord(MediaRecorder.AudioSource.MIC,SAMPLE_RATE,AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(8192,minIn*2));
            if(input.getState()!=AudioRecord.STATE_INITIALIZED){close(input,output,aec);state("Microphone indisponible");return false;}
            if(playback){
                AudioFormat fmt = new AudioFormat.Builder().setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
                output = new AudioTrack(shareAttributes(game),fmt,Math.max(BLOCK*4,minOut),AudioTrack.MODE_STREAM,AudioManager.AUDIO_SESSION_ID_GENERATE);
                if(output.getState()!=AudioTrack.STATE_INITIALIZED){close(input,output,aec);state("Sortie audio indisponible");return false;}
            }
            if(playback)aec=echoCanceler(input);
            Session next=new Session(input,output,analyzeLips,sample,aec);
            input.startRecording();
            if(input.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING){
                close(input,output,aec);state("Microphone indisponible");return false;
            }
            if(playback)output.play();
            active=next;
            next.start();
        } catch (RuntimeException e) {
            active=null;
            close(input,output,aec);
            state(e instanceof SecurityException?"Autorisation microphone refusée":
                "Audio non initialisé ("+e.getClass().getSimpleName()+")");
            return false;
        }
        state(playback?"Voix transformée · casque conseillé":sample!=null?"Parle pour tester ta voix":"Micro pour les lèvres · son coupé");
        return true;
    }

    private static AcousticEchoCanceler echoCanceler(AudioRecord input){
        AcousticEchoCanceler effect=null;
        try{
            if(AcousticEchoCanceler.isAvailable()){
                effect=AcousticEchoCanceler.create(input.getAudioSessionId());
                if(effect!=null)effect.setEnabled(true);
            }
        }catch(RuntimeException ignored){ /* Option matérielle. */ }
        return effect;
    }

    /** Each capture owns its buffers. A delayed read from a previous session
     * cannot overwrite the next session's pose, level, effects or time stamp. */
    private final class Session extends Thread {
        final AudioRecord recorder;
        final AudioTrack player;
        final WLipSync analyzer;
        volatile boolean running=true;
        volatile long lastAudioAt;
        volatile float level,outputLevel,spokenLevel;
        final VoiceAmbience environment;
        final boolean gameOutput=game,clearMode=clear;
        final AlienVoiceProcessor effect;
        final ClearLiveVoice spokenVoice;
        volatile boolean checkRequested,noInput;
        volatile LiveVoiceClip clip;
        final short[] sample;
        final AcousticEchoCanceler aec;

        Session(AudioRecord input,AudioTrack output,boolean analyzeLips,short[] sample,AcousticEchoCanceler aec){
            super("CHK-Voice-FX");
            recorder=input;player=output;this.sample=sample;this.aec=aec;
            analyzer=analyzeLips?new WLipSync(SAMPLE_RATE):null;
            boolean render=player!=null||sample!=null;
            effect=render&&!clearMode?new AlienVoiceProcessor():null;
            spokenVoice=render&&clearMode?new ClearLiveVoice():null;
            environment=render?new VoiceAmbience():null;
        }

        @Override public void run(){
            String error="Enregistrement interrompu";
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
                short[] in=new short[BLOCK];
                short[] out=environment==null?null:new short[BLOCK];
                long silentSamples=0L;
                int filled=0,voiced=0,checkOffset=-1;
                // Le test saute la latence de la fenêtre pour conserver sa durée exacte.
                int skip=sample==null?0:(clearMode?ClearLiveVoice.LATENCY_SAMPLES:AlienVoiceProcessor.LATENCY_SAMPLES);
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
                    }
                    float measured=(float)Math.sqrt(energy/count);
                    level+=(measured-level)*(measured>level?.52f:.18f);
                    if(environment!=null){
                        // Une seule sélection par bloc. Jamais de retour du fond sonore
                        // vers l’analyse des lèvres ou le détecteur de parole.
                        int profile=preset;
                        if(clearMode)spokenVoice.process(in,out,count,profile,depth,effectMix);
                        else effect.process(in,out,count,profile,depth,effectMix);
                        float before=0;
                        for(int i=0;i<count;i++){
                            float v=out[i]/32768f;
                            before+=v*v;
                        }
                        float speech=(float)Math.sqrt(before/count);
                        spokenLevel+=(speech-spokenLevel)*(speech>spokenLevel?.65f:.26f);
                        if(sample!=null&&speech>.007f&&measured>.001f){
                            voiced+=count;
                            if(voiced>=SAMPLE_RATE/16&&active==this)hasSpeech=true;
                        }
                        environment.mix(out,count,profile,ambience);
                        // Le repère sonne sur la même piste que le direct. Il ne
                        // déclenche ni les lèvres ni la détection de parole.
                        if(checkRequested){checkRequested=false;checkOffset=0;}
                        if(checkOffset>=0)checkOffset=LiveCheck.mix(out,count,checkOffset,SAMPLE_RATE);
                        LiveVoiceClip tap=clip;
                        if(tap!=null&&!tap.done())tap.accept(out,count,speech);
                        float total=0f;
                        for(int i=0;i<count;i++){
                            float v=out[i]/32768f;
                            total+=v*v;
                        }
                        float rms=(float)Math.sqrt(total/count);
                        outputLevel+=(rms-outputLevel)*(rms>outputLevel?.64f:.23f);
                        if(sample!=null){
                            int from=Math.min(skip,count);
                            skip-=from;
                            int n=Math.min(count-from,sample.length-filled);
                            System.arraycopy(out,from,sample,filled,n);
                            filled+=n;
                            if(active==this)captured=filled;
                            if(filled==sample.length){error=null;break;}
                        }
                    }
                    silentSamples=measured<.00030f?silentSamples+count:0L;
                    noInput=silentSamples>=SAMPLE_RATE*3L;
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
                LiveVoiceClip tap=clip;
                if(tap!=null)tap.finish();
                close(recorder,player,aec);
                if(interrupted&&active==this&&error!=null)state(error);
            }
        }
    }

    public synchronized void stop() { stop(true); }
    private void stop(boolean announce) {
        Session s=active;
        active=null;
        if(s==null)return;
        s.running=false;
        if(s.clip!=null)s.clip.finish();
        try{s.recorder.stop();}catch(RuntimeException ignored){}
        if(s.player!=null)try{s.player.pause();s.player.flush();}catch(RuntimeException ignored){}
        if(s!=Thread.currentThread()){
            try{s.join(200);}catch(InterruptedException e){Thread.currentThread().interrupt();}
        }
        if(announce)state("Microphone arrêté");
    }
    private static void close(AudioRecord recorder,AudioTrack player,AcousticEchoCanceler aec){
        if(aec!=null)try{aec.release();}catch(RuntimeException ignored){}
        if(recorder!=null)try{recorder.release();}catch(RuntimeException ignored){}
        if(player!=null)try{player.release();}catch(RuntimeException ignored){}
    }
}
