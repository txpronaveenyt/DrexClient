package space.drexclient.cameramod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import space.drexclient.menu.DrexCamera;

@Mixin(targets="net.minecraft.class_757",remap=false)
abstract class FovHook {
    @Inject(method="method_3196(Lnet/minecraft/class_4184;FZ)F",at=@At("RETURN"),cancellable=true,require=0)
    private void drexFloat(CallbackInfoReturnable<Float> result){
        result.setReturnValue((float)DrexCamera.fov(result.getReturnValueF()));
    }
    @Inject(method="method_3196(Lnet/minecraft/class_4184;FZ)D",at=@At("RETURN"),cancellable=true,require=0)
    private void drexDouble(CallbackInfoReturnable<Double> result){
        result.setReturnValue(DrexCamera.fov(result.getReturnValueD()));
    }
}
