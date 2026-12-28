package rotp.addons.catchtherainbow.effect;

import static rotp.addons.catchtherainbow.CatchTheRainbowAddon.*;
import static rotp.core.api.overwrite.RestoreOutcome.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.api.overwrite.*;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.StandSlots;
import rotp.core.entityattachment.custom_effect.EntityCustomEffect;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectsClass;
import rotp.core.entityattachment.custom_effect.TrEntityCustomEffectsPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.UserStandEffects;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Each caster-target link owns an independent timer and damage cap. */
final class PrisonWrites {
    private PrisonWrites() {}

    private static boolean live(RainPrisonEffect effect) {
        LivingEntity target = effect.getTargetLiving();
        return !effect.isStopped() && effect.tickCount < RainPrisonEffect.DURATION_TICKS
                && target != null && target.isAlive() && target.level() == effect.level
                && effect.getStandUser().isAlive() && effect.getUserPower().isSummoned();
    }

    private static List<RainPrisonEffect> targeting(LivingEntity target) {
        return UserStandEffects.getEffectsTargetedBy(target, PRISON.get()).filter(PrisonWrites::live)
                .sorted(Comparator.comparing(effect -> effect.getStandUser().getUUID())).toList();
    }

    static List<OverwriteProvider.Choice> casters(LivingEntity target) {
        return targeting(target).stream().map(effect -> {
            var caster = effect.getStandUser();
            var label = caster instanceof ServerPlayer player
                    ? new OperationSchema.Label("overwrite.rotp_twoh.op.rotp_ctr.sbr/rain_link.caster",
                            List.of(player.getGameProfile().getName()))
                    : new OperationSchema.Label(caster.getType().getDescriptionId(), List.of());
            return new OverwriteProvider.Choice(caster.getUUID().toString(), label);
        }).toList();
    }

    private static SubjectRef subject(WriteRequest request, LivingEntity target) {
        var dim = request.level().dimension().location();
        if (target instanceof StandEntity stand) {
            return new SubjectRef.Stand(dim, stand.getUser().getUUID(), stand.getStandType(),
                    OptionalInt.of(stand.getStandSlot()), Optional.of(stand.getUUID()), Optional.empty());
        }
        var kind = target == request.writer() ? SubjectRef.Kind.SELF
                : target instanceof ServerPlayer ? SubjectRef.Kind.PLAYER : SubjectRef.Kind.MOB;
        return new SubjectRef.Entity(kind, dim, target.getUUID());
    }

    static WritePlan plan(WriteRequest request, LivingEntity target) {
        var links = targeting(target);
        if (request.parameters().inputs().get("caster") instanceof WriteRequest.Selection choice) {
            links = links.stream().filter(e -> e.getStandUser().getUUID().toString().equals(choice.key())).toList();
        }
        if (links.isEmpty()) return new Refusal(Refusal.Code.TARGET_LOST);
        if (links.size() > 1) return new Refusal(Refusal.Code.CONFLICT);
        RainPrisonEffect first = links.getFirst();
        StandPower power = first.getUserPower();
        boolean group = request.parameters().option().equals("group");
        boolean cap = request.operationId().equals(RainOverwrite.CAP);
        if (group) {
            // The selected prisoner is always included, then the closest other links of this caster.
            int max = Math.min(8, (int) request.tier().number("max_targets", 8));
            if (max < 1) return new Refusal(Refusal.Code.LIMIT_REACHED);
            links = power.userStandEffects.getEffectsOfType(PRISON.get()).filter(PrisonWrites::live)
                    .sorted(Comparator.comparingDouble((RainPrisonEffect e) -> e == first ? -1
                            : e.getStandUser().distanceToSqr(e.getTargetLiving())).thenComparing(e -> e.getTargetUUID()))
                    .limit(max).toList();
        }
        CompoundTag data = new CompoundTag();
        data.putUUID("Caster", power.getUser().getUUID());
        data.putInt("Slot", power.getSlot());
        var members = new ArrayList<WritePlan.Participant>();
        var saved = new ListTag();
        var field = id((cap ? "damage/" : "link/") + power.getUser().getUUID() + "/" + power.getSlot());
        for (var link : links) {
            if (link.getTargetLiving() instanceof StandEntity body && body.getUser() == null) {
                return new Refusal(Refusal.Code.TARGET_LOST);
            }
            SubjectRef ref = link == first ? request.target() : subject(request, link.getTargetLiving());
            members.add(new WritePlan.Participant(ref, field, link.generation + "/"
                    + (cap ? link.capWrite : link.timerWrite), OptionalLong.empty()));
            saved.add(link.toNBT());
        }
        data.put("Links", saved);
        double amount = request.parameters().magnitude();
        long remaining = RainPrisonEffect.DURATION_TICKS - first.tickCount;
        long limit = Math.min(200, (long) request.tier().number("duration_ticks", 200));
        if (limit < 1 || !cap && amount > limit) return new Refusal(Refusal.Code.LIMIT_REACHED);
        // A released group is reversible only until its last original link would have expired.
        long duration = amount == 0 ? links.stream().mapToLong(link ->
                RainPrisonEffect.DURATION_TICKS - link.tickCount).max().orElseThrow() : 0;
        return RainOverwrite.ready(request, cap ? Math.min(remaining, limit) : duration, members, data);
    }

    // The provider re-plans the entire group immediately before this method on the server thread.
    static void apply(ApplyContext ctx, CompoundTag data) {
        ServerLevel level = ctx.request().level();
        StandPower power = StandSlots.power((LivingEntity) level.getEntity(data.getUUID("Caster")), data.getInt("Slot"));
        var effects = power.userStandEffects;
        var entries = data.getList("Links", Tag.TAG_COMPOUND);
        var links = new ArrayList<RainPrisonEffect>();
        for (int i = 0; i < entries.size(); i++) {
            var victim = (LivingEntity) level.getEntity(entries.getCompound(i).getUUID("Target"));
            var generation = entries.getCompound(i).getUUID("Generation");
            links.add(effects.getEffectsOfType(PRISON.get()).filter(link -> link.getTarget() == victim
                    && link.generation.equals(generation)).findFirst().orElseThrow());
        }
        double value = ctx.request().parameters().magnitude();
        for (var link : links) {
            if (ctx.request().operationId().equals(RainOverwrite.CAP)) {
                link.capWrite = ctx.recordId();
                link.cap = (float) value;
                long duration = Math.min(RainPrisonEffect.DURATION_TICKS - link.tickCount,
                        (long) ctx.request().tier().number("duration_ticks", 200));
                link.capUntil = Math.min(ctx.gameTime() + duration, ctx.expiresAt().orElse(Long.MAX_VALUE));
                sync(link);
            } else if (value == 0) {
                link.getTarget().getPersistentData().putUUID(RainOverwrite.removedKey(power), ctx.recordId());
                effects.removeEffect(link);
            } else {
                link.timerWrite = ctx.recordId();
                link.tickCount = RainPrisonEffect.DURATION_TICKS - (int) value;
                sync(link);
            }
        }
    }

    private static void sync(RainPrisonEffect link) {
        // Refresh the current age and cap through the existing effect channel. Remove the old target index first.
        var type = EntityCustomEffectsClass.STAND_EFFECT;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(link.getStandUser(),
                TrEntityCustomEffectsPacket.remove(type, link), TrEntityCustomEffectsPacket.add(type, link, false));
    }

    static RestoreOutcome restore(ServerLevel level, RestoreContext ctx, CompoundTag data, boolean undo) {
        var caster = level.getEntity(data.getUUID("Caster"));
        if (!(caster instanceof LivingEntity user)) return UNAVAILABLE;
        StandPower power = StandSlots.power(user, data.getInt("Slot"));
        if (!user.isAlive() || power == null || !power.isSummoned() || power.getPowerType() != CATCH_THE_RAINBOW.get()) {
            return FINISHED;
        }
        var effects = power.userStandEffects;
        var entries = data.getList("Links", Tag.TAG_COMPOUND);
        if (entries.size() != ctx.participants().size()) return CONFLICT;
        boolean cap = ctx.operationId().equals(RainOverwrite.CAP);
        boolean removed = !cap && ctx.effective().magnitude() == 0;
        List<Runnable> changes = new ArrayList<>();
        List<LivingEntity> expired = new ArrayList<>();
        boolean replaced = false;
        for (int i = 0; i < entries.size(); i++) {
            var before = entries.getCompound(i);
            var target = RainOverwrite.resolve(level, ctx.participants().get(i).subject());
            // A released link whose own timer has run out has nothing to put back, wherever its prisoner is.
            if (removed && !(target instanceof LivingEntity)
                    && before.getInt("TickCount") + ctx.gameTime() - ctx.createdAt() >= RainPrisonEffect.DURATION_TICKS) {
                continue;
            }
            if (!(target instanceof LivingEntity victim)) return UNAVAILABLE;
            if (!victim.getUUID().equals(before.getUUID("Target"))) return CONFLICT;
            if (!victim.isAlive()) continue;
            var live = effects.getEffectTargeting(PRISON.get(), victim).filter(effect -> !effect.isStopped()).orElse(null);
            if (removed) {
                String key = RainOverwrite.removedKey(power);
                if (live != null || !RainOverwrite.marked(victim, key, ctx.recordId())) {
                    replaced = true;
                    continue;
                }
                long age = before.getInt("TickCount") + ctx.gameTime() - ctx.createdAt();
                if (age >= RainPrisonEffect.DURATION_TICKS) {
                    expired.add(victim);
                    continue;
                }
                if (!RainPrisonEffect.canMaintain(power, victim)) return CONFLICT;
                var immunity = new PowerEffectImmunity.Query(victim, user, PowerClass.STAND, PRISON.get().registryKey,
                        PowerEffectImmunity.Kind.STATE, PowerEffectImmunity.Intent.HARMFUL, false, null);
                if (PowerEffectImmunity.test(immunity) != PowerEffectImmunity.Verdict.PASS) return CONFLICT;
                changes.add(() -> {
                    var restored = (RainPrisonEffect) EntityCustomEffect.fromNBT(before, level);
                    restored.tickCount = (int) age;
                    StandSlots.inSlot(user, power.getSlot(), () -> {
                        effects.addEffect(restored.withTarget(victim));
                        return null;
                    });
                });
            } else if (live != null) {
                UUID writer = cap ? live.capWrite : live.timerWrite;
                if (!live.generation.equals(before.getUUID("Generation")) || !ctx.recordId().equals(writer)) {
                    replaced = true;
                    continue;
                }
                if (cap) {
                    changes.add(() -> {
                        live.cap = before.getFloat("Cap");
                        live.capUntil = before.getLong("CapUntil");
                        live.capWrite = before.hasUUID("CapWrite") ? before.getUUID("CapWrite") : null;
                        sync(live);
                    });
                } else {
                    int elapsed = live.tickCount - (RainPrisonEffect.DURATION_TICKS - (int) ctx.effective().magnitude());
                    int age = before.getInt("TickCount") + elapsed;
                    changes.add(() -> {
                        if (age >= RainPrisonEffect.DURATION_TICKS) {
                            effects.removeEffect(live);
                        } else {
                            live.timerWrite = before.hasUUID("TimerWrite") ? before.getUUID("TimerWrite") : null;
                            live.tickCount = age;
                            sync(live);
                        }
                    });
                }
            }
        }
        for (var victim : expired) victim.getPersistentData().remove(RainOverwrite.removedKey(power));
        if (changes.isEmpty()) return replaced ? SUPERSEDED : FINISHED;
        if (!undo && (ctx.expiresAt().isEmpty() || ctx.expiresAt().getAsLong() > ctx.gameTime())) return ACTIVE;
        changes.forEach(Runnable::run);
        return RESTORED;
    }
}
