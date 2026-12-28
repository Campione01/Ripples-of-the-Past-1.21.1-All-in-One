package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TwohRaycast;
import rotp.addons.twoh.net.MorphAbilityPayload;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.PowerClass;

final class MorphAbilityContext {
    private final ServerPlayer player;
    private final ServerLevel level;
    private final PlayerForms.Form form;
    private final MorphAbilitySpec spec;
    private final Vec3 direction;
    private final boolean charged;
    private final List<Scheduled> scheduled = new ArrayList<>();
    private final List<Runnable> cancellation = new ArrayList<>();

    MorphAbilityContext(ServerPlayer player, PlayerForms.Form form, MorphAbilitySpec spec, boolean charged) {
        this.player = player;
        this.level = player.serverLevel();
        this.form = form;
        this.spec = spec;
        this.direction = player.getLookAngle().normalize();
        this.charged = charged;
    }

    ServerPlayer player() {
        return player;
    }

    ServerLevel level() {
        return level;
    }

    Vec3 direction() {
        return direction;
    }

    boolean charged() {
        return charged;
    }

    MorphAbilitySpec spec() {
        return spec;
    }

    PlayerForms.Form form() {
        return form;
    }

    @Nullable
    LivingEntity target(double range) {
        return target(range, false);
    }

    @Nullable
    LivingEntity target(double range, boolean throughBlocks) {
        var hit = pick(range, throughBlocks, false);
        return hit == null ? null : hit.owner();
    }

    record AttackTarget(Entity contact, LivingEntity owner) {
        Vec3 aimPoint() {
            return contact == owner ? owner.getEyePosition() : contact.getBoundingBox().getCenter();
        }

        boolean present() {
            return !owner.isRemoved() && !contact.isRemoved()
                    && (contact == owner || contact.isPickable()
                    && TargetContacts.byId(owner.level(), contact.getId()) == contact);
        }
    }

    @Nullable
    AttackTarget attackTarget(double range, boolean throughBlocks) {
        return pick(range, throughBlocks, true);
    }

    @Nullable
    private AttackTarget pick(double range, boolean throughBlocks, boolean allowParts) {
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(direction.scale(range));
        if (!throughBlocks) {
            var block = TwohRaycast.loadedBlocks(level).clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, player));
            if (block.getType() != HitResult.Type.MISS) {
                to = block.getLocation();
            }
        }
        var hit = TwohRaycast.clipEntities(level, player, from, to,
                candidate -> (allowParts ? TargetContacts.owner(candidate) : candidate) instanceof LivingEntity living && canAffect(living)
                        && candidate.isPickable()
                        && (throughBlocks || !PerceptionBlockers.isBlocked(player, living, PerceptionBlockers.Sight.AIM)),
                0);
        return hit == null ? null : new AttackTarget(hit.getEntity(), (LivingEntity) TargetContacts.owner(hit.getEntity()));
    }

    boolean canAffect(LivingEntity target) {
        return target != player && target.level() == level && target.isAlive() && !target.isSpectator()
                && !target.isInvulnerable() && !player.isAlliedTo(target) && !target.isAlliedTo(player)
                && (!(target instanceof Player other) || !other.isCreative() && player.canHarmPlayer(other));
    }

    boolean affect(LivingEntity target, PowerEffectImmunity.Kind kind, Runnable action) {
        return affect(target, kind, PowerEffectImmunity.Intent.HARMFUL, action);
    }

    boolean affect(LivingEntity target, PowerEffectImmunity.Kind kind, PowerEffectImmunity.Intent intent, Runnable action) {
        var request = new PowerEffectImmunity.Query(target, player, PowerClass.PLAYER_POWER, spec.type().scopeId(),
                kind, intent, false, player);
        if (PowerEffectImmunity.resolve(request) != PowerEffectImmunity.Verdict.PASS) {
            return false;
        }
        PowerEffectImmunity.runAfterPass(target, kind, action);
        return true;
    }

    void after(int ticks, Runnable action) {
        scheduled.add(new Scheduled(level.getGameTime() + Math.max(1, ticks), action));
    }

    void onCancel(Runnable action) {
        cancellation.add(action);
    }

    boolean hasPending() {
        return !scheduled.isEmpty();
    }

    void advance() {
        long now = level.getGameTime();
        List<Scheduled> ready = scheduled.stream().filter(task -> task.at <= now).toList();
        scheduled.removeAll(ready);
        for (Scheduled task : ready) {
            if (!MorphAbilityService.isCurrent(this)) {
                cancel();
                return;
            }
            try (var scope = openScope()) {
                task.action.run();
            }
        }
    }

    void cancel() {
        scheduled.clear();
        cancellation.forEach(Runnable::run);
        cancellation.clear();
    }

    PowerAbilityScope.Scope openScope() {
        return PowerAbilityScope.open(player, PowerClass.PLAYER_POWER, spec.type().scopeId(), player);
    }

    void effect(MorphAbilityPayload.Cue cue, @Nullable Entity target, Vec3 from, Vec3 to, int durationTicks) {
        effect(cue, target, from, to, durationTicks, 0);
    }

    void effect(MorphAbilityPayload.Cue cue, @Nullable Entity target, Vec3 from, Vec3 to, int durationTicks, float radius) {
        MorphAbilityService.emit(this, new MorphAbilityPayload.Effect(cue, player.getId(),
                target == null ? -1 : target.getId(), from, to, durationTicks, radius));
    }

    private record Scheduled(long at, Runnable action) {}
}
