package rotp.addons.whitesnake.standdisc;

import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandProgression;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_playerwrapper.EntityAsPlayerWrapper;
import rotp.core.util.functions.ItemUtil;
import rotp.core.util.mod.LogOnce;

import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.disc.StandDiscAuthorityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Whitesnake takes a Stand out as the core's ordinary Stand disc, which anybody can take in, as in 1.16. The progress
 * stays with the one it was taken from. Before R775 a disc was bound to its owner; what that left behind is settled here.
 */
public final class StandDiscService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private StandDiscService() {}

    /** Server: the target's Stand onto a disc for the recipient, or a refusal that changed nothing. */
    public static Result extractTo(
            LivingEntity target, LivingEntity recipient) {
        LivingEntity owner = normalizeTarget(target);
        if (owner == null || recipient == null) {
            return Result.of(Status.INVALID_TARGET);
        }
        if (owner.level().isClientSide()
                || recipient.level().isClientSide()) {
            return Result.of(Status.NOT_SERVER_SIDE);
        }

        StandPower ownerPower = StandPower.get(owner);
        StandInstance current = ownerPower != null
                ? ownerPower.getStandInstance().orElse(null)
                : null;
        if (current == null || !current.standExists()) {
            return Result.of(Status.NO_STAND);
        }

        ResourceLocation standId = current.getStandId();
        ItemStack disc = StandDiscItem.withStand(current);
        if (hasRoom(recipient)) {
            StandPowerTransitions.Result transition =
                    StandPowerTransitions.extract(ownerPower, standId);
            if (!transition.applied()) {
                return Result.of(
                        fromTransition(transition.status()));
            }
            // 1.16 putOutStand: the Stand on the disc stays taken
            StandDiscItem.markPutOut(owner, disc);
            ItemUtil.giveItemTo(recipient, disc, true);
            return Result.of(Status.APPLIED);
        }

        // As the core's StandDiscEject: a full Creative inventory would destroy the disc and a mod may refuse the
        // item entity, so without room the disc is in the world before the Stand leaves.
        StandDiscItem.markPutOut(owner, disc);
        ItemEntity dropped = ItemUtil.dropAt(recipient, disc);
        if (!recipient.level().addFreshEntity(dropped)) {
            StandDiscItem.takePutOut(owner, disc);
            return Result.of(Status.CORE_TRANSITION_FAILED);
        }
        StandPowerTransitions.Result transition =
                StandPowerTransitions.extract(ownerPower, standId);
        if (!transition.applied()) {
            dropped.discard();
            StandDiscItem.takePutOut(owner, dropped.getItem());
            return Result.of(fromTransition(transition.status()));
        }
        return Result.of(Status.APPLIED);
    }

    /** Server: gives a disc whose Stand is nowhere else any more: into a free slot, else to the recipient's feet. */
    static void handTo(LivingEntity recipient, ItemStack disc) {
        if (hasRoom(recipient)) {
            ItemUtil.giveItemTo(recipient, disc, true);
        }
        else {
            recipient.level().addFreshEntity(ItemUtil.dropAt(recipient, disc));
        }
    }

    private static boolean hasRoom(LivingEntity recipient) {
        Player holder = switch (recipient) {
            case Player player -> player;
            case EntityAsPlayerWrapper wrapper -> wrapper.asPlayer();
            default -> null;
        };
        return holder != null && holder.getInventory().getFreeSlot() >= 0;
    }

    /**
     * Server: ends the reserve an older version made for the owner of this disc, which would refuse everybody else. Call
     * it before the disc is taken in. A disc made since has none, and nothing happens.
     */
    public static void releaseOldReserve(
            @Nullable MinecraftServer server, ItemStack disc) {
        if (server != null) {
            StandDiscAuthorityData.get(disc).ifPresent(data ->
                    StandUniquenessApi.release(server, data.ownerId(),
                            oldReservationKey(data.extractionId())));
        }
    }

    /**
     * Server: gives a player back the progress an older version kept apart while the Stand was on a disc, and frees them.
     * Nothing for a player without such a state. A Stand that is not registered now keeps its state for a later login.
     */
    public static void settleOldLoss(ServerPlayer player) {
        StandDiscLossState state =
                WhitesnakeAddon.standDiscState(player);
        UUID extractionId = state.extractionId().orElse(null);
        ResourceLocation standId = state.standId().orElse(null);
        if (extractionId == null || standId == null) {
            return;
        }
        if (StandType.fromId(standId) == null) {
            LogOnce.warn(LOGGER, standId, "{} is not registered, its progress from an old disc is kept for later",
                    standId);
            return;
        }

        try {
            StandPower power = PowerClass.STAND.attachGet(player);
            state.progression(extractionId, standId).ifPresent(kept ->
                    StandProgression.raiseTo(power, standId, kept));
            // a death without a Stand on hand starts the awakening anew
            if (!power.userStandAwakeningState.hadStandBefore) {
                state.awakening(extractionId, standId).ifPresent(
                        power.userStandAwakeningState::deserializeNBT);
                power.userStandAwakeningState.sync(player);
            }
        } catch (RuntimeException exception) {
            LogOnce.error(LOGGER, standId, "The progress of {} from an old disc could not be put back",
                    standId, exception);
            return;
        }
        StandUniquenessApi.release(player.getServer(), player.getUUID(),
                oldReservationKey(extractionId));
        state.restore(extractionId, standId);
    }

    @Nullable
    public static LivingEntity normalizeTarget(LivingEntity target) {
        if (target == null) {
            return null;
        }
        LivingEntity normalized = StandUtil.getStandUser(target);
        return normalized != null && normalized.isAlive()
                ? normalized
                : null;
    }

    private static Status fromTransition(
            StandPowerTransitions.Status status) {
        if (status == StandPowerTransitions.Status.NO_STAND) {
            return Status.NO_STAND;
        }
        if (status
                == StandPowerTransitions.Status.SOURCE_MISMATCH) {
            return Status.STAND_MISMATCH;
        }
        return Status.CORE_TRANSITION_FAILED;
    }

    /** The core's uniqueness rule refused the target, player or creature, this Stand: somebody else, of either kind, has it. */
    public static boolean heldByAnotherPlayer(
            StandPowerTransitions.Status status,
            LivingEntity target,
            ResourceLocation standId) {
        return status == StandPowerTransitions.Status.VETOED
                && !StandUniquenessApi.canGain(target, standId);
    }

    private static String oldReservationKey(UUID extractionId) {
        return WhitesnakeAddon.MOD_ID + ":disc/" + extractionId;
    }

    public enum Status {
        APPLIED,
        NOT_SERVER_SIDE,
        INVALID_TARGET,
        NO_STAND,
        STAND_MISMATCH,
        CORE_TRANSITION_FAILED
    }

    public record Result(Status status) {
        public Result {
            if (status == null) {
                throw new IllegalArgumentException(
                        "Stand-disc result status must not be null");
            }
        }

        public boolean applied() {
            return status == Status.APPLIED;
        }

        private static Result of(Status status) {
            return new Result(status);
        }
    }
}
