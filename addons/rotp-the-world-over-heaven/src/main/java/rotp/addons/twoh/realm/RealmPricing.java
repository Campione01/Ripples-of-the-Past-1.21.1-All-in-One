package rotp.addons.twoh.realm;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.FormKind;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;

public final class RealmPricing {
    private static final Quote FULL_PRICE = new Quote(1.0, Optional.empty());

    private RealmPricing() {}

    public record Quote(double factor, Optional<UUID> binding) {}

    /** Ordinary operations use their definition's realm price and a live entity target. */
    public static Quote quote(ServerPlayer caster, @Nullable Entity target, RealmPrice mode, boolean permanent) {
        return target instanceof ItemEntity ? FULL_PRICE : quoteEntity(caster, target, mode, permanent);
    }

    /** Applies to the creation term. An item entity may be the source of a discounted entity conversion. */
    public static Quote formCreation(ServerPlayer caster, @Nullable Entity source, FormKind result, boolean permanent) {
        return result.isEntity() ? quoteEntity(caster, source, RealmPrice.BOUND, permanent) : FULL_PRICE;
    }

    /** The factor for eligible caster-paid processes and REALM-scope world rules. */
    public static double processFactor(ServerPlayer caster) {
        return RealmHomeField.active(caster) ? TwohRealm.settings().soulCostFactor() : 1.0;
    }

    private static Quote quoteEntity(ServerPlayer caster, @Nullable Entity target, RealmPrice mode, boolean permanent) {
        if (mode == RealmPrice.NONE || target == null || !target.isAlive()) {
            return FULL_PRICE;
        }
        double factor = processFactor(caster);
        if (factor == 1.0) {
            return FULL_PRICE;
        }
        var session = TwohRealm.ownSessionId(caster);
        double quoted = OverwriteCost.realmFactor(mode, session.isPresent(), TwohRealm.isInsideOwnRealm(caster, target),
                permanent, factor);
        if (quoted == 1.0) {
            return FULL_PRICE;
        }
        return new Quote(quoted, mode == RealmPrice.BOUND ? session : Optional.empty());
    }
}
