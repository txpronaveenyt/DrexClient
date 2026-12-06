package space.drexclient.cosmetics;
import space.drexclient.wardrobe.*;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityRenderer.class)
abstract class WardrobeRenderer extends LivingEntityRenderer<PlayerLikeEntity,PlayerEntityRenderState,PlayerEntityModel>{
    WardrobeRenderer(EntityRendererFactory.Context ctx,PlayerEntityModel model,float shadow){super(ctx,model,shadow);}
    @Inject(method="<init>",at=@At("RETURN"))
    private void drexInit(EntityRendererFactory.Context ctx,boolean slim,CallbackInfo ci){addFeature(new WardrobeLayer(this));}
    @Inject(method="updateRenderState(Lnet/minecraft/entity/PlayerLikeEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V",at=@At("TAIL"))
    private void drexUpdate(PlayerLikeEntity entity,PlayerEntityRenderState state,float dt,CallbackInfo ci){
        SharedWardrobe.Look look=SharedWardrobe.get(entity.getUuid());WardrobeLayer.states.put(state,look);
        SkinTextures base=state.skinTextures;
        Identifier skin=look.textures.get("skin"),cape=look.textures.get("cape");
        if(skin!=null||cape!=null)state.skinTextures=new SkinTextures(
                skin==null?base.body():new AssetInfo.TextureAssetInfo(skin,skin),
                cape==null?base.cape():new AssetInfo.TextureAssetInfo(cape,cape),base.elytra(),base.model(),base.secure());
    }
}
