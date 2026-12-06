package space.drexclient.cameramod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import space.drexclient.menu.DrexCamera;
@Mixin(targets="net.minecraft.class_1297",remap=false)
abstract class LookHook {
    @Inject(method="method_5872(DD)V",at=@At("HEAD"),cancellable=true)
    private void drexLook(double dx,double dy,CallbackInfo ci){
        if(DrexCamera.turn(this,dx,dy))ci.cancel();
    }
}
