package rotp.addons.twoh;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.block.BlockLooks;
import rotp.addons.twoh.overwrite.conversion.FormTable.Source;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.realm.RealmPricing;

/**
 * A change of form of blocks at their places that is only seen: what stands against it, what it costs and writing it. He need not
 * have owned what it shows, as with every other look. Server side.
 */
final class TwohBlockLooks {
    private TwohBlockLooks() {}

    /**
     * Two are equal when they would write the same for the same price.
     *
     * @param plan null unless the code is {@link Code#OK}
     */
    record Quote(Code code, long souls, @Nullable BlockLooks.Plan plan) {
        private Quote(Code refusal) {
            this(refusal, 0, null);
        }
    }

    /** @param source the block he aims at; the shape of the order says how much of what is around it goes with it */
    static Quote quote(ServerPlayer player, Resolution source, OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        if (source.code() != Code.OK) return new Quote(source.code());
        Block look = order.result() == null ? null : order.result().block();
        if (look == null || source.position() == null || source.state() == null) return new Quote(Code.WRONG_TARGET);
        Code allowed = OverwriteAvailability.check(definition, TwohOverwriteView.objectFacts(source).availability(),
                TwohOverwriteView.rules(), order.magnitude(), order.option(), order.shape());
        if (allowed != Code.OK) return new Quote(allowed);
        var parts = TwohCorpseLimits.check(player, definition, new TwohCorpseLimits.Params(order.magnitude(),
                TwohCorpseLimits.lookVariant(Source.BLOCK, false), 1));
        if (parts.status() == TwohCorpseLimits.Status.DENY) return new Quote(TwohOverwriteChecks.corpseRefusal(parts));
        List<BlockPos> places = List.of(source.position());
        if (TwohBlockFormArea.multiple(order.shape())) {
            int radius = TwohBlockFormArea.radius(player, definition);
            if (radius == 0) return new Quote(Code.CORPSE_SPINE_AND_THREE_REQUIRED);
            places = TwohMaterialArea.select(player.serverLevel(), source.position(), source.state().getBlock(), order.shape(), radius);
        }
        var quote = BlockLooks.quote(player, places, look);
        if (quote.plan() == null) return new Quote(quote.code());
        double time = OverwriteCost.timeFactor(20L * TwohOverwritePlans.formSeconds(order), false);
        var realm = RealmPricing.ground(player, definition.realmPrice(), source.position(), order.permanent());
        return new Quote(Code.OK, TwohOverwriteView.cost().looks(quote.plan().things(), time,
                TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).times(realm.factor()).souls(), quote.plan());
    }

    /** @param quote of this very moment, with a plan */
    static boolean write(ServerPlayer player, Quote quote, TwohOverwriteOrder order) {
        return BlockLooks.write(player, order.id(), quote.plan(), quote.souls(), TwohOverwritePlans.formSeconds(order));
    }
}
