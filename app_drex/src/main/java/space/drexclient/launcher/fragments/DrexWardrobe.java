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
import space.drexclient.launcher.DiscordPresence;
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
        panel.setBackground(surface(0xff161c2a,0xff271b2d));
        boolean skin="skin".equals(type);
        TextView title=label("Drex Wardrobe",24);panel.addView(title);
        Switch presence = new Switch(requireContext());
        presence.setShowText(false);
        presence.setSwitchMinWidth(dp(56));
        presence.setSwitchPadding(dp(12));
        presence.setTrackTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}}, new int[]{0xffbf254e, 0xff56535e}));
        presence.setText(DiscordPresence.enabled(requireContext()) ? "Discord Rich Presence · Enabled" : "Discord Rich Presence · Disabled");
        presence.setTextColor(android.graphics.Color.WHITE);
        presence.setPadding(dp(12), dp(6), dp(12), dp(6));
        presence.setBackground(surface(0xdc33283d,0xd7243445));
        presence.setEnabled(android.os.Build.VERSION.SDK_INT >= 24);
        presence.setChecked(DiscordPresence.enabled(requireContext()));
        panel.addView(presence, -1, dp(48));
        presence.setOnCheckedChangeListener((v, enabled) -> {
            presence.setText(enabled ? "Discord Rich Presence · Enabled" : "Discord Rich Presence · Disabled");
            if (!DiscordPresence.setEnabled(requireActivity(), enabled)) {
                v.setChecked(DiscordPresence.enabled(requireContext()));
                Toast.makeText(requireContext(), "Could not save Discord setting", Toast.LENGTH_SHORT).show();
            }
        });
        if(folder==null){panel.addView(label("Choose a game profile first",14));return;}
        LinearLayout tabs=new LinearLayout(requireContext());panel.addView(tabs);
        for(String item:new String[]{"skin","cape","badge"}){
            Button tab=button(item.equals("skin")?"Skins":item.equals("cape")?"Capes":"Badges",item.equals(type));
            tabs.addView(tab,new LinearLayout.LayoutParams(0,dp(44),1));
            tab.setOnClickListener(v->{type=item;draw();});
        }
        File file=new File(folder,type+".png");
        LinearLayout gallery=new LinearLayout(requireContext());gallery.setGravity(android.view.Gravity.CENTER_VERTICAL);
        gallery.setPadding(dp(12),dp(10),dp(12),dp(10));gallery.setBackground(surface(0xdc33283d,0xd7243445));panel.addView(gallery);
        android.graphics.Bitmap texture=BitmapFactory.decodeFile(file.getPath());
        FrameLayout frame=new FrameLayout(requireContext());frame.setBackground(surface(0xd842364d,0xc51b2638));gallery.addView(frame,new LinearLayout.LayoutParams(0,dp(140),.85f));
        if(texture!=null){
            ImageView preview=new ImageView(requireContext());android.graphics.drawable.BitmapDrawable image=new android.graphics.drawable.BitmapDrawable(getResources(),front(texture,skin));
            image.setFilterBitmap(false);preview.setImageDrawable(image);preview.setContentDescription(type+" preview");
            frame.addView(preview,new FrameLayout.LayoutParams(dp(80),dp(124),android.view.Gravity.CENTER));
        }else{
            TextView empty=label(skin?"No skin equipped":"No cape equipped",14);empty.setGravity(android.view.Gravity.CENTER);frame.addView(empty,-1,-1);
        }
        LinearLayout actions=new LinearLayout(requireContext());actions.setOrientation(1);actions.setPadding(dp(14),0,0,0);
        gallery.addView(actions,new LinearLayout.LayoutParams(0,-2,1.2f));
        actions.addView(label(skin?"Player skin":type.equals("badge")?"Player badge":"Back cape",20));actions.addView(label(skin?"64 × 64 PNG":type.equals("badge")?"32 × 32 PNG":"64 × 32 PNG",13));
        Button pick=button((texture==null?"Import ":"Replace ")+type,true);actions.addView(pick);pick.setOnClickListener(v->picker.launch("image/png"));
        if(file.exists()){Button remove=button("Unequip",false);actions.addView(remove);remove.setOnClickListener(v->{new AtomicFile(file).delete();draw();});}
        Button link=button("Open Discord wardrobe",false);panel.addView(link);
        link.setOnClickListener(v->requireContext().startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,Uri.parse("https://panel.drexclient.fun/link"))));
        panel.addView(label("Fabric 1.21.1 / 1.21.11 · Install once, then link from Cosmetics",13));
        Instance selected=Instances.loadSelectedInstance();
        if(selected!=null&&!selected.sharedData&&selected.versionId!=null&&selected.versionId.startsWith("fabric-loader-")&&(selected.versionId.endsWith("-1.21.1")||selected.versionId.endsWith("-1.21.11"))){
            Button install=button("Install cosmetics in this profile",false);panel.addView(install);install.setOnClickListener(v->installCompanion(selected));
        }
    }

    private android.graphics.drawable.GradientDrawable surface(int a,int b){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,new int[]{a,b});
        d.setCornerRadius(dp(14));d.setStroke(dp(1),0x665e6378);return d;
    }
    private TextView label(String value,int size){
        TextView t=new TextView(requireContext());t.setText(value);t.setTextColor(size>15?0xffffffff:0xffcfc7d2);t.setTextSize(size);t.setPadding(dp(3),dp(3),0,dp(5));return t;
    }
    private Button button(String value,boolean active){
        Button b=new Button(requireContext());b.setText(value);b.setAllCaps(false);b.setTextColor(-1);b.setBackgroundTintList(null);
        b.setBackground(active?surface(0xff943456,0xff682a52):surface(0xe433394d,0xcf252a3a));return b;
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
        try (InputStream in = requireContext().getAssets().open(instance.versionId.endsWith("-1.21.11")?"drex/drex-cosmetics-modern.jar":"drex/drex-cosmetics-0.2.0.jar")) {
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
            if (!"image/png".equals(bounds.outMimeType) || bounds.outWidth!=(type.equals("badge")?32:64) || bounds.outHeight!=height ||
                    BitmapFactory.decodeByteArray(data,0,data.length)==null)
                throw new IOException("Choose a "+(type.equals("badge")?32:64)+" × "+height+" PNG");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot create cosmetics folder");
            AtomicFile file = new AtomicFile(new File(folder,type+".png"));
            FileOutputStream out = file.startWrite();
            try { out.write(data); file.finishWrite(out); }
            catch(IOException e) { file.failWrite(out); throw e; }
            draw();
        } catch (Exception e) { Toast.makeText(requireContext(),e.getMessage(),Toast.LENGTH_LONG).show(); }
    }
}
