package rotp.addons.anubis.mob;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.WantedRule;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.strike.Stroke;

/** The blade in the hand of a creature, whatever sword it is and whatever creature. Server thread only. */
final class MobStrokes {
    private static final WantedRule NOBODY = (wielder, being) -> false;

    private MobStrokes() {}

    /** Whether it can make the moves of our antique sword, and is not left with the plain blows of another sword. */
    static boolean hasMoves(Wielder wielder) {
        return Hosts.kindOf(wielder.sword()).hasScabbard();
    }

    static Outcome start(Wielder wielder, HolderAct act, WantedRule wanted) {
        LivingEntity body = wielder.body();
        if (act != HolderAct.SLASH || hasMoves(wielder) || body.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
            return AnubisServices.moves().start(wielder, act, wanted);
        }
        // The blow of another sword is one of the body's own, and a villager knows none.
        Outcome able = AnubisServices.moves().check(wielder.holder(), act);
        if (able.done()) {
            body.swing(wielder.hand(), true);
            AnubisServices.strikes().slash(wielder, Stroke.SLASHES.getFirst().shape(), wanted);
        }
        return able;
    }

    /** One cut for nobody. */
    static void cutTheAir(Wielder wielder) {
        if (hasMoves(wielder)) {
            AnubisServices.moves().start(wielder, HolderAct.SLASH, NOBODY);
        } else {
            wielder.body().swing(wielder.hand(), true);
        }
    }

    static boolean isRunning(Wielder wielder) {
        return AnubisServices.moves().running(wielder) != null;
    }

    /** How long the next blow has to wait for this one. Our own moves know that themselves. */
    static int pauseAfterBlowTicks(Wielder wielder) {
        return hasMoves(wielder) ? 0 : Mth.ceil(20 / AnubisServices.strikes().profile(wielder).strokesPerSecond());
    }

    static double reachBlocks(Wielder wielder) {
        return AnubisServices.strikes().profile(wielder).reachBlocks();
    }

    /** As the strokes measure it: from the eyes to the skin of the other. */
    static double gapBlocks(LivingEntity from, LivingEntity to) {
        return Math.sqrt(to.getBoundingBox().distanceToSqr(from.getEyePosition()));
    }
}
