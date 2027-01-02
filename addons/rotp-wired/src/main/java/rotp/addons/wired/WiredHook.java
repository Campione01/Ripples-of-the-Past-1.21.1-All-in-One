package rotp.addons.wired;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.event.EventHooks;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.FinishedChunks;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.JojoModUtil;

/** The two winches share one server simulation, whether the wire starts at the mouth or the bait. */
public final class WiredHook extends OwnerBoundProjectileEntity {
    private static final EntityDataAccessor<Integer> SLOT =
            SynchedEntityData.defineId(WiredHook.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MOTION =
            SynchedEntityData.defineId(WiredHook.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> REELING =
            SynchedEntityData.defineId(WiredHook.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<BlockPos> BAIT_BLOCK =
            SynchedEntityData.defineId(WiredHook.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Vector3f> BAIT_OFFSET =
            SynchedEntityData.defineId(WiredHook.class, EntityDataSerializers.VECTOR3);
    private static final int FREE = 0, FLYING = 1, BLOCK = 2, CAUGHT = 3, SLAP = 4, SENDING = 5;
    private static final double CAST_SPEED = 1.8;
    private static final double REEL_SPEED = 1.1;
    private static final int SWING_TICKS = 8;
    private static final float HALF_ARC = 75.0F;
    private static final double SLAP_REACH = 5.0;
    public static final String GOLDEN_THROW = "rotp_wired:golden_throw";
    private static final float BREAK_FORCE = 6.0F;
    private static final int STALL_TICKS = 60;
    private static final double PROGRESS = 0.05;

    private final Set<Integer> slapped = new HashSet<>();
    private double timeRemainder;
    private double length;
    private int reelDirection;
    private int swingTick;
    private float swingYaw;
    private Vec3 aim;
    private Entity tracked;
    private Entity caught;
    private Entity caughtContact;
    private LivingEntity assignment;
    private boolean rescue;
    private Entity released;
    private BlockPos anchor;
    private BlockPos lastSwitch;
    private double closest;
    private int stalled;

    public WiredHook(EntityType<? extends WiredHook> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SLOT, 0);
        builder.define(MOTION, FREE);
        builder.define(REELING, false);
        builder.define(BAIT_BLOCK, BlockPos.ZERO);
        builder.define(BAIT_OFFSET, new Vector3f());
    }

    public LivingEntity user() { return getOwner(); }
    public int slot() { return entityData.get(SLOT); }
    public boolean remote() { return getType() == WiredAddon.POT_HOOK.get(); }
    public boolean reeling() { return entityData.get(REELING); }
    public boolean slapping() { return motion() == SLAP; }
    public boolean latched() { return motion() == BLOCK || hasHookedEntity(); }
    public boolean hasHookedEntity() { return motion() == CAUGHT || motion() == SENDING; }
    /** A bait hook and a Send Away line both run through the link, so they end with it. */
    boolean usesPortal() { return remote() || motion() == SENDING; }

    double cableLength() { return length; }
    private int motion() { return entityData.get(MOTION); }
    private double reach() { return (remote() ? 44.0 : 32.0) * StandUserSize.stand(user()).rangeScale(); }
    private double slapReach() { return SLAP_REACH * StandUserSize.moveSizeScale(user()); }

    @Override public int ticksLifespan() { return Integer.MAX_VALUE; }
    @Override protected boolean shouldFollowOwner() { return false; }
    @Override protected boolean runsInOwnerTime() { return true; }
    @Override protected float getMaxHardnessBreakable() { return -1.0F; }
    @Override public boolean standDamage() { return true; }
    @Override protected float getBaseDamage() { return slapping() ? 5.0F : 2.0F; }
    @Override protected float knockbackMultiplier() { return slapping() ? 0.6F : 0.0F; }
    @Override protected boolean shouldHurtThroughInvulTicks() { return true; }
    @Override public boolean canBeDeflected(@Nullable Entity context) { return false; }
    @Override public boolean isPickable() { return latched(); }
    @Override public boolean canBeHitByProjectile() { return latched() && isAlive(); }
    @Override public float getPickRadius() { return 0.3F; }

    @Override
    public Vec3 getOriginPoint(float partialTick) {
        if (remote()) {
            Vector3f offset = entityData.get(BAIT_OFFSET);
            return Vec3.atLowerCornerOf(entityData.get(BAIT_BLOCK)).add(offset.x, offset.y, offset.z);
        }
        LivingEntity owner = user();
        return owner == null ? position() : owner.getEyePosition(partialTick).subtract(0, 0.14, 0);
    }

    private void syncBait(Vec3 from) {
        BlockPos block = BlockPos.containing(from);
        entityData.set(BAIT_BLOCK, block);
        entityData.set(BAIT_OFFSET, from.subtract(Vec3.atLowerCornerOf(block)).toVector3f());
    }

    private void reset(LivingEntity user, int slot, int motion) {
        setOwner(user);
        entityData.set(SLOT, slot);
        entityData.set(MOTION, motion);
        entityData.set(REELING, false);
        reelDirection = 0;
        tracked = null;
        caught = null;
        caughtContact = null;
        assignment = null;
        rescue = false;
        released = null;
        anchor = null;
        lastSwitch = null;
        stalled = 0;
        aim = null;
        slapped.clear();
        setDeltaMovement(Vec3.ZERO);
    }

    public void cast(LivingEntity user, int slot, Vec3 from, Vec3 aimPoint, boolean remote) {
        Entity previous = caughtContact;
        boolean redirect = isAddedToLevel() && remote == remote();
        reset(user, slot, FLYING);
        if (remote) {
            syncBait(from);
        }
        if (!redirect) {
            // Container bait anchors the wire inside the block. The physical barb must emerge outside it.
            Vec3 exit = remote ? WiredData.of(user).exit() : null;
            boolean embedded = exit != null && level().hasChunkAt(BlockPos.containing(from))
                    && !level().getBlockState(BlockPos.containing(from))
                            .getCollisionShape(level(), BlockPos.containing(from)).isEmpty();
            setPos(embedded ? exit : from);
        }
        aim = withinReach(from, aimPoint);
        tracked = TargetContacts.candidates(level(), this, new AABB(aim, aim).inflate(0.2), this::canCatchContact).stream()
                .min(Comparator.comparingDouble(entity -> entity.distanceToSqr(aim))).orElse(null);
        // A redirected hook leaves the old target's hitbox before it can catch that target again.
        released = previous != null && tracked != null && TargetContacts.owner(previous) == TargetContacts.owner(tracked)
                ? null : previous;
        length = Math.min(reach(), from.distanceTo(aim) + 0.5);
        directTowards(aim);
    }

    void castForMob(Mob mob, int slot, Vec3 from, LivingEntity target, boolean rescue) {
        cast(mob, slot, from, target.getBoundingBox().getCenter(), remote());
        this.rescue = rescue;
        assignment = target;
        tracked = target;
    }

    boolean workingLine() {
        return assignment != null && assignment.isAlive() && (motion() == FLYING || hasHookedEntity());
    }

    boolean serving(LivingEntity target, boolean saving) {
        return workingLine() && assignment == target && rescue == saving;
    }

    public void slap(LivingEntity user, int slot) {
        reset(user, slot, SLAP);
        swingTick = 0;
        swingYaw = user.getYRot();
        length = slapReach();
        setPos(getOriginPoint(1.0F));
    }

    public void sendAway(LivingEntity user, int slot, LivingEntity target) {
        sendAwayContact(user, slot, target);
    }

    void sendAwayContact(LivingEntity user, int slot, Entity target) {
        reset(user, slot, SENDING);
        setPos(getOriginPoint(1.0F));
        WiredData data = WiredData.of(user);
        if (data.surface() == null || data.exit() == null
                || user.distanceToSqr(target) > Mth.square(WiredAbility.sendRange(user))
                || user.distanceToSqr(data.surface()) > Mth.square(WiredAbility.potReach(user))
                || !(TargetContacts.owner(target) instanceof LivingEntity) || !canCatchContact(target)) {
            discard();
            return;
        }
        attach(target, data.surface(), SENDING);
    }

    public void reel(int direction) {
        if (motion() != SENDING && !slapping()) {
            reelDirection = Integer.signum(direction);
            entityData.set(REELING, reelDirection != 0);
        }
    }

    private Vec3 withinReach(Vec3 origin, Vec3 point) {
        Vec3 delta = point.subtract(origin);
        return delta.lengthSqr() <= reach() * reach() ? point : origin.add(delta.normalize().scale(reach()));
    }

    private void directTowards(Vec3 end) {
        Vec3 delta = end.subtract(position());
        setDeltaMovement(delta.lengthSqr() > CAST_SPEED * CAST_SPEED ? delta.normalize().scale(CAST_SPEED) : delta);
        rotateTowardsMovement(1.0F);
    }

    @Override
    protected boolean shouldExpire(@Nullable Entity owner) {
        if (!(owner instanceof LivingEntity living) || owner.level() != level() || super.shouldExpire(owner)) {
            return true;
        }
        WiredData data = WiredData.of(living);
        return !data.active() || data.hook(slot()) != this
                || (remote() || motion() == SENDING) && (data.exit() == null || data.surface() == null);
    }

    // DamagingEntity runs this inside the core ability scope. One step owns both the sweep and its movement.
    @Override
    protected void checkHit() {
        if (!(level() instanceof ServerLevel server) || !isAlive()) {
            return;
        }
        timeRemainder += ownerTimeStep();
        while (timeRemainder >= 1.0 && isAlive()) {
            timeRemainder -= 1.0;
            step(server, WiredData.of(user()));
        }
    }

    @Override
    protected void moveProjectile() {
        // Server movement is committed at the first impact. Clients use the tracked position.
    }

    private void step(ServerLevel server, WiredData data) {
        if (assignment != null && !canCatch(assignment)) {
            discard();
            return;
        }
        if (remote()) {
            Vec3 point = data.session().hookPosition();
            syncBait(point == null ? data.exit() : point);
        }
        Vec3 origin = motion() == SENDING ? data.surface() : getOriginPoint(1.0F);
        if (slapping()) {
            swing(origin);
            return;
        }
        if (motion() == FLYING) {
            fly(server, origin);
            return;
        }
        int direction = motion() == SENDING ? -1 : reelDirection;
        entityData.set(REELING, direction != 0);
        length = Mth.clamp(length + direction * REEL_SPEED, 0.0, reach());
        if (hasHookedEntity()) {
            haul(data, origin, direction);
            return;
        }
        if (length < 0.05) {
            discard();
            return;
        }
        if (motion() == BLOCK) {
            if (position().distanceTo(origin) <= length + 0.5 && supported(server)) {
                return;
            }
            anchor = null;
            entityData.set(MOTION, FREE);
        }
        Vec3 offset = position().subtract(origin);
        boolean water = server.getFluidState(blockPosition()).is(FluidTags.WATER);
        Vec3 motion = getDeltaMovement().scale(water ? 0.8 : 0.98).add(0, water ? 0.03 : -0.06, 0);
        Vec3 next = offset.add(motion);
        if (next.lengthSqr() > length * length) {
            Vec3 outward = next.normalize();
            next = outward.scale(length);
            motion = motion.subtract(outward.scale(Math.max(0, motion.dot(outward))));
        }
        setDeltaMovement(motion);
        sweep(server, origin, origin.add(next));
        if (isAlive() && water && motion() == FREE) {
            tryFishing(server, random);
        }
    }

    private boolean supported(ServerLevel server) {
        if (!server.hasChunkAt(anchor)) return false;
        Vec3 local = position().subtract(Vec3.atLowerCornerOf(anchor));
        // Impact leaves the barb 0.01 blocks outside the struck face.
        return server.getBlockState(anchor).getCollisionShape(server, anchor, CollisionContext.of(this))
                .closestPointTo(local).filter(point -> point.closerThan(local, 0.011)).isPresent();
    }

    private void fly(ServerLevel server, Vec3 origin) {
        if (tracked != null && !stillCatchable(tracked)) tracked = null;
        if (tracked != null) aim = attachPoint(tracked);
        aim = withinReach(origin, aim);
        directTowards(aim);
        Vec3 end = position().add(getDeltaMovement());
        sweep(server, origin, end);
        if (isAlive() && motion() == FLYING && (position().distanceToSqr(aim) < 1.0E-6
                || server.getFluidState(blockPosition()).is(FluidTags.WATER))) {
            entityData.set(MOTION, FREE);
            length = origin.distanceTo(position());
            setDeltaMovement(Vec3.ZERO);
        }
        if (motion() != FLYING || !isAlive()) tracked = null;
    }

    private void sweep(ServerLevel server, Vec3 origin, Vec3 end) {
        Vec3 start = position();
        if (!loaded(start, end)) {
            discard();
            return;
        }
        BlockHitResult block = server.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this));
        Vec3 limit = block.getLocation();
        if (released != null && !released.getBoundingBox().inflate(0.2).contains(start)) {
            released = null;
        }
        // Ordinary targets (including loose items) require entry. A multipart limb can already surround the barb.
        EntityHitResult hit = TargetContacts.projectileRay(server, this, start, limit,
                new AABB(start, limit).inflate(0.4), 0.16F,
                (contact, body) -> (released == null || body != TargetContacts.owner(released)) && canCatchContact(contact))
                .map(target -> target.owner().isMultipartEntity()
                        ? new EntityHitResult(target.contact(), target.hitPoint()) : new EntityHitResult(target.contact())).orElse(null);
        if (hit != null && !EventHooks.onProjectileImpact(this, hit)) {
            attach(hit.getEntity(), origin, CAUGHT);
            return;
        }
        if (remote()) {
            activateSwitch(server, start, limit);
        }
        if (block.getType() == HitResult.Type.BLOCK && !EventHooks.onProjectileImpact(this, block)) {
            anchor = block.getBlockPos();
            setPos(limit.add(Vec3.atLowerCornerOf(block.getDirection().getNormal()).scale(0.01)));
            length = origin.distanceTo(position());
            setDeltaMovement(Vec3.ZERO);
            entityData.set(MOTION, BLOCK);
            playSound(SoundEvents.CHAIN_HIT, 0.6F, 1.1F);
            return;
        }
        setPos(end);
    }

    private boolean loaded(Vec3 first, Vec3 last) {
        AABB box = new AABB(first, last);
        // A barb that enters a loaded chunk which does not tick entities would hang there, frozen and out of reach.
        return box.maxY >= level().getMinBuildHeight() && box.minY < level().getMaxBuildHeight()
                && FinishedChunks.areReady(level(), BlockPos.containing(box.minX, box.minY, box.minZ),
                        BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                && level().getWorldBorder().isWithinBounds(BlockPos.containing(last))
                && (!(level() instanceof ServerLevel server) || server.isPositionEntityTicking(BlockPos.containing(last)));
    }

    private void activateSwitch(ServerLevel server, Vec3 start, Vec3 end) {
        var hit = server.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, this));
        BlockPos pos = hit.getBlockPos();
        if (hit.getType() != HitResult.Type.BLOCK || pos.equals(lastSwitch)
                || user() instanceof Player player && !server.mayInteract(player, pos)) {
            return;
        }
        BlockState state = server.getBlockState(pos);
        if (state.getBlock() instanceof LeverBlock lever) {
            lever.pull(state, server, pos, null);
            lastSwitch = pos;
        }
        else if (state.getBlock() instanceof ButtonBlock button && !state.getValue(BlockStateProperties.POWERED)) {
            button.press(state, server, pos, null);
            lastSwitch = pos;
        }
    }

    private boolean canCatchContact(Entity contact) {
        Entity body = TargetContacts.owner(contact);
        return contact.isAlive() && contact.level() == level() && !contact.isSpectator()
                && (contact == body && !body.isMultipartEntity() || contact.isPickable()) && canCatch(body);
    }

    private boolean stillCatchable(Entity contact) {
        return canCatchContact(contact) && (TargetContacts.owner(contact) == contact
                || TargetContacts.byId(level(), contact.getId()) == contact);
    }

    private boolean canCatch(Entity entity) {
        LivingEntity owner = user();
        if (entity.level() != level() || !entity.isAlive() || entity.isSpectator() || entity == owner
                || entity.getRootVehicle() == owner.getRootVehicle()
                || remote() && WiredData.of(owner).session().isBait(entity)) {
            return false;
        }
        if (assignment != null && entity != assignment && entity != assignment.getRootVehicle()) return false;
        if (owner instanceof Mob mob && entity instanceof LivingEntity living) {
            if (rescue) return living == assignment && CreatureBonds.relation(mob, living).isFriendly();
            if (!WiredMob.hostile(mob, living)) return false;
        }
        if (entity instanceof ItemEntity) {
            return true;
        }
        return entity instanceof LivingEntity living && harmable(living);
    }

    private boolean harmable(LivingEntity living) {
        LivingEntity owner = user();
        return !(living instanceof StandEntity stand && stand.getUser() == owner)
                && !(living instanceof Player player && (player.getAbilities().invulnerable
                    || owner instanceof Player attacker && !attacker.canHarmPlayer(player)))
                && JojoModUtil.canHarm(owner, living);
    }

    // A mount carries its riders along, so the line may move it only when it may move each of them too.
    private boolean ridersMovable(Entity body) {
        for (Entity rider : body.getIndirectPassengers()) {
            if (rider != caught && (!affects(rider, Kind.DISPLACEMENT)
                    || rider instanceof LivingEntity living && !harmable(living))) {
                return false;
            }
        }
        return true;
    }

    private static Vec3 attachPoint(Entity target) {
        return target.position().add(0, target.getBbHeight() * 0.55, 0);
    }

    private void attach(Entity contact, Vec3 origin, int mode) {
        Entity entity = TargetContacts.owner(contact);
        if (!affects(entity, Kind.DISPLACEMENT)) {
            discard();
            return;
        }
        caught = entity;
        caughtContact = contact;
        entityData.set(MOTION, mode);
        setPos(attachPoint(contact));
        length = origin.distanceTo(position());
        closest = length;
        stalled = 0;
        setDeltaMovement(Vec3.ZERO);
        if (rescue) {
            entity.resetFallDistance();
        } else if (entity instanceof LivingEntity) {
            hurtTarget(contact, user());
        }
        playSound(SoundEvents.CHAIN_PLACE, 0.7F, 1.15F);
    }

    private void haul(WiredData data, Vec3 origin, int direction) {
        if (!stillCatchable(caughtContact) || !affects(caught, Kind.DISPLACEMENT)) {
            discard();
            return;
        }
        Entity body = caught.getRootVehicle();
        if (body != caught && (!canCatch(body) || !affects(body, Kind.DISPLACEMENT)) || !ridersMovable(body)) {
            discard();
            return;
        }
        setPos(attachPoint(caughtContact));
        Vec3 pull = origin.subtract(position());
        double distance = pull.length();
        boolean sending = motion() == SENDING;
        if (distance > reach() + 1) {
            discard();
            return;
        }
        boolean progress = distance < closest - PROGRESS;
        if (progress) {
            closest = distance;
            stalled = 0;
        }
        if (caught instanceof LivingEntity) {
            StandPower power = StandPower.get(user());
            if (power != null && direction < 0) {
                power.consumeStamina(0.4F, true);
            }
            // Only a haul that brings the body closer trains the Stand, never a line left hanging on it.
            if (power != null && direction < 0 && progress) {
                power.addExp(0.002F * body.getBbWidth() * body.getBbWidth() * body.getBbHeight());
            }
        }
        if (length < 0.6 && distance < (sending ? 1.6 : 2.2)) {
            if (remote() || sending) {
                Vec3 destination = sending ? data.exit() : data.surface();
                if (WiredHookTransit.transfer(caught, destination)) {
                    WiredPortal.arrived(caught);
                    releasePair(data);
                }
            }
            else if (caught instanceof ItemEntity item) {
                item.setPos(user().position().add(0, 0.3, 0));
                item.setDeltaMovement(Vec3.ZERO);
                item.setNoPickUpDelay();
            }
            discard();
            return;
        }
        // Send Away and a creature's line wind by themselves. A body that a wall keeps from coming closer is let go.
        if (!progress && direction < 0 && (sending || !(user() instanceof Player)) && ++stalled >= STALL_TICKS) {
            discard();
            return;
        }
        if (distance <= length || direction > 0) {
            return;
        }
        WiredHook other = data.hook(1 - slot());
        boolean paired = other != null && other.isAlive() && other.caught == caught && other.remote() == remote();
        double torque = paired ? 2.0 : 1.0;
        Vec3 axis = pull.normalize();
        double speed = Mth.clamp((distance - length) * 0.45, 0.1, REEL_SPEED) * torque;
        Vec3 motion = body.getDeltaMovement();
        double current = motion.dot(axis);
        if (current < speed) {
            body.setDeltaMovement(motion.add(axis.scale(speed - current)));
            body.hurtMarked = true;
            body.resetFallDistance();
        }
    }

    private void releasePair(WiredData data) {
        WiredHook other = data.hook(1 - slot());
        if (other != null && other.caught == caught) {
            other.discard();
        }
    }

    void tryFishing(ServerLevel server, RandomSource rolls) {
        if (motion() != FREE || !server.getFluidState(blockPosition()).is(FluidTags.WATER)
                || rolls.nextInt(400) != 0) {
            return;
        }
        // Never register a second bobber or replace the player's fishing rod link.
        FishingHook bobber = new FishingHook(EntityType.FISHING_BOBBER, server) {
            @Override public Entity getOwner() { return WiredHook.this.user(); }
            @Override public boolean isOpenWaterFishing() { return openWater(server, blockPosition()); }
        };
        bobber.setPos(position());
        LootParams params = new LootParams.Builder(server)
                .withParameter(LootContextParams.ORIGIN, position())
                .withParameter(LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD))
                .withParameter(LootContextParams.THIS_ENTITY, bobber)
                .withParameter(LootContextParams.ATTACKING_ENTITY, user())
                .create(LootContextParamSets.FISHING);
        var table = server.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.FISHING);
        ItemEntity first = null;
        for (ItemStack stack : table.getRandomItems(params)) {
            if (stack.isEmpty()) continue;
            ItemEntity item = new ItemEntity(server, getX(), getY(), getZ(), stack);
            if (server.addFreshEntity(item) && first == null) first = item;
        }
        if (first == null) return;
        attach(first, getOriginPoint(1.0F), CAUGHT);
        server.sendParticles(ParticleTypes.SPLASH, getX(), getY(), getZ(), 6, 0.2, 0.05, 0.2, 0.3);
        playSound(SoundEvents.FISHING_BOBBER_SPLASH, 0.8F, 1.0F);
    }

    // Vanilla requires uniform 5x5 layers, starting in source water and never returning to water above air.
    private static boolean openWater(ServerLevel server, BlockPos center) {
        if (!FinishedChunks.areReadyForCollision(server, center.offset(-2, -1, -2), center.offset(2, 2, 2))) return false;
        boolean above = false;
        for (int y = -1; y <= 2; y++) {
            int air = 0;
            for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, y, -2), center.offset(2, y, 2))) {
                BlockState state = server.getBlockState(pos);
                if (state.isAir() || state.is(Blocks.LILY_PAD)) {
                    air++;
                } else if (above || !state.getFluidState().is(FluidTags.WATER) || !state.getFluidState().isSource()
                        || !state.getCollisionShape(server, pos).isEmpty()) {
                    return false;
                }
            }
            if (air != 0 && (air != 25 || y == -1)) return false;
            above = air == 25;
        }
        return true;
    }

    private void swing(Vec3 origin) {
        float sign = slot() == 0 ? -1.0F : 1.0F;
        float first = sign * (HALF_ARC - 2 * HALF_ARC * swingTick / SWING_TICKS);
        float last = sign * (HALF_ARC - 2 * HALF_ARC * ++swingTick / SWING_TICKS);
        double reach = slapReach();
        Vec3 end = origin.add(Vec3.directionFromRotation(0, swingYaw + last).scale(reach));
        if (loaded(origin, end)) {
            setPos(level().clip(new ClipContext(origin, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                    .getLocation());
        }
        AABB area = new AABB(origin, origin).inflate(reach, 0.6 * StandUserSize.moveSizeScale(user()), reach);
        for (var hit : TargetContacts.partContacts(level(), area, origin, (contact, body) ->
                !slapped.contains(body.getId()) && (body instanceof LivingEntity && canCatchContact(contact)
                        || contact instanceof Projectile shot && !(shot instanceof OwnerBoundProjectileEntity)
                            && shot.getOwner() != user() && shot.isAlive())
                        && inSwing(contact, origin, first, last))) {
            Entity target = hit.owner();
            slapped.add(target.getId());
            if (target instanceof LivingEntity) {
                hurtTarget(hit.contact(), user());
            }
            else if (target instanceof Projectile shot && affects(shot, Kind.DISPLACEMENT)) {
                Vec3 center = shot.getBoundingBox().getCenter();
                Vec3 delta = center.subtract(origin);
                if (shot instanceof ModdedProjectileEntity modded) {
                    if (!modded.canBeDeflected(user())) {
                        continue;
                    }
                    modded.setIsDeflected(delta, center);
                }
                shot.setDeltaMovement(delta.normalize().scale(Math.max(0.8, shot.getDeltaMovement().length())));
                shot.hurtMarked = true;
            }
        }
        if (swingTick >= SWING_TICKS) {
            discard();
        }
    }

    private boolean inSwing(Entity contact, Vec3 origin, float first, float last) {
        Vec3 center = contact.getBoundingBox().getCenter();
        Vec3 delta = center.subtract(origin);
        float yaw = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)) - swingYaw);
        return yaw >= Math.min(first, last) && yaw <= Math.max(first, last) && delta.horizontalDistance() <= slapReach()
                && loaded(origin, center) && level().clip(new ClipContext(origin, center, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide() || !latched() || !(amount >= BREAK_FORCE)
                || !(source.is(ModDamageTypes.STAND_ATTACK) || goldenSpin(source.getDirectEntity()))) {
            return false;
        }
        playSound(SoundEvents.CHAIN_BREAK, 0.9F, 1.0F);
        discard();
        return true;
    }

    // The projectile carries the spin it had at launch, even after the rider spends the charge or dismounts.
    private static boolean goldenSpin(@Nullable Entity direct) {
        return direct instanceof Projectile projectile
                && (Interplay.strength(projectile, Element.SPIN) >= 2
                        || projectile.getPersistentData().getBoolean(GOLDEN_THROW));
    }
}
