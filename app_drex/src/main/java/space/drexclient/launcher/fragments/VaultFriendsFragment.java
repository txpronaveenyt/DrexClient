package space.drexclient.launcher.fragments;

import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import java.util.Locale;

import space.drexclient.launcher.LauncherActivity;
import space.drexclient.launcher.R;
import space.drexclient.launcher.game.LauncherDiscord;
import space.drexclient.launcher.ui.Vault;

public final class VaultFriendsFragment extends Fragment {
    private LauncherDiscord discord;
    private LinearLayout actions;
    private LinearLayout list;
    private EditText search;
    private TextView status;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context context = requireContext();
        discord = ((LauncherActivity) requireActivity()).discord();
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        LinearLayout page = Vault.column(context);
        Vault.padding(page, 16, 13, 16, 12);
        scroll.addView(page);
        page.addView(Vault.text(context, "Friends", 29, Vault.WHITE, true));

        LinearLayout panel = Vault.column(context);
        Vault.padding(panel, 12, 8, 12, 10);
        panel.setBackground(Vault.surface(context, 0xea261623, 0x997d4459, 14));
        LinearLayout.LayoutParams panelSize = new LinearLayout.LayoutParams(-1, -2);
        panelSize.topMargin = Vault.dp(context, 8);
        page.addView(panel, panelSize);

        LinearLayout heading = Vault.row(context);
        heading.addView(Vault.image(context, R.drawable.ic_discord, android.widget.ImageView.ScaleType.FIT_CENTER),
                new LinearLayout.LayoutParams(Vault.dp(context, 23), Vault.dp(context, 23)));
        TextView discordTitle = Vault.text(context, "Discord", 18, Vault.WHITE, true);
        Vault.padding(discordTitle, 8, 0, 0, 0);
        heading.addView(discordTitle);
        panel.addView(heading);
        status = Vault.text(context, "", 13, Vault.MUTED, false);
        Vault.padding(status, 0, 5, 0, 7);
        panel.addView(status);
        actions = Vault.row(context);
        panel.addView(actions);

        search = new EditText(context);
        search.setSingleLine(true);
        search.setTextColor(Vault.WHITE);
        search.setHintTextColor(Vault.MUTED);
        search.setTextSize(13);
        search.setHint("Find a Discord friend");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { renderFriends(); }
            @Override public void afterTextChanged(Editable text) { }
        });
        page.addView(search);
        list = Vault.column(context);
        page.addView(list);
        discord.attach(this::render);
        return scroll;
    }

    private void render() {
        Context context = requireContext();
        actions.removeAllViews();
        search.setVisibility(discord.isReady() ? View.VISIBLE : View.GONE);
        String description;
        if (!discord.supported()) {
            description = "Discord requires Android 7 or newer.";
        } else if (discord.isReady()) {
            description = discord.account().isEmpty() ? "Connected" : "Connected as " + discord.account();
            addAction("Refresh", false, discord::refresh);
            addAction("Disconnect", false, () -> new AlertDialog.Builder(context)
                    .setTitle("Disconnect Discord?")
                    .setMessage("This removes the saved sign-in from the launcher and Minecraft.")
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("Disconnect", (dialog, choice) -> discord.disconnect()).show());
        } else if (discord.isBusy()) {
            if (discord.isAwaitingApproval()) {
                description = "Finish approving DrexClient in Discord, then return here.";
                addAction("Cancel", false, discord::cancel);
            } else {
                description = discord.isRestoring() ? "Restoring your Discord connection…" : "Connecting to Discord…";
            }
        } else if (discord.hasSavedAccount()) {
            description = "Your Discord sign-in is saved on this device.";
            addAction("Reconnect Discord", true, discord::reconnect);
            addAction("Change account", false, () -> {
                discord.disconnect();
                discord.authorize();
            });
        } else {
            description = "Connect once to see Discord friends here and use Discord in Minecraft.";
            addAction("Connect Discord", true, discord::authorize);
        }
        if (!discord.notice().isEmpty()) description += "\n" + discord.notice();
        status.setText(description);
        renderFriends();
    }

    private void addAction(String title, boolean primary, Runnable action) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-2, -2);
        if (actions.getChildCount() > 0) size.setMarginStart(Vault.dp(requireContext(), 6));
        actions.addView(Vault.button(requireContext(), title, primary, v -> action.run()), size);
    }

    private void renderFriends() {
        if (list == null) return;
        list.removeAllViews();
        if (!discord.isReady()) return;
        Context context = requireContext();
        String term = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        for (LauncherDiscord.Friend friend : discord.friends()) {
            if (!(friend.name + " " + friend.username).toLowerCase(Locale.ROOT).contains(term)) continue;
            LinearLayout card = Vault.column(context);
            Vault.padding(card, 11, 6, 11, 6);
            card.setBackground(Vault.surface(context, 0xeb251923, Vault.BORDER, 11));
            card.addView(Vault.text(context, friend.name, 14, Vault.WHITE, true));
            String detail = "@" + friend.username + "  ·  " + friend.status;
            if (!friend.activity.isEmpty()) detail += "  ·  " + friend.activity;
            card.addView(Vault.text(context, detail, 12, Vault.MUTED, false));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            size.topMargin = Vault.dp(context, 5);
            list.addView(card, size);
        }
        if (list.getChildCount() == 0) {
            TextView empty = Vault.text(context, term.isEmpty() ? "No Discord friends to show." : "No friends match this search.",
                    13, Vault.MUTED, false);
            Vault.padding(empty, 3, 8, 3, 8);
            list.addView(empty);
        }
    }

    @Override
    public void onDestroyView() {
        discord.detach();
        list = null;
        super.onDestroyView();
    }
}
