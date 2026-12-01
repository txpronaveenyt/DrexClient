package space.drexclient.launcher.fragments;

import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.util.AtomicFile;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import space.drexclient.launcher.R;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.instances.Instances;
import java.io.*;

public class DrexWardrobe extends Fragment {
    private String type = "skin";
    private LinearLayout panel;
    private File folder;
    private final ActivityResultLauncher<String> picker =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::importTexture);

    public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
        ScrollView scroll = new ScrollView(requireContext());
        panel = new LinearLayout(requireContext());
        panel.setOrientation(LinearLayout.VERTICAL);
        int padding = (int)(16*getResources().getDisplayMetrics().density);
        panel.setPadding(padding,padding,padding,padding);
        scroll.addView(panel);
        Instance instance = Instances.loadSelectedInstance();
        if (state != null) type = state.getString("type","skin");
        if (instance != null) folder = new File(instance.getGameDirectory(),"config/drexclient");
        draw();
        return scroll;
    }

    public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("type",type);
    }

    private void draw() {
        panel.removeAllViews();
        TextView heading = new TextView(requireContext());
        heading.setTextSize(25);
        heading.setTextColor(0xffffffff);
        heading.setText("Wardrobe");
        panel.addView(heading);
        TextView info = new TextView(requireContext());
        info.setText(folder == null ? "Choose a game profile first." :
                "Profile cosmetics · Fabric 1.21.1 with DrexClient Cosmetics · Restart Minecraft to apply");
        panel.addView(info);
        if (folder == null) return;
        Instance selected = Instances.loadSelectedInstance();
        if (selected != null && !selected.sharedData && selected.versionId != null
                && selected.versionId.startsWith("fabric-loader-") && selected.versionId.endsWith("-1.21.1")) {
            Button install = new Button(requireContext());
            install.setText("Install DrexClient Cosmetics in this profile");
            panel.addView(install);
            install.setOnClickListener(v -> installCompanion(selected));
        }
        LinearLayout studio = new LinearLayout(requireContext());
        studio.setPadding(0,dp(10),0,0);
        panel.addView(studio);
        FrameLayout stage = new FrameLayout(requireContext());
        studio.addView(stage,new LinearLayout.LayoutParams(0,dp(145),1));
        ImageView scene = new ImageView(requireContext());
        scene.setImageResource(R.drawable.drex_island);
        scene.setScaleType(ImageView.ScaleType.CENTER_CROP);
        scene.setAlpha(.48f);
        stage.addView(scene,-1,-1);
        boolean skin = type.equals("skin");
        File file = new File(folder,type+".png");
        ImageView preview = new ImageView(requireContext());
        android.graphics.Bitmap texture = BitmapFactory.decodeFile(file.getPath());
        if (texture != null) {
            android.graphics.drawable.BitmapDrawable image = new android.graphics.drawable.BitmapDrawable(
                    getResources(), front(texture,skin));
            image.setFilterBitmap(false);
            preview.setImageDrawable(image);
        } else preview.setImageResource(skin ? R.drawable.drex_wardrobe : R.drawable.ic_px_image);
        preview.setContentDescription(skin ? "Skin preview" : "Cape preview");
        stage.addView(preview,new FrameLayout.LayoutParams(dp(texture == null ? 48 : 92),dp(texture == null ? 48 : 128),android.view.Gravity.CENTER));
        LinearLayout controls = new LinearLayout(requireContext());
        controls.setPadding(dp(12),0,0,0);
        controls.setOrientation(LinearLayout.VERTICAL);
        studio.addView(controls,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout tabs = new LinearLayout(requireContext());
        controls.addView(tabs);
        for (String choice : new String[]{"skin","cape"}) {
            Button tab = new Button(requireContext());
            tab.setText(choice.equals("skin") ? "Player skin" : "Cape");
            tab.setAllCaps(false);
            tab.setSelected(choice.equals(type));
            tab.setBackgroundResource(tab.isSelected() ? R.drawable.drex_action : R.drawable.drex_panel);
            tabs.addView(tab,new LinearLayout.LayoutParams(0,dp(48),1));
            tab.setOnClickListener(v -> { type = choice; draw(); });
        }
        TextView spec = new TextView(requireContext());
        spec.setPadding(dp(4),dp(6),0,dp(4));
        spec.setText(skin ? "64 × 64 PNG" : "64 × 32 PNG");
        controls.addView(spec);
        Button importButton = new Button(requireContext());
        importButton.setAllCaps(false);
        importButton.setText((file.isFile() ? "Replace " : "Import ")+type);
        importButton.setBackgroundResource(R.drawable.drex_panel);
        controls.addView(importButton);
        importButton.setOnClickListener(v -> picker.launch("image/png"));
        if (file.isFile()) {
            Button clear = new Button(requireContext());
            clear.setText("Remove "+type);
            clear.setAllCaps(false);
            controls.addView(clear);
            clear.setOnClickListener(v -> { new AtomicFile(file).delete(); draw(); });
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static android.graphics.Bitmap front(android.graphics.Bitmap texture, boolean skin) {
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

    private void installCompanion(Instance instance) {
        File mods = new File(instance.getGameDirectory(), "mods");
        AtomicFile jar = new AtomicFile(new File(mods,"drex-cosmetics-0.2.0.jar"));
        try (InputStream in = requireContext().getAssets().open("drex/drex-cosmetics-0.2.0.jar")) {
            if (!mods.isDirectory() && !mods.mkdirs()) throw new IOException("Cannot create mods folder");
            FileOutputStream out = jar.startWrite();
            try {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer,0,count);
                jar.finishWrite(out);
            } catch (IOException ex) {
                jar.failWrite(out);
                throw ex;
            }
            Toast.makeText(requireContext(),"Installed in this profile",Toast.LENGTH_SHORT).show();
        } catch (IOException ex) {
            Toast.makeText(requireContext(),ex.getMessage(),Toast.LENGTH_LONG).show();
        }
    }

    private void importTexture(Uri uri) {
        if (uri == null || folder == null) return;
        try (InputStream input = requireContext().getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("Unable to read PNG");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n=input.read(buf))!=-1) {
                if(bytes.size()+n>262144) throw new IOException("PNG must be below 256 KB");
                bytes.write(buf,0,n);
            }
            byte[] data=bytes.toByteArray();
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data,0,data.length,bounds);
            int height = type.equals("skin") ? 64 : 32;
            if (!"image/png".equals(bounds.outMimeType) || bounds.outWidth!=64 || bounds.outHeight!=height ||
                    BitmapFactory.decodeByteArray(data,0,data.length)==null)
                throw new IOException("Choose a 64 × "+height+" PNG");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot create cosmetics folder");
            AtomicFile file = new AtomicFile(new File(folder,type+".png"));
            FileOutputStream out = file.startWrite();
            try { out.write(data); file.finishWrite(out); }
            catch(IOException e) { file.failWrite(out); throw e; }
            draw();
        } catch (Exception e) { Toast.makeText(requireContext(),e.getMessage(),Toast.LENGTH_LONG).show(); }
    }
}
