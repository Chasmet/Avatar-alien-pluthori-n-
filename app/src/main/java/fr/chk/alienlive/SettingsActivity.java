package fr.chk.alienlive;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Switch;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.SeekBar;
import android.widget.TextView;

/** Réglages enregistrés immédiatement. Les mesures de la caméra restent propres à l’avatar. */
public final class SettingsActivity extends Activity {
    private SharedPreferences prefs;
    private FaceCalibration face;
    private final int[] profiles={R.id.profile0,R.id.profile1,R.id.profile2};
    private final String[] descriptions={
        "Une ouverture réactive et des transitions souples pour parler.",
        "Des transitions courtes pour le rap et les phrases rapides.",
        "Des mouvements plus progressifs pour la narration."};

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);setContentView(R.layout.activity_settings);
        prefs=AlienData.prefs(this);
        findViewById(R.id.settingsBack).setOnClickListener(v->finish());
        if("honor".equals(BuildConfig.FLAVOR) && android.os.Build.VERSION.SDK_INT>=24)
            setup(R.id.mediaPipeFace,"mediaPipeFace",true);
        else findViewById(R.id.mediaPipeFace).setVisibility(View.GONE);
        setup(R.id.autoUpdate,"autoUpdate",true);
        setup(R.id.batterySaver,"saveBattery",false);
        setup(R.id.followHead,"followHead",true);
        setup(R.id.faceDiagnosticsToggle,"faceDiagnostics",false);
        setup(R.id.animateEyes,"animateEyes",true);
        setup(R.id.animatedWeather,"animatedWeather",true);
        setup(R.id.animateMouth,"animateMouth",true);
        setup(R.id.useModel3D,"useModel3D",true);
        setup(R.id.naturalModel,"naturalModel",true);
        setup(R.id.experimentalAlpha,"experimentalAlpha",false);
        setup(R.id.experimental3D,"experimental3D",false);
        for(int i=0;i<profiles.length;i++){
            int index=i;
            findViewById(profiles[i]).setOnClickListener(v->{
                prefs.edit().putInt("lipProfile",index).apply();
                showProfile(index);
            });
        }
        showProfile(FaceCalibration.limit(prefs.getInt("lipProfile",0),0,2));
        slider(R.id.lipDelay,R.id.lipDelayLabel,"Retard des lèvres"," ms",
            prefs.getInt("lipDelay",0)/10,10,n->prefs.edit().putInt("lipDelay",n).apply());
        slider(R.id.weatherIntensity,R.id.weatherIntensityLabel,"Intensité des effets"," %",
            prefs.getInt("weatherIntensity",65),1,n->prefs.edit().putInt("weatherIntensity",n).apply());
        Spinner mode=findViewById(R.id.weatherMode);
        mode.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,AtmosphereRenderer.WEATHER_NAMES));
        mode.setSelection(FaceCalibration.limit(prefs.getInt("weatherMode",0),0,mode.getCount()-1));
        mode.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,View view,int position,long id){
                prefs.edit().putInt("weatherMode",position).apply();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p){}
        });
        findViewById(R.id.checkUpdate).setOnClickListener(v->UpdateManager.check(this,true));
        findViewById(R.id.openFaceCalibration).setOnClickListener(
            v->startActivity(new Intent(this,FaceCalibrationActivity.class)));
        findViewById(R.id.quickCalibration).setOnClickListener(
            v->startActivity(new Intent(this,FaceCalibrationActivity.class).putExtra("quickLips",true)));
        ((TextView)findViewById(R.id.version)).setText((BuildConfig.DEBUG?"Préversion":"Version stable")
            +" "+BuildConfig.VERSION_NAME+"  ·  "+BuildConfig.VERSION_CODE+"  ·  "
            +("honor".equals(BuildConfig.FLAVOR)?"Honor":"Compat"));
    }
    private void showProfile(int active){
        for(int i=0;i<profiles.length;i++)findViewById(profiles[i]).setSelected(active==i);
        ((TextView)findViewById(R.id.profileHint)).setText(descriptions[active]);
    }
    @Override protected void onResume(){
        super.onResume();
        UpdateManager.resumeInstall(this);
        face=FaceCalibration.load(this);
        int index=AlienData.character(this);
        String name=index==AlienData.CUSTOM_CHARACTER?GlbCollection.activeName(this):AlienData.NAMES[index];
        ((TextView)findViewById(R.id.lipCharacter)).setText("Sensibilité et calibration de "+name);
        slider(R.id.mouthSensitivity,R.id.mouthSensitivityLabel,"Sensibilité"," %",
               face.mouthSensitivity,1,n->{face.mouthSensitivity=n;face.save(this);});
        Switch reverse=findViewById(R.id.reverseVertical);
        reverse.setOnCheckedChangeListener(null);
        reverse.setChecked(face.reverseVertical);
        reverse.setOnCheckedChangeListener((v,checked)->{
            face.reverseVertical=checked;
            face.save(this);
            prefs.edit().putBoolean("reverseVertical",checked).apply();
        });
        updateAvailability();
    }
    private void updateAvailability(){
        boolean weather=((Switch)findViewById(R.id.animatedWeather)).isChecked();
        findViewById(R.id.weatherMode).setEnabled(weather);
        findViewById(R.id.weatherIntensity).setEnabled(weather);
        boolean glb=((Switch)findViewById(R.id.useModel3D)).isChecked();
        for(int id:new int[]{R.id.naturalModel,R.id.experimentalAlpha,R.id.experimental3D})
            findViewById(id).setEnabled(glb);
        boolean lips=((Switch)findViewById(R.id.animateMouth)).isChecked();
        for(int id:profiles)findViewById(id).setEnabled(lips);
        findViewById(R.id.mouthSensitivity).setEnabled(lips);
        findViewById(R.id.lipDelay).setEnabled(lips);
    }
    private void setup(int id,String key,boolean fallback){
        Switch toggle=findViewById(id);
        toggle.setChecked(prefs.getBoolean(key,fallback));
        toggle.setOnCheckedChangeListener((button,enabled)->{
            prefs.edit().putBoolean(key,enabled).apply();
            updateAvailability();
        });
    }
    private interface Change { void save(int value); }
    private void slider(int id,int labelId,String name,String unit,int value,int multiplier,Change changed){
        SeekBar bar=findViewById(id);
        TextView label=findViewById(labelId);
        bar.setOnSeekBarChangeListener(null);
        bar.setProgress(value);
        label.setText(name+"   ·   "+bar.getProgress()*multiplier+unit);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int v,boolean user){
                label.setText(name+"   ·   "+v*multiplier+unit);
                if(user)changed.save(v*multiplier);
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
    }
}
