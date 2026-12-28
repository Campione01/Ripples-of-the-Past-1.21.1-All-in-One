package rotp.addons.anubis.will;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.core.api.entity.TargetContacts;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mechanics.KnockbackCollisionImpact;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * A holder's Stand that the sword works, whether it has the blade or not: in a fit whatever it does, and after the fit the rest of a
 * move the sword has begun. None of that is the holder's doing. So it goes past everybody the sword does not want, as the blade does
 * in their own hand, and it breaks nothing of the world around them. On a client no Stand is worked.
 */
final class WorkedStand {
    /** By the move, whom it was meant for. Only their id: whatever a weak map holds as a value it holds for good. */
    private static final Map<EntityActionInstance, UUID> MEANT_FOR = new WeakHashMap<>();
    /** Whom such Stands have struck since the last being moved. */
    private static final List<LivingEntity> STRUCK = new ArrayList<>();

    private WorkedStand() {}

    static void remember(EntityActionInstance move, LivingEntity prey) {
        MEANT_FOR.put(move, StandUtil.getStandUser(prey).getUUID());
    }

    static boolean is(StandEntity stand) {
        return inAFit(stand) != null || meantFor(stand) != null;
    }

    /** Whether the sword works this Stand now and what it does goes past this being or thing. A limb counts as its body. */
    static boolean passes(StandEntity stand, Entity other) {
        Wielder wielder = inAFit(stand);
        UUID meantFor = wielder == null ? meantFor(stand) : null;
        if (wielder == null && meantFor == null) {
            return false;
        }
        if (!(TargetContacts.owner(other) instanceof LivingEntity being)) {
            // What flies at the holder it may still strike out of the air.
            return !(other instanceof Projectile);
        }
        return wielder != null ? !Prey.wants(wielder, being) : !StandUtil.getStandUser(being).getUUID().equals(meantFor);
    }

    /** Null as well for a second one of theirs, such as Sheer Heart Attack: that goes on by itself as always. */
    @Nullable
    private static Wielder inAFit(StandEntity stand) {
        Grip grip = stand.getUser() instanceof ServerPlayer holder ? Grips.of(holder) : null;
        return grip != null && grip.phase() == WillPhase.FIT && StandUtil.getSummonedStand(stand.getUser()) == stand
                ? Wielders.of(stand.getUser()) : null;
    }

    @Nullable
    private static UUID meantFor(StandEntity stand) {
        EntityActionInstance move = stand.level().isClientSide() ? null : LivingComponentAction.getCurEntityAction(stand);
        return move == null ? null : MEANT_FOR.get(move);
    }

    static void hasStruck(LivingEntity being) {
        STRUCK.add(being);
    }

    /**
     * Whom a heavy punch throws the core makes burst at the wall they come to, and that may be long after the move. It arms them only
     * after the blow, so this comes after it too, before anybody moves again.
     */
    static void disarmThrown() {
        if (STRUCK.isEmpty()) {
            return;
        }
        for (LivingEntity struck : STRUCK) {
            KnockbackCollisionImpact impact = StandUtil.getStandUser(struck).getExistingDataOrNull(ModDataAttachmentTypes.KB_IMPACT);
            if (impact != null) {
                impact.reset();
            }
        }
        STRUCK.clear();
    }
}
