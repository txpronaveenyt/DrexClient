package space.drexclient.launcher.modding;

import android.net.Uri;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import space.drexclient.launcher.JVersionList;
import space.drexclient.launcher.Tools;
import space.drexclient.launcher.instances.Instance;
import space.drexclient.launcher.tasks.mojson.MoJsonExtras;

public final class VaultModCatalog {
    private static final String API = "https://api.modrinth.com/v2/";
    private static final long MAX_FILE = 128L * 1024 * 1024;
    private static final Pattern MINECRAFT = Pattern.compile("(?<![0-9])1\\.[0-9]{1,2}(?:\\.[0-9]{1,2})?(?=$|[-+_])");
    private static final Pattern JAR_NAME = Pattern.compile("[a-zA-Z0-9_ ().+\\-]{1,175}\\.jar");
    private static final Pattern SHA512 = Pattern.compile("[a-fA-F0-9]{128}");
    private VaultModCatalog() {}

    public static final class Profile {
        public final String version;
        public final String loader;

        private Profile(String version, String loader) {
            this.version = version;
            this.loader = loader;
        }

        public boolean supportsMods() { return !"vanilla".equals(loader) && !version.isEmpty(); }
    }

    public static Profile profile(Instance instance) {
        if (instance == null || instance.versionId == null) return new Profile("", "vanilla");
        String id = MoJsonExtras.normalizeVersionId(instance.versionId);
        if (id == null) id = instance.versionId;
        String lower = id.toLowerCase(Locale.ROOT);
        String loader = "vanilla";
        for (String candidate : new String[]{"fabric", "quilt", "neoforge", "forge"}) {
            if (lower.contains(candidate)) {
                loader = candidate;
                break;
            }
        }
        if ("vanilla".equals(loader)) return new Profile(id.startsWith("latest_") ? "" : id, loader);
        try {
            JVersionList.Version metadata = Tools.getVersionInfo(id, true);
            if (metadata.inheritsFrom != null && !metadata.inheritsFrom.isEmpty())
                return new Profile(metadata.inheritsFrom, loader);
        } catch (RuntimeException ignored) { }
        Matcher matcher = MINECRAFT.matcher(id);
        String version = "";
        while (matcher.find()) version = matcher.group();
        return new Profile(version, loader);
    }

    public static final class Project {
        public final String id, title, summary;

        public Project(String id, String title, String summary) {
            this.id = id;
            this.title = title;
            this.summary = summary;
        }
    }

    public static boolean isProjectId(String value) {
        return value != null && value.matches("[a-zA-Z0-9_-]{1,80}");
    }

    public static List<Project> search(Profile profile, String query) throws Exception {
        if (!profile.supportsMods()) throw new IOException("Choose a profile with a supported mod loader.");
        JSONArray facets = new JSONArray()
                .put(new JSONArray().put("project_type:mod"))
                .put(new JSONArray().put("categories:" + profile.loader))
                .put(new JSONArray().put("versions:" + profile.version))
                .put(new JSONArray().put("client_side:required").put("client_side:optional"));
        String path = "search?limit=18&query=" + Uri.encode(query) + "&facets=" + Uri.encode(facets.toString());
        JSONArray hits = new JSONObject(api(path)).getJSONArray("hits");
        List<Project> results = new ArrayList<>();
        for (int i = 0; i < hits.length(); i++) {
            JSONObject hit = hits.getJSONObject(i);
            String id = hit.getString("project_id");
            if (isProjectId(id)) results.add(new Project(id, hit.getString("title"), hit.optString("description")));
        }
        return results;
    }

    public static synchronized String install(Instance instance, Project project) throws Exception {
        Profile profile = profile(instance);
        File directory = modsDirectory(instance, profile);
        Map<String, JSONObject> targets = new LinkedHashMap<>();
        collect(profile, project.id, null, targets, new HashSet<>());
        int count = installFiles(directory, targets);
        return count == 0 ? "Already installed." : "Installed " + count + " mod file(s).";
    }

    public static synchronized String installSuggested(Instance instance, List<Project> projects) throws Exception {
        Profile profile = profile(instance);
        File directory = modsDirectory(instance, profile);
        Map<String, JSONObject> targets = new LinkedHashMap<>();
        Set<String> visiting = new HashSet<>();
        Map<File, String> localHashes = new LinkedHashMap<>();
        List<String> disabled = new ArrayList<>();
        for (Project project : projects) {
            JSONArray releases = releases(profile, project.id);
            Set<File> existing = installedFiles(directory, project.id, releases, localHashes);
            if (existing.isEmpty()) {
                collectRelease(profile, project.id, preferredRelease(profile, releases), targets, visiting);
            } else {
                boolean enabled = false;
                for (File file : existing) enabled |= file.getName().endsWith(".jar");
                if (!enabled) disabled.add(project.title);
            }
        }
        int count = installFiles(directory, targets);
        String result = count == 0 ? "Selected mods already in this profile." : "Installed " + count + " mod file(s).";
        if (!disabled.isEmpty()) result += " Still disabled: " + TextUtils.join(", ", disabled) + ".";
        return result;
    }

    public static synchronized String removeSuggested(Instance instance, List<Project> projects) throws Exception {
        Profile profile = profile(instance);
        File directory = modsDirectory(instance, profile);
        if (!directory.isDirectory()) return "No matching suggested mods are installed.";
        Set<File> matching = new HashSet<>();
        Map<File, String> localHashes = new LinkedHashMap<>();
        for (Project project : projects) {
            matching.addAll(installedFiles(directory, project.id, releases(profile, project.id), localHashes));
        }
        int removed = 0;
        for (File file : matching) if (file.delete()) removed++;
        if (matching.isEmpty()) return "No matching suggested mods are installed.";
        String result = "Removed " + removed + " mod file(s).";
        if (removed < matching.size()) result += " Could not remove " + (matching.size() - removed) + " file(s).";
        return result;
    }

    private static File modsDirectory(Instance instance, Profile profile) throws IOException {
        if (!profile.supportsMods()) throw new IOException("This profile needs a supported mod loader.");
        if (instance.sharedData) throw new IOException("Turn off shared game data in Profile settings to manage suggested mods here.");
        File directory = new File(instance.getGameDirectory().getCanonicalFile(), "mods");
        if (!directory.getCanonicalFile().equals(directory)) throw new IOException("The mods folder points outside this profile.");
        return directory;
    }

    private static Set<File> installedFiles(File directory, String projectId, JSONArray releases,
                                             Map<File, String> localHashes) throws Exception {
        Set<File> matching = new HashSet<>();
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.getJSONObject(i);
            if (!projectId.equals(release.optString("project_id"))) continue;
            JSONArray files = release.getJSONArray("files");
            for (int j = 0; j < files.length(); j++) {
                JSONObject available = files.getJSONObject(j);
                String filename = available.getString("filename");
                String digest = available.getJSONObject("hashes").optString("sha512");
                if (!JAR_NAME.matcher(filename).matches() || !SHA512.matcher(digest).matches()) continue;
                for (String name : new String[]{filename, filename + ".disabled"}) {
                    File file = new File(directory, name);
                    if (!file.isFile() || !file.getCanonicalFile().equals(file) || file.length() > MAX_FILE) continue;
                    String localHash = localHashes.get(file);
                    if (localHash == null) {
                        try (InputStream input = new FileInputStream(file)) { localHash = hash(input, null); }
                        localHashes.put(file, localHash);
                    }
                    if (digest.equalsIgnoreCase(localHash)) matching.add(file);
                }
            }
        }
        return matching;
    }

    private static int installFiles(File directory, Map<String, JSONObject> targets) throws Exception {
        if (targets.isEmpty()) return 0;
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Could not open the mods folder.");
        Map<File, File> staged = new LinkedHashMap<>();
        List<File> published = new ArrayList<>();
        long total = 0;
        try {
            for (JSONObject file : targets.values()) {
                String name = file.getString("filename");
                if (!JAR_NAME.matcher(name).matches()) throw new IOException("Invalid mod filename.");
                File target = new File(directory, name);
                String digest = file.getJSONObject("hashes").getString("sha512");
                if (!SHA512.matcher(digest).matches()) throw new IOException("Missing file verification data.");
                if (target.exists()) {
                    try (InputStream input = new FileInputStream(target)) {
                        if (hash(input, null).equalsIgnoreCase(digest)) continue;
                    }
                    throw new IOException("A different file is already named " + name + ".");
                }
                if (new File(directory, name + ".disabled").exists())
                    throw new IOException(name + " is disabled. Enable it in the in-game Mods manager.");
                if (staged.containsKey(target)) throw new IOException("Two dependencies use the same filename.");
                long size = file.getLong("size");
                total += size;
                if (size <= 0 || size > MAX_FILE || total > 256L * 1024 * 1024)
                    throw new IOException("The mod download is too large.");
                File temporary = File.createTempFile(".drex-", ".part", directory);
                staged.put(target, temporary);
                download(file.getString("url"), temporary, digest, size);
            }
            for (Map.Entry<File, File> item : staged.entrySet()) {
                if (item.getKey().exists() || !item.getValue().renameTo(item.getKey()))
                    throw new IOException("Could not save " + item.getKey().getName() + ".");
                published.add(item.getKey());
            }
            return published.size();
        } catch (Exception error) {
            for (File file : published) file.delete();
            throw error;
        } finally {
            for (File file : staged.values()) file.delete();
        }
    }

    private static JSONArray releases(Profile profile, String project) throws Exception {
        if (!isProjectId(project)) throw new IOException("Invalid mod project.");
        String versions = Uri.encode(new JSONArray().put(profile.version).toString());
        String loaders = Uri.encode(new JSONArray().put(profile.loader).toString());
        return new JSONArray(api("project/" + project + "/version?game_versions=" + versions + "&loaders=" + loaders));
    }

    private static JSONObject preferredRelease(Profile profile, JSONArray releases) throws Exception {
        if (releases.length() == 0) throw new IOException("No file matches " + profile.version + " / " + profile.loader + ".");
        for (int i = 0; i < releases.length(); i++) {
            JSONObject candidate = releases.getJSONObject(i);
            if ("release".equals(candidate.optString("version_type"))) return candidate;
        }
        return releases.getJSONObject(0);
    }

    private static void collect(Profile profile, String project, String exact, Map<String, JSONObject> targets,
                                Set<String> visiting) throws Exception {
        String key = project != null ? project : exact;
        if (!isProjectId(key) || (exact != null && !isProjectId(exact))) throw new IOException("Invalid mod dependency.");
        if (!visiting.add(key + "/" + (exact == null ? "" : exact))) return;
        JSONObject release = exact == null ? preferredRelease(profile, releases(profile, project))
                : new JSONObject(api("version/" + exact));
        collectRelease(profile, project, release, targets, visiting);
    }

    private static void collectRelease(Profile profile, String project, JSONObject release,
                                       Map<String, JSONObject> targets, Set<String> visiting) throws Exception {
        if ((project != null && !project.equals(release.optString("project_id")))
                || !contains(release.getJSONArray("game_versions"), profile.version)
                || !contains(release.getJSONArray("loaders"), profile.loader))
            throw new IOException("A required dependency is incompatible with the selected profile.");
        String projectId = release.getString("project_id");
        JSONObject prior = targets.get(projectId);
        if (prior != null) {
            if (!prior.getString("releaseId").equals(release.getString("id")))
                throw new IOException("Required mods disagree on a dependency version.");
            return;
        }
        if (targets.size() >= 20) throw new IOException("The selected mods require too many dependencies.");
        JSONArray files = release.getJSONArray("files");
        JSONObject selected = null;
        for (int index = 0; index < files.length(); index++) {
            JSONObject file = files.getJSONObject(index);
            if (file.getString("filename").endsWith(".jar") && (selected == null || file.optBoolean("primary")))
                selected = file;
        }
        if (selected == null) throw new IOException("The mod release has no JAR file.");
        selected.put("releaseId", release.getString("id"));
        targets.put(projectId, selected);
        JSONArray dependencies = release.optJSONArray("dependencies");
        if (dependencies == null) return;
        for (int index = 0; index < dependencies.length(); index++) {
            JSONObject dep = dependencies.getJSONObject(index);
            if ("required".equals(dep.optString("dependency_type"))) {
                String depProject = dep.isNull("project_id") ? null : dep.getString("project_id");
                String depVersion = dep.isNull("version_id") ? null : dep.getString("version_id");
                collect(profile, depProject, depVersion, targets, visiting);
            }
        }
    }

    private static boolean contains(JSONArray list, String value) throws JSONException {
        for (int i = 0; i < list.length(); i++) if (value.equals(list.getString(i))) return true;
        return false;
    }

    private static HttpURLConnection connect(URL url) throws IOException {
        if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null
                || (url.getPort() != -1 && url.getPort() != 443)
                || !("api.modrinth.com".equals(url.getHost()) || "cdn.modrinth.com".equals(url.getHost())
                || "cdn-raw.modrinth.com".equals(url.getHost()))) throw new IOException("Unexpected Modrinth host.");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(12000);
        connection.setRequestProperty("User-Agent", "DrexDevelopment/DrexClient (https://drexclient.fun)");
        return connection;
    }

    private static HttpURLConnection get(String address) throws IOException {
        URL url = new URL(address);
        for (int hop = 0; hop < 4; hop++) {
            HttpURLConnection connection = connect(url);
            int status;
            try { status = connection.getResponseCode(); }
            catch (IOException failure) { connection.disconnect(); throw failure; }
            if (status == 200) return connection;
            String redirect = connection.getHeaderField("Location");
            connection.disconnect();
            if (status < 300 || status >= 400 || redirect == null) throw new IOException("Modrinth HTTP " + status);
            url = new URL(url, redirect);
        }
        throw new IOException("Too many Modrinth redirects.");
    }

    private static String api(String path) throws Exception {
        HttpURLConnection c = get(API + path);
        try (InputStream input = c.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > (4 << 20)) throw new IOException("Modrinth response too large.");
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    private static void download(String address, File target, String digest, long size) throws Exception {
        HttpURLConnection c = get(address);
        try (InputStream input = c.getInputStream(); FileOutputStream output = new FileOutputStream(target)) {
            if (!digest.equalsIgnoreCase(hash(input, output)) || target.length() != size)
                throw new IOException("Downloaded mod failed verification.");
        } finally {
            c.disconnect();
        }
    }

    private static String hash(InputStream input, FileOutputStream output) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-512");
        byte[] buffer = new byte[16384];
        long total = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            if ((total += count) > MAX_FILE) throw new IOException("Mod file exceeds the size limit.");
            digest.update(buffer, 0, count);
            if (output != null) output.write(buffer, 0, count);
        }
        StringBuilder text = new StringBuilder(128);
        for (byte value : digest.digest()) text.append(String.format(Locale.ROOT, "%02x", value & 255));
        return text.toString();
    }
}
