package space.drexclient.launcher.instances;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

final class MenuTheme {
    static synchronized File ensure(File gameDirectory) throws IOException {
        File folder = new File(gameDirectory, "config/drexclient/menu");
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory())
            throw new IOException("Cannot create " + folder);

        File settings = new File(folder, "theme.properties");
        if (settings.isFile() && settings.length() > 0) return folder;

        File temporary = File.createTempFile("theme-", ".tmp", folder);
        try {
            try (FileOutputStream out = new FileOutputStream(temporary)) {
                out.write("accent=df315c\n".getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!temporary.renameTo(settings))
                throw new IOException("Cannot install " + settings);
        } finally {
            if (temporary.exists()) temporary.delete();
        }
        return folder;
    }

    private MenuTheme() {}
}
