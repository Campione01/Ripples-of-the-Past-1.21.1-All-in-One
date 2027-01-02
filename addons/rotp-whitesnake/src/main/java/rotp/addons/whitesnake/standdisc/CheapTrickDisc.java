package rotp.addons.whitesnake.standdisc;

import javax.annotation.Nullable;

import com.cheaptrick.addon.api.CheapTricks;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * Cheap Trick sits on somebody's back and in no Stand slot, so Whitesnake asks its add-on, when there is one. Null is
 * nobody's back.
 */
public final class CheapTrickDisc {
    private static final String CHEAP_TRICK = "cheaptrickaddon";
    /** How far its body on a back can be from the host's own box. */
    private static final double ON_THE_BACK = 1.0D;

    private CheapTrickDisc() {}

    private static boolean isLoaded() {
        return ModList.get().isLoaded(CHEAP_TRICK);
    }

    /** Both sides: whether this is Cheap Trick itself, on a back or loose. */
    public static boolean isBody(@Nullable Entity entity) {
        return isLoaded() && CheapTricks.isBody(entity);
    }

    /** Both sides: whether this is Cheap Trick itself or somebody who carries it. */
    public static boolean isAt(@Nullable LivingEntity target) {
        if (target == null || !isLoaded()) {
            return false;
        }
        if (CheapTricks.isBody(target)) {
            return true;
        }
        // a client is not told who carries it, but it has the body there
        return !target.level().isClientSide() ? CheapTricks.isCarriedBy(target)
                : !target.level().getEntities(target, target.getBoundingBox().inflate(ON_THE_BACK),
                        entity -> CheapTricks.hostOf(entity) == target).isEmpty();
    }

    /**
     * Server: Cheap Trick off this back, or this body of it, onto a disc for the recipient. Its host is not hurt and keeps
     * the Stand of their own. False when it is not there: nothing has changed.
     */
    public static boolean takeTo(LivingEntity hostOrBody, LivingEntity recipient) {
        ItemStack disc = isLoaded() ? CheapTricks.takeDisc(hostOrBody) : ItemStack.EMPTY;
        if (disc.isEmpty()) {
            return false;
        }
        StandDiscService.handTo(recipient, disc);
        return true;
    }
}
