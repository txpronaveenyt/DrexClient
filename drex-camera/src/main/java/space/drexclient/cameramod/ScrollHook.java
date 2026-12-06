package space.drexclient.cameramod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import space.drexclient.menu.DrexCamera;
@Mixin(targets="net.minecraft.class_312",remap=false)
abstract class ScrollHook {
    @Inject(method="method_1598(JDD)V",at=@At("HEAD"),cancellable=true)
    private void drexScroll(long window,double horizontal,double vertical,CallbackInfo ci){
        if(DrexCamera.scroll(vertical))ci.cancel();
    }
}
