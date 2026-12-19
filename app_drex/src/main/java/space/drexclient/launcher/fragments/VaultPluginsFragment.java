package space.drexclient.launcher.fragments;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONObject;
import space.drexclient.launcher.DrexApplication;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.ui.Vault;

public final class VaultPluginsFragment extends Fragment {
    private static final String API = "https://api.spiget.org/v2/";
    private static final String SITE = "https://www.spigotmc.org/resources/";
    private LinearLayout cards;
    private TextView status;
    private EditText search;
    private int revision;
    private long exporting;
    private final ActivityResultLauncher<String> save = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/java-archive"), this::export);

    @Override public View onCreateView(LayoutInflater inflater,ViewGroup parent,Bundle state){
        Context c=requireContext();
        if(state!=null)exporting=state.getLong("exporting");
        LinearLayout root=Vault.column(c);
        root.setBackgroundColor(Vault.BACKGROUND);
        Vault.padding(root,15,10,15,8);
        root.addView(Vault.header(c,"SPIGOTMC","Server plugins"));
        root.addView(Vault.text(c,"Export a plugin JAR for your Paper or Spigot server.",12,Vault.MUTED,false));
        LinearLayout tools=Vault.row(c);
        search=new EditText(c);
        search.setSingleLine();
        search.setTextColor(Vault.WHITE);
        search.setHintTextColor(Vault.MUTED);
        search.setHint("Find server plugins");
        search.setTextSize(14);
        search.setBackground(Vault.surface(c,Vault.SURFACE,Vault.BORDER,9));
        Vault.padding(search,9,0,9,0);
        tools.addView(search,new LinearLayout.LayoutParams(0,Vault.dp(c,42),1));
        tools.addView(Vault.button(c,"Search",true,v->find()));
        root.addView(tools);
        search.setOnEditorActionListener((view,action,event)->{find();return true;});
        status=Vault.text(c,"",12,Vault.MUTED,false);
        root.addView(status);
        ScrollView scroll=new ScrollView(c);
        cards=Vault.column(c);
        scroll.addView(cards);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        find();
        return root;
    }

    private static HttpURLConnection request(URL url) throws IOException {
        if(!"https".equals(url.getProtocol()) || url.getUserInfo()!=null ||
                !(url.getHost().equals("api.spiget.org") || url.getHost().equals("cdn.spiget.org") || url.getHost().equals("www.spigotmc.org") ||
                        url.getHost().equals("spigotmc.org")))
            throw new IOException("Open this external release on SpigotMC.");
        HttpURLConnection connection=(HttpURLConnection)url.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(9000);
        connection.setReadTimeout(12000);
        connection.setRequestProperty("User-Agent","DrexClient/2.1.2.6 (https://drexclient.fun)");
        return connection;
    }

    private void find(){
        String query=search.getText().toString().trim();
        if(query.length()>100)query=query.substring(0,100);
        String path=query.isEmpty()?"resources?sort=-downloads&size=20":
                "search/resources/"+Uri.encode(query)+"?size=20";
        int token=++revision;
        cards.removeAllViews();
        status.setText("Loading SpigotMC plugins…");
        DrexApplication.sExecutorService.execute(()->{
            JSONArray result=null;
            try{
                HttpURLConnection connection=request(new URL(API+path));
                try{
                    if(connection.getResponseCode()==404)result=new JSONArray();
                    else try(InputStream in=connection.getInputStream();ByteArrayOutputStream buffer=new ByteArrayOutputStream()){
                        copy(in,buffer,2L<<20);
                        result=new JSONArray(buffer.toString(StandardCharsets.UTF_8.name()));
                    }
                }finally{connection.disconnect();}
            }catch(Exception ignored){}
            JSONArray records=result;
            Tools.runOnUiThread(()->{
                if(cards==null||token!=revision)return;
                if(records==null){
                    status.setText("SpigotMC catalog unavailable.");
                    cards.addView(Vault.button(cards.getContext(),"Browse SpigotMC",false,v->site(0)));
                    return;
                }
                status.setText(records.length()==0?"No plugins found":records.length()+" results");
                for(int i=0;i<records.length();i++){
                    JSONObject plugin=records.optJSONObject(i);
                    if(plugin!=null && plugin.optLong("id")>0)addPlugin(plugin);
                }
            });
        });
    }

    private void addPlugin(JSONObject plugin){
        Context c=cards.getContext();
        long id=plugin.optLong("id");
        String name=plugin.optString("name","SpigotMC plugin");
        JSONObject file=plugin.optJSONObject("file");
        boolean downloadable=!plugin.optBoolean("premium")&&!plugin.optBoolean("external")&&
                file!=null&&".jar".equalsIgnoreCase(file.optString("type"));
        LinearLayout card=Vault.row(c);
        card.setBackground(Vault.surface(c,Vault.SURFACE,Vault.BORDER,9));
        Vault.padding(card,8,5,8,5);
        LinearLayout copy=Vault.column(c);
        copy.addView(Vault.line(c,name,15,Vault.WHITE,true));
        copy.addView(Vault.line(c,plugin.optString("tag","Server plugin"),12,Vault.MUTED,false));
        JSONArray versions=plugin.optJSONArray("testedVersions");
        if(versions!=null&&versions.length()>0){
            StringBuilder supported=new StringBuilder();
            for(int i=Math.max(0,versions.length()-4);i<versions.length();i++){
                if(supported.length()>0)supported.append(", ");
                supported.append(versions.optString(i));
            }
            copy.addView(Vault.text(c,"Tested by author: "+supported,10,Vault.MUTED,false));
        }
        card.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        card.addView(Vault.button(c,"Page",false,v->site(id)));
        if(downloadable)card.addView(Vault.button(c,"Export JAR",true,v->{
            if(exporting!=0)return;
            exporting=id;
            String filename=name.replaceAll("[^A-Za-z0-9 ._-]","_").trim();
            if(filename.isEmpty())filename="plugin-"+id;
            save.launch(filename.substring(0,Math.min(filename.length(),55))+".jar");
        }));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.bottomMargin=Vault.dp(c,6);
        cards.addView(card,params);
    }

    private void site(long id){
        startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(SITE+(id==0?"":id+"/"))));
    }

    private void export(Uri destination){
        long id=exporting;
        if(destination==null || id<=0){exporting=0;return;}
        Context c=requireContext().getApplicationContext();
        if(status!=null)status.setText("Downloading plugin JAR…");
        DrexApplication.sExecutorService.execute(()->{
            String result="Plugin exported. Add it to your server’s plugins folder.";
            File staged=null;
            try{
                staged=File.createTempFile("drex-plugin-", ".jar", c.getCacheDir());
                download(id,staged);
                try(ZipFile zip=new ZipFile(staged)){
                    if(zip.getEntry("plugin.yml")==null&&zip.getEntry("paper-plugin.yml")==null)
                        throw new IOException("The release is not a Paper or Spigot plugin JAR.");
                }
                try(InputStream in=new FileInputStream(staged);OutputStream out=c.getContentResolver().openOutputStream(destination,"w")){
                    if(out==null)throw new IOException("The destination could not be opened.");
                    copy(in,out,128L<<20);
                }
            }catch(Exception failure){
                result="Could not export this JAR. Open its SpigotMC page and download it there.";
                try{c.getContentResolver().delete(destination,null,null);}catch(RuntimeException ignored){}
            }finally{if(staged!=null)staged.delete();}
            String message=result;
            Tools.runOnUiThread(()->{exporting=0;if(status!=null)status.setText(message);});
        });
    }

    private static void download(long id,File file) throws IOException {
        URL url=new URL(API+"resources/"+id+"/download");
        for(int hop=0;hop<5;hop++){
            HttpURLConnection connection=request(url);
            try{
                int response=connection.getResponseCode();
                if(response==200){
                    try(InputStream in=connection.getInputStream(); FileOutputStream out=new FileOutputStream(file)){
                        copy(in,out,128L<<20);
                    }
                    return;
                }
                String redirect=connection.getHeaderField("Location");
                if(response<300||response>=400||redirect==null)break;
                url=new URL(url,redirect);
            }finally{connection.disconnect();}
        }
        throw new IOException("SpigotMC requires a browser download.");
    }

    private static void copy(InputStream in,OutputStream out,long max) throws IOException {
        byte[] bytes=new byte[16384];
        long size=0;
        for(int n;(n=in.read(bytes))!=-1;){
            size+=n;
            if(size>max)throw new IOException("The download is too large.");
            out.write(bytes,0,n);
        }
    }

    @Override public void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putLong("exporting",exporting);}
    @Override public void onDestroyView(){revision++;cards=null;status=null;super.onDestroyView();}
}
