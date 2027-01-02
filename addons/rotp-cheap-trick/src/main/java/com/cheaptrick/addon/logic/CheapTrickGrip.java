package com.cheaptrick.addon.logic;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.data.CheapTrickData.Place;
import com.cheaptrick.addon.entity.BackSeat;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.util.CheapTrickDamage;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;

/**
 * Stands that take hold of the body. On a back it yields to nobody but its host's own Stand, and to that one only after ten
 * seconds, which cost a whole life. Loose, whoever has it in hand keeps it.
 */
public final class CheapTrickGrip {
    static final int PULL_TICKS = 200;
    private static final int BITE_TICKS = 10;

    private CheapTrickGrip() {}

    /** Both sides: with nothing before it, a player's Stand reaches for the player's back. */
    @Nullable
    public static LivingEntity onOwnBack(StandEntity stand, LivingEntity user) {
        if (!(user instanceof Player)) {
            return null;
        }
        List<CheapTrickEntity> bodies = user.level().getEntitiesOfClass(CheapTrickEntity.class,
                user.getBoundingBox().inflate(user.getBbWidth()), body -> body.host() == user);
        return bodies.isEmpty() ? null : bodies.getFirst();
    }

    static boolean isHeld(CheapTrickEntity body) {
        return LivingComponentGrab.getEntityGrabbing(body) != null;
    }

    static void letGo(@Nullable CheapTrickEntity body) {
        LivingEntity holder = body == null ? null : LivingComponentGrab.getEntityGrabbing(body);
        if (holder != null) {
            holder.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(null);
        }
    }

    /** One tick of the body on this back. A pull that ends begins anew the next time. */
    static void tick(MinecraftServer server, LivingEntity host, CheapTrickEntity body) {
        LivingEntity holder = LivingComponentGrab.getEntityGrabbing(body);
        if (holder != null && !(StandUtil.getStandUser(holder) == host && reaches(holder, body))) {
            letGo(body);
            holder = null;
        }
        if (holder == null) {
            body.pulledTicks = 0;
            return;
        }
        body.pulledTicks++;
        if (body.pulledTicks % BITE_TICKS == 0) {
            CheapTrickDamage.tear(host, (float) BITE_TICKS / PULL_TICKS);
        }
        if (body.pulledTicks >= PULL_TICKS && CheapTrickData.get(server).isCarrier(host.getUUID())) {
            body.pulledTicks = 0;
            Place seat = new Place(host.level().dimension(), BackSeat.on(host));
            CheapTrickManager.leaveBack(server, host, CheapTrickHunt.tornFrom(seat, host, null, CheapTrickManager.now(server)));
        }
    }

    /** A Stand steered from afar may walk away from the back. */
    private static boolean reaches(LivingEntity holder, CheapTrickEntity body) {
        double reach = holder.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) + 1;
        return body.getBoundingBox().distanceToSqr(holder.getEyePosition()) <= reach * reach;
    }

    /** On a back nobody moves it, takes it or holds it but its host. */
    public static final class Clinging implements PowerEffectImmunity.Provider {
        @Override
        public PowerEffectImmunity.Mode mode() {
            return PowerEffectImmunity.Mode.VOID;
        }

        @Override
        public boolean protects(Entity entity) {
            return entity instanceof CheapTrickEntity body && body.host() != null;
        }

        @Override
        public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
            boolean moves = query.kind() == PowerEffectImmunity.Kind.CONTROL || query.kind() == PowerEffectImmunity.Kind.DISPLACEMENT;
            LivingEntity by = query.sourceUser() == null ? null : StandUtil.getStandUser(query.sourceUser());
            return moves && by != ((CheapTrickEntity) query.target()).host() ? PowerEffectImmunity.Verdict.VOID
                    : PowerEffectImmunity.Verdict.PASS;
        }

        @Override
        public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) {
            return test(query);
        }
    }
}
