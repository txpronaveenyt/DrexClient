package space.drexclient.launcher.utils.jre;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Installs the native Minecraft widget artwork for the resolved game client. */
final class WidgetTheme {
    private static final String ATLAS = "assets/minecraft/textures/gui/widgets.png";
    private static final String BUTTON = "assets/minecraft/textures/gui/sprites/widget/button.png";
    private static final String PACK = "Drex Menu Controls.zip";
    private static final Gson JSON = new Gson();

    interface Artwork {
        InputStream badge() throws IOException;
        InputStream sprites(boolean modern) throws IOException;
        void patchAtlas(InputStream original, OutputStream out) throws IOException;
    }

    static void install(File directory, File[] classpath, Artwork art) throws IOException {
        for (int i = classpath.length - 1; i >= 0; i--) {
            File file = classpath[i];
            if (!file.isFile()) continue;
            try (ZipFile game = new ZipFile(file)) {
                boolean modern = game.getEntry(BUTTON) != null;
                if (!modern && game.getEntry(ATLAS) == null) continue;
                JsonObject version = new JsonObject();
                ZipEntry info = game.getEntry("version.json");
                if (info != null) try (Reader r = new InputStreamReader(game.getInputStream(info), StandardCharsets.UTF_8)) {
                    version = JSON.fromJson(r, JsonObject.class);
                }
                JsonElement format = version.get("pack_version");
                int minor = 0;
                if (format != null && format.isJsonObject()) {
                    JsonObject formats = format.getAsJsonObject();
                    if (formats.has("resource_major")) {
                        minor = formats.has("resource_minor") ? formats.get("resource_minor").getAsInt() : 0;
                        format = formats.get("resource_major");
                    } else format = formats.get("resource");
                }
                if (format != null && format.isJsonArray() && format.getAsJsonArray().size() > 1)
                    minor = format.getAsJsonArray().get(1).getAsInt();
                if (format != null && format.isJsonObject() && format.getAsJsonObject().has("minor"))
                    minor = format.getAsJsonObject().get("minor").getAsInt();
                if (format == null) {
                    // Older clients predate version.json. Their language assets identify the format.
                    int legacy = game.getEntry("assets/minecraft/lang/en_us.json") != null ? 4
                            : game.getEntry("assets/minecraft/lang/en_us.lang") != null ? 3
                            : game.getEntry("assets/minecraft/textures/items/shield.png") != null ? 2 : 1;
                    format = JSON.toJsonTree(legacy);
                }
                int major = format.isJsonArray() ? format.getAsJsonArray().get(0).getAsInt()
                        : format.isJsonObject() ? format.getAsJsonObject().get("major").getAsInt() : format.getAsInt();
                String revision = "drex-15-" + major + "." + minor + "-" + game.getEntry(modern ? BUTTON : ATLAS).getCrc();
                File packs = new File(directory, "resourcepacks");
                if (!packs.isDirectory() && !packs.mkdirs()) throw new IOException("Cannot create resourcepacks");
                File pack = new File(packs, PACK);
                boolean ready = false;
                if (pack.isFile()) try (ZipFile existing = new ZipFile(pack)) {
                    ready = revision.equals(existing.getComment());
                } catch (ZipException ignored) { }
                if (!ready) writePack(packs, pack, game, art, modern, major, minor, revision);
                enable(directory, major, version);
                return;
            } catch (ZipException ignored) {
                // Classpath entries can include non-archive files.
            }
        }
    }

    private static void writePack(File dir, File pack, ZipFile game, Artwork art,
                                  boolean modern, int format, int minor, String revision) throws IOException {
        File temp = File.createTempFile(".drex-", ".tmp", dir);
        try {
            try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(temp)))) {
                zip.setComment(revision);
                JsonObject header = new JsonObject(), metadata = new JsonObject();
                header.addProperty("description", "Drex menu controls");
                header.addProperty("pack_format", format);
                if (format >= 65) {
                    JsonArray target = new JsonArray(); target.add(format); target.add(minor);
                    header.add("min_format", target);
                    header.add("max_format", target);
                }
                metadata.add("pack", header);
                zip.putNextEntry(new ZipEntry("pack.mcmeta"));
                zip.write(JSON.toJson(metadata).getBytes(StandardCharsets.UTF_8));
                if (format>=4) {
                    zip.putNextEntry(new ZipEntry("assets/minecraft/font/default.json"));
                    String provider="{\"providers\":[{\"type\":\"bitmap\",\"file\":\"drex:font/badge.png\",\"ascent\":7,\"height\":8,\"chars\":[\"\ue781\"]}]}";
                    zip.write(provider.getBytes(StandardCharsets.UTF_8));
                    zip.putNextEntry(new ZipEntry("assets/drex/textures/font/badge.png"));
                    try (InputStream icon=art.badge()) {
                        byte[] buf=new byte[1024]; int count;
                        while ((count=icon.read(buf))!=-1) zip.write(buf,0,count);
                    }
                }
                try (ZipInputStream sprites = new ZipInputStream(art.sprites(modern))) {
                    ZipEntry sprite;
                    byte[] buf = new byte[8192];
                    while ((sprite = sprites.getNextEntry()) != null) {
                        if (game.getEntry(sprite.getName()) == null) continue;
                        zip.putNextEntry(new ZipEntry(sprite.getName()));
                        int count;
                        while ((count = sprites.read(buf)) != -1) zip.write(buf, 0, count);
                    }
                }
                if (!modern) {
                    zip.putNextEntry(new ZipEntry(ATLAS));
                    try (InputStream original = game.getInputStream(game.getEntry(ATLAS))) {
                        art.patchAtlas(original, zip);
                    }
                }
            }
            replace(temp, pack);
        } finally { temp.delete(); }
    }

    private static void enable(File dir, int format, JsonObject version) throws IOException {
        File options = new File(dir, "options.txt");
        List<String> lines = new ArrayList<>();
        if (options.isFile()) try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(options), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) lines.add(line);
        } else if (version.has("world_version")) lines.add("version:" + version.get("world_version").getAsInt());
        String id = format >= 4 ? "file/" + PACK : PACK;
        int index = 0;
        while (index < lines.size() && !lines.get(index).startsWith("resourcePacks:")) index++;
        JsonArray previous = index == lines.size() ? new JsonArray()
                : JSON.fromJson(lines.get(index).substring("resourcePacks:".length()), JsonArray.class);
        if (previous == null) throw new IOException("Invalid resourcePacks option");
        if (previous.contains(JSON.toJsonTree(id))) return;
        JsonArray enabled = new JsonArray();
        for (JsonElement item : previous) {
            if (!item.getAsString().equals(PACK) && !item.getAsString().equals("file/" + PACK)) enabled.add(item);
        }
        enabled.add(id);
        if (previous.equals(enabled)) return;
        String entry = "resourcePacks:" + JSON.toJson(enabled);
        if (index == lines.size()) lines.add(entry); else lines.set(index, entry);
        File temp = File.createTempFile(".drex-options-", ".tmp", dir);
        try {
            try (Writer out = new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8)) {
                for (String line : lines) { out.write(line); out.write('\n'); }
            }
            replace(temp, options);
        } finally { temp.delete(); }
    }

    private static void replace(File temp, File destination) throws IOException {
        if (!temp.renameTo(destination)) throw new IOException("Could not update " + destination);
    }
}
