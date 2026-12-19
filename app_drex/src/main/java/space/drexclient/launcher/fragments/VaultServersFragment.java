package space.drexclient.launcher.fragments;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;

import space.drexclient.launcher.LauncherActivity;
import space.drexclient.launcher.R;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.instances.Instances;
import space.drexclient.launcher.instances.ServerAddress;
import space.drexclient.launcher.instances.ServerListPing;
import space.drexclient.launcher.instances.MinecraftSrv;
import space.drexclient.launcher.instances.PartnerDirectory;
import space.drexclient.launcher.modding.VaultModCatalog;
import space.drexclient.launcher.ui.Vault;
import space.drexclient.launcher.ui.ServerMotd;

public final class VaultServersFragment extends Fragment {
    private static final long REFRESH_MS = 45000;
    private final List<Server> servers = new ArrayList<>();
    private final List<Server> partners = new ArrayList<>();
    private final Map<String, Status> statuses = new HashMap<>();
    private final Map<String, Row> rows = new LinkedHashMap<>();
    private final Map<String, Runnable> pending = new HashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable periodicRefresh = this::refreshStatuses;
    private LinearLayout list;
    private SharedPreferences preferences;
    private ThreadPoolExecutor statusWorkers;
    private ExecutorService directoryWorker;
    private boolean loadingPartners, loadedPartners, partnerError;
    private boolean visible;
    private int viewGeneration;

    private static final class Status {
        final ServerListPing.Status value;
        final Bitmap icon;

        Status(ServerListPing.Status value, Bitmap icon) {
            this.value = value;
            this.icon = icon;
        }
    }

    private static final class Row {
        final ImageView icon;
        final TextView motd, players, ping;

        Row(ImageView icon, TextView motd, TextView players, TextView ping) {
            this.icon = icon;
            this.motd = motd;
            this.players = players;
            this.ping = ping;
        }
    }

    private static final class Server {
        final String name;
        final String address;

        Server(String name, String address) {
            this.name = name;
            this.address = address;
        }
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context context = requireContext();
        preferences = context.getSharedPreferences("drex-servers", Context.MODE_PRIVATE);
        load();
        viewGeneration++;
        statusWorkers = (ThreadPoolExecutor) Executors.newFixedThreadPool(4);
        directoryWorker = Executors.newSingleThreadExecutor();
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        LinearLayout page = Vault.column(context);
        Vault.padding(page, 16, 13, 16, 12);
        scroll.addView(page);
        LinearLayout header = Vault.row(context);
        header.addView(Vault.text(context, "Servers", 29, Vault.WHITE, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(Vault.button(context, "Refresh", false, v -> {
            loadPartners();
            refreshStatuses();
        }));
        LinearLayout.LayoutParams addButton = new LinearLayout.LayoutParams(-2, -2);
        addButton.setMarginStart(Vault.dp(context, 6));
        header.addView(Vault.button(context, "+ Add server", true, v -> addServer()), addButton);
        page.addView(header);
        list = Vault.column(context);
        page.addView(list);
        render();
        return scroll;
    }

    private void load() {
        servers.clear();
        try {
            JSONArray saved = new JSONArray(preferences.getString("favorites", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject server = saved.optJSONObject(i);
                if (server != null) servers.add(new Server(server.optString("name"), server.optString("address")));
            }
        } catch (JSONException ignored) { }
    }

    private void save() {
        JSONArray output = new JSONArray();
        for (Server server : servers) {
            JSONObject row = new JSONObject();
            try {
                row.put("name", server.name);
                row.put("address", server.address);
                output.put(row);
            } catch (JSONException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
        preferences.edit().putString("favorites", output.toString()).apply();
        render();
        refreshStatuses();
    }

    private void render() {
        Context context = requireContext();
        list.removeAllViews();
        rows.clear();

        Set<String> partneredAddresses = new HashSet<>();
        for (Server partner : partners) partneredAddresses.add(partner.address);
        for (Server server : servers) {
            if (!partneredAddresses.contains(server.address)) addRow(context, server, false);
        }

        TextView heading = Vault.text(context, "Partnered Servers", 17, Vault.WHITE, true);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        Vault.padding(heading, 2, rows.isEmpty() ? 14 : 18, 0, 0);
        list.addView(heading);
        if (partnerError) {
            addPartnerMessage(context, "Partner directory unavailable. Tap Refresh to try again.");
        } else if (partners.isEmpty()) {
            addPartnerMessage(context, loadingPartners || !loadedPartners
                    ? "Loading partnered servers…"
                    : "No partner servers are currently published.");
        }
        for (Server partner : partners) addRow(context, partner, true);

        Button apply = Vault.button(context, "Add your server", false, v -> openDiscord());
        apply.setContentDescription("Add your server to Partnered Servers on Discord");
        LinearLayout.LayoutParams actionSize = new LinearLayout.LayoutParams(-2, -2);
        actionSize.topMargin = Vault.dp(context, 8);
        list.addView(apply, actionSize);

        discardHiddenQueries();
    }

    private void addPartnerMessage(Context context, String message) {
        TextView label = Vault.text(context, message, 13, Vault.MUTED, false);
        Vault.padding(label, 2, 7, 0, 0);
        list.addView(label);
    }

    private void addRow(Context context, Server server, boolean partner) {
        LinearLayout row = Vault.row(context);
        Vault.padding(row, 9, 7, 8, 7);
        row.setBackground(Vault.surface(context, 0xea261623, 0x997d4459, 12));
        ImageView icon = Vault.image(context, R.drawable.ic_vault_servers, ImageView.ScaleType.FIT_CENTER);
        icon.setBackground(Vault.surface(context, Vault.SURFACE, Vault.BORDER, 8));
        icon.setClipToOutline(true);
        int iconSize = Vault.dp(context, 42);
        row.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));
        LinearLayout info = Vault.column(context);
        Vault.padding(info, 9, 0, 7, 0);
        info.addView(Vault.line(context, server.name, 15, Vault.WHITE, true));
        TextView motd = Vault.text(context, "", 12, Vault.MUTED, false);
        motd.setMaxLines(2);
        motd.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(motd);
        info.addView(Vault.line(context, server.address, 10, Vault.MUTED, false));
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout metrics = Vault.column(context);
        Vault.padding(metrics, 0, 0, 8, 0);
        TextView players = Vault.line(context, "", 12, Vault.WHITE, true);
        TextView ping = Vault.line(context, "", 11, Vault.MUTED, true);
        metrics.addView(players);
        metrics.addView(ping);
        row.addView(metrics);
        row.addView(Vault.button(context, "Join", true, v -> join(server)));
        LinearLayout.LayoutParams options = new LinearLayout.LayoutParams(-2, -2);
        options.setMarginStart(Vault.dp(context, 6));
        View more = Vault.button(context, "⋯", false, v -> options(server, partner));
        more.setContentDescription("Options for " + server.name);
        row.addView(more, options);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = Vault.dp(context, 8);
        list.addView(row, size);
        Row binding = new Row(icon, motd, players, ping);
        rows.put(server.address, binding);
        updateRow(binding, statuses.get(server.address));
    }

    private void updateRow(Row row, Status result) {
        ServerListPing.Status value = result == null ? null : result.value;
        Bitmap bitmap = result == null ? null : result.icon;
        if (bitmap == null) {
            Vault.padding(row.icon, 9, 9, 9, 9);
            row.icon.setImageResource(R.drawable.ic_vault_servers);
        } else {
            row.icon.setPadding(0, 0, 0, 0);
            row.icon.setImageBitmap(bitmap);
        }
        CharSequence motd = value == null ? "" : ServerMotd.format(value.description);
        row.motd.setText(motd);
        row.motd.setVisibility(motd.length() == 0 ? View.GONE : View.VISIBLE);
        row.players.setText(value == null || value.players < 0 ? "—"
                : value.capacity < 0 ? value.players + " online" : value.players + " / " + value.capacity);
        row.players.setContentDescription(value == null || value.players < 0 ? "Player count unavailable"
                : value.players + " players online");
        if (value == null) {
            row.ping.setText(result == null ? "Pinging…" : "Unreachable");
            row.ping.setTextColor(result == null ? Vault.MUTED : Vault.RED);
        } else {
            row.ping.setText(value.ping < 0 ? "Ping unavailable" : value.ping + " ms");
            row.ping.setTextColor(value.ping < 0 ? Vault.MUTED
                    : value.ping <= 120 ? 0xff82d7a3 : value.ping <= 250 ? 0xffffc077 : Vault.RED);
        }
    }

    private void discardHiddenQueries() {
        Iterator<Map.Entry<String, Runnable>> iterator = pending.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Runnable> task = iterator.next();
            if (!rows.containsKey(task.getKey()) && statusWorkers.remove(task.getValue())) iterator.remove();
        }
        statuses.keySet().retainAll(rows.keySet());
    }

    private void refreshStatuses() {
        main.removeCallbacks(periodicRefresh);
        if (!visible || statusWorkers == null) return;
        for (String address : rows.keySet()) queueStatus(address);
        main.postDelayed(periodicRefresh, REFRESH_MS);
    }

    private void queueStatus(String address) {
        if (pending.containsKey(address)) return;
        int generation = viewGeneration;
        Runnable task = () -> {
            Status result = query(address);
            main.post(() -> {
                if (generation != viewGeneration) return;
                pending.remove(address);
                Row row = rows.get(address);
                if (row == null) return;
                statuses.put(address, result);
                updateRow(row, result);
            });
        };
        pending.put(address, task);
        statusWorkers.execute(task);
    }

    private static Status query(String text) {
        try {
            ServerAddress address = MinecraftSrv.resolve(ServerAddress.parse(text));
            int port = address.port < 0 ? ServerListPing.DEFAULT_PORT : address.port;
            ServerListPing.Status value = ServerListPing.query(address.host, port);
            return new Status(value, decodeIcon(value.icon));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException unavailable) {
            // The row remains usable for copy and join if status requests are disabled.
        }
        return new Status(null, null);
    }

    private static Bitmap decodeIcon(String icon) {
        String scheme = "data:image/png;base64,";
        if (!icon.startsWith(scheme) || icon.length() > 90000) return null;
        try {
            byte[] bytes = Base64.decode(icon.substring(scheme.length()), Base64.DEFAULT);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (options.outWidth != 64 || options.outHeight != 64 || !"image/png".equals(options.outMimeType)) return null;
            options.inJustDecodeBounds = false;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private void loadPartners() {
        if (loadingPartners || directoryWorker == null) return;
        loadingPartners = true;
        partnerError = false;
        if (partners.isEmpty()) render();
        int generation = viewGeneration;
        directoryWorker.execute(() -> {
            List<Server> result = new ArrayList<>();
            Set<String> addresses = new HashSet<>();
            boolean success;
            try {
                JSONArray input = PartnerDirectory.fetch();
                for (int i = 0; i < input.length(); i++) {
                    JSONObject item = input.optJSONObject(i);
                    if (item == null) continue;
                    String name = item.optString("name").trim();
                    if (name.isEmpty() || name.length() > 60) continue;
                    try {
                        String address = ServerAddress.parse(item.optString("address")).toString();
                        if (addresses.add(address)) result.add(new Server(name, address));
                    } catch (IllegalArgumentException invalid) {
                        // Skip malformed entries so they cannot hide other servers.
                    }
                }
                success = true;
            } catch (IOException | RuntimeException unavailable) {
                success = false;
            }
            final boolean loaded = success;
            main.post(() -> {
                if (generation != viewGeneration) return;
                loadingPartners = false;
                partnerError = !loaded;
                if (loaded) {
                    partners.clear();
                    partners.addAll(result);
                    loadedPartners = true;
                }
                render();
                if (visible) {
                    for (String address : rows.keySet()) {
                        if (!statuses.containsKey(address)) queueStatus(address);
                    }
                }
            });
        });
    }

    private void openDiscord() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.drex_discord_url))));
        } catch (ActivityNotFoundException unavailable) {
            Toast.makeText(requireContext(), "No browser is available to open the Discord invite.", Toast.LENGTH_LONG).show();
        }
    }

    private void join(Server server) {
        Instance profile = Instances.loadSelectedInstance();
        if (profile != null && profile.versionId != null) {
            String version = VaultModCatalog.profile(profile).version;
            if (!ServerAddress.supportsDirectJoin(version)) {
                copy(server);
                Toast.makeText(requireContext(), "Address copied. Join from Minecraft Multiplayer.", Toast.LENGTH_LONG).show();
                return;
            }
        }
        ((LauncherActivity) requireActivity()).joinServer(server.address);
    }

    private void copy(Server server) {
        ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("Minecraft server", server.address));
    }

    private Server findSaved(String address) {
        for (Server server : servers) if (server.address.equals(address)) return server;
        return null;
    }

    private void options(Server server, boolean partner) {
        Server saved = partner ? findSaved(server.address) : server;
        String saveAction = saved == null ? "Save to My Servers"
                : partner ? "Remove saved copy" : "Remove from list";
        new AlertDialog.Builder(requireContext()).setTitle(server.name)
                .setItems(new String[]{"Copy address", saveAction}, (dialog, option) -> {
                    if (option == 0) copy(server);
                    else {
                        if (saved == null) servers.add(server);
                        else servers.remove(saved);
                        save();
                    }
                }).show();
    }

    private void addServer() {
        Context context = requireContext();
        LinearLayout form = Vault.column(context);
        Vault.padding(form, 20, 4, 20, 4);
        EditText name = new EditText(context);
        name.setSingleLine();
        name.setHint("Server name");
        form.addView(name);
        EditText address = new EditText(context);
        address.setSingleLine();
        address.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint("play.example.net or host:port");
        form.addView(address);
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle("Add server").setView(form)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton("Save", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String parsed;
            try {
                parsed = ServerAddress.parse(address.getText().toString()).toString();
            } catch (IllegalArgumentException invalid) {
                address.setError("Enter a valid address and optional port");
                return;
            }
            if (findSaved(parsed) != null) {
                address.setError("This server is already saved");
                return;
            }
            String title = name.getText().toString().trim();
            servers.add(new Server(title.isEmpty() ? parsed : title, parsed));
            save();
            dialog.dismiss();
        }));
        dialog.show();
    }

    @Override
    public void onStart() {
        super.onStart();
        visible = true;
        loadPartners();
        refreshStatuses();
    }

    @Override
    public void onStop() {
        visible = false;
        main.removeCallbacks(periodicRefresh);
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        viewGeneration++;
        main.removeCallbacks(periodicRefresh);
        statusWorkers.shutdownNow();
        directoryWorker.shutdownNow();
        statusWorkers = null;
        directoryWorker = null;
        loadingPartners = false;
        pending.clear();
        rows.clear();
        list = null;
        super.onDestroyView();
    }
}
