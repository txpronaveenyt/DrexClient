package space.drexclient.launcher.modding.modpacks.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.kdt.mcgui.ProgressLayout;

import space.drexclient.launcher.R;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.downloader.Downloader;
import space.drexclient.launcher.downloader.TaskMetadata;
import space.drexclient.launcher.tasks.mojson.mirrors.DownloadMirror;
import space.drexclient.launcher.modding.fabric.FabriclikeUtils;
import space.drexclient.launcher.modding.forge.ForgelikeUtils;
import space.drexclient.launcher.modding.lwjgl3ify.Lwjgl3ifyUtils;
import space.drexclient.launcher.modding.modpacks.api.modloader.FabriclikeLoaderInstaller;
import space.drexclient.launcher.modding.modpacks.api.modloader.ForgelikeLoaderInstaller;
import space.drexclient.launcher.modding.modpacks.api.modloader.LoaderInstaller;
import space.drexclient.launcher.modding.modpacks.api.modloader.Lwjgl3ifyLoaderInstaller;
import space.drexclient.launcher.modding.modpacks.models.Constants;
import space.drexclient.launcher.modding.modpacks.models.ModDetail;
import space.drexclient.launcher.modding.modpacks.models.ModItem;
import space.drexclient.launcher.modding.modpacks.models.ModrinthIndex;
import space.drexclient.launcher.modding.modpacks.models.SearchFilters;
import space.drexclient.launcher.modding.modpacks.models.SearchResult;
import space.drexclient.launcher.utils.FileUtils;
import space.drexclient.launcher.utils.ZipUtils;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipFile;

public class ModrinthApi implements ModpackApi{
    private final ApiHandler mApiHandler;
    public ModrinthApi(){
        mApiHandler = new ApiHandler("https://api.modrinth.com/v2");
    }

    @Override
    public SearchResult searchMod(SearchFilters searchFilters, SearchResult previousPageResult) {
        ModrinthSearchResult modrinthSearchResult = (ModrinthSearchResult) previousPageResult;

        // Fixes an issue where the offset being equal or greater than total_hits is ignored
        if (modrinthSearchResult != null && modrinthSearchResult.previousOffset >= modrinthSearchResult.totalResultCount) {
            ModrinthSearchResult emptyResult = new ModrinthSearchResult();
            emptyResult.results = new ModItem[0];
            emptyResult.totalResultCount = modrinthSearchResult.totalResultCount;
            emptyResult.previousOffset = modrinthSearchResult.previousOffset;
            return emptyResult;
        }


        // Build the facets filters
        HashMap<String, Object> params = new HashMap<>();
        StringBuilder facetString = new StringBuilder();
        facetString.append("[");
        facetString.append(String.format("[\"project_type:%s\"]", searchFilters.isModpack ? "modpack" : "mod"));
        if(searchFilters.mcVersion != null && !searchFilters.mcVersion.isEmpty())
            facetString.append(String.format(",[\"versions:%s\"]", searchFilters.mcVersion));
        facetString.append("]");
        params.put("facets", facetString.toString());
        params.put("query", searchFilters.name);
        params.put("limit", 50);
        params.put("index", "relevance");
        if(modrinthSearchResult != null)
            params.put("offset", modrinthSearchResult.previousOffset);

        JsonObject response = mApiHandler.get("search", params, JsonObject.class);
        if(response == null) return null;
        JsonArray responseHits = response.getAsJsonArray("hits");
        if(responseHits == null) return null;

        ModItem[] items = new ModItem[responseHits.size()];
        for(int i=0; i<responseHits.size(); ++i){
            JsonObject hit = responseHits.get(i).getAsJsonObject();
            items[i] = new ModItem(
                    Constants.SOURCE_MODRINTH,
                    hit.get("project_type").getAsString().equals("modpack"),
                    hit.get("project_id").getAsString(),
                    hit.get("title").getAsString(),
                    hit.get("description").getAsString(),
                    hit.has("icon_url")&&!hit.get("icon_url").isJsonNull()?hit.get("icon_url").getAsString():""
            );
        }
        if(modrinthSearchResult == null) modrinthSearchResult = new ModrinthSearchResult();
        modrinthSearchResult.previousOffset += responseHits.size();
        modrinthSearchResult.results = items;
        modrinthSearchResult.totalResultCount = response.get("total_hits").getAsInt();
        return modrinthSearchResult;
    }

    @Override
    public ModDetail getModDetails(ModItem item) {

        JsonArray response = mApiHandler.get(String.format("project/%s/version", item.id), JsonArray.class);
        if(response == null) return null;
        String[] names = new String[response.size()];
        String[] mcNames = new String[response.size()];
        String[] urls = new String[response.size()];
        String[] hashes = new String[response.size()];

        for (int i=0; i<response.size(); ++i) {
            JsonObject version = response.get(i).getAsJsonObject();
            names[i] = version.get("name").getAsString();
            JsonArray gameVersions=version.getAsJsonArray("game_versions");
            mcNames[i]=gameVersions.size()==0?"":gameVersions.get(0).getAsString();
            JsonObject selected=null;
            for(JsonElement entry:version.getAsJsonArray("files")){
                JsonObject file=entry.getAsJsonObject();
                if(!file.get("filename").getAsString().endsWith(".mrpack"))continue;
                if(selected==null)selected=file;
                if(file.has("primary")&&file.get("primary").getAsBoolean()){selected=file;break;}
            }
            if(selected==null) continue;
            urls[i] = selected.get("url").getAsString();
            // Assume there may not be hashes, in case the API changes
            JsonObject hashesMap = selected.getAsJsonObject("hashes");
            if(hashesMap == null || hashesMap.get("sha1") == null){
                hashes[i] = null;
                continue;
            }

            hashes[i] = hashesMap.get("sha1").getAsString();
        }

        return new ModDetail(item, names, mcNames, urls, hashes);
    }

    @Override
    public LoaderInstaller installModpack(ModDetail modDetail, int selectedVersion) throws IOException{
        //TODO considering only modpacks for now
        return ModpackInstaller.downloadModpack(modDetail, selectedVersion, this::installMrpack);
    }

    public LoaderInstaller installLocalModpack(String modpackName, File modpackFile, String icon) throws IOException {
        return ModpackInstaller.installModpack(modpackName, modpackName, modpackFile, icon, this::installMrpack);
    }

    private static LoaderInstaller createInfo(ModrinthIndex modrinthIndex, File installDestination) throws IOException {
        if(modrinthIndex == null) return null;
        Map<String, String> dependencies = modrinthIndex.dependencies;
        String mcVersion = dependencies.get("minecraft");
        if(mcVersion == null) return null;
        String modLoaderVersion;
        if((modLoaderVersion = dependencies.get("forge")) != null) {
            return new ForgelikeLoaderInstaller(ForgelikeUtils.FORGE_UTILS, mcVersion, modLoaderVersion);
        } else if((modLoaderVersion = dependencies.get("fabric-loader")) != null) {
            return new FabriclikeLoaderInstaller(FabriclikeUtils.FABRIC_UTILS, mcVersion, modLoaderVersion);
        } else if((modLoaderVersion = dependencies.get("quilt-loader")) != null) {
            return new FabriclikeLoaderInstaller(FabriclikeUtils.QUILT_UTILS, mcVersion, modLoaderVersion);
        } else if((modLoaderVersion = dependencies.get("neoforge")) != null) {
            return new ForgelikeLoaderInstaller(ForgelikeUtils.NEOFORGE_UTILS, mcVersion, modLoaderVersion);
        } else if(dependencies.size() == 1) {
            // "Vanilla" pack. Possibly GT:NH, let's try to detect lwjgl3ify
            File lwjgl3ifyJar = Lwjgl3ifyUtils.detectLwjgl3ifyJar(installDestination);
            if(lwjgl3ifyJar != null) return new Lwjgl3ifyLoaderInstaller(lwjgl3ifyJar);
            if(mcVersion.matches("[0-9][A-Za-z0-9_.+-]{0,60}"))return new LoaderInstaller(){
                @Override public boolean requiresGuiInstallation(){return false;}
                @Override public space.drexclient.launcher.instances.InstanceInstaller createInstaller(){return null;}
                @Override public String installHeadlessly(){return mcVersion;}
            };
        }

        return null;
    }

    private LoaderInstaller installMrpack(File mrpackFile, File instanceDestination) throws IOException {
        try (ZipFile modpackZipFile = new ZipFile(mrpackFile)){
            ModrinthIndex modrinthIndex = Tools.GLOBAL_GSON.fromJson(
                    Tools.read(ZipUtils.getEntryStream(modpackZipFile, "modrinth.index.json")),
                    ModrinthIndex.class);
            if(modrinthIndex==null || modrinthIndex.formatVersion!=1 || !"minecraft".equals(modrinthIndex.game)
                    || modrinthIndex.files==null || modrinthIndex.dependencies==null)
                throw new IOException("Invalid Modrinth modpack index.");
            try {
                new ModrinthDownloader().startDownloads(modrinthIndex.files, instanceDestination);
            }catch (InterruptedException e) {
                throw new IOException("NIY: InterruptedException", e);
            }
            ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 0, R.string.modpack_download_applying_overrides, 1, 2);
            ZipUtils.zipExtract(modpackZipFile, "overrides/", instanceDestination);
            ProgressLayout.setProgress(ProgressLayout.INSTALL_MODPACK, 50, R.string.modpack_download_applying_overrides, 2, 2);
            ZipUtils.zipExtract(modpackZipFile, "client-overrides/", instanceDestination);
            return createInfo(modrinthIndex, instanceDestination);
        }
    }

    class ModrinthSearchResult extends SearchResult {
        int previousOffset;
    }

    static class ModrinthDownloader extends Downloader {
        public ModrinthDownloader() {
            super(ProgressLayout.INSTALL_MODPACK);
        }

        protected void startDownloads(ModrinthIndex.ModrinthIndexFile[] indexFiles, File instanceDestination) throws IOException, InterruptedException {
            ArrayList<TaskMetadata> taskMetadatas = new ArrayList<>(indexFiles.length);
            for(ModrinthIndex.ModrinthIndexFile file : indexFiles) {
                if(file.env!=null && "unsupported".equals(file.env.client))continue;
                File targetPath = ZipUtils.safeDestination(instanceDestination,file.path);
                if(file.downloads==null || file.downloads.length==0 || file.hashes==null ||
                        file.hashes.sha1==null || !file.hashes.sha1.matches("[a-fA-F0-9]{40}"))
                    throw new IOException("Pack file is missing its download or checksum.");
                URL source=new URL(file.downloads[0]);
                if(!"https".equals(source.getProtocol())||source.getUserInfo()!=null)
                    throw new IOException("Pack downloads require HTTPS.");
                FileUtils.ensureParentDirectory(targetPath);
                taskMetadatas.add(new TaskMetadata(
                        targetPath, source,
                        file.fileSize, file.hashes.sha1,
                        DownloadMirror.DOWNLOAD_CLASS_NONE
                ));
            }
            runDownloads(taskMetadatas);
        }
    }
}
