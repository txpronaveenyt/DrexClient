package space.drexclient.cosmetics;
import space.drexclient.wardrobe.*;

import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayerEntity.class)
public abstract class LocalPlayerTextures {
    @Unique private boolean drexLoaded;
    @Unique private Identifier drexSkin;
    @Unique private Identifier drexCape;

    @Unique private Identifier drexLoad(MinecraftClient client, String type) {
        Path path = FabricLoader.getInstance().getGameDir().resolve("config/drexclient/"+type+".png");
        if (!Files.isRegularFile(path)) return null;
        try (InputStream stream = Files.newInputStream(path)) {
            NativeImage image = NativeImage.read(stream);
            Identifier id = Identifier.of("drex_cosmetics",type);
            client.getTextureManager().registerTexture(id,new NativeImageBackedTexture(image));
            return id;
        } catch (IOException ex) {
            org.slf4j.LoggerFactory.getLogger("DrexClient").warn("Cannot load {}", path, ex);
            return null;
        }
    }

    @Inject(method="getSkinTextures",at=@At("RETURN"),cancellable=true)
    private void drexTextures(CallbackInfoReturnable<SkinTextures> result) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!client.isOnThread()) return;
        AbstractClientPlayerEntity entity=(AbstractClientPlayerEntity)(Object)this;
        SharedWardrobe.Look look=SharedWardrobe.get(entity.getUuid());
        if (entity==client.player && !drexLoaded) {
            drexSkin = drexLoad(client,"skin");
            drexCape = drexLoad(client,"cape");
            drexLoaded = true;
        }
        Identifier skin=look.textures.getOrDefault("skin",drexSkin);
        Identifier cape=look.textures.getOrDefault("cape",drexCape);
        if (skin == null && cape == null) return;
        SkinTextures base = result.getReturnValue();
        result.setReturnValue(new SkinTextures(skin == null ? base.texture() : skin,
                base.textureUrl(),cape == null ? base.capeTexture() : cape,
                base.elytraTexture(),base.model(),base.secure()));
    }
}
