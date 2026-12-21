package fr.chk.alienlive;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LibraryActivity extends Activity {
    private static final int REQUEST_PICK=600,REQUEST_GLB=601;
    private static final String ACTIVE_GLB="activeCustomGlbId";
    private static final String FILTER_KEY="sceneFilter";
    private static final String[] FILTERS={"Tout","Vaisseaux","Espace","Nature","Océans","Cités","Classiques"};
    // Un filtre ne modifie que l'ordre affiché. Les identifiants sont ceux des préférences.
    private static final int[][] GROUPS={
        null, {11,18,19,35,36,37}, {12,13,26,27,28,40}, {14,15,20,21,22,23,32,33,39},
        {16,25,34,38}, {17,24,29,30,31}, {0,1,2,3,4,5,6,7,8,9,10}
    };
    private int filter;
    private ImageView activePreview;
    private boolean scene;
    private GridView grid;
    private int selected,custom;
    private String[] names;
    private int[] previews;
    private File imageFile;
    private GlbCollection.Model activeModel;
    private ImportJob job;
    private final ExecutorService images=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private List<GlbCollection.Model> models=Collections.emptyList();
    private final LruCache<String,Bitmap> thumbs=new LruCache<String,Bitmap>(
            GlbCollection.MAX_MODELS_IN_PREVIEW_CACHE*400*400*4){
        @Override protected int sizeOf(String key,Bitmap image){return image.getByteCount();}
    };
    private final Set<String> loading=new HashSet<>(),failed=new HashSet<>();

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        setContentView(R.layout.activity_library);
        scene=getIntent().getBooleanExtra("scenes",false);
        names=scene?AlienData.SCENES:AlienData.NAMES;
        previews=scene?AlienData.BACKGROUNDS:AlienData.PORTRAITS;
        custom=scene?AlienData.CUSTOM_SCENE:AlienData.CUSTOM_CHARACTER;
        imageFile=AlienData.file(this,scene);
        ((TextView)findViewById(R.id.title)).setText(scene?"Décors":"Personnages");
        findViewById(R.id.libraryClose).setOnClickListener(v->{if(job==null)finish();});
        Button importButton=findViewById(R.id.importAsset);
        if(scene){
            importButton.setText("Importer un décor");
            importButton.setContentDescription("Importer une image comme décor personnel");
            setupSceneFilters(state);
            importButton.setBackgroundResource(R.drawable.studio_primary);
            importButton.setTextColor(color(R.color.studio_bg));
            ((LinearLayout.LayoutParams)importButton.getLayoutParams()).setMarginStart(0);
        }
        importButton.setOnClickListener(v->pickImage());
        if(!scene){
            Button importGlb=findViewById(R.id.importGlb);
            Button chooseGlb=findViewById(R.id.chooseGlb);
            importGlb.setVisibility(View.VISIBLE);
            chooseGlb.setVisibility(View.VISIBLE);
            importGlb.setOnClickListener(v->pick(REQUEST_GLB));
            chooseGlb.setOnClickListener(v->{if(job==null)showGlbLibrary();});
        }
        grid=findViewById(R.id.gallery);
        grid.setAdapter(new BaseAdapter(){
            @Override public int getCount(){return scene&&filter!=0?GROUPS[filter].length:models.size()+names.length;}
            @Override public Object getItem(int pos){
                return pos<models.size()?models.get(pos):names[presetIndex(pos)];
            }
            @Override public long getItemId(int pos){
                if(pos<0||pos>=getCount())return android.widget.AdapterView.INVALID_ROW_ID;
                return scene?presetIndex(pos):pos;
            }
            @Override public boolean hasStableIds(){return scene;}
            @Override public View getView(int pos,View view,ViewGroup parent){
                Tile tile=view instanceof Tile?(Tile)view:new Tile();
                tile.bind(pos);
                return tile;
            }
        });
        grid.setOnItemClickListener((p,v,pos,id)->{
            if(job!=null)return;
            if(pos<models.size()){useModel(models.get(pos),false);return;}
            int preset=presetIndex(pos);
            if(preset==custom&&!imageFile.isFile()){pickImage();return;}
            selectImage(this,scene,preset);
            finish();
        });
        grid.setOnItemLongClickListener((p,v,pos,id)->{
            if(job!=null||pos>=models.size())return false;
            showActions(models.get(pos));
            return true;
        });
        refreshGallery();
        if(state==null&&!scene&&models.isEmpty())grid.setSelection(selected);
        job=(ImportJob)getLastNonConfigurationInstance();
        if(job!=null)attachImport();
    }

    private void setupSceneFilters(Bundle state){
        HorizontalScrollView bar=findViewById(R.id.sceneCategories);
        bar.setVisibility(View.VISIBLE);
        LinearLayout row=findViewById(R.id.sceneFilters);
        for(int i=0;i<FILTERS.length;i++){
            int choice=i;
            Button button=new Button(this,null,0,R.style.StudioButton);
            button.setText(FILTERS[i]);
            button.setPadding(dp(15),dp(6),dp(15),dp(6));
            button.setOnClickListener(v->showGroup(choice,0));
            LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-2,-2);
            if(i>0)size.setMarginStart(dp(6));
            row.addView(button,size);
        }
        filter=state==null?0:state.getInt(FILTER_KEY,0);
        if(filter<0||filter>=FILTERS.length)filter=0;
        markFilter();
        activePreview=findViewById(R.id.activeScenePreview);
        activePreview.setBackground(shape(color(R.color.studio_bg),9));
        activePreview.setClipToOutline(true);
        Button locate=findViewById(R.id.findScene);
        locate.setVisibility(View.VISIBLE);
        locate.setOnClickListener(v->showGroup(0,(selected+names.length-AlienData.FIRST_LIVE)%names.length));
        if(imageFile.isFile()){
            Button personal=findViewById(R.id.personalScene);
            personal.setVisibility(View.VISIBLE);
            personal.setOnClickListener(v->{
                if(job!=null)return;
                if(!imageFile.isFile()){pickImage();return;}
                selectImage(this,true,custom);
                finish();
            });
        }
    }

    private void showGroup(int choice,int position){
        if(job!=null)return;
        filter=choice;
        markFilter();
        ((BaseAdapter)grid.getAdapter()).notifyDataSetChanged();
        grid.setSelection(position);
        LinearLayout row=findViewById(R.id.sceneFilters);
        HorizontalScrollView bar=findViewById(R.id.sceneCategories);
        View active=row.getChildAt(choice);
        bar.smoothScrollTo((active.getLeft()+active.getRight()-bar.getWidth())/2,0);
    }

    private void markFilter(){
        LinearLayout row=findViewById(R.id.sceneFilters);
        for(int i=0;i<row.getChildCount();i++)row.getChildAt(i).setSelected(i==filter);
        TextView summary=findViewById(R.id.sceneSummary);
        summary.setVisibility(View.VISIBLE);
        summary.setText(filter==0?(names.length-AlienData.FIRST_LIVE)+" nouveaux mondes animés":
            FILTERS[filter]+"  ·  "+GROUPS[filter].length+" décors");
    }

    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        if(scene)state.putInt(FILTER_KEY,filter);
    }

    private int presetIndex(int position){
        if(!scene)return position-models.size();
        return filter==0?(position+AlienData.FIRST_LIVE)%names.length:GROUPS[filter][position];
    }

    private void refreshGallery(){
        selected=scene?AlienData.scene(this):AlienData.character(this);
        if(scene){
            if(selected!=custom||imageFile.isFile()){
                activePreview.setVisibility(View.VISIBLE);
                String key="preset-"+selected;
                Bitmap image=thumbs.get(key);
                activePreview.setImageBitmap(image);
                if(image==null&&loading.add(key))loadPreview(key,null,selected);
            }
        }else{
            models=GlbCollection.list(this);
            Collections.reverse(models);
            activeModel=selected==custom?GlbCollection.selected(this):null;
            Button manage=findViewById(R.id.chooseGlb);
            manage.setText("Gérer ("+models.size()+")");
            manage.setContentDescription("Gérer mes GLB, "+models.size()+" modèles");
        }
        updateSelection();
        ((BaseAdapter)grid.getAdapter()).notifyDataSetChanged();
    }

    private void useModel(GlbCollection.Model model,boolean calibrate){
        try{
            GlbCollection.select(this,model.id);
            if(calibrate)startActivity(new Intent(this,FaceCalibrationActivity.class));
            finish();
        }catch(IllegalArgumentException ex){
            Toast.makeText(this,"Ce modèle est indisponible.",Toast.LENGTH_SHORT).show();
        }
    }

    private static void selectImage(Context context,boolean scene,int position){
        SharedPreferences.Editor edit=AlienData.prefs(context).edit();
        // La photo personnelle et le GLB actif utilisent le même emplacement historique.
        // Désélectionner le GLB conserve son fichier et ses réglages dans « Mes GLB ».
        if(!scene&&position==AlienData.CUSTOM_CHARACTER)edit.remove(ACTIVE_GLB);
        edit.putInt(scene?"scene":"character",position).apply();
    }

    private boolean is3D(int pos){
        if(scene||pos==custom)return false;
        SharedPreferences prefs=AlienData.prefs(this);
        return prefs.getBoolean("useModel3D",true)&&(pos==0||prefs.getBoolean("experimental3D",false)
            ||prefs.getBoolean("model3d_"+pos,false));
    }
    private void updateSelection(){
        TextView active=findViewById(R.id.libraryActive);
        Button toggle=findViewById(R.id.toggleAvatar3D);
        toggle.setVisibility(View.GONE);
        SharedPreferences prefs=AlienData.prefs(this);
        boolean enabled=prefs.getBoolean("useModel3D",true);
        String label=names[selected];
        if(activeModel!=null)label=activeModel.name+(enabled?" · GLB":" · 3D désactivée");
        else if(!scene)label+=is3D(selected)?" · 3D":" · 2D";
        active.setText(label);
        if(activeModel!=null){
            toggle.setVisibility(View.VISIBLE);
            toggle.setText("Calibrer");
            toggle.setOnClickListener(v->{if(job==null)useModel(activeModel,true);});
        }else if(!scene&&selected>0&&selected<AlienData.MODEL_FILES.length&&enabled
                &&!prefs.getBoolean("experimental3D",false)){
            toggle.setVisibility(View.VISIBLE);
            toggle.setText(is3D(selected)?"Passer en 2D":"Passer en 3D");
            toggle.setOnClickListener(v->{
                if(job!=null)return;
                prefs.edit().putBoolean("model3d_"+selected,!is3D(selected)).apply();
                updateSelection();
                ((BaseAdapter)grid.getAdapter()).notifyDataSetChanged();
            });
        }
    }

    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private int color(int id){return getResources().getColor(id);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }
    private final class Tile extends LinearLayout {
        final ImageView photo;
        final TextView chip,name,placeholder;
        String key;
        Tile(){
            super(LibraryActivity.this);
            setOrientation(VERTICAL);
            int pad=dp(5);
            setPadding(pad,pad,pad,pad);
            FrameLayout preview=new FrameLayout(getContext());
            preview.setBackground(shape(color(R.color.studio_bg),11));
            preview.setClipToOutline(true);
            addView(preview,new LinearLayout.LayoutParams(-1,dp(scene?186:156)));
            photo=new ImageView(getContext());
            photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            preview.addView(photo,new FrameLayout.LayoutParams(-1,-1));
            placeholder=new TextView(getContext());
            placeholder.setGravity(Gravity.CENTER);
            placeholder.setTextColor(color(R.color.studio_muted));
            placeholder.setTextSize(15);
            preview.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));
            chip=new TextView(getContext());
            chip.setTextSize(12);
            chip.setMaxLines(1);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setPadding(dp(8),dp(3),dp(8),dp(3));
            FrameLayout.LayoutParams badge=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.START);
            badge.setMargins(dp(6),dp(6),dp(6),0);
            preview.addView(chip,badge);
            name=new TextView(getContext());
            name.setGravity(Gravity.CENTER);
            name.setTextSize(14);
            name.setLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(dp(3),dp(4),dp(3),dp(3));
            addView(name,new LinearLayout.LayoutParams(-1,-2));
        }
        void bind(int pos){
            int preset=presetIndex(pos);
            GlbCollection.Model model=preset<0?models.get(pos):null;
            boolean glb=model!=null;
            boolean empty=preset==custom&&!imageFile.isFile();
            boolean current=glb?activeModel!=null&&model.id.equals(activeModel.id)
                :preset==selected&&activeModel==null&&!empty;
            int accent=color(R.color.studio_accent),text=color(R.color.studio_text);
            GradientDrawable bg=shape(color(R.color.studio_surface),15);
            bg.setStroke(dp(current?2:1),current?accent:color(R.color.studio_edge));
            setBackground(bg);
            name.setText(glb?model.name:empty?(scene?"Ajouter un décor":"Ajouter un portrait"):names[preset]);
            name.setTextColor(current?accent:text);
            boolean world=scene&&AlienData.hasWorldLayer(preset);
            String type=glb?"GLB":world?WorldWeather.effect(preset):scene?"":is3D(preset)?"3D":"2D";
            chip.setText(current?(scene?"Actif":"Actif · "+type):type);
            chip.setVisibility(empty||(!current&&scene&&!world)?GONE:VISIBLE);
            chip.setTextColor(current?color(R.color.studio_bg):(glb||world)?accent:text);
            chip.setBackground(shape(current?accent:0xDE090D17,9));
            key=glb?model.id:"preset-"+preset;
            Bitmap image=thumbs.get(key);
            showPreview(image,glb,empty);
            setContentDescription(name.getText()+(chip.getVisibility()==VISIBLE?" · "+chip.getText():"")+
                (glb?". Ouvrir. Appui long pour gérer.":""));
            if(!empty&&image==null&&!failed.contains(key)&&loading.add(key))
                loadPreview(key,model,preset);
        }
        void showPreview(Bitmap image,boolean glb,boolean empty){
            if(glb&&image==null){
                photo.setScaleType(ImageView.ScaleType.CENTER);
                photo.setImageResource(R.drawable.ic_glb_cube);
                placeholder.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
                placeholder.setPadding(dp(6),0,dp(6),dp(10));
                placeholder.setTextSize(13);
                placeholder.setText("Ouvrir en 3D");
            }else{
                photo.setScaleType(glb?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);
                photo.setImageBitmap(image);
                placeholder.setGravity(Gravity.CENTER);
                placeholder.setPadding(0,0,0,0);
                placeholder.setTextSize(15);
                placeholder.setText(empty?"+":image!=null?"":failed.contains(key)?"Aperçu indisponible":"…");
            }
        }
    }

    /** Le cache et les retours asynchrones sont indexés par identifiant, jamais par position. */
    private void loadPreview(String key,GlbCollection.Model model,int preset){
        int edge=Math.min(560,dp(190));
        images.execute(()->{
            Bitmap result=null;
            try{
                if(model!=null){
                    File file=GlbThumbnail.file(model.file);
                    if(file.isFile())result=BitmapFactory.decodeFile(file.getPath());
                }else{
                    BitmapFactory.Options options=new BitmapFactory.Options();
                    options.inJustDecodeBounds=true;
                    options.inScaled=false;
                    decodePreview(preset,options);
                    options.inJustDecodeBounds=false;
                    options.inSampleSize=1;
                    while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>edge*1.5f)
                        options.inSampleSize*=2;
                    result=decodePreview(preset,options);
                }
            }catch(RuntimeException ignored){/* Le nom reste disponible pour la sélection. */}
            Bitmap ready=result;
            ui.post(()->{
                if(isDestroyed()||isFinishing())return;
                loading.remove(key);
                if(ready==null)failed.add(key);else thumbs.put(key,ready);
                if(scene&&preset==selected)activePreview.setImageBitmap(ready);
                for(int i=0;i<grid.getChildCount();i++){
                    View child=grid.getChildAt(i);
                    if(child instanceof Tile&&key.equals(((Tile)child).key))
                        ((Tile)child).showPreview(ready,model!=null,false);
                }
            });
        });
    }
    private Bitmap decodePreview(int pos,BitmapFactory.Options options){
        return pos==custom?BitmapFactory.decodeFile(imageFile.getPath(),options)
            :BitmapFactory.decodeResource(getResources(),previews[pos],options);
    }

    private void pickImage(){
        if(job!=null)return;
        if(!imageFile.isFile()){pick(REQUEST_PICK);return;}
        new AlertDialog.Builder(this).setTitle(scene?"Remplacer le décor personnel ?":"Remplacer le portrait personnel ?")
            .setMessage("La nouvelle image remplacera la copie enregistrée dans l’application après validation.")
            .setPositiveButton("Choisir", (d,w)->pick(REQUEST_PICK)).setNegativeButton("Annuler",null).show();
    }
    private void pick(int request){
        if(job!=null)return;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType(request==REQUEST_GLB?"*/*":"image/*");
        if(request==REQUEST_GLB)intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try{startActivityForResult(intent,request);}
        catch(ActivityNotFoundException|SecurityException e){
            Toast.makeText(this,"Le sélecteur de fichiers est indisponible.",Toast.LENGTH_LONG).show();
        }
    }
    static List<Uri> pickedUris(Intent intent,boolean multiple){
        LinkedHashSet<Uri> unique=new LinkedHashSet<>();
        if(intent.getData()!=null)unique.add(intent.getData());
        ClipData clips=intent.getClipData();
        if(clips!=null)for(int i=0;i<clips.getItemCount();i++){
            if(!multiple&&!unique.isEmpty())break;
            Uri value=clips.getItemAt(i).getUri();
            if(value!=null)unique.add(value);
        }
        return new ArrayList<>(unique);
    }
    @Override protected void onActivityResult(int request,int result,Intent intent){
        super.onActivityResult(request,result,intent);
        if((request!=REQUEST_GLB&&request!=REQUEST_PICK)||job!=null
                ||result!=RESULT_OK||intent==null)return;
        List<Uri> uris=pickedUris(intent,request==REQUEST_GLB);
        if(uris.isEmpty()){
            Toast.makeText(this,"Aucun fichier accessible.",Toast.LENGTH_SHORT).show();
            return;
        }
        job=new ImportJob(getApplicationContext(),uris,request==REQUEST_GLB,scene);
        attachImport();
        new Thread(job,"chk-local-import").start();
    }
    private void attachImport(){
        findViewById(R.id.libraryProgress).setVisibility(View.VISIBLE);
        ((TextView)findViewById(R.id.libraryProgressText)).setText(job.glb?
            "Vérification des modèles 3D…":"Préparation de l’image…");
        job.owner=this;
        if(job.done)completeImport();
    }
    private void completeImport(){
        if(isDestroyed()||isFinishing()||job==null)return;
        ImportJob finished=job;
        finished.owner=null;
        job=null;
        findViewById(R.id.libraryProgress).setVisibility(View.GONE);
        if(finished.batch()&&finished.added>0){
            refreshGallery();
            grid.setSelection(0);
        }
        if(!finished.errors.isEmpty()){
            String title=finished.batch()?finished.summary()
                :finished.glb?"Import GLB impossible":"Import de l’image impossible";
            new AlertDialog.Builder(this).setTitle(title)
                .setMessage(TextUtils.join("\n\n",finished.errors)).setPositiveButton("Fermer",null).show();
        }else if(finished.batch()){
            Toast.makeText(this,finished.summary()+". Choisis une carte pour l’afficher.",Toast.LENGTH_LONG).show();
        }else{
            Toast.makeText(this,finished.message,Toast.LENGTH_SHORT).show();
            finish();
        }
    }
    // Une seule copie à la fois. Un échec ne retire ni les imports réussis ni le personnage actif.
    private static final class ImportJob implements Runnable {
        final Context context;
        final List<Uri> uris;
        final boolean glb,scene;
        final Handler main=new Handler(Looper.getMainLooper());
        final List<String> errors=new ArrayList<>();
        LibraryActivity owner;
        boolean done;
        String message;
        int added;
        ImportJob(Context context,List<Uri> uris,boolean glb,boolean scene){
            this.context=context;this.uris=uris;this.glb=glb;this.scene=scene;
        }
        boolean batch(){return glb&&uris.size()>1;}
        String summary(){return added+" GLB "+(added>1?"importés":"importé")+" sur "+uris.size();}
        @Override public void run(){
            for(int i=0;i<uris.size();i++){
                Uri uri=uris.get(i);
                String title="Fichier "+(i+1);
                try{
                    if(glb){
                        title=GlbCollection.displayName(context,uri);
                        String progress="GLB "+(i+1)+" / "+uris.size()+"\n"+title;
                        main.post(()->{
                            if(owner!=null)((TextView)owner.findViewById(R.id.libraryProgressText)).setText(progress);
                        });
                        GlbCollection.Model item=GlbCollection.importFile(context,uri,title,!batch());
                        message=item.name+" ajouté à la scène";
                    }else{
                        AssetImporter.save(context,uri,scene);
                        selectImage(context,scene,scene?AlienData.CUSTOM_SCENE:AlienData.CUSTOM_CHARACTER);
                        message=scene?"Décor appliqué":"Portrait appliqué";
                    }
                    added++;
                }catch(Exception e){
                    String error=TextUtils.isEmpty(e.getMessage())?"Ce fichier est illisible.":e.getMessage();
                    if(e instanceof java.io.IOException||e instanceof SecurityException)
                        error="Copie impossible. Vérifie l’accès au fichier et l’espace disponible.";
                    errors.add((glb?title+"\n":"")+error);
                }
            }
            main.post(()->{
                done=true;
                if(owner!=null)owner.completeImport();
            });
        }
    }
    @Override public void onBackPressed(){if(job==null)super.onBackPressed();}
    @Override public Object onRetainNonConfigurationInstance(){
        if(job!=null&&job.owner==this)job.owner=null;
        return job;
    }
    @Override protected void onDestroy(){
        if(job!=null&&job.owner==this)job.owner=null;
        images.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
    private void showGlbLibrary(){
        if(models.isEmpty()){
            new AlertDialog.Builder(this).setTitle("Mes modèles GLB")
                .setMessage("Choisis un ou plusieurs GLB de 65 Mo maximum chacun. Les modèles apparaîtront en premier dans Personnages.")
                .setPositiveButton("Importer",(d,w)->pick(REQUEST_GLB))
                .setNegativeButton("Annuler",null).show();
            return;
        }
        String[] titles=new String[models.size()];
        for(int i=0;i<models.size();i++){
            GlbCollection.Model item=models.get(i);
            titles[i]=item.name+(activeModel!=null&&activeModel.id.equals(item.id)?" · Actif":"");
        }
        new AlertDialog.Builder(this).setTitle("Gérer mes GLB")
            .setItems(titles,(d,position)->showActions(models.get(position)))
            .setPositiveButton("Importer",(d,w)->pick(REQUEST_GLB))
            .setNegativeButton("Fermer",null).show();
    }
    private void showActions(GlbCollection.Model item){
        new AlertDialog.Builder(this).setTitle(item.name)
            .setItems(new String[]{"Afficher sur la scène","Calibrer ce modèle","Renommer","Retirer de Pluthor"},
                (d,which)->{
                    if(which<2)useModel(item,which==1);
                    else if(which==2)rename(item);
                    else showGlbDeletion(item);
                })
            .setNegativeButton("Fermer",null).show();
    }
    private void rename(GlbCollection.Model item){
        EditText value=new EditText(this);
        value.setSingleLine(true);
        value.setText(item.name);
        value.selectAll();
        FrameLayout wrap=new FrameLayout(this);
        wrap.setPadding(dp(20),dp(10),dp(20),0);
        wrap.addView(value);
        new AlertDialog.Builder(this).setTitle("Renommer ce GLB").setView(wrap)
            .setPositiveButton("Enregistrer",(d,w)->{
                try{
                    GlbCollection.rename(this,item.id,value.getText().toString());
                    refreshGallery();
                }catch(Exception ex){Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show();}
            }).setNegativeButton("Annuler",null).show();
    }
    private void showGlbDeletion(GlbCollection.Model item){
        new AlertDialog.Builder(this).setTitle("Retirer "+item.name+" ?")
            .setMessage("Seule la copie de ce modèle dans Pluthor sera supprimée.")
            .setPositiveButton("Retirer",(d,w)->{
                try{
                    GlbCollection.delete(this,item.id);
                    thumbs.remove(item.id);
                    refreshGallery();
                    Toast.makeText(this,"Modèle retiré",Toast.LENGTH_SHORT).show();
                }catch(IllegalStateException ex){Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show();}
            }).setNegativeButton("Annuler",null).show();
    }
}
