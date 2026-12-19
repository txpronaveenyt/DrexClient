package space.drexclient.cosmetics;
import space.drexclient.wardrobe.*;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayerEntity.class)
public abstract class LocalPlayerTextures {
    @Inject(method="getSkinTextures",at=@At("RETURN"),cancellable=true)
    private void drexTextures(CallbackInfoReturnable<SkinTextures> result) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!client.isOnThread()) return;
        AbstractClientPlayerEntity entity=(AbstractClientPlayerEntity)(Object)this;
        SharedWardrobe.Look look=SharedWardrobe.get(entity.getUuid());
        Identifier skin = look.textures.get("skin");
        Identifier cape = look.textures.get("cape");
        if (entity == client.player) {
            Identifier localSkin = LocalTextures.SKIN.get(client);
            Identifier localCape = LocalTextures.CAPE.get(client);
            if (localSkin != null) skin = localSkin;
            if (localCape != null) cape = localCape;
        }
        if (skin == null && cape == null) return;
        SkinTextures base = result.getReturnValue();
        result.setReturnValue(new SkinTextures(skin == null ? base.texture() : skin,
                base.textureUrl(),cape == null ? base.capeTexture() : cape,
                base.elytraTexture(),base.model(),base.secure()));
    }
}
