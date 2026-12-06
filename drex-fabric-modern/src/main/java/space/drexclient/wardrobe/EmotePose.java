package space.drexclient.wardrobe;

import net.minecraft.client.render.entity.model.PlayerEntityModel;
import space.drexclient.wardrobe.SharedWardrobe;

public final class EmotePose {
    public static boolean apply(PlayerEntityModel model, SharedWardrobe.Look look) {
        long remaining = look.emoteUntil - System.currentTimeMillis();
        if (remaining <= 0 || look.emote == null) return false;
        float seconds = Math.max(0, 6 - remaining / 1000f);
        float blend = Math.min(1, Math.min(seconds * 3, remaining / 350f));
        blend *= blend * (3 - 2 * blend);
        float sway = (float)Math.sin(seconds * 4);
        float beat = (float)Math.sin(seconds * 8);
        switch (look.emote) {
            case "smile":
                model.rightArm.pitch -= 2.65f * blend;
                model.rightArm.roll += (.30f + .34f * beat) * blend;
                model.head.roll += .12f * blend;
                break;
            case "heart":
                float bow = blend * (.52f - .46f * (float)Math.cos(seconds * 2.1));
                model.body.pitch += .64f * bow;
                model.head.pitch += .42f * bow;
                model.rightArm.pitch -= .84f * bow;
                model.rightArm.yaw -= .65f * bow;
                break;
            case "star":
                model.leftArm.pitch -= (2.6f + .24f * sway) * blend;
                model.rightArm.pitch -= (2.6f + .24f * sway) * blend;
                model.leftArm.roll -= .38f * blend;
                model.rightArm.roll += .38f * blend;
                model.head.pitch -= .16f * blend;
                break;
            case "flame":
                model.body.yaw += .48f * sway * blend;
                model.leftArm.pitch -= (.8f + .75f * sway) * blend;
                model.rightArm.pitch -= (.8f - .75f * sway) * blend;
                model.leftLeg.pitch += .23f * blend;
                break;
            case "rainbow":
                model.body.roll += .22f * sway * blend;
                model.head.yaw += .32f * sway * blend;
                model.leftArm.roll -= (.64f + .47f * sway) * blend;
                model.rightArm.roll += (.64f - .47f * sway) * blend;
                model.leftLeg.pitch += .45f * sway * blend;
                model.rightLeg.pitch -= .45f * sway * blend;
                break;
            default: return false;
        }
        return true;
    }
}
