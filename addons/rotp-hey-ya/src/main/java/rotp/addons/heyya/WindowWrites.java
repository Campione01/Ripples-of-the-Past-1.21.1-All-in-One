package rotp.addons.heyya;

import static rotp.core.api.overwrite.OperationSchema.Intent.BENEFICIAL;
import static rotp.core.api.overwrite.OperationSchema.Intent.HOSTILE;

import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/** Each timed action has its own generation. Rescue and escape protect independently. */
final class WindowWrites extends HeyYaWrite {
    private static final String CHEER = "WindowCheer";
    private static final String CHARGE = "WindowCharge";
    private static final String ESCAPE = "WindowEscape";
    private static final String RESCUE = "WindowRescue";
    private static final List<String> SLOTS = List.of(CHEER, CHARGE, ESCAPE, RESCUE);

    WindowWrites(String path) {
        super(path, Set.of(SubjectRef.Kind.SELF, SubjectRef.Kind.PLAYER),
                path.equals("cheer_window") ? Map.of("refresh", BENEFICIAL, "end", HOSTILE)
                        : Map.of("arm", BENEFICIAL, "cancel", HOSTILE, "escape", BENEFICIAL,
                                "cancel_escape", HOSTILE, "protect", BENEFICIAL, "cancel_protection", HOSTILE));
    }

    private static String slot(String mode) {
        return switch (mode) {
            case "refresh", "end" -> CHEER;
            case "arm", "cancel" -> CHARGE;
            case "escape", "cancel_escape" -> ESCAPE;
            case "protect", "cancel_protection" -> RESCUE;
            default -> "";
        };
    }

    @Override WritePlan prepare(WriteRequest r, LivingEntity target) {
        String mode = r.parameters().option();
        if ((mode.equals("arm") || mode.equals("escape")) && FortuneWrites.misfortune(target)) {
            return new Refusal(Refusal.Code.PROTECTED);
        }
        String key = slot(mode);
        var previous = peek(target).getCompound(key);
        long ticks = switch (mode) {
            case "refresh" -> 160;
            case "arm" -> 80;
            case "escape" -> 40;
            case "protect" -> HeyYaConfig.INVULNERABILITY_TICKS.get();
            default -> previous.getLong("Until") - r.gameTime();
        };
        if (ticks <= 0) return new Refusal(Refusal.Code.TARGET_LOST);
        String generation = previous.hasUUID("Generation") ? previous.getUUID("Generation").toString() : "none";
        var subject = new WritePlan.Participant(r.target(), handler.withSuffix("/" + key.toLowerCase(java.util.Locale.ROOT)),
                generation, OptionalLong.empty());
        return ready(r, ticks, List.of(subject), 1, previous);
    }

    @Override ApplyResult commit(ApplyContext ctx, WritePlan.Ready ready, LivingEntity target) {
        String mode = ready.effective().option();
        String key = slot(mode);
        long now = ctx.gameTime();
        long end = Math.min(now + ready.durationTicks(), ctx.expiresAt().orElse(Long.MAX_VALUE));
        if (end <= now || end <= target.level().getGameTime()) return new Refusal(Refusal.Code.TARGET_LOST);
        boolean cancel = mode.equals("end") || mode.startsWith("cancel");
        var current = window(now, cancel ? 0 : end);
        current.putLong("End", end);
        current.putUUID("Record", ctx.recordId());
        var previous = ready.nativePlan();
        // A cancellation suspends a grant with its receipt. A replacement keeps only the native baseline.
        while (!cancel && previous.hasUUID("Record")) previous = previous.getCompound("Before");
        if (previous.getLong("Until") > now) current.put("Before", previous.copy());
        if (!effects(target, key, current.getLong("Until"))) return new Refusal(Refusal.Code.IMMUNE);
        data(target).put(key, current);
        publish(target, key, false);
        var undo = current.copy();
        undo.putString("Slot", key);
        return receipt(ctx, undo);
    }

    @Override public RestoreOutcome restore(RestoreContext ctx, Receipt receipt) {
        return finish(ctx, receipt, false);
    }

    @Override public RestoreOutcome reconcile(RestoreContext ctx, Receipt receipt) {
        return finish(ctx, receipt, true);
    }

    private RestoreOutcome finish(RestoreContext ctx, Receipt receipt, boolean reconcile) {
        if (receipt.version() != 1) return RestoreOutcome.UNAVAILABLE;
        var undo = receipt.data();
        String key = undo.getString("Slot");
        if (!ctx.handlerId().equals(handler) || !ctx.operationId().equals(operation)
                || !undo.hasUUID("Record") || !ctx.recordId().equals(undo.getUUID("Record"))
                || !undo.hasUUID("Target") || !SLOTS.contains(key) || ctx.participants().size() != 1
                || !(ctx.participants().getFirst().subject() instanceof SubjectRef.Entity ref)
                || !ref.entityId().equals(undo.getUUID("Target"))
                || !key.equals(slot(ctx.effective().option()))) return RestoreOutcome.CONFLICT;
        var user = resolve(ctx.server(), undo.getUUID("Target"));
        if (user == null) return RestoreOutcome.UNAVAILABLE;
        var current = peek(user).getCompound(key);
        if (current.isEmpty() || !user.isAlive()) return RestoreOutcome.FINISHED;
        var before = current.getCompound("Before");
        if (reconcile && before.hasUUID("Record") && ctx.recordId().equals(before.getUUID("Record"))
                && before.getLong("Until") > ctx.gameTime()) return RestoreOutcome.ACTIVE;
        if (!current.hasUUID("Record") || !ctx.recordId().equals(current.getUUID("Record"))) {
            return RestoreOutcome.SUPERSEDED;
        }
        if (!undo.hasUUID("Generation") || !current.hasUUID("Generation")
                || !undo.getUUID("Generation").equals(current.getUUID("Generation"))
                || undo.getLong("Until") != current.getLong("Until")
                || undo.getLong("End") != current.getLong("End")) return RestoreOutcome.CONFLICT;
        long now = ctx.gameTime();
        boolean expired = now >= current.getLong("End");
        if (reconcile && !expired) {
            if (!effects(user, key, current.getLong("Until"))) return RestoreOutcome.CONFLICT;
            publish(user, key, false);
            return RestoreOutcome.ACTIVE;
        }
        boolean restore = before.getLong("Until") > now;
        if (!effects(user, key, restore ? before.getLong("Until") : 0)) return RestoreOutcome.CONFLICT;
        if (restore) data(user).put(key, before.copy());
        else data(user).remove(key);
        publish(user, key, false);
        return expired && !restore ? RestoreOutcome.FINISHED : RestoreOutcome.RESTORED;
    }

    private static CompoundTag window(long now, long until) {
        var tag = new CompoundTag();
        tag.putUUID("Generation", UUID.randomUUID());
        tag.putLong("Start", now);
        tag.putLong("Until", until);
        return tag;
    }

    private static boolean effects(LivingEntity user, String key, long until) {
        return switch (key) {
            case CHEER -> WindowEffects.personal(user, until);
            case ESCAPE -> WindowEffects.slide(user, until);
            default -> true;
        };
    }

    private static void publish(LivingEntity user, String key, boolean lucky) {
        var values = peek(user);
        var state = HeyYaState.view(user);
        long now = user.level().getGameTime();
        if (key.equals(CHEER)) {
            var cheer = values.getCompound(CHEER);
            state.cheer(user, cheer.getLong("Until") > now ? cheer.getLong("Start") : 0);
        } else {
            long charge = values.getCompound(CHARGE).getLong("Until");
            var escape = values.getCompound(ESCAPE);
            long slide = Math.min(escape.getLong("Until"), escape.getLong("Start") + 15);
            long guard = Math.max(slide, values.getCompound(RESCUE).getLong("Until"));
            state.windows(user, charge > now ? charge : 0, guard > now ? guard : 0, lucky ? now : state.luckAt());
        }
    }

    static boolean cheering(LivingEntity user, long now) {
        return user.hasData(HeyYaMod.WRITES) && peek(user).getCompound(CHEER).getLong("Until") > now;
    }

    static boolean hasWindows(LivingEntity user) {
        if (!user.hasData(HeyYaMod.WRITES)) return false;
        long now = user.level().getGameTime();
        var values = peek(user);
        for (String slot : SLOTS) {
            if (values.contains(slot) && values.getCompound(slot).getLong("Until") > now) return true;
        }
        return false;
    }

    static void resume(LivingEntity user) {
        if (!hasWindows(user)) return;
        if (peek(user).contains(CHEER)) publish(user, CHEER, false);
        publish(user, CHARGE, false);
    }

    static void recall(LivingEntity user) {
        if (!user.hasData(HeyYaMod.WRITES)) return;
        for (String key : SLOTS) {
            var value = peek(user).getCompound(key);
            if (value.hasUUID("Record")) {
                var before = value.getCompound("Before");
                if (before.hasUUID("Record")) before.remove("Before");
                else value.remove("Before");
            } else if (effects(user, key, 0)) {
                data(user).remove(key);
            }
        }
        resume(user);
    }

    static void nativeCheer(LivingEntity user, long now) {
        data(user).put(CHEER, window(now, now + 160));
    }

    static void arm(LivingEntity user, long now) {
        data(user).put(CHARGE, window(now, now + 80));
        publish(user, CHARGE, false);
    }

    static void rescue(LivingEntity user, long now, int protection) {
        data(user).put(RESCUE, window(now, now + protection));
        consume(user);
        publish(user, RESCUE, true);
    }

    static void escape(LivingEntity user, long now) {
        data(user).put(ESCAPE, window(now, now + 40));
        WindowEffects.slide(user, now + 40);
        consume(user);
        publish(user, ESCAPE, true);
    }

    private static void consume(LivingEntity user) {
        var charge = peek(user).getCompound(CHARGE);
        if (charge.getLong("Until") == 0) return;
        data(user).remove(CHARGE);
        if (charge.hasUUID("Record")) {
            OverwriteLifecycle.complete(user.getServer(), HeyYaMod.id("lucky_break"), charge.getUUID("Record"));
        }
    }
}
