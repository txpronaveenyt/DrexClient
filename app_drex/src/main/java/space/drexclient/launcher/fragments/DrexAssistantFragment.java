package space.drexclient.launcher.fragments;

import android.content.Context;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.kdt.mcgui.ProgressLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import space.drexclient.launcher.DrexApplication;
import space.drexclient.launcher.R;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.assistant.DrexAssistant;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.instances.Instances;
import space.drexclient.launcher.modding.VaultModCatalog;
import space.drexclient.launcher.ui.Vault;

public final class DrexAssistantFragment extends Fragment {
    private static final class Message {
        final boolean user;
        final String text;
        final Suggestions suggestions;

        Message(boolean user, String text, Suggestions suggestions) {
            this.user = user;
            this.text = text;
            this.suggestions = suggestions;
        }
    }

    private static final class Suggestions {
        final File gameDirectory;
        final VaultModCatalog.Profile profile;
        final Map<String, VaultModCatalog.Project> projects = new LinkedHashMap<>();
        final Set<String> checked = new LinkedHashSet<>();
        String status = "";

        Suggestions(Instance instance, VaultModCatalog.Profile profile, JSONArray items) {
            gameDirectory = instance == null ? null : instance.getGameDirectory();
            this.profile = profile;
            if (gameDirectory == null || !profile.supportsMods() || items == null) return;
            for (int i = 0; i < items.length() && projects.size() < 5; i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null || !VaultModCatalog.isProjectId(item.optString("id"))
                        || !profile.version.equals(item.optString("version"))
                        || !profile.loader.equals(item.optString("loader"))) continue;
                String id = item.optString("id");
                String title = item.optString("title", item.optString("slug", id));
                projects.put(id, new VaultModCatalog.Project(id, title, ""));
            }
        }

        List<VaultModCatalog.Project> chosen(boolean all) {
            List<VaultModCatalog.Project> result = new ArrayList<>();
            for (VaultModCatalog.Project project : projects.values()) {
                if (all || checked.contains(project.id)) result.add(project);
            }
            return result;
        }
    }

    private final List<Message> history = new ArrayList<>();
    private LinearLayout messages;
    private ScrollView historyScroll;
    private EditText input;
    private CheckBox shareDevice;
    private TextView snapshot;
    private TextView notice;
    private Button send;
    private boolean sending;
    private boolean changingMods;
    private boolean includeDevice;
    private int generation;
    private String failedPrompt = "";

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle saved) {
        Context context = requireContext();
        LinearLayout root = Vault.column(context);
        root.setBackgroundColor(Vault.BACKGROUND);
        Vault.padding(root, 16, 10, 16, 7);

        LinearLayout heading = Vault.row(context);
        heading.addView(Vault.header(context, "DREX VAULT", "AI Assistant."),
                new LinearLayout.LayoutParams(0, -2, 1));
        heading.addView(Vault.button(context, "New chat", false, v -> {
            generation++;
            sending = false;
            failedPrompt = "";
            history.clear();
            input.setText("");
            notice.setText("");
            update();
        }));
        root.addView(heading);

        LinearLayout hardware = Vault.row(context);
        hardware.setBackground(Vault.surface(context, Vault.SURFACE, Vault.BORDER, 9));
        Vault.padding(hardware, 8, 2, 9, 2);
        shareDevice = new CheckBox(context);
        shareDevice.setText("Include device info");
        shareDevice.setTextColor(Vault.WHITE);
        shareDevice.setTextSize(12);
        shareDevice.setChecked(includeDevice);
        hardware.addView(shareDevice);
        snapshot = Vault.line(context, "", 11, Vault.MUTED, false);
        hardware.addView(snapshot, new LinearLayout.LayoutParams(0, -2, 1));
        shareDevice.setOnCheckedChangeListener((button, checked) -> {
            includeDevice = checked;
            showDevice();
        });
        root.addView(hardware);
        showDevice();

        historyScroll = new ScrollView(context);
        historyScroll.setFillViewport(true);
        messages = Vault.column(context);
        historyScroll.addView(messages);
        root.addView(historyScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        notice = Vault.text(context, "", 11, Vault.RED, false);
        root.addView(notice);
        LinearLayout composer = Vault.row(context);
        input = new EditText(context);
        input.setTextColor(Vault.WHITE);
        input.setHintTextColor(Vault.MUTED);
        input.setTextSize(14);
        input.setMaxLines(3);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2000)});
        input.setHint("Ask Drex anything…");
        input.setBackground(Vault.surface(context, Vault.SURFACE, Vault.BORDER, 9));
        Vault.padding(input, 10, 6, 10, 6);
        input.setText(failedPrompt);
        LinearLayout.LayoutParams field = new LinearLayout.LayoutParams(0, -2, 1);
        field.setMarginEnd(Vault.dp(context, 6));
        composer.addView(input, field);
        send = Vault.button(context, "Send", true, v -> ask());
        composer.addView(send);
        root.addView(composer);
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        update();
        return root;
    }

    private void showDevice() {
        if (!includeDevice) {
            snapshot.setText("Optional RAM, processor and storage context");
            return;
        }
        DrexAssistant.Device info = DrexAssistant.device(requireContext(), Instances.loadSelectedInstance());
        snapshot.setText(info.availableRam + " MB available  ·  " + info.processor + "  ·  "
                + (info.storage / 1024) + " GB free");
    }

    private void ask() {
        if (sending) return;
        String question = input.getText().toString().trim();
        if (question.isEmpty()) return;
        int request = ++generation;
        Context context = requireContext();
        Instance selected = Instances.loadSelectedInstance();
        VaultModCatalog.Profile profile = VaultModCatalog.profile(selected);
        DrexAssistant.Device device = includeDevice ? DrexAssistant.device(context, selected) : null;
        showDevice();
        Message prompt = new Message(true, question, null);
        history.add(prompt);
        JSONArray conversation = new JSONArray();
        for (int i = Math.max(0, history.size() - 9); i < history.size(); i++) {
            Message item = history.get(i);
            try {
                conversation.put(new JSONObject().put("role", item.user ? "user" : "assistant")
                        .put("content", item.text));
            } catch (org.json.JSONException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
        sending = true;
        failedPrompt = "";
        input.setText("");
        notice.setText("");
        InputMethodManager keyboard = (InputMethodManager) context.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(input.getWindowToken(), 0);
        update();
        DrexApplication.sExecutorService.execute(() -> {
            Message response = null;
            String error = null;
            try {
                JSONObject result = DrexAssistant.ask(conversation, profile, device);
                Suggestions suggestions = new Suggestions(selected, profile, result.optJSONArray("recommendations"));
                response = new Message(false, result.getString("answer"), suggestions);
            } catch (java.net.SocketTimeoutException failure) {
                error = "Assistant timed out. Try sending your question again.";
            } catch (java.net.UnknownHostException failure) {
                error = "Could not reach Drex. Check your internet connection.";
            } catch (IOException failure) {
                String detail = failure.getMessage();
                error = detail != null && (detail.startsWith("Assistant ") || detail.startsWith("Drex Assistant "))
                        ? detail : "Could not reach Drex Assistant.";
            } catch (Exception failure) {
                error = "Assistant could not answer. Try again.";
            }
            Message reply = response;
            String feedback = error;
            Tools.runOnUiThread(() -> {
                if (request != generation) return;
                sending = false;
                if (reply != null) {
                    history.add(reply);
                    if (history.size() > 24) history.subList(0, 2).clear();
                } else {
                    history.remove(prompt);
                    failedPrompt = question;
                }
                if (messages == null) return;
                notice.setText(feedback == null ? "" : feedback);
                if (reply == null && input.getText().length() == 0) input.setText(question);
                update();
            });
        });
    }

    private void update() {
        update(true);
    }

    private void update(boolean scrollToEnd) {
        int previousScroll = historyScroll.getScrollY();
        messages.removeAllViews();
        if (history.isEmpty()) {
            addMessage(new Message(false, "Ask for mods, help with a crash, graphics settings, or anything else.", null));
        }
        for (Message message : history) addMessage(message);
        send.setEnabled(!sending);
        send.setText(sending ? "Thinking…" : "Send");
        historyScroll.post(() -> {
            if (historyScroll == null) return;
            if (scrollToEnd) historyScroll.fullScroll(View.FOCUS_DOWN);
            else historyScroll.scrollTo(0, previousScroll);
        });
    }

    private void addMessage(Message message) {
        Context context = messages.getContext();
        LinearLayout card = Vault.column(context);
        Vault.padding(card, 10, 7, 10, 7);
        card.setBackground(Vault.surface(context, message.user ? Vault.RAISED : Vault.SURFACE, Vault.BORDER, 9));
        card.addView(Vault.text(context, message.user ? "YOU" : "DREX", 10, Vault.RED, true));
        TextView text = Vault.text(context, message.text, 14, Vault.WHITE, false);
        text.setTextIsSelectable(true);
        card.addView(text);
        if (message.suggestions != null && !message.suggestions.projects.isEmpty())
            addSuggestions(card, message.suggestions);
        LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(-1, -2);
        slot.topMargin = Vault.dp(context, 6);
        messages.addView(card, slot);
    }

    private void addSuggestions(LinearLayout card, Suggestions suggestions) {
        Context context = card.getContext();
        card.addView(Vault.text(context, "Suggested mods  ·  " + suggestions.profile.version + " / "
                + suggestions.profile.loader, 13, Vault.MUTED, true));
        Button installAll = Vault.button(context, "Install all suggested mods", true,
                v -> confirmModAction(suggestions, true, true));
        Button installSelected = Vault.button(context, "Install selected suggested mods", false,
                v -> confirmModAction(suggestions, true, false));
        Button removeAll = Vault.button(context, "Remove all suggested mods", false,
                v -> confirmModAction(suggestions, false, true));
        Button removeSelected = Vault.button(context, "Remove selected suggested mods", false,
                v -> confirmModAction(suggestions, false, false));
        installAll.setEnabled(!changingMods);
        removeAll.setEnabled(!changingMods);
        installSelected.setEnabled(!changingMods && !suggestions.checked.isEmpty());
        removeSelected.setEnabled(!changingMods && !suggestions.checked.isEmpty());

        for (VaultModCatalog.Project project : suggestions.projects.values()) {
            LinearLayout row = Vault.row(context);
            CheckBox selection = new CheckBox(context);
            selection.setText(project.title);
            selection.setTextColor(Vault.WHITE);
            selection.setChecked(suggestions.checked.contains(project.id));
            selection.setEnabled(!changingMods);
            selection.setOnCheckedChangeListener((button, checked) -> {
                if (checked) suggestions.checked.add(project.id);
                else suggestions.checked.remove(project.id);
                boolean any = !changingMods && !suggestions.checked.isEmpty();
                installSelected.setEnabled(any);
                removeSelected.setEnabled(any);
            });
            row.addView(selection, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(Vault.button(context, "Details", false, v -> {
                Bundle args = new Bundle();
                args.putString("project", project.id);
                args.putString("query", project.title);
                args.putString("version", suggestions.profile.version);
                args.putString("loader", suggestions.profile.loader);
                Tools.swapFragment(requireActivity(), VaultModsFragment.class, "assistantMod", args);
            }));
            card.addView(row);
        }
        addActionRow(card, installAll, installSelected);
        addActionRow(card, removeAll, removeSelected);
        if (!suggestions.status.isEmpty()) card.addView(Vault.text(context, suggestions.status, 12, Vault.WHITE, false));
    }

    private void addActionRow(LinearLayout card, Button first, Button second) {
        Context context = card.getContext();
        LinearLayout row = Vault.row(context);
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, -1, 1);
        left.setMarginEnd(Vault.dp(context, 6));
        row.addView(first, left);
        row.addView(second, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = Vault.dp(context, 5);
        card.addView(row, params);
    }

    private Instance activeTarget(Suggestions suggestions) {
        Instance active = Instances.loadSelectedInstance();
        VaultModCatalog.Profile profile = VaultModCatalog.profile(active);
        if (active == null || !suggestions.gameDirectory.equals(active.getGameDirectory())
                || !suggestions.profile.version.equals(profile.version) || !suggestions.profile.loader.equals(profile.loader)) {
            suggestions.status = "Switch back to the profile used for these suggestions, or ask again for the current profile.";
        } else if (active.sharedData) {
            suggestions.status = "Turn off shared game data in Profile settings to manage suggested mods.";
        } else {
            return active;
        }
        update(false);
        return null;
    }

    private void confirmModAction(Suggestions suggestions, boolean install, boolean all) {
        Context context = requireContext();
        if (changingMods || !ProgressLayout.ensureNoOngoingTasks(context)) return;
        List<VaultModCatalog.Project> projects = suggestions.chosen(all);
        if (projects.isEmpty()) return;
        Instance active = activeTarget(suggestions);
        if (active == null) return;
        String action = install ? "Install" : "Remove";
        List<String> names = new ArrayList<>();
        for (VaultModCatalog.Project project : projects) names.add(project.title);
        String explanation = install ? "Required dependencies are included." : "Only matching mod files from this selection are removed.";
        new AlertDialog.Builder(context)
                .setTitle(action + " mods in " + MainMenuFragment.label(active) + "?")
                .setMessage(android.text.TextUtils.join(", ", names) + "\n\n" + explanation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(action, (dialog, choice) -> changeMods(suggestions, projects, install))
                .show();
    }

    private void changeMods(Suggestions suggestions, List<VaultModCatalog.Project> projects, boolean install) {
        if (changingMods || !ProgressLayout.ensureNoOngoingTasks(requireContext())) return;
        Instance active = activeTarget(suggestions);
        if (active == null) return;
        changingMods = true;
        int progressMessage = install ? R.string.assistant_installing_mods : R.string.assistant_removing_mods;
        suggestions.status = getString(progressMessage);
        ProgressLayout.setProgress(ProgressLayout.INSTALL_MOD, -1, progressMessage);
        update(false);
        DrexApplication.sExecutorService.execute(() -> {
            String result;
            try {
                result = install ? VaultModCatalog.installSuggested(active, projects)
                        : VaultModCatalog.removeSuggested(active, projects);
            } catch (IOException failure) {
                result = failure.getMessage() == null ? "Could not complete the mod action." : failure.getMessage();
            } catch (Exception failure) {
                result = install ? "Could not install the suggested mods." : "Could not remove the suggested mods.";
            } finally {
                ProgressLayout.clearProgress(ProgressLayout.INSTALL_MOD);
            }
            String feedback = result;
            Tools.runOnUiThread(() -> {
                changingMods = false;
                suggestions.status = feedback;
                if (messages != null) update(false);
            });
        });
    }

    @Override
    public void onDestroyView() {
        messages = null;
        historyScroll = null;
        input = null;
        shareDevice = null;
        snapshot = null;
        notice = null;
        send = null;
        super.onDestroyView();
    }
}
