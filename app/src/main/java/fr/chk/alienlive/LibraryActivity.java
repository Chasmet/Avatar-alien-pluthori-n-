package fr.chk.alienlive;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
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
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class LibraryActivity extends Activity {
    private static final int REQUEST_PICK=600,REQUEST_GLB=601;
    private static final String ACTIVE_GLB="activeCustomGlbId";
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
    private Bitmap[] thumbs;
    private boolean[] loading,failed;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        setContentView(R.layout.activity_library);
        scene=getIntent().getBooleanExtra("scenes",false);
        names=scene?AlienData.SCENES:AlienData.NAMES;
        previews=scene?AlienData.BACKGROUNDS:AlienData.PORTRAITS;
        selected=scene?AlienData.scene(this):AlienData.character(this);
        custom=scene?AlienData.CUSTOM_SCENE:AlienData.CUSTOM_CHARACTER;
        imageFile=AlienData.file(this,scene);
        activeModel=!scene&&selected==custom?GlbCollection.selected(this):null;
        thumbs=new Bitmap[names.length];
        loading=new boolean[names.length];
        failed=new boolean[names.length];
        ((TextView)findViewById(R.id.title)).setText(scene?"Décors":"Personnages");
        findViewById(R.id.libraryClose).setOnClickListener(v->{if(job==null)finish();});
        Button importButton=findViewById(R.id.importAsset);
        if(scene)importButton.setText("Importer un décor");
        importButton.setOnClickListener(v->pickImage());
        if(!scene){
            Button importGlb=findViewById(R.id.importGlb);
            Button chooseGlb=findViewById(R.id.chooseGlb);
            importGlb.setVisibility(View.VISIBLE);
            chooseGlb.setVisibility(View.VISIBLE);
            chooseGlb.setText("Mes GLB ("+GlbCollection.list(this).size()+")");
            importGlb.setOnClickListener(v->pick(REQUEST_GLB));
            chooseGlb.setOnClickListener(v->{if(job==null)showGlbLibrary();});
        }
        grid=findViewById(R.id.gallery);
        grid.setAdapter(new BaseAdapter(){
            @Override public int getCount(){return names.length;}
            @Override public Object getItem(int pos){return names[pos];}
            @Override public long getItemId(int pos){return pos;}
            @Override public View getView(int pos,View view,ViewGroup parent){
                Tile tile=view instanceof Tile?(Tile)view:new Tile();
                tile.bind(pos);
                return tile;
            }
        });
        grid.setOnItemClickListener((p,v,pos,id)->{
            if(job!=null)return;
            if(pos==custom&&!imageFile.isFile()){pickImage();return;}
            selectImage(this,scene,pos);
            finish();
        });
        updateSelection();
        if(state==null && activeModel==null)grid.setSelection(selected);
        job=(ImportJob)getLastNonConfigurationInstance();
        if(job!=null)attachImport();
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
        SharedPreferences prefs=AlienData.prefs(this);
        boolean enabled=prefs.getBoolean("useModel3D",true);
        String label=names[selected];
        if(activeModel!=null)label=activeModel.name+(enabled?" · GLB":" · 3D désactivée");
        else if(!scene)label+=is3D(selected)?" · 3D":" · 2D";
        active.setText(label);
        if(!scene&&selected>0&&selected<AlienData.MODEL_FILES.length&&enabled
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
        int position;
        Tile(){
            super(LibraryActivity.this);
            setOrientation(VERTICAL);
            int pad=dp(5);
            setPadding(pad,pad,pad,pad);
            FrameLayout preview=new FrameLayout(getContext());
            preview.setBackground(shape(color(R.color.studio_bg),11));
            preview.setClipToOutline(true);
            addView(preview,new LinearLayout.LayoutParams(-1,dp(156)));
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
            position=pos;
            boolean empty=pos==custom&&!imageFile.isFile();
            boolean current=pos==selected&&activeModel==null&&!empty;
            int accent=color(R.color.studio_accent),text=color(R.color.studio_text);
            GradientDrawable bg=shape(color(R.color.studio_surface),15);
            bg.setStroke(dp(current?2:1),current?accent:color(R.color.studio_edge));
            setBackground(bg);
            name.setText(empty?(scene?"Ajouter un décor":"Ajouter un portrait"):names[pos]);
            name.setTextColor(current?accent:text);
            String type=scene?"":is3D(pos)?"3D":"2D";
            chip.setText(current?(scene?"Actif":"Actif · "+type):type);
            chip.setVisibility(empty||(!current&&scene)?GONE:VISIBLE);
            chip.setTextColor(current?color(R.color.studio_bg):text);
            chip.setBackground(shape(current?accent:0xDE090D17,9));
            photo.setImageBitmap(thumbs[pos]);
            placeholder.setText(empty?"+":failed[pos]?"Aperçu indisponible":thumbs[pos]==null?"…":"");
            if(!empty&&!failed[pos]&&thumbs[pos]==null&&!loading[pos])loadPreview(pos);
        }
    }

    /** Un seul décodage réduit par vignette, hors du fil de l’interface. */
    private void loadPreview(int pos){
        loading[pos]=true;
        int edge=Math.min(560,dp(190));
        images.execute(()->{
            Bitmap result=null;
            try{
                BitmapFactory.Options options=new BitmapFactory.Options();
                options.inJustDecodeBounds=true;
                options.inScaled=false;
                decodePreview(pos,options);
                options.inJustDecodeBounds=false;
                options.inSampleSize=1;
                while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>edge*1.5f)
                    options.inSampleSize*=2;
                result=decodePreview(pos,options);
            }catch(RuntimeException ignored){/* Le nom reste disponible pour la sélection. */}
            Bitmap ready=result;
            ui.post(()->{
                if(isDestroyed()||isFinishing())return;
                loading[pos]=false;
                failed[pos]=ready==null;
                thumbs[pos]=ready;
                for(int i=0;i<grid.getChildCount();i++){
                    View child=grid.getChildAt(i);
                    if(child instanceof Tile && ((Tile)child).position==pos){
                        Tile tile=(Tile)child;
                        tile.photo.setImageBitmap(ready);
                        tile.placeholder.setText(ready==null?"Aperçu indisponible":"");
                    }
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
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try{startActivityForResult(intent,request);}
        catch(ActivityNotFoundException|SecurityException e){
            Toast.makeText(this,"Le sélecteur de fichiers est indisponible.",Toast.LENGTH_LONG).show();
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent intent){
        super.onActivityResult(request,result,intent);
        if((request!=REQUEST_GLB&&request!=REQUEST_PICK)||job!=null
                ||result!=RESULT_OK||intent==null||intent.getData()==null)return;
        job=new ImportJob(getApplicationContext(),intent.getData(),request==REQUEST_GLB,scene);
        attachImport();
        new Thread(job,"chk-local-import").start();
    }
    private void attachImport(){
        findViewById(R.id.libraryProgress).setVisibility(View.VISIBLE);
        ((TextView)findViewById(R.id.libraryProgressText)).setText(job.glb?
            "Vérification du modèle 3D…":"Préparation de l’image…");
        job.owner=this;
        if(job.done)completeImport();
    }
    private void completeImport(){
        if(isDestroyed()||isFinishing())return;
        ImportJob finished=job;
        finished.owner=null;
        job=null;
        findViewById(R.id.libraryProgress).setVisibility(View.GONE);
        if(finished.error!=null){
            new AlertDialog.Builder(this).setTitle(finished.glb?"Import GLB impossible":"Import de l’image impossible")
                .setMessage(finished.error).setPositiveButton("Fermer",null).show();
        }else{
            Toast.makeText(this,finished.message,Toast.LENGTH_SHORT).show();
            finish();
        }
    }
    // La copie survit à la rotation sans garder la fenêtre précédente ni importer deux fois.
    private static final class ImportJob implements Runnable {
        final Context context;
        final Uri uri;
        final boolean glb,scene;
        LibraryActivity owner;
        boolean done;
        String error,message;
        ImportJob(Context context,Uri uri,boolean glb,boolean scene){
            this.context=context;this.uri=uri;this.glb=glb;this.scene=scene;
        }
        @Override public void run(){
            try{
                if(glb){
                    GlbCollection.Model item=GlbCollection.importFile(context,uri);
                    message=item.name+" ajouté à la scène";
                }else{
                    AssetImporter.save(context,uri,scene);
                    selectImage(context,scene,scene?AlienData.CUSTOM_SCENE:AlienData.CUSTOM_CHARACTER);
                    message=scene?"Décor appliqué":"Portrait appliqué";
                }
            }catch(Exception e){
                error=TextUtils.isEmpty(e.getMessage())?"Ce fichier est illisible. Essaie un autre fichier.":e.getMessage();
            }
            new Handler(Looper.getMainLooper()).post(()->{
                done=true;
                if(owner!=null)owner.completeImport();
            });
        }
    }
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
        List<GlbCollection.Model> models=GlbCollection.list(this);
        if(models.isEmpty()){
            new AlertDialog.Builder(this).setTitle("Mes modèles 3D")
                .setMessage("Ajoute un fichier GLB de 65 Mo maximum. Les modèles sans expressions faciales auront une animation simplifiée.")
                .setPositiveButton("Importer un GLB",(d,w)->pick(REQUEST_GLB))
                .setNegativeButton("Annuler",null).show();
            return;
        }
        String[] titles=new String[models.size()];
        int current=-1;
        for(int i=0;i<models.size();i++){
            GlbCollection.Model model=models.get(i);
            titles[i]=model.name;
            if(activeModel!=null&&activeModel.id.equals(model.id))current=i;
        }
        new AlertDialog.Builder(this).setTitle("Mes modèles 3D")
            .setSingleChoiceItems(titles,current,(d,position)->{
                d.dismiss();
                try{GlbCollection.select(this,models.get(position).id);finish();}
                catch(IllegalArgumentException ex){
                    Toast.makeText(this,"Ce modèle est indisponible.",Toast.LENGTH_SHORT).show();
                }
            })
            .setNeutralButton("Retirer un modèle",(d,w)->showGlbDeletion(models))
            .setNegativeButton("Annuler",null).show();
    }
    private void showGlbDeletion(List<GlbCollection.Model> models){
        String[] titles=new String[models.size()];
        for(int i=0;i<models.size();i++)titles[i]=models.get(i).name;
        new AlertDialog.Builder(this).setTitle("Quel modèle retirer ?")
            .setItems(titles,(d,position)->{
                GlbCollection.Model item=models.get(position);
                new AlertDialog.Builder(this).setTitle("Retirer "+item.name+" ?")
                    .setMessage("Seule la copie de ce modèle dans Pluthor sera supprimée.")
                    .setPositiveButton("Retirer",(confirm,w)->{
                        // Ne pas revenir à Alpha en supprimant un ancien GLB alors qu’un autre avatar est actif.
                        SharedPreferences prefs=AlienData.prefs(this);
                        if(selected!=custom&&item.id.equals(prefs.getString(ACTIVE_GLB,"")))
                            prefs.edit().remove(ACTIVE_GLB).apply();
                        GlbCollection.delete(this,item.id);
                        Toast.makeText(this,"Modèle retiré",Toast.LENGTH_SHORT).show();
                        finish();
                    }).setNegativeButton("Annuler",null).show();
            }).setNegativeButton("Annuler",null).show();
    }
}
