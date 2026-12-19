package space.drexclient.wardrobe;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

public final class LocalTextures {
    public static final LocalTextures SKIN = new LocalTextures("skin", 64);
    public static final LocalTextures CAPE = new LocalTextures("cape", 32);
    private final Path path;
    private final Identifier id;
    private final int height;
    private BasicFileAttributes loaded;
    private long nextCheck;
    private boolean registered;

    private LocalTextures(String name, int height) {
        path = FabricLoader.getInstance().getGameDir().resolve("config/drexclient/" + name + ".png");
        id = Identifier.of("drex_cosmetics", "local_" + name);
        this.height = height;
    }

    public Identifier get(MinecraftClient client) {
        long now = System.nanoTime();
        if (now - nextCheck < 0) return registered ? id : null;
        nextCheck = now + 500_000_000L;
        try {
            BasicFileAttributes current = Files.readAttributes(path, BasicFileAttributes.class);
            if (!current.isRegularFile() || current.size() > 262144) {
                clear(client);
                return null;
            }
            if (loaded != null && loaded.size() == current.size()
                    && loaded.lastModifiedTime().equals(current.lastModifiedTime())
                    && java.util.Objects.equals(loaded.fileKey(), current.fileKey())) return id;
            try (InputStream stream = Files.newInputStream(path)) {
                NativeImage image = NativeImage.read(stream);
                if (image.getWidth() != 64 || image.getHeight() != height) {
                    image.close();
                    clear(client);
                    return null;
                }
                client.getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "Drex local cosmetic", image));
                loaded = current;
                registered = true;
                return id;
            }
        } catch (NoSuchFileException removed) {
            clear(client);
        } catch (IOException | RuntimeException failure) {
            clear(client);
        }
        return null;
    }

    private void clear(MinecraftClient client) {
        if (registered) client.getTextureManager().destroyTexture(id);
        registered = false;
        loaded = null;
    }
}
