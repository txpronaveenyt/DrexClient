package space.drexclient.launcher.modding.modpacks.api;

import android.widget.Toast;

import com.kdt.mcgui.ProgressLayout;

import space.drexclient.launcher.R;

import space.drexclient.launcher.Tools;
import space.drexclient.launcher.instances.InstanceInstaller;
import space.drexclient.launcher.instances.Instances;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.utils.lifecycle.ContextExecutor;
import space.drexclient.launcher.modding.modpacks.api.modloader.LoaderInstaller;
import space.drexclient.launcher.modding.modpacks.imagecache.ModIconCache;
import space.drexclient.launcher.modding.modpacks.models.ModDetail;
import space.drexclient.launcher.progresskeeper.DownloaderProgressWrapper;
import space.drexclient.launcher.utils.DownloadUtils;
import space.drexclient.launcher.utils.FileUtils;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

public class ModpackInstaller {

    public static LoaderInstaller installModpack(String modpackName, String title, File modpackFile, String icon, InstallFunction installFunction) throws IOException {
        // Build a new minecraft instance, folder first
        LoaderInstaller loaderInstaller;
        Instance instance = Instances.createInstance(i-> i.name = title, modpackName.substring(0, Math.min(16,modpackName.length())));
        try {
            // Install the modpack
            loaderInstaller = installFunction.installModpack(modpackFile, instance.getGameDirectory());

            if(loaderInstaller == null) throw new IOException("Unknown modpack mod loader information");

            if(loaderInstaller.requiresGuiInstallation()) {
                InstanceInstaller instanceInstaller = loaderInstaller.createInstaller();
                if(instanceInstaller == null) throw new IOException("Failed to prepare data for instance installation");
                instance.installer = instanceInstaller;
            } else {
                String versionId = loaderInstaller.installHeadlessly();
                if(versionId == null) throw new IOException("Unknown mod loader version");
                instance.versionId = versionId;
            }
            instance.write();
            ModIconCache.writeInstanceImage(instance, icon);

            Instances.setSelectedInstance(instance);
            if(loaderInstaller.requiresGuiInstallation()) {
                instance.installer.start();
            }
            else ContextExecutor.executeActivity(activity -> Toast.makeText(activity, R.string.modpack_install_toast_success, Toast.LENGTH_SHORT).show());
        } catch (IOException | RuntimeException e) {
            Instances.removeInstance(instance);
            if(e instanceof IOException)throw (IOException)e;
            throw new IOException("Could not install this modpack profile.",e);
        } finally {
            modpackFile.delete();
            ProgressLayout.clearProgress(ProgressLayout.INSTALL_MODPACK);
        }

        return loaderInstaller;
    }

    public static LoaderInstaller downloadModpack(ModDetail modDetail, int selectedVersion, InstallFunction installFunction) throws IOException {
        String versionUrl = modDetail.versionUrls[selectedVersion];
        if(versionUrl==null||!versionUrl.startsWith("https://"))
            throw new IOException("The provider has not made this file available for download.");
        String versionHash = modDetail.versionHashes[selectedVersion];
        String modpackName = FileUtils.escapeFileName(modDetail.title.toLowerCase(Locale.ROOT) + " " + modDetail.versionNames[selectedVersion]);
        String name = modDetail.title;
        String icon = modDetail.getIconCacheTag();

        if (versionHash != null) {
            modpackName += "_" + versionHash;
        }

        if (modpackName.length() > 255){
            modpackName = modpackName.substring(0,255);
        }

        File modpackFile = new File(Tools.DIR_CACHE, modpackName + ".cf");

        byte[] downloadBuffer = new byte[8192];
        try {
            DownloadUtils.ensureSha1(modpackFile, versionHash, () -> {
                DownloadUtils.downloadFileMonitored(versionUrl, modpackFile, downloadBuffer,
                        new DownloaderProgressWrapper(R.string.modpack_download_downloading_metadata,
                                ProgressLayout.INSTALL_MODPACK
                        )
                );
            });
        } catch (IOException e) {
            modpackFile.delete();
            throw e;
        }

        return installModpack(modpackName, name, modpackFile, icon, installFunction);
    }

    public interface InstallFunction {
        LoaderInstaller installModpack(File modpackFile, File instanceDestination) throws IOException;
    }
}
