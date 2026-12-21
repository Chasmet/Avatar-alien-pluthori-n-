package fr.chk.alienlive;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.FileInputStream;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Bibliothèque GLB durable : copie locale depuis Documents, sans serveur ni compte.
 *  Les fichiers restent dans le stockage privé de CHK Alien Live lors des mises à jour APK.
 */
public final class GlbCollection {
    // Le nombre de GLB stockés dépend de l'espace libre. Seuls les aperçus en mémoire sont limités.
    static final int MAX_MODELS_IN_PREVIEW_CACHE=14;
    private static final long MAX_BYTES=65L*1024L*1024L;
    private static final String INDEX="glbCollectionV1",SELECTED="activeCustomGlbId";

    public static final class Model {
        public final String id,name;
        public final File file;
        Model(String id,String name,File file){this.id=id;this.name=name;this.file=file;}
    }
    private GlbCollection(){}
    private static File folder(Context c){return new File(c.getFilesDir(),"alien_models");}
    private static SharedPreferences prefs(Context c){return AlienData.prefs(c);}
    private static JSONArray index(Context c){
        try{return new JSONArray(prefs(c).getString(INDEX,"[]"));}
        catch(Exception ignored){return new JSONArray();}
    }
    /** Refuser d'écraser une bibliothèque illisible lors d'une opération d'écriture. */
    private static JSONArray editableIndex(Context c){
        try{return new JSONArray(prefs(c).getString(INDEX,"[]"));}
        catch(Exception e){throw new IllegalStateException("Bibliothèque illisible. Tes modèles sont conservés.",e);}
    }
    public static List<Model> list(Context c){
        JSONArray a=index(c);
        List<Model> models=new ArrayList<>();
        File root=folder(c);
        for(int i=0;i<a.length();i++){
            JSONObject item=a.optJSONObject(i);
            if(item==null)continue;
            String id=item.optString("id","");
            if(!id.matches("[a-f0-9\\-]{36}"))continue;
            File f=new File(root,id+".glb");
            if(f.isFile())models.add(new Model(id,item.optString("name","Personnage GLB"),f));
        }
        return models;
    }
    public static Model selected(Context c){
        String id=prefs(c).getString(SELECTED,"");
        if(!id.matches("[a-f0-9\\-]{36}"))return null;
        File model=new File(folder(c),id+".glb");
        if(!model.isFile())return null;
        JSONArray items=index(c);
        for(int i=items.length()-1;i>=0;i--){
            JSONObject item=items.optJSONObject(i);
            if(item!=null&&id.equals(item.optString("id")))
                return new Model(id,item.optString("name","Personnage GLB"),model);
        }
        return null;
    }
    public static void select(Context c,String id){
        for(Model model:list(c))if(model.id.equals(id)){
            prefs(c).edit().putString(SELECTED,id)
                .putInt("character",AlienData.CUSTOM_CHARACTER).putBoolean("useModel3D",true).apply();
            return;
        }
        throw new IllegalArgumentException("Modèle 3D introuvable");
    }
    public static String activeName(Context c){
        Model m=selected(c);return m==null?"Personnage personnalisé":m.name;
    }
    static String displayName(Context c,Uri uri){
        String name="file".equals(uri.getScheme())?uri.getLastPathSegment():null;
        try(Cursor cursor=c.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);
        }catch(Exception ignored){}
        if(name==null||name.trim().isEmpty())name="Personnage importé";
        name=cleanName(name);
        return name.isEmpty()?"Personnage importé":name;
    }
    private static String cleanName(String name){
        name=name.replaceAll("(?i)\\.glb(?: \\(\\d+\\))?$","").replaceAll("[\\p{Cntrl}\\\\/]+"," ").trim();
        return name.substring(0,name.offsetByCodePoints(0,Math.min(90,name.codePointCount(0,name.length()))));
    }
    static synchronized void rename(Context c,String id,String name)throws Exception{
        String title=cleanName(name);
        if(title.isEmpty())throw new IllegalArgumentException("Le nom est vide.");
        JSONArray items=editableIndex(c);
        for(int i=0;i<items.length();i++){
            JSONObject item=items.optJSONObject(i);
            if(item!=null&&id.equals(item.optString("id"))){
                item.put("name",title);
                prefs(c).edit().putString(INDEX,items.toString()).apply();
                return;
            }
        }
        throw new IllegalStateException("Modèle introuvable.");
    }
    /** Même lecteur que sur la scène. Le suffixe du nom n’est jamais une condition d’import. */
    static void verify(File file)throws Exception{
        if(file.length()<36||file.length()>MAX_BYTES)
            throw new Exception("Fichier GLB trop volumineux ou vide (65 Mo max)");
        GlbData data;
        try(FileInputStream in=new FileInputStream(file)){
            data=new GlbData(in.getChannel().map(FileChannel.MapMode.READ_ONLY,0,file.length()));
        }
        JSONObject gltf=data.json;
        JSONArray required=gltf.optJSONArray("extensionsRequired");
        if(required!=null)for(int i=0;i<required.length();i++){
            String ext=required.optString(i);
            if("KHR_draco_mesh_compression".equals(ext)||"EXT_meshopt_compression".equals(ext)
                    ||"KHR_meshopt_compression".equals(ext))
                throw new Exception("Réexporte le GLB sans compression Draco ou Meshopt.");
            if(!"KHR_materials_unlit".equals(ext)&&!"EXT_texture_webp".equals(ext)
                    &&!"KHR_mesh_quantization".equals(ext)&&!"KHR_texture_transform".equals(ext))
                throw new Exception("Extension GLB non prise en charge : "+ext);
        }
        // Un lot ne doit pas consommer la mémoire de tous les modèles en même temps.
        // On vérifie les surfaces visibles une par une avant d’ajouter le fichier à l’index.
        JSONArray nodes=gltf.getJSONArray("nodes"),meshes=gltf.getJSONArray("meshes");
        int vertices=1200000,indices=6000000,surfaces=1024;
        for(int i:new GlbScene(gltf).visible){
            int meshIndex=nodes.getJSONObject(i).getInt("mesh");
            JSONArray primitives=meshes.getJSONObject(meshIndex).getJSONArray("primitives");
            for(int j=0;j<primitives.length();j++){
                JSONObject primitive=primitives.getJSONObject(j);
                int mode=primitive.optInt("mode",4);
                if(mode<4||mode>6)continue;
                JSONObject attrs=primitive.getJSONObject("attributes");
                int position=attrs.getInt("POSITION"),count=data.count(position);
                if(count<3||count>600000||(vertices-=count)<0||--surfaces<0)
                    throw new Exception("Modèle trop dense ou incomplet. Vérifie le nombre de sommets à l’export.");
                JSONObject points=data.accessors.getJSONObject(position);
                if(!points.has("bufferView")&&!points.has("sparse"))throw GlbData.invalid("sommets manquants");
                data.read(position,3,count);
                if((indices-=data.triangles(primitive,count).length)<0)
                    throw new Exception("Réduis le nombre de triangles à l’export.");
                GlbMaterial mat=new GlbMaterial(gltf,primitive);
                mat.uv(data,attrs,count);
                if(mat.texture>=0){
                    JSONObject texture=gltf.getJSONArray("textures").getJSONObject(mat.texture);
                    JSONObject image=gltf.getJSONArray("images").getJSONObject(GlbMaterial.source(texture));
                    if(!image.has("bufferView"))
                        throw new Exception("Réexporte le GLB avec les textures intégrées.");
                    JSONObject view=data.views.getJSONObject(image.getInt("bufferView"));
                    long origin=view.optLong("byteOffset",0),bytes=view.getLong("byteLength");
                    if(origin<0||bytes<1||bytes>32L*1024*1024||origin>data.bin.limit()-bytes)
                        throw new Exception("Texture manquante ou trop volumineuse.");
                }
            }
        }
        if(surfaces==1024)throw new Exception("Aucune surface triangulaire dans le GLB.");
    }
    public static Model importFile(Context c,Uri uri)throws Exception{
        return importFile(c,uri,displayName(c,uri),true);
    }
    static Model importFile(Context c,Uri uri,String title,boolean activate)throws Exception{
        File dir=folder(c);
        if(!dir.exists()&&!dir.mkdirs())throw new Exception("Stockage local indisponible");
        String id=UUID.randomUUID().toString();
        File staging=new File(dir,id+".part"),saved=new File(dir,id+".glb");
        long bytes=0;
        try{
            try(InputStream input=c.getContentResolver().openInputStream(uri);
                FileOutputStream output=new FileOutputStream(staging)){
                if(input==null)throw new Exception("Fichier inaccessible");
                byte[] block=new byte[65536];
                int n;
                while((n=input.read(block))!=-1){
                    bytes+=n;
                    if(bytes>MAX_BYTES)throw new Exception("GLB supérieur à 65 Mo");
                    output.write(block,0,n);
                }
                output.getFD().sync();
            }
            try{verify(staging);}
            catch(org.json.JSONException e){throw new Exception("Structure GLB incomplète ou incorrecte.",e);}
            catch(OutOfMemoryError e){throw new Exception("Mémoire insuffisante pour vérifier ce modèle.",e);}
            synchronized(GlbCollection.class){
                JSONArray items=editableIndex(c);
                JSONObject item=new JSONObject();
                item.put("id",id);item.put("name",title);
                items.put(item);
                SharedPreferences.Editor edit=prefs(c).edit().putString(INDEX,items.toString());
                if(activate)edit.putString(SELECTED,id)
                    .putInt("character",AlienData.CUSTOM_CHARACTER).putBoolean("useModel3D",true);
                if(activate&&title.toLowerCase(java.util.Locale.ROOT).contains("annunaki")
                        &&AlienData.scene(c)==0){
                    edit.putInt("scene",2).putBoolean("animatedWeather",true)
                        .putInt("weatherMode",0).putInt("weatherIntensity",86);
                }
                if(!staging.renameTo(saved))throw new Exception("Impossible d'enregistrer le GLB");
                edit.apply();
            }
            return new Model(id,title,saved);
        }finally{if(staging.exists())staging.delete();}
    }
    public static synchronized void delete(Context c,String id){
        JSONArray items=editableIndex(c),remaining=new JSONArray();
        for(int i=0;i<items.length();i++){
            JSONObject item=items.optJSONObject(i);
            if(item!=null&&!id.equals(item.optString("id")))remaining.put(item);
        }
        for(Model m:list(c))if(m.id.equals(id)){
            if(!m.file.delete())throw new IllegalStateException("Impossible de retirer le modèle.");
            GlbThumbnail.file(m.file).delete();
            break;
        }
        SharedPreferences.Editor edit=prefs(c).edit().putString(INDEX,remaining.toString());
        if(id.equals(prefs(c).getString(SELECTED,""))){
            edit.remove(SELECTED);
            if(AlienData.character(c)==AlienData.CUSTOM_CHARACTER)edit.putInt("character",0);
        }
        edit.apply();
    }
}
