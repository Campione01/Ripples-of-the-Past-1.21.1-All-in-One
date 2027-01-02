package rotp.addons.tomboftheboom;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.entity.SteeredMotion;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.util.functions.MathUtil;

final class SandLinks {

    private SandLinks() {}

    record Link(LivingEntity first, @Nullable LivingEntity second, boolean chase,
            @Nullable Vec3 anchor, @Nullable BlockPos support, long expires) {
        boolean has(LivingEntity target) {
            return first == target || second != null && second == target;
        }

        double slack(int tier) {
            if (chase) return ChainConfig.chaseSlack.getAsDouble();
            if (anchor != null) return ChainConfig.pinSlack.getAsDouble();
            double dry = ChainConfig.slack.getAsDouble();
            double minimum = Math.min(dry, ChainConfig.minSlack.getAsDouble());
            return Math.max(minimum, dry - tier * ChainConfig.tighten.getAsDouble());
        }
    }

    static Link pair(LivingEntity a, LivingEntity b, boolean chase) {
        return new Link(a, b, chase, null, null, Long.MAX_VALUE);
    }

    @Nullable
    static Link pin(LivingEntity victim) {
        if (!(victim.level() instanceof ServerLevel level)) return null;
        Vec3 feet = victim.position();
        BlockHitResult ground = level.clip(new ClipContext(feet.add(0, 0.01, 0),
                feet.add(0, -ChainConfig.pinDepth.getAsDouble(), 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, victim));
        if (ground.getType() != HitResult.Type.BLOCK) return null;
        return new Link(victim, null, false, ground.getLocation(), ground.getBlockPos().immutable(),
                level.getGameTime() + ChainConfig.pinTicks.getAsInt());
    }

    private static boolean active(LivingEntity user, LivingEntity target, boolean chaseStand) {
        double range = TombCombat.range(user, ChainConfig.range());
        return target.isAlive() && target.level() == user.level() && target.distanceToSqr(user) <= range * range
                && (chaseStand || !TombCombat.protectedFromMob(user, target))
                && !PowerEffectImmunity.isProof(target, user, PowerEffectImmunity.Kind.CONTROL);
    }

    static boolean tether(ServerLevel level, LivingEntity user, Link link, StandPower power) {
        LivingEntity a = link.first;
        LivingEntity b = link.second;
        if (level.getGameTime() >= link.expires || !active(user, a, false)) return false;
        if (b == null) {
            BlockPos pos = link.support;
            Vec3 anchor = link.anchor;
            double range = TombCombat.range(user, ChainConfig.range());
            if (pos == null || anchor == null || user.distanceToSqr(anchor) > range * range) return false;
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) return true;
            // Recheck the original surface, including slabs. A removed floor cannot leave a floating anchor.
            if (chunk.getBlockState(pos).getCollisionShape(level, pos)
                    .clip(anchor.add(0, 0.01, 0), anchor.add(0, -0.01, 0), pos) == null) return false;
        } else if (!active(user, b, link.chase)) return false;
        double distance = b == null ? a.position().distanceTo(link.anchor)
                : MathUtil.getAABBDistance(a.getBoundingBox(), b.getBoundingBox());
        // Every length of the chain follows the user's size, so its settings are compared in the user's own blocks.
        double block = TombCombat.range(user, 1.0);
        distance /= block;
        double effective = ChainConfig.effectiveRange.getAsDouble();
        // Upkeep is paid before the pull; a user out of stamina lets the chain go.
        if (distance > effective || !power.consumeStamina(ChainConfig.upkeep.get().floatValue(), true)) return false;

        int tier = Blood.tier(user, a);
        if (b != null && !link.chase) tier = Math.max(tier, Blood.tier(user, b));
        double stretch = distance - link.slack(tier);
        Vec3 start = a.getBoundingBox().getCenter();
        Vec3 end = b == null ? link.anchor.add(0, 0.10, 0) : b.getBoundingBox().getCenter();
        if (stretch > 0) {
            double threshold = (link.chase ? ChainConfig.chaseMargin : ChainConfig.margin).getAsDouble();
            double pull = ChainConfig.pull.getAsDouble() * Math.pow(stretch / threshold, 4);
            double tension = Math.min(ChainConfig.maxPull.getAsDouble(), pull)
                    * (1 + tier * ChainConfig.gain.getAsDouble());
            double factor = StandStatFormulas.rangeStrengthFactor(effective, ChainConfig.range(), user.distanceTo(a) / block);
            Vec3 impulse = end.subtract(start).normalize().scale(tension * factor);
            push(user, a, impulse);
            if (b != null && !(b instanceof TombStandEntity)) push(user, b, impulse.reverse());
            power.addExp(ChainConfig.experience.get().floatValue());
        }
        if (level.getGameTime() % 3 == 0) draw(level, start, end, stretch, link.anchor);
        return true;
    }

    private static void push(LivingEntity user, LivingEntity target, Vec3 impulse) {
        if (target instanceof ServerPlayer player) {
            SteeredMotion.push(user, player, impulse, Double.POSITIVE_INFINITY);
            return;
        }
        target.setDeltaMovement(target.getDeltaMovement().add(impulse));
        target.hurtMarked = true;
    }

    /** The first end of a binding on a slack strand in the Stand's grip, until the other end is chosen. Only its user sees it. */
    static void drawHeld(ServerPlayer user, StandEntity stand, LivingEntity first) {
        Vec3 start = first.getBoundingBox().getCenter();
        Vec3 end = stand.getBoundingBox().getCenter();
        double sag = Math.min(0.5, end.subtract(start).horizontalDistance() * 0.1);
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(user,
                new LinkSandPayload(start, end, sag, user.level().getGameTime()));
    }

    private static void draw(ServerLevel level, Vec3 start, Vec3 end, double stretch, @Nullable Vec3 anchor) {
        Vec3 span = end.subtract(start);
        double sag = Math.min(0.5, Math.min(span.horizontalDistance() * 0.1, Math.max(0, -stretch) * 0.25));
        Vec3 middle = start.lerp(end, 0.5);
        // Particle packets reach players within 32 blocks of a grain; the line's grains lie within half its span.
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersNear(level, null, middle.x, middle.y, middle.z,
                32 + span.length() / 2, new LinkSandPayload(start, end, sag, level.getGameTime()));
        if (anchor != null) {
            level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), anchor.x, anchor.y + 0.07, anchor.z,
                    12, 0.16, 0.04, 0.16, 0);
        }
        if (stretch > 0) {
            Vec3 center = start.lerp(end, 0.5);
            level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), center.x, center.y, center.z,
                    4, 0.08, 0.04, 0.08, 0.035);
            if (level.getGameTime() % 18 == 0) {
                level.playSound(null, center.x, center.y, center.z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.35F, 1.3F);
            }
        }
    }
}
