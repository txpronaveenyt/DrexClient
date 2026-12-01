package space.drexclient.launcher.utils.jre;

import android.content.res.AssetManager;
import android.graphics.*;
import java.io.*;

final class AndroidWidgetArt implements WidgetTheme.Artwork {
    private final AssetManager assets;

    AndroidWidgetArt(AssetManager assets) { this.assets = assets; }

    public InputStream badge() throws IOException { return assets.open("drex/badge.png"); }

    public InputStream sprites(boolean modern) throws IOException { return assets.open(modern ? "drex/widget-sprites.zip" : "drex/widget-legacy.zip"); }

    public void patchAtlas(InputStream original, OutputStream out) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inMutable = true;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap atlas = BitmapFactory.decodeStream(original, null, options);
        if (atlas == null) throw new IOException("Could not decode Minecraft widget atlas");
        try (InputStream in = assets.open("drex/widget-strip.png")) {
            Bitmap strip = BitmapFactory.decodeStream(in);
            if (strip == null) throw new IOException("Missing Drex widget artwork");
            try {
                Paint paint = new Paint();
                paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC));
                new Canvas(atlas).drawBitmap(strip, null,
                        new Rect(0, 46 * atlas.getHeight() / 256, 200 * atlas.getWidth() / 256,
                                106 * atlas.getHeight() / 256), paint);
                if (!atlas.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new IOException("PNG write failed");
            } finally { strip.recycle(); }
        } finally { atlas.recycle(); }
    }
}
