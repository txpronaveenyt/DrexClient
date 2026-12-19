package space.drexclient.launcher.fragments;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.ProgressLayout;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import space.drexclient.launcher.DrexApplication;
import space.drexclient.launcher.R;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.modding.CurseForgeAccess;
import space.drexclient.launcher.modding.modpacks.api.CommonApi;
import space.drexclient.launcher.modding.modpacks.api.CurseforgeApi;
import space.drexclient.launcher.modding.modpacks.api.ModpackApi;
import space.drexclient.launcher.modding.modpacks.api.ModrinthApi;
import space.drexclient.launcher.modding.modpacks.imagecache.ModIconCache;
import space.drexclient.launcher.modding.modpacks.models.ModDetail;
import space.drexclient.launcher.modding.modpacks.models.ModItem;
import space.drexclient.launcher.modding.modpacks.models.SearchFilters;
import space.drexclient.launcher.modding.modpacks.models.SearchResult;
import space.drexclient.launcher.ui.Vault;

public final class VaultModpacksFragment extends Fragment {
    private LinearLayout cards;
    private EditText search;
    private TextView status;
    private Button modrinth, curseforge, more, keyButton;
    private boolean curse, working;
    private int revision;
    private SearchResult next;
    private ModpackApi source;
    private final ModIconCache icons = new ModIconCache();
    private final ActivityResultLauncher<String> picker = registerForActivityResult(
            new ActivityResultContracts.GetContent(), this::importPack);

    @Override public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
        Context c = requireContext();
        if (state != null) curse = state.getBoolean("curse");
        LinearLayout root = Vault.column(c);
        root.setBackgroundColor(Vault.BACKGROUND);
        Vault.padding(root,15,9,15,8);
        LinearLayout heading = Vault.row(c);
        heading.addView(Vault.header(c,"PROFILE LIBRARY","Modpacks"),
                new LinearLayout.LayoutParams(0,-2,1));
        heading.addView(Vault.button(c,"Import pack",false,v->picker.launch("*/*")));
        root.addView(heading);

        boolean landscape=c.getResources().getConfiguration().screenWidthDp>=540;
        LinearLayout columns=landscape?Vault.row(c):Vault.column(c);
        columns.setGravity(android.view.Gravity.TOP);
        root.addView(columns,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout sources=landscape?Vault.column(c):Vault.row(c);
        Vault.padding(sources,0,7,7,5);
        columns.addView(sources,new LinearLayout.LayoutParams(landscape?Vault.dp(c,150):-1,-2));
        modrinth=Vault.button(c,"Modrinth",false,v->{curse=false;find(false);});
        curseforge=Vault.button(c,"CurseForge",false,v->{curse=true;find(false);});
        sources.addView(modrinth);
        sources.addView(curseforge);
        keyButton=Vault.button(c,"API key",false,v->CurseForgeAccess.request(c,()->find(false)));
        sources.addView(keyButton);
        if (landscape) {
            TextView note=Vault.text(c,"Each pack gets a separate Minecraft profile with its own mods, worlds and settings.",11,Vault.MUTED,false);
            Vault.padding(note,4,8,4,0);
            sources.addView(note);
        }

        LinearLayout browser=Vault.column(c);
        columns.addView(browser,landscape?new LinearLayout.LayoutParams(0,-1,1):
                new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout query=Vault.row(c);
        search=new EditText(c);
        search.setSingleLine();
        search.setTextColor(Vault.WHITE);
        search.setHintTextColor(Vault.MUTED);
        search.setHint("Find modpacks");
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setTextSize(14);
        search.setBackground(Vault.surface(c,Vault.SURFACE,Vault.BORDER,9));
        Vault.padding(search,9,1,9,1);
        query.addView(search,new LinearLayout.LayoutParams(0,Vault.dp(c,42),1));
        query.addView(Vault.button(c,"Search",true,v->find(false)));
        browser.addView(query);
        search.setOnEditorActionListener((view,action,event)->{
            if(action!=EditorInfo.IME_ACTION_SEARCH)return false;
            find(false);
            return true;
        });

        status=Vault.text(c,"",12,Vault.MUTED,false);
        Vault.padding(status,2,4,0,4);
        browser.addView(status);
        ScrollView scroll=new ScrollView(c);
        LinearLayout list=Vault.column(c);
        cards=Vault.column(c);
        list.addView(cards);
        more=Vault.button(c,"Load more packs",false,v->find(true));
        more.setVisibility(View.GONE);
        list.addView(more);
        scroll.addView(list);
        browser.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        find(false);
        return root;
    }

    private void find(boolean append) {
        Context c=requireContext();
        modrinth.setBackground(Vault.ripple(c,!curse,false));
        curseforge.setBackground(Vault.ripple(c,curse,false));
        keyButton.setVisibility(curse?View.VISIBLE:View.GONE);
        int request=++revision;
        if(!append){cards.removeAllViews();next=null;}
        more.setVisibility(View.GONE);
        String key=CurseForgeAccess.key(c);
        if(curse && key.isEmpty()){
            status.setText("Connect a CurseForge key to browse its modpacks.");
            cards.addView(Vault.button(c,"Connect CurseForge",true,v->CurseForgeAccess.request(c,()->find(false))));
            return;
        }
        if(!append || source==null)source=curse?new CurseforgeApi(key):new ModrinthApi();
        ModpackApi provider=source;
        SearchFilters filters=new SearchFilters();
        filters.isModpack=true;
        filters.name=search.getText().toString().trim();
        if(filters.name.length()>100)filters.name=filters.name.substring(0,100);
        SearchResult page=next;
        status.setText("Loading modpacks…");
        DrexApplication.sExecutorService.execute(()->{
            SearchResult result=null;
            try { result=provider.searchMod(filters,page); }
            catch(RuntimeException ignored){}
            SearchResult found=result;
            Tools.runOnUiThread(()->{
                if(cards==null||request!=revision)return;
                if(found==null){status.setText("Could not load modpacks. Check your connection or provider key.");return;}
                next=found;
                if(found.results==null||found.results.length==0){status.setText(append?"End of results":"No modpacks found");return;}
                for(ModItem item:found.results)addCard(item,provider);
                status.setText(cards.getChildCount()+" modpacks shown");
                more.setVisibility(cards.getChildCount()<found.totalResultCount?View.VISIBLE:View.GONE);
            });
        });
    }

    private void addCard(ModItem pack, ModpackApi api) {
        Context c=cards.getContext();
        LinearLayout card=Vault.row(c);
        card.setBackground(Vault.surface(c,0xff291a25,Vault.BORDER,12));
        Vault.padding(card,8,7,8,7);
        ImageView cover=Vault.image(c,R.drawable.drex_mark,ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(Vault.surface(c,Vault.RAISED,Vault.BORDER,8));
        card.addView(cover,new LinearLayout.LayoutParams(Vault.dp(c,52),Vault.dp(c,52)));
        if(pack.imageUrl!=null && pack.imageUrl.startsWith("https://"))
            icons.getImage(bitmap->{if(bitmap!=null)Tools.runOnUiThread(()->cover.setImageBitmap(bitmap));},
                    pack.getIconCacheTag(),pack.imageUrl);
        LinearLayout copy=Vault.column(c);
        Vault.padding(copy,9,0,7,0);
        copy.addView(Vault.line(c,pack.title,16,Vault.WHITE,true));
        TextView description=Vault.text(c,pack.description,12,Vault.MUTED,false);
        description.setMaxLines(2);
        description.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(description);
        card.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        card.addView(Vault.button(c,"Versions",false,v->versions(pack,api)));
        LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(-1,-2);
        gap.bottomMargin=Vault.dp(c,7);
        cards.addView(card,gap);
    }

    private void versions(ModItem pack,ModpackApi api) {
        if(working)return;
        int request=revision;
        status.setText("Finding versions for "+pack.title+"…");
        DrexApplication.sExecutorService.execute(()->{
            ModDetail details=null;
            try{details=api.getModDetails(pack);}catch(RuntimeException ignored){}
            ModDetail result=details;
            Tools.runOnUiThread(()->{
                if(cards==null||revision!=request)return;
                if(result==null){status.setText("Could not read pack versions.");return;}
                List<Integer> choices=new ArrayList<>();
                List<String> names=new ArrayList<>();
                for(int i=0;i<result.versionUrls.length;i++){
                    if(result.versionUrls[i]==null || !result.versionUrls[i].startsWith("https://"))continue;
                    choices.add(i);
                    String mc=result.mcVersionNames[i];
                    names.add(result.versionNames[i]+(mc==null?"":"   ·   "+mc));
                }
                status.setText(choices.size()+" downloadable versions");
                if(choices.isEmpty())return;
                new AlertDialog.Builder(requireContext()).setTitle(pack.title)
                        .setItems(names.toArray(new String[0]),(d,i)->{
                            int version=choices.get(i);
                            new AlertDialog.Builder(requireContext()).setTitle("Install as a new profile?")
                                    .setMessage(pack.title+"\n"+names.get(i))
                                    .setNegativeButton(android.R.string.cancel,null)
                                    .setPositiveButton("Install pack",(dialog,which)->runInstall(
                                            ()->api.installModpack(result,version))).show();
                        }).show();
            });
        });
    }

    private interface Install { void run() throws Exception; }

    private void runInstall(Install operation) {
        if(working || !ProgressLayout.ensureNoOngoingTasks(requireContext()))return;
        working=true;
        status.setText(R.string.drex_installing_modpack);
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, -1, R.string.drex_installing_modpack);
        DrexApplication.sExecutorService.execute(()->{
            String message="Modpack profile added to Library.";
            try{operation.run();}
            catch(Exception failure){
                message=failure.getMessage()==null?"Could not install modpack.":failure.getMessage();
            }finally{ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);}
            String result=message;
            Tools.runOnUiThread(()->{working=false;if(status!=null)status.setText(result);});
        });
    }

    private void importPack(Uri uri) {
        if(uri==null || status==null)return;
        Context c=requireContext().getApplicationContext();
        String key=CurseForgeAccess.key(c);
        runInstall(()->{
            File temp=File.createTempFile("drex-pack-", ".zip",c.getCacheDir());
            try{
                try(InputStream in=c.getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(temp)){
                    if(in==null)throw new IOException("The selected archive could not be read.");
                    byte[] chunk=new byte[32768];
                    long size=0;
                    for(int n;(n=in.read(chunk))!=-1;){
                        size+=n;
                        if(size>(1L<<30))throw new IOException("The selected pack archive is too large.");
                        out.write(chunk,0,n);
                    }
                }
                short format=CommonApi.checkModpack(temp);
                String name=Tools.getFileName(c,uri);
                name=name==null?"Imported modpack":name.replaceFirst("(?i)\\.(mrpack|zip)$","");
                if(format==CommonApi.PACK_MODRINTH)new ModrinthApi().installLocalModpack(name,temp,null);
                else if(format==CommonApi.PACK_CURSEFORGE){
                    if(key.isEmpty())throw new IOException("Connect a CurseForge key, then import this ZIP again.");
                    new CurseforgeApi(key).installLocalModpack(name,temp,null);
                } else throw new IOException("Choose a Modrinth MRPACK or CurseForge modpack ZIP.");
            }finally{temp.delete();}
        });
    }

    @Override public void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putBoolean("curse",curse);}
    @Override public void onDestroyView(){revision++;cards=null;status=null;super.onDestroyView();}
}
