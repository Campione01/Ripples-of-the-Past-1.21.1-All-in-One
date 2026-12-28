package rotp.addons.anubis.client.fx;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.client.render.OurModels;

/** When the jackal shows itself. In a sword that is not its own, small things bring no more of it than a shade. */
final class Jackals {
    private Jackals() {}

    /** For what weighs so much that it always comes. */
    static void comes(Mood mood, LivingEntity bearer, JackalScene scene) {
        mood.jackal().begin(scene, bearer, mood.wanted());
    }

    /** For what happens often: it has to have stayed away for a while. */
    static void mayCome(Mood mood, LivingEntity bearer, JackalScene scene) {
        if (mood.jackal().isRested()) {
            comes(mood, bearer, isItsOwn(bearer) ? scene : JackalScene.SHADE);
        }
    }

    /** Only on another sword: there is nothing on that itself by which one could know the spirit. */
    static void shade(Mood mood, LivingEntity bearer) {
        if (!isItsOwn(bearer)) {
            comes(mood, bearer, JackalScene.SHADE);
        }
    }

    /** A stroke of the sword. While it sleeps, the arm of its holder swings nothing but steel. */
    static void stroke(Mood mood, LivingEntity bearer) {
        if (mood.phase() != null && mood.jackal().comesWithStroke(bearer.getRandom())) {
            shade(mood, bearer);
        }
    }

    private static boolean isItsOwn(LivingEntity bearer) {
        InteractionHand hand = SwordHand.of(bearer);
        return hand != null && OurModels.isOurs(bearer.getItemInHand(hand));
    }
}
