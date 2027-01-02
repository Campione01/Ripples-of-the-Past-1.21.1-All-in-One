package rotp.addons.bnrwk;

import java.util.IdentityHashMap;
import java.util.Optional;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.util.functions.JojoModUtil;

/** The donor's BombUtil: touch rays, the per-user pin cap and the clock pin's own blast (not vanilla TNT). */
public final class BombUtil {
    public static final int MAX_PLANTED_BOMBS = 8;
    public static final String STORED_TAG = "BnrwkPins";
    /** In a pin's record while its fuse is held: the ticks left on it. */
    public static final String HELD_FUSE_TAG = "Frozen";
    public static final ResourceKey<DamageType> BOMB_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, BnrwkAddon.id("bnrwk_bomb"));
    public static final ResourceKey<DamageType> STAND_BOMB_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, BnrwkAddon.id("bnrwk_bomb_stand"));

    private static final TagKey<Item> STAND_PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));

    private BombUtil() {}

    static boolean isProtected(ItemStack stack) {
        return stack.is(STAND_PROOF);
    }

    static boolean isProtectedCarrier(@Nullable Entity entity) {
        return entity instanceof ItemEntity item && isProtected(item.getItem());
    }

    public record Touch(Vec3 pos, Direction face, @Nullable Entity entity, @Nullable InteractionHand hand) {}

    private enum TraceMode { TOUCH, PLANT, ENTITY }

    @Nullable
    public static Touch touch(Level level, LivingEntity user, Vec3 start, Vec3 look, double range) {
        return trace(level, user, start, look, range, TraceMode.TOUCH, false);
    }

    @Nullable
    public static Touch touchEntity(Level level, LivingEntity user, Vec3 start, Vec3 look, double range) {
        return touchEntity(level, user, start, look, range, true);
    }

    @Nullable
    static Touch touchEntity(Level level, LivingEntity user, Vec3 start, Vec3 look, double range, boolean hands) {
        return trace(level, user, start, look, range, TraceMode.ENTITY, hands);
    }

    /** Plant Bomb must reach the same exposed grip from the Stand's eye as from the user's crosshair. */
    @Nullable
    static Touch plantTarget(Level level, LivingEntity user, Vec3 standEye, double range, boolean hands) {
        LivingEntity looker = ActionTargetRange.standLooker(user);
        Vec3 eye = looker.getEyePosition(1);
        Vec3 look = looker.getViewVector(1);
        Touch aimed = trace(level, user, eye, look, range + standEye.distanceTo(eye), TraceMode.PLANT, hands);
        if (aimed != null && aimed.hand() != null) {
            Vec3 grip = HeldItemTouch.grip((LivingEntity) aimed.entity(), aimed.hand());
            Touch reached = trace(level, user, standEye, grip.subtract(standEye).normalize(), range, TraceMode.PLANT, true);
            return reached != null && reached.entity() == aimed.entity() && reached.hand() == aimed.hand()
                    ? reached : null;
        }
        Vec3 point = aimed == null ? null : aimed.pos();
        return trace(level, user, standEye, direction(standEye, look, point), range, TraceMode.PLANT, false);
    }

    /** Smoke Bomb keeps the original center correction for a Stand beside its user. */
    public static Vec3 aimFromStand(Level level, LivingEntity user, Vec3 standEye, double range) {
        LivingEntity looker = ActionTargetRange.standLooker(user);
        Vec3 eye = looker.getEyePosition(1);
        Vec3 look = looker.getViewVector(1);
        Touch aimed = touch(level, user, eye, look, range + standEye.distanceTo(eye));
        if (aimed == null) return look;
        Vec3 point = aimed.entity() != null ? aimed.entity().getBoundingBox().getCenter() : aimed.pos();
        return direction(standEye, look, point);
    }

    private static Vec3 direction(Vec3 standEye, Vec3 look, @Nullable Vec3 point) {
        if (point == null) return look;
        Vec3 dir = point.subtract(standEye);
        return dir.lengthSqr() < 1.0E-6 ? look : dir.normalize();
    }

    @Nullable
    private static Touch trace(Level level, LivingEntity user, Vec3 start, Vec3 look, double range,
            TraceMode mode, boolean hands) {
        boolean entityOnly = mode == TraceMode.ENTITY;
        Vec3 end = start.add(look.scale(range));
        BlockHitResult block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                entityOnly ? ClipContext.Fluid.NONE : ClipContext.Fluid.ANY, user));
        boolean blocked = block.getType() != HitResult.Type.MISS;
        Vec3 visibleEnd = blocked ? block.getLocation() : end;
        double bestSqr = start.distanceToSqr(visibleEnd);
        Touch best = null;
        // around the ray itself: Plant and Smoke Bomb trace from the Stand's eye, not the user's
        AABB search = new AABB(start, end).inflate(entityOnly ? 2.0 : 1.5);
        for (Entity target : level.getEntities(user, search, e -> isTouchable(e, user))) {
            // The donor's padded box assists body aim. It must not hide a hand or count as touching an item.
            Touch held = hands && target instanceof LivingEntity living
                    ? HeldItemTouch.clip(living, start, visibleEnd) : null;
            AABB box = target.getBoundingBox().inflate(entityOnly ? 0.35 : 0.2);
            Vec3 hit = held != null ? held.pos() : box.contains(start) ? start : box.clip(start, end).orElse(null);
            if (hit == null || start.distanceToSqr(hit) > bestSqr) continue;
            bestSqr = start.distanceToSqr(hit);
            if (held != null) {
                best = held;
            } else {
                Vec3 point = switch (mode) {
                    case TOUCH -> hit;
                    case PLANT -> target.getBoundingBox().clip(start, visibleEnd).orElse(hit);
                    case ENTITY -> target.getBoundingBox().clip(start, end).orElse(target.getBoundingBox().getCenter());
                };
                best = new Touch(point, faceFromEntityHit(target, point), target, null);
            }
        }
        if (best != null || entityOnly || !blocked) return best;
        Direction face = block.getDirection();
        Vec3 p = block.getLocation().add(face.getStepX() * 0.04, face.getStepY() * 0.04, face.getStepZ() * 0.04);
        return new Touch(p, face, null, null);
    }

    private static boolean isTouchable(Entity e, LivingEntity user) {
        if (!e.isAlive() || e.isSpectator() || e == user || e instanceof ClockBombEntity) {
            return false;
        }
        if (e instanceof StandEntity stand && stand.getUser() == user) {
            return false;
        }
        return e.isPickable() || e instanceof ItemEntity;
    }

    public static Direction faceFromEntityHit(Entity target, Vec3 hit) {
        AABB box = target.getBoundingBox();
        Vec3 d = hit.subtract(box.getCenter());
        double nx = d.x / Math.max(box.getXsize() * 0.5, 1.0E-4);
        double ny = d.y / Math.max(box.getYsize() * 0.5, 1.0E-4);
        double nz = d.z / Math.max(box.getZsize() * 0.5, 1.0E-4);
        double ax = Math.abs(nx);
        double ay = Math.abs(ny);
        double az = Math.abs(nz);
        if (ax >= ay && ax >= az) {
            return nx > 0 ? Direction.EAST : Direction.WEST;
        }
        if (ay >= az) {
            return ny > 0 ? Direction.UP : Direction.DOWN;
        }
        return nz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** Loaded ordinary pins of this user within 128 blocks of it, flying ones too; only Plant and Entity Bomb ask. */
    public static int countPlanted(Level level, LivingEntity user) {
        return level.getEntitiesOfClass(ClockBombEntity.class, user.getBoundingBox().inflate(128.0),
                b -> b.isOwnedBy(user) && !b.isSmall()).size();
    }

    public static void detonate(ServerLevel level, Vec3 pos, float radius, float damage,
            @Nullable LivingEntity owner, @Nullable Entity bomb, boolean small) {
        level.sendParticles(small ? ParticleTypes.EXPLOSION : ParticleTypes.EXPLOSION_EMITTER,
                pos.x, pos.y, pos.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, small ? 6 : 20,
                radius * 0.3, radius * 0.3, radius * 0.3, 0.02);
        level.playSound(null, pos.x, pos.y, pos.z, BnrwkAddon.BOMB_EXPLODE.get(), SoundSource.BLOCKS,
                small ? 1.0F : 2.5F, small ? 1.15F : 0.95F);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS,
                small ? 1.5F : 3.5F,
                (1.0F + (level.random.nextFloat() - level.random.nextFloat()) * 0.2F) * (small ? 0.9F : 0.7F));

        DamageSource source = createDamageSource(level, owner);
        AABB area = new AABB(pos, pos).inflate(radius);
        record Exposure(Vec3 center, double dist, float seen) {}
        var exposures = new IdentityHashMap<Entity, Exposure>();
        for (var hit : TargetContacts.partContacts(level, area, pos, (contact, body) -> {
            if (body == bomb || !body.isAlive() || body.isSpectator()
                    || body instanceof ClockBombEntity || body instanceof Projectile) return false;
            if (owner != null && (body == owner || body instanceof StandEntity stand && stand.getUser() == owner)) return false;
            Vec3 center = contact.position().add(0, contact.getBbHeight() * 0.5, 0);
            double dist = center.distanceTo(pos) / radius;
            if (dist > 1.0) return false;
            float seen = Explosion.getSeenPercent(pos, contact);
            if (seen <= 0.0F) return false;
            exposures.put(contact, new Exposure(center, dist, seen));
            return true;
        })) {
            Entity e = hit.owner();
            Exposure exposure = exposures.get(hit.contact());
            Vec3 center = exposure.center();
            double dist = exposure.dist();
            float seen = exposure.seen();
            float amount = damage * (float) (1.0 - dist * 0.5) * (0.4F + 0.6F * seen);
            int cooldown = e.invulnerableTime;
            if (e instanceof LivingEntity) {
                e.invulnerableTime = 0;
            }
            // 1.16 hit a player a second time with armor bypass when the first hurt failed; one native hurt
            // keeps PvP, team and other mods' refusals intact
            boolean hurt = hit.contact().hurt(e instanceof Player ? playerDamageSource(level, owner) : source, amount);
            if (!hurt && e.invulnerableTime == 0) {
                // a refused blast leaves the cooldown of the hit before it; a shield's block set its own
                e.invulnerableTime = cooldown;
            }
            if (hurt && e instanceof LivingEntity) {
                Vec3 dir = center.subtract(pos);
                dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(0, 1, 0) : dir.normalize();
                double kb = (small ? 0.35 : 1.1) * (1.0 - dist);
                e.setDeltaMovement(e.getDeltaMovement().add(dir.x * kb, 0.25 + dir.y * kb * 0.6, dir.z * kb));
                e.hurtMarked = true;
            }
        }

        if (!small && level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
            int r = Math.max(1, (int) Math.floor(radius * 0.6F));
            BlockPos origin = BlockPos.containing(pos);
            for (BlockPos p : BlockPos.betweenClosed(origin.offset(-r, -r, -r), origin.offset(r, r, r))) {
                if (p.distSqr(origin) > r * r) {
                    continue;
                }
                BlockState state = level.getBlockState(p);
                if (state.isAir() || level.getBlockEntity(p) != null) {
                    continue;
                }
                float hardness = state.getDestroySpeed(level, p);
                if (hardness >= 0.0F && hardness <= 0.8F && mayBreak(level, p, state, owner)) {
                    BlockPos block = p.immutable();
                    if (StandBlockBreaking.hit(level, block, owner)) {
                        level.destroyBlock(block, true);
                    }
                }
            }
        }
    }

    private static boolean mayBreak(ServerLevel level, BlockPos pos, BlockState state, @Nullable LivingEntity owner) {
        // the core's block-break rule and claims on top of the donor's mobGriefing; an absent owner leaves the rule only
        return owner != null ? JojoModUtil.canEntityDestroy(level, pos, state, owner) : JojoModUtil.breakingBlocksEnabled(level);
    }

    private static Holder<DamageType> type(Level level, ResourceKey<DamageType> key) {
        return level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(key);
    }

    /** 1.16 BombDamage: an explosion-marked "bnrwk_bomb" source attributed to the owner. */
    public static DamageSource playerDamageSource(Level level, @Nullable LivingEntity owner) {
        return new DamageSource(type(level, BOMB_DAMAGE), owner, owner);
    }

    /** 1.16: the owner's manifested Stand's "bnrwk_bomb" Stand damage, else an explosion attributed to the owner. */
    public static DamageSource createDamageSource(Level level, @Nullable LivingEntity owner) {
        if (owner != null) {
            StandPower power = StandPower.get(owner);
            StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
            // only this Stand's body: a Stand that replaced it does not take the pins' hits
            if (stand != null && power.getPowerType() == BnrwkAddon.STAND.get()) {
                DamageSource source = new DamageSource(type(level, STAND_BOMB_DAMAGE), stand, owner);
                ((DamageSourceModified) source).jojo_ripples$setStandPower(power);
                return source;
            }
        }
        return level.damageSources().explosion(owner, owner);
    }
}
