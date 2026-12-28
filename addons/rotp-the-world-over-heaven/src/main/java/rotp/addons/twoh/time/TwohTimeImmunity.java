package rotp.addons.twoh.time;

import java.util.Objects;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohLightningBolt;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Question;
import rotp.core.api.timestop.TimeStopAwareness;
import rotp.core.api.timestop.TimeStopAwarenessProviders;
import rotp.core.api.timestop.TimeStopEntityMovementAuthorizers;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class TwohTimeImmunity {
    private static final ResourceLocation SOURCE = TheWorldOverHeavenAddon.id("time_immunity");
    private static BooleanSupplier enabled = () -> true;

    private TwohTimeImmunity() {}

    public static void register() {
        TimeStopEntityMovementAuthorizers.register(SOURCE, entity -> isImmuneHolder(entity) && entity instanceof Player);
        TimeStopAwarenessProviders.register(SOURCE,
                player -> isImmuneHolder(player) ? TimeStopAwareness.FULL : TimeStopAwareness.NONE);
        TimeEraseWitnesses.register(SOURCE,
                (witness, eraser, question) -> witness != eraser && isImmuneHolder(witness),
                TimeEraseWitnesses.Question.SEES_ERASER, TimeEraseWitnesses.Question.KEEPS_PLACE,
                TimeEraseWitnesses.Question.ACTS_FREELY);
        TimeImmunities.register(SOURCE, (entity, question, rewindPoint) -> isImmuneHolder(entity)
                || question == Question.EXEMPT_FROM_REWIND && isOnItsWay(entity));
        UsersAway.register();
        TimeImmunities.registerRewindEntities(SOURCE, (level, id, rewindPoint) -> isOn() && UsersAway.has(level.getServer(), id));
        HitAnswerExemptions.register(TheWorldOverHeavenAddon.id("hit_answer_exemption"), (victim, source) ->
                TwohConfig.enabled() && (holder(StandNullificationEvent.standUserOf(source.getEntity())) != null
                        || holder(StandNullificationEvent.standUserOf(source.getDirectEntity())) != null
                        || source.typeHolder().unwrapKey().map(key -> key.location().getNamespace().equals(
                                TheWorldOverHeavenAddon.MOD_ID)).orElse(false)));
    }

    public static BooleanSupplier setEnabled(BooleanSupplier setting) {
        var previous = enabled;
        enabled = Objects.requireNonNull(setting);
        return previous;
    }

    public static @Nullable Player holder(@Nullable Entity entity) {
        Player player = entity instanceof Player owner ? owner
                : entity instanceof StandEntity stand && TheWorldOverHeavenAddon.STAND_ID.equals(stand.getStandType())
                        && stand.getUser() instanceof Player owner ? owner : null;
        return player != null && player.level() == entity.level() && player.isAlive() && entity.isAlive()
                && TheWorldOverHeavenAddon.isTwoh(player) ? player : null;
    }

    static boolean isImmuneHolder(Entity entity) {
        return isOn() && holder(entity) != null;
    }

    /** A knife that somebody immune has thrown, or a lightning, which this Stand alone calls down. */
    private static boolean isOnItsWay(Entity entity) {
        return entity instanceof KnifeEntity knife ? isImmuneHolder(knife.getOwner()) : entity instanceof TwohLightningBolt && isOn();
    }

    private static boolean isOn() {
        return TwohConfig.enabled() && enabled.getAsBoolean();
    }
}
