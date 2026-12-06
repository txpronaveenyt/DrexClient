package space.drexclient.cosmetics;
import space.drexclient.wardrobe.*;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityRenderer.class)
abstract class WardrobeRenderer extends LivingEntityRenderer<AbstractClientPlayerEntity,PlayerEntityModel<AbstractClientPlayerEntity>>{
    WardrobeRenderer(EntityRendererFactory.Context context,PlayerEntityModel<AbstractClientPlayerEntity> model,float shadow){super(context,model,shadow);}
    @Inject(method="<init>",at=@At("RETURN"))
    private void drexLayers(EntityRendererFactory.Context context,boolean slim,CallbackInfo ci){addFeature(new WardrobeLayer(this));}
}
