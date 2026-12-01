package space.drexclient.menu;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Supplies the lettering to Minecraft's built-in logo texture reader. */
public final class LoadingLogo {
    private static final byte[] ART = readArtwork();

    private static final long START = System.nanoTime();

    private static boolean opaque, sampled, androidVisible;

    static boolean beginFrame(float opacity) {
        opaque = opacity >= 1f;
        sampled = false;
        return opaque && androidVisible;
    }

    public static void barSample(float progress, float fade) {
        if (opaque) {
            int fill = Math.round(1000 * Math.max(0f, Math.min(1f, progress)));
            int alpha = Math.round(255 * Math.max(0f, Math.min(1f, fade)));
            androidVisible = publishProgress((alpha << 10) | fill);
            sampled = true;
        }
    }

    public static void finishFrame() {
        if (!sampled) androidVisible = publishProgress(-1);
        sampled = false;
        opaque = false;
    }

    private static native boolean publishProgress(int value);

    public static double verticalCenter() {
        double phase = ((System.nanoTime() - START) % 2800000000L) / 2800000000.0;
        return 0.48 - 0.008 * Math.sin(phase * 2.0 * Math.PI);
    }

    public static int background(int original) {
        return (original & 0xffffff) == 0 ? 0xff080a10 : 0xff171923;
    }

    public static int barColor(int original) {
        return (original & 0xff000000) | 0xf05a71;
    }

    public static InputStream select(InputStream original, Object id) {
        if (ART == null || !"minecraft:textures/gui/title/mojangstudios.png".equals(String.valueOf(id)))
            return original;
        return new ByteArrayInputStream(ART);
    }

    private static byte[] readArtwork() {
        try (InputStream input = LoadingLogo.class.getResourceAsStream("loading-logo.png")) {
            if (input == null) return null;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            return bytes.toByteArray();
        } catch (IOException error) {
            return null;
        }
    }
}
