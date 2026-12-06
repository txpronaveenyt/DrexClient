package space.drexclient.cosmetics;
import space.drexclient.wardrobe.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.model.ModelPart;
import net.minecraft.util.Arm;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(PlayerEntityModel.class) abstract class SwingPose {
@Inject(method="setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V",at=@At("TAIL")) private void drexSwing(net.minecraft.entity.LivingEntity player,float limb,float amount,float age,float yaw,float pitch,CallbackInfo ci){
SharedWardrobe.Look l=SharedWardrobe.get(player.getUuid());if(l==null)return;PlayerEntityModel pose=(PlayerEntityModel)(Object)this;
if(EmotePose.apply(pose,l)){
pose.rightSleeve.copyTransform(pose.rightArm);
pose.leftSleeve.copyTransform(pose.leftArm);
pose.jacket.copyTransform(pose.body);
pose.hat.copyTransform(pose.head);
pose.rightPants.copyTransform(pose.rightLeg);
pose.leftPants.copyTransform(pose.leftLeg);
return;
}
float t=player.handSwingProgress;if(t<=0||!player.getMainHandStack().isEmpty())return;
String style=l.items.get("fist");if(style==null)return;
PlayerEntityModel model=(PlayerEntityModel)(Object)this;boolean right=player.getMainArm()==Arm.RIGHT;ModelPart arm=right?model.rightArm:model.leftArm;
float wave=(float)Math.sin(t*Math.PI);arm.roll+=(right?1:-1)*wave*(style.equals("spark")?.7f:.32f);arm.pitch-=wave*(style.equals("flare")?.85f:.4f);
}
}