package space.drexclient.launcher.fragments;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

public final class LocalCosmetics {
    public enum Slot {
        SKIN("skin", "Skins", 64), CAPE("cape", "Capes", 32), BADGE("badge", "Badges", 32);
        final String key;
        final String title;
        final int height;
        Slot(String key, String title, int height) {
            this.key = key;
            this.title = title;
            this.height = height;
        }
    }

    private LocalCosmetics() {}

    public static File file(File gameDirectory, Slot slot) {
        return new File(gameDirectory, "config/drexclient/" + slot.key + ".png");
    }

    public static void remove(File gameDirectory, Slot slot) throws IOException {
        File target = file(gameDirectory, slot);
        new AtomicFile(target).delete();
        if (target.exists()) throw new IOException("Could not remove " + slot.key);
    }

    public static void save(Context context, File gameDirectory, Slot slot, Uri uri) throws IOException {
        if (slot == Slot.BADGE) throw new IOException("Drex Mark is built in");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("Unable to read PNG");
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (bytes.size() + count > 262144) throw new IOException("Choose a PNG up to 256 KB");
                bytes.write(buffer, 0, count);
            }
        }
        byte[] data = bytes.toByteArray();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
        if (!"image/png".equals(bounds.outMimeType) || bounds.outWidth != 64 || bounds.outHeight != slot.height) {
            throw new IOException("Choose a 64 × " + slot.height + " PNG");
        }
        android.graphics.Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
        if (bitmap == null) throw new IOException("The PNG could not be decoded");
        bitmap.recycle();

        File destination = file(gameDirectory, slot);
        AtomicFile output = new AtomicFile(destination);
        FileOutputStream stream = output.startWrite();
        try {
            stream.write(data);
            output.finishWrite(stream);
        } catch (IOException failure) {
            output.failWrite(stream);
            throw failure;
        }
    }

    public static boolean supported(String version) {
        return version != null && version.startsWith("fabric-loader-")
                && (version.endsWith("-1.21.1") || version.endsWith("-1.21.11"));
    }

    static android.graphics.Bitmap front(android.graphics.Bitmap texture, boolean skin) {
        if (texture.getWidth()!=64 || texture.getHeight()!=(skin ? 64 : 32)) return texture;
        if (!skin) return android.graphics.Bitmap.createBitmap(texture,1,1,10,16);
        android.graphics.Bitmap result = android.graphics.Bitmap.createBitmap(16,32,android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(result);
        int[][] pieces = {{8,8,8,8,4,0},{20,20,8,12,4,8},{44,20,4,12,0,8},{36,52,4,12,12,8},
                {4,20,4,12,4,20},{20,52,4,12,8,20},{40,8,8,8,4,0},{20,36,8,12,4,8},
                {44,36,4,12,0,8},{52,52,4,12,12,8},{4,36,4,12,4,20},{4,52,4,12,8,20}};
        for (int[] p : pieces) {
            canvas.drawBitmap(texture,new android.graphics.Rect(p[0],p[1],p[0]+p[2],p[1]+p[3]),
                    new android.graphics.Rect(p[4],p[5],p[4]+p[2],p[5]+p[3]),null);
        }
        return result;
    }

}
