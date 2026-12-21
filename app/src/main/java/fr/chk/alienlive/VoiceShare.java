package fr.chk.alienlive;
import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Le fichier n'est créé que sur demande de partage. Le sélecteur reste sous contrôle de l'utilisateur. */
final class VoiceShare {
    interface Writer { void write(java.io.OutputStream stream)throws IOException; }
    static void choose(Activity activity,Writer writer){
        try{
            File folder=new File(activity.getCacheDir(),"voice-share");
            if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException();
            // Ne conserve que les essais récents. L'ancien WAV peut encore être
            // lu par le destinataire immédiatement après avoir choisi l'action.
            File[] old=folder.listFiles();
            if(old!=null)for(File file:old)
                if(file.isFile()&&file.getName().startsWith("Pluthor-")&&
                    System.currentTimeMillis()-file.lastModified()>24L*60*60*1000)file.delete();
            File file=new File(folder,"Pluthor-"+System.currentTimeMillis()+".wav");
            try(FileOutputStream out=new FileOutputStream(file)){writer.write(out);}
            Uri uri=FileProvider.getUriForFile(activity,activity.getPackageName()+".fileprovider",file);
            Intent send=new Intent(Intent.ACTION_SEND).setType("audio/wav")
                .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("Voix transformée",uri));
            activity.startActivity(Intent.createChooser(send,"Partager ma voix transformée"));
        }catch(IOException|RuntimeException e){
            android.widget.Toast.makeText(activity,"Partage indisponible. Réessaie.",android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
