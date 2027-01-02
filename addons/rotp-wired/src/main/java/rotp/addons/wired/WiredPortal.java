package rotp.addons.wired;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.FinishedChunks;
import rotp.core.subsystems.history.items.ItemWatcher;

/** One physical water platter per link, placed by a player or carried by a creature. */
@EventBusSubscriber(modid = WiredAddon.MOD_ID)
public final class WiredPortal {
    private static final double MAX_DISTANCE_SQR = 16.0 * 16.0;
    private static final double HALF_WIDTH = 0.375;
    private static final double COUNTER_RANGE = 1.5;
    private static final Set<LivingEntity> OPEN = Collections.newSetFromMap(new WeakHashMap<>());
    private static final WeakHashMap<Entity, Vec3> ARRIVALS = new WeakHashMap<>();

    private ServerLevel world;
    private BlockPos pot;
    private ItemStack bait = ItemStack.EMPTY;
    private WiredBait.Spot selected;
    private boolean carried;
    private final WeakHashMap<ItemEntity, Long> retryAt = new WeakHashMap<>();
    private long nextNotice;

    static void removed(ServerLevel level, BlockPos pos) {
        for (LivingEntity user : List.copyOf(OPEN)) {
            WiredPortal link = WiredData.of(user).session();
            if (!link.carried && level == link.world && pos.equals(link.pot)) link.clear(user);
        }
    }

    boolean carried() { return carried; }

    private static Vec3 carriedSurface(LivingEntity user) {
        double yaw = Math.toRadians(user.yBodyRot);
        double offset = user.getBbWidth() * 0.5 + 0.5;
        return user.position().add(-Math.sin(yaw) * offset, user.getEyeHeight() * 0.6, Math.cos(yaw) * offset);
    }

    /** Borrow a real specimen from the mob's kit or hand. The sample stays there for the entire link. */
    boolean ambush(Mob mob, LivingEntity target, WiredData data) {
        if (!(mob.level() instanceof ServerLevel level) || !data.carriedPlatter().is(WiredAddon.PLATTER_ITEM.get())) {
            return false;
        }
        Vec3 aim = target.getBoundingBox().getCenter();
        if (selected != null && valid(mob, data) && selected.matches(level, mob, pot, bait)
                && canReach(level, mob, selected, target, aim)) return true;
        if (data.remote(0) || data.remote(1)) return false;
        Vec3 surface = carriedSurface(mob);
        BlockPos at = BlockPos.containing(surface);
        for (ItemStack sample : List.of(data.feather(), mob.getMainHandItem(), mob.getOffhandItem())) {
            if (sample.isEmpty()) continue;
            WiredBait.Spot best = null;
            for (WiredBait.Spot spot : WiredBait.find(level, mob, at, sample)) {
                if (canReach(level, mob, spot, target, aim)
                        && (best == null || spot.position().distanceToSqr(aim) < best.position().distanceToSqr(aim))) {
                    best = spot;
                }
            }
            if (best == null) continue;
            if (selected != null) clear(mob);
            carried = true;
            world = level;
            pot = at;
            bait = sample;
            selected = best;
            data.portal(surface, selected.position());
            OPEN.add(mob);
            splash(level, mob, surface);
            return true;
        }
        return false;
    }

    private static boolean canReach(ServerLevel level, Mob mob, WiredBait.Spot spot, LivingEntity target, Vec3 aim) {
        Vec3 from = spot.position();
        return spot.entity() != target && from.distanceToSqr(aim) <= Mth.square(44 * StandUserSize.stand(mob).rangeScale())
                && level.clip(new ClipContext(from, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob))
                        .getType() == HitResult.Type.MISS;
    }

    private static double maxDistanceSqr(LivingEntity user) {
        return MAX_DISTANCE_SQR * Mth.square(StandUserSize.stand(user).rangeScale());
    }

    private static AABB opening(Vec3 surface) {
        return new AABB(surface.x - HALF_WIDTH, surface.y, surface.z - HALF_WIDTH,
                surface.x + HALF_WIDTH, surface.y + 0.4, surface.z + HALF_WIDTH);
    }

    private boolean valid(LivingEntity user, WiredData data) {
        if (pot == null || world != user.level() || !data.active() || !user.isAlive()
                || user.distanceToSqr(Vec3.atCenterOf(pot)) > maxDistanceSqr(user) || !world.hasChunkAt(pot)) {
            return false;
        }
        if (carried) {
            return data.carriedPlatter().is(WiredAddon.PLATTER_ITEM.get()) && !bait.isEmpty()
                    && (bait == data.feather() || bait == user.getMainHandItem() || bait == user.getOffhandItem());
        }
        return world.getBlockState(pot).is(WiredAddon.PLATTER.get());
    }

    /** Only the summoned user's dropped bait can open the link. */
    @SubscribeEvent
    public static void itemTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof ItemEntity item) || !(item.level() instanceof ServerLevel level)
                || !item.isAlive() || arriving(item) || !(item.getOwner() instanceof LivingEntity user)
                || user.level() != level || !user.isAlive() || !user.hasData(WiredAddon.PORTAL.get())) {
            return;
        }
        BlockPos pos = item.blockPosition();
        if (user.distanceToSqr(Vec3.atCenterOf(pos)) > maxDistanceSqr(user) || !level.hasChunkAt(pos)) {
            return;
        }
        if (!level.getBlockState(pos).is(WiredAddon.PLATTER.get())) return;
        WiredData data = WiredData.of(user);
        WiredPortal session = data.session();
        if (!data.active() || pos.equals(session.pot) || occupied(level, pos, user)) return;
        Vec3 surface = Vec3.atBottomCenterOf(pos).add(0, WiredPlatterBlock.WATER_HEIGHT, 0);
        if (opening(surface).intersects(item.getBoundingBox())) {
            session.arm(level, user, pos, surface, item);
        }
    }

    // A placed platter holds one link. Another owner's drop would open a second exit for the same water.
    private static boolean occupied(ServerLevel level, BlockPos pos, LivingEntity user) {
        for (LivingEntity other : OPEN) {
            WiredPortal link = WiredData.of(other).session();
            if (other != user && !link.carried && link.world == level && pos.equals(link.pot)
                    && link.valid(other, WiredData.of(other))) return true;
        }
        return false;
    }

    private void arm(ServerLevel level, LivingEntity user, BlockPos pos, Vec3 surface, ItemEntity item) {
        long now = level.getGameTime();
        if (item.getItem().isEmpty() || now < retryAt.getOrDefault(item, 0L)) return;
        ItemStack sample = item.getItem().copyWithCount(1);
        List<WiredBait.Spot> spots = WiredBait.find(level, user, pos, sample);
        if (spots.isEmpty()) {
            retryAt.put(item, now + 20);
            if (now >= nextNotice && user instanceof Player player) {
                player.displayClientMessage(Component.translatable("message.rotp_wired.no_bait_spot"), true);
                nextNotice = now + 80;
            }
            return;
        }
        // Only replace the previous link after the owner's new drop has a real match.
        if (selected != null) {
            clear(user);
        }
        world = level;
        pot = pos.immutable();
        bait = sample;
        user.setData(WiredAddon.BAIT.get(), sample);
        ItemWatcher.took(user, item, 1, sample);
        selected = spots.getFirst();
        ItemStack rest = item.getItem().copy();
        rest.shrink(1);
        if (rest.isEmpty()) {
            item.discard();
        } else {
            item.setItem(rest);
        }
        WiredData data = WiredData.of(user);
        data.portal(surface, selected.position());
        OPEN.add(user);
        splash(level, user, surface);
    }

    void tick(LivingEntity user) {
        if (pot == null) {
            return;
        }
        WiredData data = WiredData.of(user);
        if (carried) {
            Vec3 moving = carriedSurface(user);
            pot = BlockPos.containing(moving);
            data.portal(moving, data.exit());
        }
        if (!valid(user, data)) {
            clear(user);
            return;
        }
        Vec3 surface = data.surface();
        AABB opening = opening(surface);
        if (!selected.matches(world, user, pot, bait) && !choose(user, false)) {
            return;
        }
        Vec3 exit = selected.position();
        if (!exit.equals(data.exit())) {
            data.portal(surface, exit);
        }
        // The far end is visible as a faint water drop, including before the first cast.
        if (world.getGameTime() % 12 == 0) {
            world.sendParticles(ParticleTypes.DRIPPING_WATER, exit.x, exit.y, exit.z, 1, 0, 0, 0, 0);
        }
        if (exit.distanceToSqr(surface) < 2.25) {
            return;
        }
        for (ItemEntity item : world.getEntitiesOfClass(ItemEntity.class, opening)) {
            if (!item.isAlive() || isBait(item) || arriving(item) || !fits(world, item, exit)) {
                continue;
            }
            item.teleportTo(exit.x, exit.y, exit.z);
            item.setDeltaMovement(0, -0.1, 0);
            item.hurtMarked = true;
            arrived(item);
            splash(world, user, surface);
            splash(world, user, exit);
        }
    }

    boolean next(LivingEntity user) {
        WiredData data = WiredData.of(user);
        if (selected == null || !valid(user, data)) {
            return false;
        }
        for (int slot = 0; slot < 2; slot++) {
            WiredHook hook = data.hook(slot);
            if (hook != null && hook.usesPortal() && hook.hasHookedEntity()) {
                return false;
            }
        }
        return choose(user, true);
    }

    private boolean choose(LivingEntity user, boolean advance) {
        List<WiredBait.Spot> spots = WiredBait.find(world, user, pot, bait);
        if (spots.isEmpty()) {
            if (user instanceof Player player) {
                player.displayClientMessage(Component.translatable("message.rotp_wired.bait_lost"), true);
            }
            clear(user);
            return false;
        }
        int current = spots.indexOf(selected);
        int index = current < 0 ? 0 : (current + (advance ? 1 : 0)) % spots.size();
        WiredData data = WiredData.of(user);
        WiredBait.Spot replacement = spots.get(index);
        if (!replacement.equals(selected)) {
            releaseRemote(data);
        }
        selected = replacement;
        data.portal(data.surface(), selected.position());
        splash(world, user, data.surface());
        return true;
    }

    Vec3 hookPosition() {
        return selected == null ? null : selected.hookPosition();
    }

    boolean isBait(Entity entity) {
        return selected != null && entity != null && selected.entity() == entity;
    }

    private static void releaseRemote(WiredData data) {
        for (int slot = 0; slot < 2; slot++) {
            WiredHook hook = data.hook(slot);
            if (hook != null && hook.usesPortal()) {
                data.release(slot);
            }
        }
    }

    void clear(LivingEntity user) {
        WiredData data = WiredData.of(user);
        OPEN.remove(user);
        releaseRemote(data);
        Vec3 surface = data.surface();
        // Only a dropped sample was paid for. A carried platter borrows its sample.
        ItemStack refund = user.removeData(WiredAddon.BAIT.get());
        carried = false;
        ServerLevel original = world;
        bait = ItemStack.EMPTY;
        selected = null;
        world = null;
        pot = null;
        retryAt.clear();
        data.portal(null, null);
        if (refund != null && !refund.isEmpty() && user.level() instanceof ServerLevel level) {
            if (surface != null && original != null && original.hasChunkAt(BlockPos.containing(surface))) {
                level = original;
            } else {
                surface = user.position();
            }
            ItemEntity item = new ItemEntity(level, surface.x, surface.y + 0.3, surface.z, refund, 0, 0.25, 0);
            item.setDefaultPickUpDelay();
            arrived(item);
            if (level.addFreshEntity(item)) {
                ItemWatcher.returning(item, user, refund, null);
            } else if (user instanceof Player player) {
                player.getInventory().placeItemBackInInventory(refund);
            }
        }
    }

    // Bait under a low ceiling or a block over its exit would bury what comes through. It waits in the water instead.
    private static boolean fits(ServerLevel level, Entity entity, Vec3 destination) {
        return level.noCollision(entity, entity.getBoundingBox().move(destination.subtract(entity.position())));
    }

    /** An item reeled into the dish must leave its arrival area before it can enter again. */
    static void arrived(Entity entity) {
        if (entity instanceof ItemEntity || entity instanceof Projectile) {
            ARRIVALS.put(entity, entity.position());
        }
    }

    private static boolean arriving(Entity entity) {
        Vec3 at = ARRIVALS.get(entity);
        if (at == null) {
            return false;
        }
        if (at.distanceToSqr(entity.position()) <= 2.25) {
            return true;
        }
        ARRIVALS.remove(entity);
        return false;
    }

    /** Intercept before a fast nail or arrow can cross the whole aperture and hit a block in one tick. */
    @SubscribeEvent
    public static void projectileTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Projectile shot) || !(shot.level() instanceof ServerLevel level)
                || shot instanceof WiredHook || !shot.isAlive() || arriving(shot) || OPEN.isEmpty()) {
            return;
        }
        Vec3 from = shot.position();
        Vec3 motion = shot.getDeltaMovement();
        if (motion.lengthSqr() < 1.0E-10) {
            return;
        }
        Crossing first = null;
        for (LivingEntity owner : OPEN) {
            if (owner.level() != level || !owner.isAlive()) {
                continue;
            }
            WiredData data = WiredData.of(owner);
            WiredPortal link = data.session();
            if (link.selected == null || !link.valid(owner, data)) {
                continue;
            }
            Vec3 surface = data.surface();
            Vec3 exit = link.selected.position();
            if (surface.distanceToSqr(exit) < 2.25) {
                continue;
            }
            AABB water = opening(surface);
            Vec3 outbound = motion.y >= 0 ? null : water.contains(from) ? from
                    : water.clip(from, from.add(motion)).orElse(null);
            Vec3 inbound = shot.getOwner() == owner ? null : counterEntry(from, motion, exit);
            if (outbound == null && inbound == null) {
                continue;
            }
            boolean back = outbound == null || inbound != null && from.distanceToSqr(inbound) < from.distanceToSqr(outbound);
            Vec3 entry = back ? inbound : outbound;
            if ((first == null || from.distanceToSqr(entry) < from.distanceToSqr(first.entry()))
                    && link.selected.matches(level, owner, link.pot, link.bait)) {
                first = new Crossing(owner, surface, exit, entry, back);
            }
        }
        if (first != null && clearPath(level, shot, from, first.entry()) && fits(level, shot, first.destination())) {
            first.transfer(level, shot);
        }
    }

    private static Vec3 counterEntry(Vec3 from, Vec3 motion, Vec3 exit) {
        Vec3 offset = exit.subtract(from);
        double toward = offset.dot(motion);
        if (toward <= 0) {
            return null;
        }
        double speedSqr = motion.lengthSqr();
        double outside = offset.lengthSqr() - COUNTER_RANGE * COUNTER_RANGE;
        double discriminant = toward * toward - speedSqr * outside;
        if (discriminant < 0) {
            return null;
        }
        double t = Math.max(0, (toward - Math.sqrt(discriminant)) / speedSqr);
        return t <= 1 ? from.add(motion.scale(t)) : null;
    }

    private static boolean clearPath(ServerLevel level, Projectile shot, Vec3 from, Vec3 entry) {
        if (from.equals(entry)) {
            return true;
        }
        AABB path = new AABB(from, entry);
        if (path.maxY < level.getMinBuildHeight() || path.minY >= level.getMaxBuildHeight()
                || !FinishedChunks.areReady(level, BlockPos.containing(path.minX, path.minY, path.minZ),
                    BlockPos.containing(path.maxX, path.maxY, path.maxZ))
                || level.clip(new ClipContext(from, entry, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shot))
                        .getType() != HitResult.Type.MISS) {
            return false;
        }
        return ProjectileUtil.getEntityHitResult(level, shot, from, entry, path.inflate(1),
                other -> other != shot.getOwner() && other.canBeHitByProjectile()) == null;
    }

    private record Crossing(LivingEntity owner, Vec3 surface, Vec3 exit, Vec3 entry, boolean back) {
        Vec3 destination() {
            return back ? surface.add(0, 0.3, 0) : exit;
        }

        void transfer(ServerLevel level, Projectile shot) {
            Vec3 velocity = shot.getDeltaMovement();
            Vec3 destination = destination();
            if (back) {
                double speed = Math.max(velocity.length(), 0.8);
                velocity = owner.getEyePosition().subtract(destination).normalize().scale(speed);
            }
            shot.teleportTo(destination.x, destination.y, destination.z);
            shot.setDeltaMovement(velocity);
            shot.hurtMarked = true;
            arrived(shot);
            splash(level, owner, surface);
            splash(level, owner, exit);
        }
    }

    private static void splash(ServerLevel level, LivingEntity user, Vec3 center) {
        level.sendParticles(ParticleTypes.SPLASH, center.x, center.y, center.z, 8, 0.15, 0.1, 0.15, 0);
        level.playSound(null, BlockPos.containing(center), SoundEvents.FISHING_BOBBER_SPLASH,
                user.getSoundSource(), 0.7F, 1.2F);
    }
}
