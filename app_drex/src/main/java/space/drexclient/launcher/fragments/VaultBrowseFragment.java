package space.drexclient.launcher.fragments;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.browser.customtabs.CustomTabColorSchemeParams;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.fragment.app.Fragment;

import space.drexclient.launcher.Tools;
import space.drexclient.launcher.ui.Vault;

public final class VaultBrowseFragment extends Fragment {
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context context = requireContext();
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        LinearLayout page = Vault.column(context);
        Vault.padding(page, 16, 13, 16, 12);
        scroll.addView(page);
        page.addView(Vault.text(context, "Browse", 29, Vault.WHITE, true));

        LinearLayout catalog = Vault.column(context);
        Vault.padding(catalog, 10, 8, 10, 10);
        catalog.setBackground(Vault.surface(context, 0xea261623, 0x997d4459, 14));
        addPanel(page, catalog);
        catalog.addView(Vault.text(context, "Minecraft content", 17, Vault.WHITE, true));
        addCatalog(catalog, "Mods", VaultModsFragment.class);
        addCatalog(catalog, "Modpacks", VaultModpacksFragment.class);
        addCatalog(catalog, "Drex Assistant", DrexAssistantFragment.class);

        LinearLayout browser = Vault.column(context);
        Vault.padding(browser, 10, 8, 10, 10);
        browser.setBackground(Vault.surface(context, 0xea261623, 0x997d4459, 14));
        addPanel(page, browser);
        browser.addView(Vault.text(context, "Web browser", 17, Vault.WHITE, true));
        LinearLayout address = Vault.row(context);
        EditText field = new EditText(context);
        field.setSingleLine(true);
        field.setTextColor(Vault.WHITE);
        field.setHintTextColor(Vault.MUTED);
        field.setTextSize(13);
        field.setHint("Website address or search");
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        field.setImeOptions(EditorInfo.IME_ACTION_GO);
        address.addView(field, new LinearLayout.LayoutParams(0, -2, 1));
        address.addView(Vault.button(context, "Open", true, v -> open(field.getText().toString())));
        field.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_GO) return false;
            open(field.getText().toString());
            return true;
        });
        browser.addView(address);
        return scroll;
    }

    private void addPanel(LinearLayout page, View panel) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = Vault.dp(requireContext(), 9);
        page.addView(panel, size);
    }

    private void addCatalog(LinearLayout panel, String name, Class<? extends Fragment> fragment) {
        addPanel(panel, Vault.button(requireContext(), name, false,
                v -> Tools.swapFragment(requireActivity(), fragment, fragment.getName(), null)));
    }

    private void open(String input) {
        String text = input.trim();
        if (text.isEmpty()) return;
        Uri target;
        if (text.matches("(?i)https?://\\S+")) {
            target = Uri.parse(text).normalizeScheme();
        } else if (text.matches("(?i)[a-z0-9-]+(?:\\.[a-z0-9-]+)+(?:[/:?#]\\S*)?")) {
            target = Uri.parse("https://" + text);
        } else {
            target = Uri.parse("https://www.google.com/search").buildUpon().appendQueryParameter("q", text).build();
        }
        if (target.getHost() == null) return;
        try {
            new CustomTabsIntent.Builder().setShowTitle(true).setDefaultColorSchemeParams(
                    new CustomTabColorSchemeParams.Builder().setToolbarColor(Color.rgb(39, 18, 31)).build())
                    .build().launchUrl(requireContext(), target);
        } catch (ActivityNotFoundException unavailable) {
            Toast.makeText(requireContext(), "Install a browser to open web pages.", Toast.LENGTH_LONG).show();
        }
    }
}
