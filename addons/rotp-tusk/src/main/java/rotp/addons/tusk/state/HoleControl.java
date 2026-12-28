package rotp.addons.tusk.state;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.entity.HoleBodyEntity;
import rotp.addons.tusk.entity.HoleRecallTransit;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.SurfacePath;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.network.TuskRecallVisualPayload;
import rotp.addons.tusk.util.HoleSurfaceFrame;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;

@EventBusSubscriber(modid = TuskAddon.MOD_ID)
public final class HoleControl {
    public static final double SELECT_RANGE = 40.0;
    public static final double SPEED = 0.2;
    public static final int UPPER_ENTER_TICKS = 12;
    public static final int UPPER_EMERGE_TICKS = 6;
    private static final String CONTROL_ABILITY = "tusk_hole_control";
    private static final String ENTER_ABILITY = "tusk_hole_enter";
    private static final Vec3 DEFAULT_LOOK = new Vec3(0.0, 0.0, 1.0);

    private final LivingEntity owner;
    private final TuskState state;
    private int holeId = -1;
    private int entryId = -1;
    private int projectionId = -1;
    private Level controlLevel;
    private int ticks;
    private Vec3 anchor = Vec3.ZERO;
    private Vec3 wish = Vec3.ZERO;
    private Direction wishNormal = Direction.UP;
    private long inputTime = Long.MIN_VALUE;
    private boolean warp;
    private boolean pendingWarp;
    private boolean selfEntry;
    private int stage = 1;
    private int stageTicks;
    private Vec3 viewLook = DEFAULT_LOOK;
    private Vec3 viewForward = DEFAULT_LOOK;
    private Direction viewNormal = Direction.UP;
    private boolean jumpHeld;
    private boolean cancelHeld;
    private int warpTicks = -1;
    private long warpStarted;
    private Vec3 warpSource = Vec3.ZERO;
    private Vec3 warpExit = Vec3.ZERO;
    private DamageSource projectionDamage;

    public HoleControl(LivingEntity owner, TuskState state) {
        this.owner = owner;
        this.state = state;
    }

    public boolean active() {
        return holeId >= 0;
    }

    public boolean isWarping() {
        return active() && warpTicks >= 0;
    }

    public int stage() {
        return active() ? stage : 0;
    }

    public int stageTicks() {
        return stageTicks;
    }

    public boolean armOnly() {
        return stage() == 1;
    }

    public int nailCapacity() {
        return armOnly() ? 5 : 10;
    }

    public int id() {
        return holeId;
    }

    public int ticks() {
        return ticks;
    }

    public int entryId() {
        return entryId;
    }

    public boolean selfEntry() {
        return selfEntry;
    }

    public Vec3 anchor() {
        return anchor;
    }

    public Vec3 look() {
        return viewLook;
    }

    public Vec3 forward() {
        return viewForward;
    }

    public Vec3 eye() {
        NailHoleEntity hole = hole();
        return hole == null ? owner.getEyePosition()
                : hole.position().add(SurfacePath.normal(hole.getSurfaceNormal()).scale(armOnly() ? 0.6 : 0.95));
    }

    public NailHoleEntity hole() {
        return holeId >= 0 && controlLevel().getEntity(holeId) instanceof NailHoleEntity hole ? hole : null;
    }

    public NailHoleEntity entryHole() {
        return entryId >= 0 && controlLevel().getEntity(entryId) instanceof NailHoleEntity entry ? entry : null;
    }

    public HoleBodyEntity projection() {
        return projectionId >= 0 && controlLevel().getEntity(projectionId) instanceof HoleBodyEntity body ? body : null;
    }

    private Level controlLevel() {
        return controlLevel == null ? owner.level() : controlLevel;
    }

    public void clientLook(Vec3 look) {
        if (owner.level().isClientSide() && active() && !TimeStopRestrictions.isHeldByAbsoluteStop(owner)) {
            NailHoleEntity hole = hole();
            updateLook(look, hole == null ? Direction.UP : hole.getSurfaceNormal());
        }
    }

    public static boolean withinRange(LivingEntity user, NailHoleEntity hole, Vec3 origin) {
        return withinRange(user, hole.position(), origin);
    }

    private static boolean withinRange(LivingEntity user, Vec3 position, Vec3 origin) {
        double range = TuskConfig.holeControlRange() * StandUserSize.stand(user).rangeScale();
        return position.distanceToSqr(origin) <= range * range;
    }

    public static NailHoleEntity selected(LivingEntity user) {
        TuskState state = TuskAddon.state(user);
        if (state == null) {
            return null;
        }
        HoleControl control = state.holes();
        boolean active = control.active();
        Vec3 start = active ? control.eye() : user.getEyePosition();
        Vec3 end = start.add((active ? control.look() : user.getLookAngle())
                .scale(SELECT_RANGE * StandUserSize.stand(user).rangeScale()));
        Vec3 origin = active ? control.anchor() : user.position();
        NailHoleEntity best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (NailHoleEntity hole : user.level().getEntitiesOfClass(NailHoleEntity.class, new AABB(start, end).inflate(0.5),
                candidate -> candidate.getAct() == TuskAddon.ACT_3 && !candidate.isEntryHole()
                        && !candidate.isRemoved() && candidate.ownedBy(user)
                        && candidate.getId() != control.id() && withinRange(user, candidate, origin))) {
            Optional<Vec3> hit = hole.getBoundingBox().inflate(0.25).clip(start, end);
            if (hit.isPresent()) {
                double distance = start.distanceToSqr(hit.get());
                if (distance < nearest) {
                    nearest = distance;
                    best = hole;
                }
            }
        }
        return best;
    }

    public boolean switchSelected() {
        if (owner.level().isClientSide() || !active() || isWarping() || !canContinue(hole())) {
            return false;
        }
        NailHoleEntity next = selected(owner);
        if (next == null) {
            return false;
        }
        state.endCharge(false, 0);
        NailHoleEntity previous = hole();
        if (previous != null) {
            previous.setControlled(false);
        }
        holeId = next.getId();
        next.setControlled(true);
        ticks = 0;
        wish = Vec3.ZERO;
        pendingWarp = false;
        updateLook(viewLook, next.getSurfaceNormal());
        updateProjection();
        state.sync();
        return true;
    }

    public boolean start() {
        if (!canStart()) {
            return false;
        }
        NailHoleEntity hole = selected(owner);
        if (hole == null) {
            return false;
        }
        enter(hole, false);
        playVoiceLine(TuskAddon.TUSK3_CONTROL.get());
        return true;
    }

    private boolean canStart() {
        if (!(owner instanceof ServerPlayer) || active() || !validPower() || owner.isPassenger()
                || state.isCharging() || state.isShockwaving() || owner.isUsingItem()) {
            return false;
        }
        StandPower power = StandPower.get(owner);
        return power != null && !power.isAbilityOnCooldown(CONTROL_ABILITY) && !power.isAbilityOnCooldown(ENTER_ABILITY);
    }

    public boolean canSelfEnter() {
        return owner.onGround() && !owner.isPassenger() && state.getNailCount() > 0 && footSurface() != null;
    }

    private BlockHitResult footSurface() {
        Vec3 pos = owner.position();
        BlockHitResult hit = owner.level().clip(new ClipContext(pos.add(0.0, 0.2, 0.0), pos.add(0.0, -0.55, 0.0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        return hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP ? hit : null;
    }

    public boolean startSelf() {
        if (!canStart() || !canSelfEnter()) {
            return false;
        }
        BlockHitResult surface = footSurface();
        if (surface == null) {
            return false;
        }
        NailHoleEntity hole = new NailHoleEntity(owner, surface, false, (float) (5.0 * TuskConfig.damage(TuskAddon.ACT_3)));
        hole.setAct3();
        if (!owner.level().addFreshEntity(hole)) {
            return false;
        }
        if (!state.useNail()) {
            hole.discard();
            return false;
        }
        enter(hole, true);
        owner.level().playSound(null, owner, TuskAddon.TUSK_HOLE_ENTER.get(), owner.getSoundSource(), 1.0F, 1.0F);
        playVoiceLine(TuskAddon.TUSK3_SELF_ENTER.get());
        return true;
    }

    private void playVoiceLine(SoundEvent sound) {
        HoleBodyEntity body = projection();
        owner.level().playSound(null, body == null ? owner : body, sound, SoundSource.VOICE, 1.0F, 1.0F);
    }

    private void enter(NailHoleEntity hole, boolean self) {
        controlLevel = owner.level();
        holeId = hole.getId();
        ticks = 0;
        selfEntry = self;
        anchor = owner.position();
        wish = Vec3.ZERO;
        warp = false;
        pendingWarp = false;
        inputTime = Long.MIN_VALUE;
        hole.setControlled(true);
        stage = self ? 2 : 1;
        stageTicks = 0;
        jumpHeld = false;
        cancelHeld = false;
        viewNormal = hole.getSurfaceNormal();
        Quaternionf frame = HoleSurfaceFrame.turn(Direction.UP, viewNormal, DEFAULT_LOOK);
        viewLook = HoleSurfaceFrame.rotate(frame, owner.getLookAngle());
        viewForward = HoleSurfaceFrame.movement(frame, owner.getYRot(), 1.0F, 0.0F);
        owner.refreshDimensions();
        updateEntry();
        updateProjection();
        state.sync();
    }

    private void updateEntry() {
        BlockHitResult support = footSurface();
        NailHoleEntity previous = entryHole();
        if (previous != null) {
            if (support != null && previous.position().distanceToSqr(support.getLocation()) < 0.01) {
                return;
            }
            previous.discard();
        }
        entryId = -1;
        if (support == null) {
            return;
        }
        NailHoleEntity controlled = hole();
        NailHoleEntity entry = new NailHoleEntity(owner, support, false,
                controlled == null ? 5.0F : controlled.getInheritedDamage());
        entry.setEntryHole();
        if (owner.level().addFreshEntity(entry)) {
            entryId = entry.getId();
        }
    }

    private boolean validPower() {
        StandPower power = StandPower.get(owner);
        return owner.isAlive() && !owner.isRemoved() && state.getAct() == TuskAddon.ACT_3 && !state.isChangingAct()
                && power != null && power.getPowerType() == TuskAddon.TUSK.get() && power.isSummoned()
                && power.getSummonedStandEntity() instanceof TuskEntity stand && !stand.isManuallyControlled();
    }

    private boolean canContinue(NailHoleEntity hole) {
        return controlLevel == owner.level() && validPower() && !owner.isPassenger() && !owner.isUsingItem()
                && withinRange(owner, owner.position(), anchor) && hole != null && !hole.isRemoved()
                && hole.getAct() == TuskAddon.ACT_3 && hole.ownedBy(owner) && withinRange(owner, hole, anchor);
    }

    public void input(Vec3 motion, Direction normal, Vec3 look, boolean warp, boolean cancel) {
        if (owner.level().isClientSide() || !active() || normal == null || controlLevel != owner.level()
                || TimeStopRestrictions.isHeldByAbsoluteStop(owner)) {
            return;
        }
        cancel = cancel && StandManualInput.isShiftHeld(owner);
        if (isWarping()) {
            if (cancel) {
                stop(true);
            }
            return;
        }
        if (cancel && !cancelHeld) {
            cancelHeld = true;
            this.warp = false;
            pendingWarp = false;
            if (stage == 2) {
                setStage(1);
            } else {
                stop(true);
            }
            return;
        }
        cancelHeld = cancel;
        NailHoleEntity hole = hole();
        if (look != null && look.lengthSqr() > 0.5 && look.lengthSqr() < 2.0) {
            Direction surfaceNormal = hole == null ? normal : hole.getSurfaceNormal();
            updateLook(HoleSurfaceFrame.transport(look, normal, surfaceNormal), surfaceNormal);
        }
        if (motion == null || !Double.isFinite(motion.lengthSqr())) {
            return;
        }
        Vec3 axis = SurfacePath.normal(normal);
        Vec3 tangent = motion.subtract(axis.scale(motion.dot(axis)));
        wish = tangent.lengthSqr() > 1.0 ? tangent.normalize() : tangent;
        wishNormal = normal;
        this.warp |= warp && !jumpHeld;
        jumpHeld = warp;
        inputTime = owner.level().getGameTime();
    }

    private void updateLook(Vec3 look, Direction normal) {
        viewLook = look.normalize();
        Vec3 axis = SurfacePath.normal(normal);
        Vec3 tangent = viewLook.subtract(axis.scale(viewLook.dot(axis)));
        viewForward = tangent.lengthSqr() > 1.0E-5 ? tangent.normalize()
                : HoleSurfaceFrame.transport(viewForward, viewNormal, normal);
        viewNormal = normal;
    }

    private void setStage(int next) {
        state.endCharge(false, 0);
        stage = next;
        stageTicks = 0;
        owner.refreshDimensions();
        updateProjection();
        state.sync();
    }

    private void updateProjection() {
        NailHoleEntity hole = hole();
        if (hole != null) {
            hole.setExpanded(stage == 2);
        }
        NailHoleEntity entry = entryHole();
        if (entry != null) {
            entry.setExpanded(stage == 2);
        }
        HoleBodyEntity body = projection();
        if (body != null) {
            body.follow(this);
            return;
        }
        HoleBodyEntity created = new HoleBodyEntity(TuskAddon.HOLE_BODY_ENTITY.get(), owner.level());
        created.bind(owner);
        created.follow(this);
        if (owner.level().addFreshEntity(created)) {
            projectionId = created.getId();
        }
    }

    public Vec3 muzzle(HumanoidArm arm) {
        NailHoleEntity hole = hole();
        if (hole == null) {
            return owner.getEyePosition();
        }
        Vec3 normal = SurfacePath.normal(hole.getSurfaceNormal());
        Vec3 left = normal.cross(viewForward).normalize();
        Vec3 eye = eye();
        Vec3 tip = eye.add(viewLook.scale(0.7)).add(normal.scale(armOnly() ? -0.15 : -0.35));
        if (!armOnly()) {
            tip = tip.add(left.scale(arm == HumanoidArm.RIGHT ? -0.32 : 0.32));
        }
        BlockHitResult hit = owner.level().clip(new ClipContext(eye, tip, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().subtract(viewLook.scale(0.02)) : tip;
    }

    public Vec3 aimPoint() {
        Vec3 start = eye();
        Vec3 end = start.add(viewLook.scale(64.0));
        BlockHitResult block = owner.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        return block.getType() == HitResult.Type.BLOCK ? block.getLocation() : end;
    }

    public boolean ready() {
        NailHoleEntity hole = hole();
        return hole != null && ticks > 10.0 + owner.distanceTo(hole) * 1.5;
    }

    public void tick() {
        if (!active()) {
            return;
        }
        if (owner.level().isClientSide()) {
            ticks++;
            stageTicks++;
            return;
        }
        NailHoleEntity hole = hole();
        if (!canContinue(hole)) {
            stop(true);
            return;
        }
        ticks++;
        stageTicks++;
        followBodyHeight();
        if (ticks % 5 == 0) {
            updateEntry();
        }
        if (!isWarping() && inputTime != Long.MIN_VALUE && owner.level().getGameTime() - inputTime <= 10L) {
            Vec3 motion = HoleSurfaceFrame.transport(wish, wishNormal, hole.getSurfaceNormal()).scale(SPEED);
            hole.moveControlled(motion);
            if (warp && ready()) {
                pendingWarp = true;
            }
        }
        warp = false;
        if (hole.getSurfaceNormal() != viewNormal) {
            updateLook(HoleSurfaceFrame.transport(viewLook, viewNormal, hole.getSurfaceNormal()), hole.getSurfaceNormal());
        }
        updateProjection();
        if (ticks % 5 == 0) {
            state.sync();
        }
    }

    private void followBodyHeight() {
        anchor = new Vec3(anchor.x, owner.getY(), anchor.z);
        owner.setPos(anchor);
        owner.setDeltaMovement(0.0, owner.getDeltaMovement().y, 0.0);
    }

    public void finishServerTick() {
        if (owner.level().isClientSide() || !active()) {
            return;
        }
        if (!canContinue(hole())) {
            stop(true);
            return;
        }
        followBodyHeight();
        if (isWarping()) {
            if (++warpTicks >= HoleRecallTransit.IN_TICKS) {
                commitTeleport();
            }
        } else if (pendingWarp) {
            pendingWarp = false;
            if (ready()) {
                if (stage == 1) {
                    setStage(2);
                } else {
                    startTeleport();
                }
            }
        }
    }

    private void warpVisual(boolean cancel) {
        if (!(owner instanceof ServerPlayer) || controlLevel != owner.level()) {
            return;
        }
        NailHoleEntity exit = hole();
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(owner, new TuskRecallVisualPayload(owner.getId(), entryId,
                holeId, cancel ? -1L : warpStarted, warpSource, exit == null ? warpExit : exit.position(), warpExit, true));
    }

    private void startTeleport() {
        if (!(owner instanceof ServerPlayer player)) {
            return;
        }
        NailHoleEntity hole = hole();
        if (hole == null) {
            return;
        }
        Vec3 exit = exitPosition(player, hole);
        if (exit == null) {
            player.displayClientMessage(Component.translatable("rotp_t.hole.exit_blocked"), true);
            return;
        }
        state.endCharge(false, 0);
        warpTicks = 0;
        warpStarted = owner.level().getGameTime();
        warpExit = exit;
        NailHoleEntity entry = entryHole();
        warpSource = entry == null ? owner.position() : entry.position();
        wish = Vec3.ZERO;
        warpVisual(false);
        state.sync();
    }

    private void commitTeleport() {
        if (!(owner instanceof ServerPlayer player)) {
            return;
        }
        NailHoleEntity hole = hole();
        Vec3 exit = hole == null ? null : exitPosition(player, hole);
        if (exit == null) {
            warpVisual(true);
            warpTicks = -1;
            state.sync();
            return;
        }
        warpExit = exit;
        warpVisual(false);
        warpTicks = -1;
        stop(false);
        player.connection.teleport(exit.x, exit.y, exit.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0F;
        StandPower power = StandPower.get(player);
        if (power != null) {
            int cooldown = TuskConfig.holeControlCooldownTicks();
            power.setAbilityCooldown(CONTROL_ABILITY, cooldown);
            power.setAbilityCooldown(ENTER_ABILITY, cooldown);
        }
        player.level().playSound(null, exit.x, exit.y, exit.z, TuskAddon.TUSK_HOLE_WARP.get(), player.getSoundSource());
        state.sync();
    }

    public static Vec3 exitPosition(ServerPlayer player, NailHoleEntity hole) {
        Direction normal = hole.getSurfaceNormal();
        EntityDimensions standing = player.getDimensions(Pose.STANDING);
        double offset = switch (normal) {
            case DOWN -> standing.height() + 0.1;
            case UP -> 0.04;
            default -> player.getBbWidth() / 2.0F + 0.1;
        };
        Vec3 start = hole.position().add(SurfacePath.normal(normal).scale(offset));
        for (double lift : new double[]{0.0, 0.5, 1.0}) {
            Vec3 pos = start.add(0.0, lift, 0.0);
            AABB box = standing.makeBoundingBox(pos);
            if (player.level().hasChunkAt(BlockPos.containing(pos)) && player.level().getWorldBorder().isWithinBounds(box)
                    && player.level().noCollision(player, box) && !player.level().containsAnyLiquid(box)) {
                return pos;
            }
        }
        return null;
    }

    public boolean hurtProjection(DamageSource source, float amount) {
        DamageSource previous = projectionDamage;
        projectionDamage = source;
        try {
            return owner.hurt(source, amount);
        } finally {
            projectionDamage = previous;
        }
    }

    @SubscribeEvent
    public static void bodySize(EntityEvent.Size event) {
        if (event.getEntity() instanceof Player player && player.hasData(TuskAddon.TUSK_STATE)
                && TuskAddon.state(player).holes().stage() == 2) {
            event.setNewSize(EntityDimensions.scalable(event.getNewSize().width(), 0.9F).withEyeHeight(0.75F));
        }
    }

    @SubscribeEvent
    public static void hiddenBodyDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.hasData(TuskAddon.TUSK_STATE)) {
            HoleControl control = TuskAddon.state(player).holes();
            DamageSource source = event.getSource();
            if (control.stage() == 2 && control.controlLevel == player.level() && source != control.projectionDamage
                    && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                event.setCanceled(true);
            }
        }
    }

    public void stop(boolean sync) {
        if (!active()) {
            return;
        }
        if (isWarping()) {
            warpVisual(true);
        }
        NailHoleEntity entry = entryHole();
        HoleBodyEntity body = projection();
        NailHoleEntity controlled = hole();
        if (controlLevel() instanceof ServerLevel) {
            if (entry != null) {
                entry.discard();
            }
            if (body != null) {
                body.discard();
            }
            if (controlled != null) {
                controlled.setControlled(false);
            }
        }
        controlLevel = null;
        holeId = -1;
        entryId = -1;
        projectionId = -1;
        ticks = 0;
        stage = 1;
        stageTicks = 0;
        warpTicks = -1;
        wish = Vec3.ZERO;
        warp = false;
        pendingWarp = false;
        selfEntry = false;
        jumpHeld = false;
        cancelHeld = false;
        inputTime = Long.MIN_VALUE;
        owner.refreshDimensions();
        state.endCharge(false, 0);
        if (sync && !owner.level().isClientSide()) {
            state.sync();
        }
    }

    public void write(CompoundTag tag) {
        tag.putInt("HoleWarpTicks", warpTicks);
        tag.putInt("EntryHole", entryId);
        tag.putInt("HoleStage", stage);
        tag.putInt("HoleStageTicks", stageTicks);
        tag.putInt("HoleProjection", projectionId);
        tag.putFloat("HoleLookX", (float) viewLook.x);
        tag.putFloat("HoleLookY", (float) viewLook.y);
        tag.putFloat("HoleLookZ", (float) viewLook.z);
        tag.putInt("ControlledHole", holeId);
        tag.putInt("HoleControlTicks", ticks);
        tag.putBoolean("HoleSelfEntry", selfEntry);
        if (active()) {
            tag.putDouble("HoleAnchorX", anchor.x);
            tag.putDouble("HoleAnchorY", anchor.y);
            tag.putDouble("HoleAnchorZ", anchor.z);
        }
    }

    public void read(CompoundTag tag) {
        int oldStage = stage();
        warpTicks = tag.contains("HoleWarpTicks") ? tag.getInt("HoleWarpTicks") : -1;
        entryId = tag.contains("EntryHole") ? tag.getInt("EntryHole") : -1;
        stage = tag.getInt("HoleStage") == 2 ? 2 : 1;
        stageTicks = Math.max(0, tag.getInt("HoleStageTicks"));
        projectionId = tag.contains("HoleProjection") ? tag.getInt("HoleProjection") : -1;
        holeId = tag.contains("ControlledHole") ? tag.getInt("ControlledHole") : -1;
        ticks = Math.max(0, tag.getInt("HoleControlTicks"));
        selfEntry = active() && tag.getBoolean("HoleSelfEntry");
        anchor = new Vec3(tag.getDouble("HoleAnchorX"), tag.getDouble("HoleAnchorY"), tag.getDouble("HoleAnchorZ"));
        if (!Double.isFinite(anchor.lengthSqr())) {
            holeId = -1;
            anchor = Vec3.ZERO;
        }
        Vec3 look = new Vec3(tag.getFloat("HoleLookX"), tag.getFloat("HoleLookY"), tag.getFloat("HoleLookZ"));
        if (Double.isFinite(look.lengthSqr()) && look.lengthSqr() > 0.5) {
            NailHoleEntity hole = hole();
            updateLook(look, hole == null ? Direction.UP : hole.getSurfaceNormal());
        }
        if (oldStage != stage()) {
            owner.refreshDimensions();
        }
    }
}
