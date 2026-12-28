package rotp.addons.twoh.realm;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;

public final class RealmPricing {
    public static final Quote FULL_PRICE = new Quote(1.0, Optional.empty());

    private RealmPricing() {}

    /**
     * @param factor  the share of the price that is paid
     * @param binding the arena that what is written ends with, also when all of the price is paid; empty when it lasts
     */
    public record Quote(double factor, Optional<UUID> binding) {
        /** This share of a price, rounded up as every price is; both in souls. */
        public long of(long souls) {
            return OverwriteCost.share(souls, factor);
        }
    }

    /**
     * What is over at once, and a state of a being or a thing. A drop has no share in what is over at once.
     *
     * @param permanent the answer that it does not end with his arena
     */
    public static Quote quote(ServerPlayer caster, @Nullable Entity target, RealmPrice mode, boolean permanent) {
        return target instanceof ItemEntity && mode != RealmPrice.BOUND ? FULL_PRICE : quoteEntity(caster, target, mode, permanent);
    }

    /**
     * A change of things, stacks or forms. Blocks that stay blocks have {@link #ground}.
     *
     * @param mode      of the definition: what is over at once has its share of the price here, on a drop too
     * @param body      the being, thing or drop it is written on; null for a block and for what he has on him
     * @param block     the block it is written on; null for everything else
     * @param permanent the answer that it does not end with his arena
     */
    public static Quote written(ServerPlayer caster, RealmPrice mode, @Nullable Entity body, @Nullable BlockPos block,
            boolean permanent) {
        return body != null ? quoteEntity(caster, body, mode, permanent) : quoteInside(caster, mode, permanent,
                arena -> block == null || TwohRealm.containsRulePosition(caster.serverLevel(), block, arena));
    }

    /**
     * A change of blocks that stay blocks. In his arena they go with the ground, so there it ends with the arena whatever he answers,
     * and only the price goes by that.
     *
     * @param mode      of the definition
     * @param block     the block it is written on, or the empty place it fills
     * @param permanent the answer that he pays the full price
     */
    public static Quote ground(ServerPlayer caster, RealmPrice mode, BlockPos block, boolean permanent) {
        var share = written(caster, mode, null, block, false);
        return permanent && mode == RealmPrice.BOUND ? new Quote(1.0, share.binding()) : share;
    }

    /** The factor for eligible caster-paid processes and REALM-scope world rules. */
    public static double processFactor(ServerPlayer caster) {
        return RealmHomeField.active(caster) ? TwohRealm.settings().soulCostFactor() : 1.0;
    }

    private static Quote quoteEntity(ServerPlayer caster, @Nullable Entity target, RealmPrice mode, boolean permanent) {
        if (target == null || !target.isAlive()) {
            return FULL_PRICE;
        }
        return quoteInside(caster, mode, permanent, arena -> TwohRealm.isInsideOwnRealm(caster, target));
    }

    private static Quote quoteInside(ServerPlayer caster, RealmPrice mode, boolean permanent, Predicate<UUID> inside) {
        double factor = mode == RealmPrice.NONE ? 1.0 : processFactor(caster);
        if (factor == 1.0) {
            return FULL_PRICE;
        }
        var session = TwohRealm.ownSessionId(caster);
        double quoted = OverwriteCost.realmFactor(mode, session.isPresent(), session.filter(inside).isPresent(), permanent, factor);
        if (quoted == 1.0) {
            return FULL_PRICE;
        }
        return new Quote(quoted, mode == RealmPrice.BOUND ? session : Optional.empty());
    }
}
