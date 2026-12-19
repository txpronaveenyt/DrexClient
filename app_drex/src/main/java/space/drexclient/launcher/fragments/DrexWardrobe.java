package space.drexclient.launcher.fragments;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import java.io.File;
import java.io.IOException;
import space.drexclient.launcher.R;
import space.drexclient.launcher.fragments.LocalCosmetics.Slot;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.instances.Instances;
import space.drexclient.launcher.ui.Vault;

public class DrexWardrobe extends Fragment {
    private final ActivityResultLauncher<String> picker = registerForActivityResult(
            new ActivityResultContracts.GetContent(), this::importTexture);
    private Slot slot = Slot.SKIN;
    private Slot pendingSlot;
    private File pendingDirectory;
    private Instance instance;
    private LinearLayout content;

    @Override public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
        if (state != null) {
            slot = Slot.values()[state.getInt("slot")];
            String path = state.getString("importDirectory");
            if (path != null) {
                pendingDirectory = new File(path);
                pendingSlot = Slot.values()[state.getInt("importSlot")];
            }
        }
        instance = Instances.loadSelectedInstance();
        ScrollView scroll = new ScrollView(requireContext());
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Vault.BACKGROUND);
        content = Vault.column(requireContext());
        Vault.padding(content, 16, 11, 16, 14);
        scroll.addView(content);
        draw();
        return scroll;
    }

    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("slot", slot.ordinal());
        if (pendingDirectory != null && pendingSlot != null) {
            state.putString("importDirectory", pendingDirectory.getPath());
            state.putInt("importSlot", pendingSlot.ordinal());
        }
    }

    @Override public void onDestroyView() {
        content = null;
        super.onDestroyView();
    }

    private void draw() {
        if (content == null) return;
        Context c = requireContext();
        content.removeAllViews();
        LinearLayout heading = Vault.row(c);
        heading.addView(Vault.text(c, "Wardrobe", 27, Vault.WHITE, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        TextView local = Vault.text(c, "LOCAL COSMETICS", 10, Vault.RED, true);
        local.setLetterSpacing(.09f);
        heading.addView(local);
        content.addView(heading);

        LinearLayout tabs = Vault.row(c);
        Vault.padding(tabs, 0, 8, 0, 9);
        for (Slot item : Slot.values()) {
            Button tab = Vault.button(c, item.title, item == slot, v -> { slot = item; draw(); });
            tab.setSelected(item == slot);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(38), 1);
            if (item != Slot.BADGE) params.setMarginEnd(dp(6));
            tabs.addView(tab, params);
        }
        content.addView(tabs);

        boolean badge = slot == Slot.BADGE;
        boolean skin = slot == Slot.SKIN;
        File directory = instance == null ? null : instance.getGameDirectory();
        File texture = directory == null ? null : LocalCosmetics.file(directory, slot);
        Bitmap bitmap = badge || texture == null ? null : BitmapFactory.decodeFile(texture.getPath());
        boolean custom = bitmap != null;
        boolean wide = getResources().getConfiguration().screenWidthDp >= 510;
        LinearLayout cards = wide ? Vault.row(c) : Vault.column(c);
        if (wide) cards.setGravity(Gravity.TOP);
        content.addView(cards);
        LinearLayout stage = Vault.column(c);
        stage.setGravity(Gravity.CENTER);
        Vault.padding(stage, 13, 12, 13, 12);
        GradientDrawable backdrop = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff50202c, 0xff24131c, 0xff15121b});
        backdrop.setCornerRadius(dp(15));
        backdrop.setStroke(dp(1), Vault.BORDER);
        stage.setBackground(backdrop);
        addCard(cards, stage, wide, 1, 132);

        ImageView preview = new ImageView(c);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setContentDescription(badge ? "Drex Mark preview" : slot.key + " preview");
        if (badge) preview.setImageResource(R.drawable.drex_mark);
        else if (custom) {
            BitmapDrawable pixelArt = new BitmapDrawable(getResources(), LocalCosmetics.front(bitmap, skin));
            pixelArt.setFilterBitmap(false);
            preview.setImageDrawable(pixelArt);
        } else {
            preview.setImageResource(skin ? R.drawable.drex_profile : R.drawable.ic_px_image);
            preview.setColorFilter(0xffe796a8);
        }
        stage.addView(preview, new LinearLayout.LayoutParams(dp(75), dp(89)));
        stage.addView(Vault.text(c, badge ? "Drex Mark" : custom ? "Custom " + slot.key :
                skin ? "Game skin" : "Game cape", 12, Vault.WHITE, true));

        LinearLayout details = Vault.column(c);
        details.setBackground(Vault.surface(c, Vault.SURFACE, Vault.BORDER, 15));
        Vault.padding(details, 13, 11, 13, 11);
        addCard(cards, details, wide, 1.35f, -2);
        details.addView(Vault.text(c, badge ? "Always active" : skin ? "Player appearance" : "Back cosmetic",
                19, Vault.WHITE, true));
        TextView description = Vault.text(c, badge ? "The built-in badge is available without Discord linking." :
                custom ? "Custom PNG saved to this game profile." : "Import a PNG to override the game’s appearance on this device.",
                12, Vault.MUTED, false);
        Vault.padding(description, 0, 3, 0, 8);
        details.addView(description);
        if (badge) {
            details.addView(Vault.text(c, "DrexClient badge  •  Enabled", 13, Vault.RED, true));
            return;
        }
        details.addView(Vault.text(c, "64 × " + slot.height + " PNG  ·  256 KB max", 11, Vault.MUTED, false));
        LinearLayout actions = Vault.row(c);
        Vault.padding(actions, 0, 6, 0, 0);
        details.addView(actions);
        Button choose = Vault.button(c, custom ? "Replace PNG" : "Import PNG", true, v -> {
            pendingDirectory = directory;
            pendingSlot = slot;
            picker.launch("image/png");
        });
        choose.setEnabled(directory != null);
        actions.addView(choose);
        if (custom) {
            Slot selected = slot;
            Button remove = Vault.button(c, "Use game default", false, v -> {
                try {
                    LocalCosmetics.remove(directory, selected);
                    draw();
                } catch (IOException e) {
                    Toast.makeText(c, e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.setMarginStart(dp(6));
            actions.addView(remove, params);
        }
        if (directory == null || !LocalCosmetics.supported(instance.versionId)) {
            TextView availability = Vault.text(c, directory == null ? "Select a profile to import cosmetics." :
                    "Applied in-game on Fabric 1.21.1 and 1.21.11.", 11, Vault.MUTED, false);
            Vault.padding(availability, 0, 5, 0, 0);
            details.addView(availability);
        }
    }

    private void addCard(LinearLayout board, View card, boolean wide, float weight, int height) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                wide ? 0 : -1, height < 0 ? height : dp(height), wide ? weight : 0);
        if (board.getChildCount() > 0) {
            if (wide) params.setMarginStart(dp(8));
            else params.topMargin = dp(8);
        }
        board.addView(card, params);
    }

    private void importTexture(Uri uri) {
        File folder = pendingDirectory;
        Slot selected = pendingSlot;
        pendingDirectory = null;
        pendingSlot = null;
        if (uri == null || folder == null || selected == null || getContext() == null) return;
        try {
            LocalCosmetics.save(requireContext(), folder, selected, uri);
            draw();
        } catch (IOException | SecurityException e) {
            Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private int dp(int value) { return Vault.dp(requireContext(), value); }
}
