package rotp.addons.twoh.overwrite.worldeffects;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.stand.WorldEffects;

/** C8 dimension-effect targets, resolved and committed on the server thread. */
public final class WorldEffectOverwrites {
    public static final int CHARGE_TICKS = 40;

    private static volatile BooleanSupplier enabled = () -> true;

    private WorldEffectOverwrites() {}

    public static BooleanSupplier configure(BooleanSupplier allowWorldEffectOverwrite) {
        var previous = enabled;
        enabled = Objects.requireNonNull(allowWorldEffectOverwrite);
        return previous;
    }

    /** Called for a charge containing at least one world effect operation. */
    public static int chargeTicks(boolean mixed, int otherRequiredTicks) {
        return mixed ? Math.max(CHARGE_TICKS, otherRequiredTicks) : CHARGE_TICKS;
    }

    public enum Action {
        CANCEL("world_effect_cancel", 1200, 600),
        ALTER("world_effect_alter", 600, 300);

        private final ResourceLocation operationId;
        private final long timeCost;
        private final long otherCost;

        Action(String path, long timeCost, long otherCost) {
            operationId = TheWorldOverHeavenAddon.id(path);
            this.timeCost = timeCost;
            this.otherCost = otherCost;
        }

        public ResourceLocation id() {
            return operationId;
        }

        private long cost(WorldEffects.Type type) {
            return type.isTimeEffect() ? timeCost : otherCost;
        }
    }

    /** Bind from a server-owned page row. The key identifies an occurrence, including successive casts. */
    public record Lock(ResourceKey<Level> dimension, WorldEffects.Key key) {}

    public record Quote(Code code, long cost) {}

    private record Selection(@Nullable WorldEffects.Entry entry, Quote quote) {
        static Selection refused(Code code) {
            return new Selection(null, new Quote(code, 0));
        }
    }

    public static List<WorldEffects.Entry> list(ServerPlayer player) {
        if (!enabled.getAsBoolean()) {
            return List.of();
        }
        return WorldEffects.list(player.serverLevel()).stream().filter(entry -> otherOwner(player, entry)).toList();
    }

    public static Optional<WorldEffects.Entry> find(ServerPlayer player, Lock lock) {
        if (!enabled.getAsBoolean()) {
            return Optional.empty();
        }
        if (!player.serverLevel().dimension().equals(lock.dimension())) {
            return Optional.empty();
        }
        return WorldEffects.find(player.serverLevel(), lock.key()).filter(entry -> otherOwner(player, entry));
    }

    public static Quote quote(ServerPlayer player, Lock lock, Action action, double value) {
        return select(player, lock, action, value).quote();
    }

    private static Selection select(ServerPlayer player, Lock lock, Action action, double value) {
        if (!enabled.getAsBoolean()) {
            return Selection.refused(Code.DISABLED);
        }
        var current = find(player, lock).orElse(null);
        if (current == null) {
            return Selection.refused(Code.TARGET_LOST);
        }
        if (!Double.isFinite(value) || (action == Action.CANCEL && value != 0)) {
            return Selection.refused(Code.WRONG_TARGET);
        }
        var decision = TwohCorpseLimits.check(player, action.operationId, new TwohCorpseLimits.Params(value, "", 1));
        if (decision.status() == TwohCorpseLimits.Status.DENY) {
            return Selection.refused(Code.valueOf(decision.requirement().rejection().name()));
        }
        if (decision.status() == TwohCorpseLimits.Status.CLAMP) {
            return Selection.refused(Code.NO_PERMISSION);
        }
        if (action == Action.ALTER) {
            if (!current.canAlter() || !current.bounds().contains(value)) {
                return Selection.refused(Code.NO_PERMISSION);
            }
        } else {
            if (!current.canCancel()) {
                return Selection.refused(Code.NO_PERMISSION);
            }
            if (!inCancelRange(player, current)) {
                return Selection.refused(Code.OUT_OF_REACH);
            }
        }
        return new Selection(current, new Quote(Code.OK, action.cost(current.type())));
    }

    private static boolean otherOwner(ServerPlayer player, WorldEffects.Entry entry) {
        var owner = entry.owner();
        return owner == null || !owner.getUUID().equals(player.getUUID());
    }

    private static boolean inCancelRange(ServerPlayer player, WorldEffects.Entry entry) {
        var limits = TwohCorpseLimits.limitsFor(player, Action.CANCEL.operationId);
        if (limits.enabled("whole_dimension")) {
            return true;
        }
        // C8 exposes no position for the effect. The local tier uses the current owner's position.
        // Ownerless effects and owners outside this level have no local origin for this check.
        var owner = entry.owner();
        double radius = limits.number("max_radius", 32);
        return owner != null && owner.isAlive() && owner.level() == player.serverLevel()
                && player.distanceToSqr(owner) <= radius * radius;
    }

    /** The overwrite runtime checks the holder and global catalogue permissions before calling this. */
    public static ResultCode apply(ServerPlayer player, Lock lock, Action action, double value,
            ResourceLocation operationId, long expectedCost) {
        if (!action.id().equals(operationId)) {
            return ResultCode.REFUSED;
        }
        Selection before = select(player, lock, action, value);
        if (before.entry() == null) {
            return refusal(before.quote().code());
        }
        if (before.quote().cost() != expectedCost) {
            return ResultCode.REFUSED;
        }
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(player, operationId, null, expectedCost))
                .isCanceled()) {
            return ResultCode.REFUSED_PROTECTED;
        }

        // Pre listeners can move the caster, remove the selected occurrence, or change its bounds.
        Selection checked = select(player, lock, action, value);
        if (checked.entry() == null) {
            return refusal(checked.quote().code());
        }
        if (checked.quote().cost() != expectedCost) {
            return ResultCode.REFUSED;
        }
        if (!TwohSoulEnergy.trySpend(player, expectedCost)) {
            return ResultCode.NO_SOULS;
        }

        // Reserve once before the provider changes the world, then return the reservation on refusal.
        boolean applied = false;
        try {
            applied = switch (action) {
                case CANCEL -> checked.entry().cancel(player);
                case ALTER -> checked.entry().alter(player, value);
            };
        } finally {
            if (!applied) {
                TwohSoulEnergy.add(player, expectedCost);
            }
        }
        if (!applied) {
            return ResultCode.REFUSED;
        }
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, operationId, null, expectedCost));
        return ResultCode.SUCCESS;
    }

    private static ResultCode refusal(Code code) {
        return switch (code) {
            case TARGET_LOST -> ResultCode.TARGET_LOST;
            case OUT_OF_REACH -> ResultCode.OUT_OF_REACH;
            case DISABLED, CORPSE_PART_REQUIRED, CORPSE_SPINE_AND_THREE_REQUIRED, CORPSE_ALL_NINE_REQUIRED ->
                    ResultCode.REFUSED_PROTECTED;
            default -> ResultCode.REFUSED;
        };
    }
}
