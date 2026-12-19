package space.drexclient.launcher.modding;

import android.net.Uri;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.modding.modpacks.api.ApiHandler;
import space.drexclient.launcher.modding.modpacks.api.CurseforgeApi;
import space.drexclient.launcher.modding.modpacks.models.SearchFilters;
import space.drexclient.launcher.modding.modpacks.models.SearchResult;
import space.drexclient.launcher.utils.DownloadUtils;

public final class CurseForgeMods {
    private static final long LIMIT = 256L << 20;
    private CurseForgeMods() {}

    private static int loader(VaultModCatalog.Profile profile) {
        switch (profile.loader) {
            case "forge": return 1;
            case "fabric": return 4;
            case "quilt": return 5;
            case "neoforge": return 6;
            default: return 0;
        }
    }

    public static SearchResult search(String key, VaultModCatalog.Profile profile, String query) {
        SearchFilters filters = new SearchFilters();
        filters.name = query;
        filters.mcVersion = profile.version;
        filters.modLoaderType = loader(profile);
        return new CurseforgeApi(key).searchMod(filters, null);
    }

    public static synchronized String install(String key, Instance instance, String id) throws Exception {
        if (!id.matches("[0-9]{1,12}")) throw new IOException("Invalid CurseForge project.");
        if (instance.sharedData) throw new IOException("Use a profile with its own game directory.");
        VaultModCatalog.Profile profile = VaultModCatalog.profile(instance);
        if (!profile.supportsMods() || loader(profile)==0) throw new IOException("Choose a modded profile first.");
        ApiHandler api = new ApiHandler("https://api.curseforge.com/v1", key);
        Map<String,JsonObject> files = new LinkedHashMap<>();
        collect(api, profile, id, files, new LinkedHashSet<>());
        File directory = new File(instance.getGameDirectory(), "mods");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Could not open mods directory.");
        Map<File,File> staged = new LinkedHashMap<>();
        Set<File> published = new LinkedHashSet<>();
        long total = 0;
        boolean success = false;
        try {
            for (Map.Entry<String,JsonObject> item : files.entrySet()) {
                JsonObject f = item.getValue();
                String filename = f.get("fileName").getAsString();
                if (!filename.matches("[A-Za-z0-9_ ().+\\-]{1,175}\\.jar"))
                    throw new IOException("Invalid CurseForge mod filename.");
                String hash = sha1(f);
                if (hash.isEmpty()) throw new IOException("Missing CurseForge checksum for " + filename);
                File target = new File(directory, filename);
                if (new File(directory,filename+".disabled").exists())
                    throw new IOException(filename+" is disabled in the current profile.");
                if (target.isFile()) {
                    DownloadUtils.ensureSha1(target, hash, ()->{ throw new IOException("A different file already exists: "+filename); });
                    continue;
                }
                if (staged.containsKey(target)) throw new IOException("Two dependencies share the same filename.");
                long size = f.get("fileLength").getAsLong();
                total += size;
                if (size<=0 || total>LIMIT) throw new IOException("The total mod download is too large.");
                String address = string(f,"downloadUrl");
                if (address.isEmpty()) throw new IOException("CurseForge restricts third-party downloads for project "+item.getKey()+".");
                Uri uri = Uri.parse(address);
                if (!"https".equals(uri.getScheme()) || uri.getHost()==null || !uri.getHost().endsWith(".forgecdn.net"))
                    throw new IOException("Unexpected CurseForge download host.");
                File part=File.createTempFile(".drex-cf-", ".part",directory);
                staged.put(target,part);
                DownloadUtils.downloadFile(address,part);
                if (part.length()!=size) throw new IOException("CurseForge size check failed.");
                DownloadUtils.ensureSha1(part, hash, ()->{ throw new IOException("CurseForge checksum failed."); });
            }
            for(Map.Entry<File,File> pair:staged.entrySet()) {
                if (pair.getKey().exists() || !pair.getValue().renameTo(pair.getKey()))
                    throw new IOException("Could not save "+pair.getKey().getName());
                published.add(pair.getKey());
            }
            success=true;
            return published.isEmpty() ? "Already installed." : "Installed "+published.size()+" CurseForge file(s).";
        } finally {
            for(File part:staged.values())part.delete();
            if(!success)for(File installed:published)installed.delete();
        }
    }

    private static void collect(ApiHandler api, VaultModCatalog.Profile profile, String id,
                                Map<String,JsonObject> files, Set<String> seen) throws IOException {
        if(!seen.add(id))return;
        if(seen.size()>32)throw new IOException("The mod requires too many dependencies.");
        HashMap<String,Object> filters=new HashMap<>();
        filters.put("gameVersion",profile.version);
        filters.put("modLoaderType",loader(profile));
        filters.put("pageSize",30);
        JsonObject response=api.get("mods/"+id+"/files",filters,JsonObject.class);
        if(response==null||!response.has("data"))throw new IOException("Could not reach CurseForge. Check the API key.");
        JsonArray candidates=response.getAsJsonArray("data");
        JsonObject selected=null;
        for(JsonElement item:candidates){
            JsonObject candidate=item.getAsJsonObject();
            if(!string(candidate,"fileName").endsWith(".jar"))continue;
            if(selected==null)selected=candidate;
            if(candidate.has("releaseType")&&candidate.get("releaseType").getAsInt()==1){selected=candidate;break;}
        }
        if(selected==null)throw new IOException("No compatible CurseForge file for project "+id+".");
        if (selected.has("dependencies") && selected.get("dependencies").isJsonArray()) {
            for(JsonElement dep:selected.getAsJsonArray("dependencies")) {
                JsonObject dependency=dep.getAsJsonObject();
                if(dependency.get("relationType").getAsInt()==3)
                    collect(api,profile,Long.toString(dependency.get("modId").getAsLong()),files,seen);
            }
        }
        files.put(id,selected);
    }

    private static String sha1(JsonObject file) {
        if(file.has("hashes") && file.get("hashes").isJsonArray()){
            for(JsonElement entry:file.getAsJsonArray("hashes")){
                JsonObject hash=entry.getAsJsonObject();
                String value=string(hash,"value");
                if(hash.get("algo").getAsInt()==1 && value.matches("[a-fA-F0-9]{40}"))return value;
            }
        }
        return "";
    }

    private static String string(JsonObject object,String name) {
        JsonElement field=object.get(name);
        return field==null||field.isJsonNull()?"":field.getAsString();
    }
}
