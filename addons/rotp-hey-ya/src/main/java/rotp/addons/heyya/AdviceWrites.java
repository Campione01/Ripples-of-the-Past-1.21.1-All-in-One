package rotp.addons.heyya;

import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

import static rotp.addons.heyya.AdviceState.*;
import static rotp.core.api.overwrite.OperationSchema.Intent.BENEFICIAL;
import static rotp.core.api.overwrite.OperationSchema.Intent.HOSTILE;
import static rotp.core.api.overwrite.OperationSchema.SelfAccess.DIRECT;
import static rotp.core.api.overwrite.SubjectRef.Kind.*;
import static rotp.core.api.overwrite.RestoreOutcome.*;

final class AdviceWrites extends HeyYaWrite {
    private static final Set<SubjectRef.Kind> PLAYERS = Set.of(SELF, PLAYER);
    private static final Set<SubjectRef.Kind> RECIPIENTS = Set.of(SELF, PLAYER, MOB);

    AdviceWrites(String path) {
        super(path, modes(path.equals("borrowed_cheer")));
    }

    private static Map<String, OperationSchema.Mode> modes(boolean borrowed) {
        var offer = mode(PLAYERS, BENEFICIAL, DIRECT);
        var remove = mode(PLAYERS, HOSTILE, DIRECT);
        return borrowed ? Map.of("refresh", mode(RECIPIENTS, BENEFICIAL, DIRECT),
                "end", mode(RECIPIENTS, HOSTILE, DIRECT), "refresh_hint", offer, "clear_hint", remove)
                : Map.of("reissue", offer, "clear", remove, "whisper", offer, "clear_whisper", remove);
    }

    private static String channel(String option) {
        return switch (option) {
            case "refresh", "end" -> CHEER;
            case "whisper", "clear_whisper" -> WHISPER;
            default -> MARK;
        };
    }

    @Override WritePlan prepare(WriteRequest r, LivingEntity target) {
        String option = r.parameters().option();
        String slot = channel(option);
        boolean borrowed = path.equals("borrowed_cheer");
        boolean clear = option.startsWith("clear") || option.equals("end");
        CompoundTag old = current(target, slot);
        if (target.isSpectator()) return new Refusal(Refusal.Code.WRONG_TARGET);
        if (old.isEmpty() && (clear || borrowed) || clear && old.getBoolean("Cleared")) {
            return new Refusal(Refusal.Code.TARGET_LOST);
        }
        if (borrowed != old.hasUUID("Source") || borrowed && !related(target, old)) {
            return new Refusal(Refusal.Code.NOT_OWNED);
        }
        CompoundTag next = old.copy();
        if (old.isEmpty()) {
            ServerPlayer player = (ServerPlayer) target;
            if (slot.equals(MARK)) {
                var result = Foresight.select(player);
                next = mark(player, result.block(), result.contact(), null);
                if (next.isEmpty()) return new Refusal(Refusal.Code.TARGET_LOST);
            } else {
                String key = HeyYaAbility.whisperKey(player);
                if (key.isEmpty()) return new Refusal(Refusal.Code.TARGET_LOST);
                next = identity(target, null);
                next.putString("Key", key);
            }
        }
        if (!valid(target, slot, next)) return new Refusal(Refusal.Code.TARGET_LOST);
        next.putBoolean("Cleared", clear);
        CompoundTag plan = new CompoundTag();
        plan.put("Old", old.copy());
        plan.put("Next", next);
        String generation = old.hasUUID("Generation") ? old.getUUID("Generation").toString() : "empty";
        // Both handlers share one private marker, while an independent cheer or whisper may coexist.
        var key = HeyYaMod.id(switch (slot) {
            case MARK -> "advice_marker";
            case WHISPER -> "advice_whisper";
            default -> "borrowed_cheer";
        });
        var participant = new WritePlan.Participant(r.target(), key, generation, OptionalLong.empty());
        return ready(r, slot.equals(CHEER) ? 160 : 120, List.of(participant), 1, plan);
    }

    private static boolean valid(LivingEntity target, String slot, CompoundTag value) {
        if (!target.level().dimension().location().toString().equals(value.getString("World"))) return false;
        if (!slot.equals(MARK)) return true;
        ServerPlayer player = (ServerPlayer) target;
        if (!value.getBoolean("Written") && !value.hasUUID("Source") && value.contains("Start")) {
            var state = HeyYaState.view(player);
            if (!state.active() || state.pingAt() != value.getLong("Start")) return false;
        }
        return validMark(player, value);
    }

    @Override ApplyResult commit(ApplyContext ctx, WritePlan.Ready ready, LivingEntity target) {
        String slot = channel(ready.effective().option());
        var snapshot = ready.nativePlan();
        var next = snapshot.getCompound("Next");
        long deadline = ctx.gameTime() + ready.durationTicks();
        long until = Math.min(deadline, ctx.expiresAt().orElse(deadline));
        if (until <= target.level().getGameTime()) return new Refusal(Refusal.Code.TARGET_LOST);
        next.putLong("Start", ctx.gameTime());
        next.putLong("Until", until);
        next.putBoolean("Written", true);
        next.putUUID("Generation", ctx.recordId());
        if (!publish(target, slot, next)) return new Refusal(Refusal.Code.CONFLICT);
        data(target).put(slot, next.copy());
        return receipt(ctx, snapshot);
    }

    @Override public RestoreOutcome restore(RestoreContext ctx, Receipt receipt) {
        return transition(ctx, receipt, false);
    }

    @Override public RestoreOutcome reconcile(RestoreContext ctx, Receipt receipt) {
        return transition(ctx, receipt, true);
    }

    private RestoreOutcome transition(RestoreContext ctx, Receipt receipt, boolean reconnect) {
        if (receipt.version() != 1) return UNAVAILABLE;
        CompoundTag saved = receipt.data();
        if (!handler.equals(ctx.handlerId()) || !operation.equals(ctx.operationId()) || !saved.hasUUID("Target")
                || !saved.hasUUID("Record") || !ctx.recordId().equals(saved.getUUID("Record"))
                || ctx.participants().size() != 1 || !(ctx.participants().getFirst().subject() instanceof SubjectRef.Entity ref)
                || !ref.entityId().equals(saved.getUUID("Target"))) return CONFLICT;
        LivingEntity target = resolve(ctx.server(), ref.entityId());
        if (target == null) return UNAVAILABLE;
        String slot = channel(ctx.effective().option());
        if (!slot.equals(CHEER) && !(target instanceof ServerPlayer)) return CONFLICT;
        CompoundTag live = peek(target).getCompound(slot);
        if (!live.hasUUID("Generation")) return FINISHED;
        if (!ctx.recordId().equals(live.getUUID("Generation"))) return SUPERSEDED;
        if (!live.equals(saved.getCompound("Next"))) return CONFLICT;
        boolean expired = ctx.gameTime() >= live.getLong("Until");
        if (!expired && live.hasUUID("Source") && resolve(ctx.server(), live.getUUID("Source")) == null) {
            return UNAVAILABLE;
        }
        boolean eligible = target.isAlive() && valid(target, slot, live)
                && (!live.hasUUID("Source") || related(target, live));
        if (reconnect && !expired && eligible) return publish(target, slot, live) ? ACTIVE : CONFLICT;

        CompoundTag old = saved.getCompound("Old");
        boolean restoreOld = eligible && old.getLong("Until") > ctx.gameTime() && valid(target, slot, old);
        if (restoreOld) {
            if (!publish(target, slot, old)) return CONFLICT;
            data(target).put(slot, old.copy());
        } else {
            CompoundTag removal = live.copy();
            removal.putBoolean("Cleared", true);
            if (!publish(target, slot, removal)) return CONFLICT;
            data(target).remove(slot);
        }
        return !restoreOld && (!eligible || expired || live.getBoolean("Cleared")) ? FINISHED : RESTORED;
    }
}
