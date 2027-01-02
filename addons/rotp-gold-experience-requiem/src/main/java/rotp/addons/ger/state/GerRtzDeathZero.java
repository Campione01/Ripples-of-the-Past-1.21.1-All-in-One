package rotp.addons.ger.state;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.core.api.entity.LivingRevivalBlockers;
import rotp.core.api.entity.LivingRevivalKind;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.power.OutsideForces;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The owner, R778: whoever would die with the mark set is returned to zero by it, without a key and before anything else
 * saves them, also before Requiem's own answer to the blow. The zero is that of the key, but its user goes back to where
 * they stood at the mark, for the place they die at would kill them again. It can happen only at the end of the tick; until
 * then nothing reaches them. If it does not happen, the same blow or death comes again, once, and the mark lets it pass.
 */
@EventBusSubscriber(modid = GoldExperienceRequiemAddon.MOD_ID)
public final class GerRtzDeathZero {
    /** How far below the world the game's void begins (Entity#checkBelowWorld). */
    private static final int VOID_BELOW_BLOCKS = 64;
    private static final float HELD_HEALTH = 1.0F;
    // Server thread only, and never longer than a tick.
    private static final Set<UUID> HELD = new HashSet<>();
    @Nullable private static UUID letPass;
    @Nullable private static HandedOn handedOn;

    /** A blow that comes again after a zero that did not happen. */
    private record HandedOn(DamageSource source, float amount) {}

    private GerRtzDeathZero() {}

    /** The end of a server can come before the end of its tick. */
    public static void clear() {
        HELD.clear();
    }

    /** @return whether they wait for their zero: then nothing may reach them */
    static boolean holds(LivingEntity body) {
        return !HELD.isEmpty() && HELD.contains(body.getUUID());
    }

    /** Whether this damage is that of the space below the world. Others borrow its type for damage of their own. */
    static boolean isTheVoid(LivingEntity body, DamageSource source) {
        return source.is(DamageTypes.FELL_OUT_OF_WORLD)
                && body.getY() < body.level().getMinBuildHeight() - VOID_BELOW_BLOCKS;
    }

    /** @return whether the mark answers this deadly blow, which must not land then */
    static boolean answersBlow(LivingEntity body, DamageSource source, float amount) {
        return body instanceof ServerPlayer user && begin(user, again -> {
            handedOn = new HandedOn(source, amount);
            try {
                again.hurt(source, amount);
            }
            finally {
                handedOn = null;
            }
        });
    }

    /**
     * Gives a blow that comes again the amount it had when it was held: the difficulty and whoever changes a blow at its
     * beginning would else count twice.
     *
     * @return whether it is one
     */
    static boolean resumes(LivingIncomingDamageEvent event) {
        if (handedOn == null || handedOn.source() != event.getSource() || !event.getEntity().getUUID().equals(letPass)) {
            return false;
        }
        event.setAmount(handedOn.amount());
        return true;
    }

    // After the death loop and Bites the Dust, which hold deaths of their own, and before the Saint's Corpse. A deadly blow
    // was answered before it landed: this is for what kills without one, and for a blow that took more than was foreseen.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer user)) {
            return;
        }
        DamageSource source = event.getSource();
        if (holds(user) || begin(user, again -> {
            again.setHealth(0.0F);
            again.die(source);
        })) {
            event.setCanceled(true);
            user.setHealth(HELD_HEALTH);
        }
    }

    private static boolean begin(ServerPlayer user, Consumer<ServerPlayer> otherwise) {
        UUID id = user.getUUID();
        if (id.equals(letPass) || OutsideForces.runsOwnCommand(user) || EntitySimulations.isSimulated(user)) {
            return false;
        }
        GerRtzMark mark = GerRtzRewindService.standingMark(user);
        GerReturnToZeroAbility skill = mark == null ? null : skillOf(user);
        if (skill == null || LivingRevivalBlockers.isBlocked(user, LivingRevivalKind.LETHAL_DAMAGE_RESCUE)) {
            return false;
        }
        ServerLevel level = user.server.getLevel(mark.dimension());
        if (level == null || !WorldHistory.runAtSafePoint(user.server, () -> settle(level, mark, skill, otherwise))) {
            return false;
        }
        HELD.add(id);
        return true;
    }

    /** Null while the skill is refused to them: by the Disabler, by a seal, during the evolution. */
    @Nullable
    private static GerReturnToZeroAbility skillOf(ServerPlayer user) {
        StandPower power = StandPower.get(user);
        return power != null
                && power.getAbility(GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME) instanceof GerReturnToZeroAbility skill
                && AbilityRefusals.refusal(skill, power) == null ? skill : null;
    }

    private static void settle(
            ServerLevel level, GerRtzMark mark, GerReturnToZeroAbility skill, Consumer<ServerPlayer> otherwise) {
        try {
            GerRtzZeroing.run(level, mark, skill, true);
        }
        finally {
            HELD.remove(mark.owner());
        }
        ServerPlayer user = mark.ownerIn(level);
        if (mark.isUsedUp() || user == null) {
            return;
        }
        UUID before = letPass;
        letPass = mark.owner();
        try {
            otherwise.accept(user);
        }
        finally {
            letPass = before;
        }
    }
}
