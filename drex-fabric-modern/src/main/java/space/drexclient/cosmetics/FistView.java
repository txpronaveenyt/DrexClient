package space.drexclient.cosmetics;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import net.minecraft.util.math.RotationAxis;
import space.drexclient.wardrobe.SharedWardrobe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
abstract class FistView {
    @Inject(method="renderArmHoldingItem",at=@At("HEAD"))
    private void drexFist(MatrixStack m,net.minecraft.client.render.command.OrderedRenderCommandQueue buffers,int light,float equip,float swing,Arm arm,CallbackInfo callback){
        var player=MinecraftClient.getInstance().player;
        if(player==null||swing<=0||!player.getMainHandStack().isEmpty())return;
        var look=SharedWardrobe.get(player.getUuid());
        String style=look==null?null:look.items.get("fist");
        if(style==null)return;
        float wave=(float)Math.sin(swing*Math.PI),side=arm==Arm.RIGHT?1:-1;
        m.translate(side*wave*.035,-wave*.035,-wave*("flare".equals(style)?.14:.07));
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side*wave*("spark".equals(style)?18:8)));
    }
}
