package space.drexclient.launcher.utils.jre;

import java.io.File;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class FabricRemapCache {
    private static final Pattern VERSION_ID = Pattern.compile(
            "fabric-loader-([0-9]+\\.[0-9]+\\.[0-9]+)-([0-9][A-Za-z0-9._-]*)");

    private FabricRemapCache() {}

    static File backUpBlockingFile(File gameDirectory, String versionId) throws IOException {
        Matcher version = VERSION_ID.matcher(versionId);
        if (!version.matches()) return null;

        File cacheRoot = new File(gameDirectory, ".fabric/remappedJars");
        String directoryName = "minecraft-" + version.group(2) + "-" + version.group(1);
        File remapDirectory = new File(cacheRoot, directoryName);
        if (!remapDirectory.isFile()) return null;

        File backup = File.createTempFile(directoryName + "-", ".backup", cacheRoot);
        if (remapDirectory.renameTo(backup)) return backup;

        backup.delete();
        if (!remapDirectory.isFile()) return null;
        throw new IOException("Could not move the file blocking Fabric's remap directory: " + remapDirectory);
    }
}
