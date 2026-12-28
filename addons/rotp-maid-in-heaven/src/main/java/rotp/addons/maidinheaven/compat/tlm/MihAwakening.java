package rotp.addons.maidinheaven.compat.tlm;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;

import rotp.addons.maidinheaven.config.MihConfig;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.addons.maidinheaven.ops.MihMilestones;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;

/**
 * Revision 3 (owner, 2026-11-25): a TLM maid whose owner, online at that moment, holds one of the theWorldStands
 * awakens as Whitesnake with probability theWorldAwakensWhitesnake when a random mob roll gives her a Stand. Every other
 * mob, an offline owner, a banned Whitesnake or one a player holds (uniqueness rule 1) keeps the roll. Stand-bearing
 * Creatures' roll asks it through compat.mwp.MihMwpCompat (every random mob route); discs never pass through a roll.
 */
public final class MihAwakening {
    public static final ResourceLocation WHITESNAKE =
            ResourceLocation.fromNamespaceAndPath("rotp_whitesnake", "whitesnake");

    private MihAwakening() {}

    /** Resolve before impact damage or virus application. The Arrow user need not own the maid. */
    public static boolean tryArrow(Entity shooter, Entity target) {
        if (MihConstitution.restab(target)) return true;
        if (!(shooter instanceof ServerPlayer player) || !(target instanceof LivingEntity maid)
                || !TlmHooks.isMaid(maid) || !MaidInHeavenAddon.isActive()
                || !maid.isAlive() || StandUtil.isEntityStandUser(maid)
                || !MihConfig.isTheWorld(MihMaids.standIdOf(player))) {
            return false;
        }
        StandType snake = StandType.getAllEnabledStands().filter(type -> WHITESNAKE.equals(type.getId()))
                .findFirst().orElse(null);
        if (snake == null || StandUtil.isStandBanned(snake, false) || held(player.serverLevel().getServer())) {
            return false;
        }
        if (!StandPowerTransitions.insert(PowerClass.STAND.attachGet(maid), new StandInstance(snake)).applied()) {
            return false;
        }
        StandArrowItem.triggerArrowHitCriteria(java.util.Optional.of(player), maid, true);
        MihMilestones.award(player, "egg");
        MihConstitution.awakened(maid, player.getUUID());
        return true;
    }

    private static boolean held(MinecraftServer server) {
        if (PlayerStandRegistry.get(server).snapshot().holdings().values().stream()
                .anyMatch(holding -> holding.heldIds(true).anyMatch(WHITESNAKE::equals))) {
            return true;
        }
        if (rotp.core.subsystems.ServerDuplicateCounter.StandHolders.get(server).heldStands().containsValue(WHITESNAKE)
                || server.getPlayerList().getPlayers().stream().anyMatch(MihAwakening::carriesSnake)) {
            return true;
        }
        for (var level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof net.minecraft.world.entity.Mob mob && mob.isAlive() && carriesSnake(mob)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean carriesSnake(LivingEntity entity) {
        return StandSlots.powers(entity).stream().anyMatch(power ->
                power.getStandInstance().map(s -> WHITESNAKE.equals(s.getStandId())).orElse(false)
                        || WHITESNAKE.equals(power.reservedStandDuringLoan()));
    }

    /** The Stand she gets: Whitesnake when the rule holds, else {@code rolled}. */
    @Nullable
    public static StandType adjust(LivingEntity mob, @Nullable StandType rolled, MobStandSource source,
            RandomSource random) {
        if (!(mob instanceof OwnableEntity maid) || !TlmHooks.isMaid(mob) || mob.level().isClientSide()) {
            return rolled;
        }
        MinecraftServer server = mob.getServer();
        UUID ownerId = maid.getOwnerUUID();
        ServerPlayer owner = server != null && ownerId != null ? server.getPlayerList().getPlayer(ownerId) : null;
        if (owner == null || !MihConfig.isTheWorld(MihMaids.standIdOf(owner))) {
            return rolled;
        }
        StandType whitesnake = StandType.getAllEnabledStands()
                .filter(stand -> WHITESNAKE.equals(stand.getId()))
                .findFirst()
                .orElse(null);
        if (whitesnake == null || whitesnake == rolled || StandUtil.isStandBanned(whitesnake, false)
                || !StandUniquenessApi.canMobGain(server, WHITESNAKE, source)) {
            return rolled;
        }
        double chance = MihConfig.theWorldAwakensWhitesnake();
        return chance > 0.0D && (chance >= 1.0D || random.nextDouble() < chance) ? whitesnake : rolled;
    }
}
