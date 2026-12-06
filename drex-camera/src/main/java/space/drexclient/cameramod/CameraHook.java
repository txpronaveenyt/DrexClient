package space.drexclient.cameramod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import space.drexclient.menu.DrexCamera;

@Mixin(targets="net.minecraft.class_4184",remap=false)
abstract class CameraHook {
    @Shadow protected abstract void method_19325(float yaw,float pitch);
    @Shadow protected abstract void method_19327(double x,double y,double z);
    @Shadow public abstract float method_19329();
    @Shadow public abstract float method_19330();
    @Inject(method="method_19321",at=@At("RETURN"))
    private void drexCamera(CallbackInfo ci){
        double[] p=DrexCamera.frame(this,method_19330(),method_19329());
        if(p!=null){method_19325((float)p[3],(float)p[4]);method_19327(p[0],p[1],p[2]);}
    }
}
