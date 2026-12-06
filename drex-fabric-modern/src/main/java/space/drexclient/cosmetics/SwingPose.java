package space.drexclient.cosmetics;
import space.drexclient.wardrobe.*;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.model.ModelPart;
import net.minecraft.util.Arm;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(PlayerEntityModel.class) abstract class SwingPose {
@Inject(method="setAngles(Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;)V",at=@At("TAIL")) private void drexSwing(PlayerEntityRenderState player,CallbackInfo ci){
SharedWardrobe.Look l=WardrobeLayer.states.get(player);if(l==null)return;PlayerEntityModel pose=(PlayerEntityModel)(Object)this;
if(EmotePose.apply(pose,l)){
return;
}
float t=player.handSwingProgress;if(t<=0||!(player.mainArm==Arm.RIGHT?player.rightHandItemState:player.leftHandItemState).isEmpty())return;
String style=l.items.get("fist");if(style==null)return;
PlayerEntityModel model=(PlayerEntityModel)(Object)this;boolean right=player.mainArm==Arm.RIGHT;ModelPart arm=right?model.rightArm:model.leftArm;
float wave=(float)Math.sin(t*Math.PI);arm.roll+=(right?1:-1)*wave*(style.equals("spark")?.7f:.32f);arm.pitch-=wave*(style.equals("flare")?.85f:.4f);
}
}