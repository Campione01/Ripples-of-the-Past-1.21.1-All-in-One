package rotp.addons.chocolatedisco;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.chocolatedisco.hazard.HazardDrop;
import rotp.addons.chocolatedisco.hazard.HazardOverwrites;
import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.FinishedChunks;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;

/** The Stand effect owns the summon lifetime. The wearer holds the board attachment. */
public final class DiscoGrid extends StandEffectInstance {
    public static final int WIDTH = 11;
    public static final int ROWS = 10;
    public static final int CELLS = WIDTH * ROWS;
    private static final int ARM_LIFT_TICKS = 10;
    private static final int INTERCEPT_PRESS_INTERVAL = 4;
    private static final String REDIRECTED = "rotp_chocolatedisco:redirected";
    private static final String DIRECTED_BY = "rotp_chocolatedisco:directed_by";
    private Direction mobFacing;
    private GridData data;
    private GridPayload published;

    private boolean holding;
    final GridWrites writes = new GridWrites();
    private long heightTick = Long.MIN_VALUE;
    private double[] surface;
    private long volleyTick = Long.MIN_VALUE;
    private int charged;

    public DiscoGrid(EntityCustomEffectType<?> type) {
        super(type);
        removeOnStandChanged = true;
        removeOnUserDeath = true;
        removeOnUserLogout = true;
    }

    /** The board follows its wearer's size in whole cells; the odd width keeps the wearer on a column. */
    static int width(LivingEntity user) {
        return 1 + 2 * Math.round((WIDTH * StandUserSize.stand(user).moveSizeScale() - 1) / 2);
    }

    static int rows(LivingEntity user) {
        return Math.round(ROWS * StandUserSize.stand(user).moveSizeScale());
    }

    static int sight(LivingEntity user, int distance) {
        return Math.round(distance * StandUserSize.stand(user).rangeScale());
    }

    public int width() { return data.width; }
    public int rows() { return data.rows; }
    public int cells() { return width() * rows(); }
    public boolean suppressed() { return data.suppressed; }
    boolean acceptsInput() { return !suppressed() && !data.locked; }

    float warpCost(int cost) {
        return data.economy ? cost * 0.5F : cost;
    }

    @Nullable public BlockPos origin() { return data.origin; }
    public Direction facing() { return data.facing; }
    public int selectedCell() { return data.cell; }
    public int trackedId() { return data.trackedId; }
    public boolean anchored() { return data.anchored; }
    public boolean selecting() { return data.selecting; }
    public long selectionTime() { return data.selectionTime; }
    public long pressTime() { return data.pressTime; }
    public int sourceCell() { return data.source; }
    public int flashCell() { return data.destination; }
    public long flashTime() { return data.flashTime; }

    GridPayload snapshot() {
        return GridPayload.snapshot(getStandUser(), getId(), data);
    }

    // A new tracker receives the same full snapshot inside the core effect-add packet.
    // This keeps it paired with the entity even when the core queues the spawn.
    @Override
    public void writeAdditionalPacketData(FriendlyByteBuf buf, boolean owner) {
        super.writeAdditionalPacketData(buf, owner);
        GridPayload.CODEC.encode(buf, snapshot());
    }

    @Override
    public void readAdditionalPacketData(FriendlyByteBuf buf, boolean owner) {
        super.readAdditionalPacketData(buf, owner);
        data = getStandUser().getData(ChocolateDiscoAddon.GRID_DATA);
        apply(GridPayload.CODEC.decode(buf));
    }

    void apply(GridPayload state) {
        if (!state.origin().equals(data.origin) || state.facing() != data.facing || state.width() != width()
                || state.rows() != rows()) surface = null;
        data.width = state.width();
        data.rows = state.rows();
        data.suppressed = state.suppressed();
        data.locked = state.locked();
        data.economy = state.economy();
        data.origin = state.origin();
        data.facing = state.facing();
        data.cell = state.cell();
        data.trackedId = state.trackedId();
        data.anchored = state.anchored();
        data.selecting = state.selecting();
        data.selectionTime = state.selectionTime();
        data.pressTime = state.pressTime();
        data.source = state.source();
        data.destination = state.destination();
        data.flashTime = state.flashTime();
    }

    public BlockPos cellPos(int cell) {
        return origin().relative(facing().getClockWise(), cell % width()).relative(facing(), cell / width());
    }

    int cellAt(BlockPos pos) {
        BlockPos offset = pos.subtract(origin());
        Direction right = facing().getClockWise();
        int column = offset.getX() * right.getStepX() + offset.getZ() * right.getStepZ();
        int row = offset.getX() * facing().getStepX() + offset.getZ() * facing().getStepZ();
        return column >= 0 && column < width() && row >= 0 && row < rows() ? row * width() + column : -1;
    }

    public double[] heights() {
        if (surface == null || heightTick != level.getGameTime()) {
            surface = GridSurface.scan(this);
            heightTick = level.getGameTime();
        }
        return surface;
    }

    Vec3 above(int cell) {
        BlockPos pos = cellPos(cell);
        return new Vec3(pos.getX() + 0.5, heights()[cell] + 3, pos.getZ() + 0.5);
    }

    @Override
    protected void start() {
        data = getStandUser().getData(ChocolateDiscoAddon.GRID_DATA);
        if (!level.isClientSide()) {
            follow();
            writes.expire((ServerLevel) level);
            resize();
            published = snapshot();
        }
    }

    @Override
    protected void writeAdditionalSaveData(CompoundTag tag) {
        super.writeAdditionalSaveData(tag);
        tag.put("GridWrites", writes.save());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        writes.load(tag.getCompound("GridWrites"));
    }

    void refreshWrites() {
        resize();
        publish();
    }

    private void resize() {
        data.suppressed = writes.has("suppress");
        data.locked = writes.has("lock");
        data.economy = writes.has("economy");
        var expansion = writes.get("expand");
        int extra = expansion == null ? 0 : expansion.extra();
        int width = width(getStandUser()) + extra;
        int rows = rows(getStandUser()) + extra;
        if (width() == width && rows() == rows) return;
        // Hold the wearer's column fixed, including when the board is anchored.
        BlockPos chosen = cellPos(selectedCell());
        BlockPos source = sourceCell() < 0 ? null : cellPos(sourceCell());
        BlockPos destination = flashCell() < 0 ? null : cellPos(flashCell());
        data.origin = origin().relative(facing().getClockWise(), (width() - width) / 2);
        data.width = width;
        data.rows = rows;
        surface = null;
        if (!select(chosen)) {
            data.cell = width() / 2;
            data.trackedId = -1;
        }
        data.source = source == null ? -1 : cellAt(source);
        data.destination = destination == null ? -1 : cellAt(destination);
    }

    private void follow() {
        LivingEntity user = getStandUser();
        if (anchored()) {
            Vec3 center = Vec3.atCenterOf(origin()).add(Vec3.atCenterOf(cellPos(cells() - 1))).scale(0.5);
            if (user.distanceToSqr(center) <= 14 * 14 * Mth.square(StandUserSize.stand(user).moveSizeScale())) return;
            data.anchored = false;
        }
        Direction direction = mobFacing != null ? mobFacing : user.getDirection();
        BlockPos corner = GridSurface.ground(level, user.blockPosition())
                .relative(direction.getClockWise(), -width() / 2);
        if (corner.equals(origin()) && direction == facing()) return;
        BlockPos previous = origin() == null ? null : cellPos(selectedCell());
        // A flash marks the blocks a drop left and reached, so it stays on them while the board moves, as on a resize.
        BlockPos source = origin() == null || sourceCell() < 0 ? null : cellPos(sourceCell());
        BlockPos destination = origin() == null || flashCell() < 0 ? null : cellPos(flashCell());
        surface = null;
        data.origin = corner;
        data.facing = direction;
        if (previous != null) select(previous);
        if (source != null) data.source = cellAt(source);
        if (destination != null) data.destination = cellAt(destination);
    }

    private boolean select(BlockPos pos) {
        int cell = cellAt(pos);
        if (cell < 0) return false;
        data.cell = cell;
        return true;
    }

    void toggleAnchor() {
        if (!acceptsInput()) return;
        follow();
        data.anchored = !anchored();
        if (!anchored()) follow();
        userPower.consumeStamina(5);
        press();
    }

    void beginSelection() {
        if (!acceptsInput()) return;
        holding = true;
        setSelecting(true);
    }

    void endSelection() {
        holding = false;
    }

    private void setSelecting(boolean open) {
        if (open != selecting()) {
            data.selecting = open;
            data.selectionTime = level.getGameTime();
        }
    }

    /** The key is let go. The squares swept over in between stay silent: each would add 1.3 s of the same sound. */
    void releaseSelection() {
        if (acceptsInput()) playKeySound();
    }

    private void press() {
        light();
        playKeySound();
    }

    private void light() {
        setSelecting(true);
        data.pressTime = level.getGameTime();
    }

    private void playKeySound() {
        level.playSound(null, getStandUser().blockPosition(), ChocolateDiscoAddon.SLOT.get(),
                SoundSource.PLAYERS, 0.8F, 1);
    }

    void aimCell(boolean first) {
        if (!acceptsInput()) return;
        follow();
        writes.finishDump((ServerLevel) level);
        data.trackedId = -1;
        GridSight sight = GridSight.aim(getStandUser(), sight(getStandUser(), 24));
        int old = selectedCell();
        if (sight.target() == null || !select(sight.target().blockPosition())) {
            if (sight.ground() != null) select(BlockPos.containing(sight.ground()));
        }
        if (first) press();
        else if (selectedCell() != old) light();
    }

    void aimEntity() {
        if (!acceptsInput()) return;
        follow();
        writes.finishDump((ServerLevel) level);
        LivingEntity target = GridSight.aim(getStandUser(), sight(getStandUser(), 20)).target();
        if (target != null && select(target.blockPosition())) {
            data.trackedId = target.getId();
            userPower.consumeStamina(5);
        }
        else {
            data.trackedId = -1;
        }
        press();
    }

    private void track() {
        if (trackedId() < 0) return;
        LivingEntity seen = level.getEntity(trackedId()) instanceof LivingEntity target
                ? GridSight.apparent(getStandUser(), target, sight(getStandUser(), 20)) : null;
        if (seen == null || (getStandUser() instanceof Mob mob && DiscoMob.friendly(mob, seen))
                || !select(seen.blockPosition())) {
            data.trackedId = -1;
            return;
        }
        data.trackedId = seen.getId();
        userPower.consumeStamina(0.15F, true);
    }

    // MWP thinks every 20 ticks. It can retract an idle Stand immediately after this callback,
    // so perform the interception now, even when all the mob did was cover an ally.
    void directMob(LivingEntity aim, @Nullable LivingEntity enemy, boolean attack, boolean useHand) {
        if (!acceptsInput()) return;
        Mob mob = (Mob) getStandUser();
        mobFacing = DiscoMob.facing(mob, aim);
        follow();
        if (!select(aim.blockPosition())) return;
        if (attack && trackedId() != aim.getId()) {
            data.trackedId = aim.getId();
            userPower.consumeStamina(5);
            press();
        }
        if (!attack) data.trackedId = -1;
        var drop = userPower.getAbility(ChocolateDiscoAddon.DROP);
        if (useHand && drop != null && drop.isAbilityUnlocked(userPower)
                && drop.checkConditions(userPower).isPositive()
                && DiscoMob.mayDrop(mob, enemy, attack, above(destination(selectedCell())).add(0, -3, 0))
                && transferHand()) {
            drop.setCooldownOnUse(userPower);
        }
        intercept();
    }

    boolean drop() {
        return transferHand();
    }

    private int destination(int cell) {
        var scramble = writes.get("scramble");
        if (scramble == null) return cell;
        int offset = 1 + Math.floorMod(scramble.record().hashCode(), cells() - 1);
        return (cell + offset) % cells();
    }

    private boolean transferHand() {
        if (!acceptsInput()) return false;
        if (!anchored()) follow();
        int source = cellAt(getStandUser().blockPosition());
        if (source < 0) return false;
        int target = destination(selectedCell());
        if (HazardDrop.drop((ServerLevel) level, getStandUser(), above(target))) {
            userPower.consumeStamina(warpCost(15));
            flash(source, target);
            press();
            return true;
        }
        return false;
    }

    void deflect() {
        if (!acceptsInput()) return;
        follow();
        writes.prepareDump((ServerLevel) level);
        press();
        intercept();
    }

    @Override
    protected void tick() {
        if (level.isClientSide()) return;
        if (userPower == null || !userPower.isSummoned()) {
            remove();
            return;
        }
        writes.expire((ServerLevel) level);
        resize();
        follow();
        if (!suppressed()) track();
        if (!holding && level.getGameTime() - pressTime() >= ARM_LIFT_TICKS) setSelecting(false);
        if (!suppressed()) intercept();
        publish();
    }

    private void publish() {
        GridPayload current = snapshot();
        if (!current.equals(published)) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(getStandUser(), current);
            published = current;
        }
    }

    @Override
    protected void stop() {
        if (level instanceof ServerLevel server) writes.end(server);
        // The core effect-remove packet calls this on the wearer's client and every observer too.
        getStandUser().removeData(ChocolateDiscoAddon.GRID_DATA);
    }

    private void intercept() {
        BlockPos start = origin();
        int height = Math.round(9 * StandUserSize.stand(getStandUser()).moveSizeScale());
        AABB field = AABB.encapsulatingFullBlocks(start.below(2), cellPos(cells() - 1).above(height));
        List<Entity> objects = level.getEntities(getStandUser(), field, this::canWarp);
        if (objects.isEmpty()) return;
        if (volleyTick != level.getGameTime()) {
            volleyTick = level.getGameTime();
            charged = 0;
        }
        boolean dumped = false;
        for (Entity object : objects) {
            int source = cellAt(object.blockPosition());
            if (source < 0) continue;
            boolean deflect = writes.pending() != null && object instanceof Projectile;
            int target = deflect ? farCorner() : selectedCell();
            target = destination(target);
            boolean dump = deflect;
            if (getStandUser() instanceof Mob mob && (mobFacing != null || DiscoMob.protectingGroup(mob))) {
                if (DiscoMob.friendlyShot(mob, object)) continue;
                if ((mobFacing != null && trackedId() < 0)
                        || !DiscoMob.clear(mob, above(target).add(0, -3, 0), DiscoMob.radius(object))) {
                    target = DiscoMob.dumpCell(mob, this, object);
                    if (target < 0) continue;
                    dump = true;
                }
            }
            if (!level.hasChunkAt(cellPos(target))) continue;
            int cost = deflect ? (dumped ? 0 : 10) : Math.min(12, 24 - charged);
            var override = deflect && writes.has("dump") ? writes.get("dump") : writes.get("redirect");
            float payment = warpCost(cost);
            if (payment > 0 && !userPower.isStaminaInfinite()
                    && userPower.getStamina() < userPower.getStaminaCostShare(payment)) continue;
            if (override != null && object instanceof Projectile shot) {
                var server = (ServerLevel) level;
                BlockPos ground = override.destination();
                if (!GridTransfer.ground(server, ground)
                        || !dropProjectile(server, shot, GridTransfer.surface(server, ground).add(0, 3, 0))) continue;
                target = cellAt(ground);
            }
            else if (!redirect(object, target, dump)) continue;
            if (getStandUser() instanceof Mob mob) {
                object.getPersistentData().putUUID(DIRECTED_BY, mob.getUUID());
            }
            if (payment > 0) userPower.consumeStamina(payment);
            if (!deflect) charged += cost;
            dumped |= deflect;
            userPower.addExp(0.05F);
            flash(source, target);
            if (level.getGameTime() - pressTime() >= INTERCEPT_PRESS_INTERVAL) press();
        }
        if (dumped) writes.finishDump((ServerLevel) level);
    }

    private int farCorner() {
        int wearer = cellAt(getStandUser().blockPosition());
        int column = wearer >= 0 && wearer % width() > width() / 2 ? 0 : width() - 1;
        int row = wearer >= 0 && wearer / width() >= rows() / 2 ? 0 : rows() - 1;
        return row * width() + column;
    }

    private boolean canWarp(Entity object) {
        if (object instanceof Projectile) return !redirected(object);
        return (object instanceof ItemEntity || object instanceof PrimedTnt || object instanceof FallingBlockEntity)
                && cellAt(object.blockPosition()) == cellAt(getStandUser().blockPosition()) && !redirected(object);
    }

    private boolean redirect(Entity object, int cell, boolean dump) {
        Vec3 point = above(cell);
        if (object instanceof FallingBlockEntity && HazardOverwrites.suppressed((ServerLevel) level, point)) return false;
        if (object instanceof Projectile shot) {
            point = projectileExit(shot, cell, point, dump);
            if (point == null) return false;
        }
        else if (!clearExit((ServerLevel) level, object, point)) return false;
        return dropObject(object, point);
    }

    static boolean dropProjectile(ServerLevel level, Projectile shot, Vec3 point) {
        return clearExit(level, shot, point) && dropObject(shot, point);
    }

    private static boolean dropObject(Entity object, Vec3 point) {
        double speed = object.getDeltaMovement().length();
        if (object instanceof Projectile shot) {
            // A moving shot keeps its own speed. Only an arrow lying in the ground needs a launch.
            if (shot instanceof AbstractArrow arrow && arrow.inGround) {
                speed = Math.max(1.2, speed);
                arrow.inGround = false;
            }
            // Core projectiles use the living-entity pitch convention, opposite to vanilla arrows.
            shot.setXRot(shot instanceof ModdedProjectileEntity ? 90 : -90);
        }
        object.setPos(point);
        object.setOldPosAndRot();
        object.setDeltaMovement(0, -speed, 0);
        object.hasImpulse = true;
        object.hurtMarked = true;
        markRedirected(object);
        return true;
    }

    @Nullable
    private Vec3 projectileExit(Projectile shot, int cell, Vec3 center, boolean dump) {
        if (!dump) {
            AABB column = new AABB(center.add(0, -3, 0), center).inflate(0.5, 0, 0.5);
            List<LivingEntity> occupants = level.getEntitiesOfClass(LivingEntity.class, column,
                    e -> e != getStandUser() && e.isAlive() && !e.isSpectator()
                            && !e.getType().is(GridSight.OPTICAL_IMAGES) && cellAt(e.blockPosition()) == cell);
            if (!occupants.isEmpty()) {
                LivingEntity victim = occupants.getFirst();
                double height = Math.max(center.y, victim.getBoundingBox().maxY + 1.2);
                Vec3 overhead = new Vec3(victim.getX(), height, victim.getZ());
                if (clearExit((ServerLevel) level, shot, overhead)) return overhead;
                // The victim may be against a wall. Stay in this cell and above its head.
                center = new Vec3(center.x, height, center.z);
            }
        }
        return clearExit((ServerLevel) level, shot, center) ? center : null;
    }

    private static boolean clearExit(ServerLevel level, Entity object, Vec3 point) {
        AABB box = object.getBoundingBox().move(point.subtract(object.position()));
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        return level.isInWorldBounds(min) && level.isInWorldBounds(max)
                && level.getWorldBorder().isWithinBounds(min) && level.getWorldBorder().isWithinBounds(max)
                && FinishedChunks.areReadyForCollision(level, min, max) && level.noBlockCollision(object, box);
    }

    void flash(int from, int to) {
        data.source = from;
        data.destination = to;
        data.flashTime = level.getGameTime();
    }

    public static void markRedirected(Entity object) {
        object.getPersistentData().putBoolean(REDIRECTED, true);
        if (object instanceof Projectile) object.setData(ChocolateDiscoAddon.REDIRECTED_PROJECTILE, true);
    }

    /** A creature's own hand drop spares its friends the way a shot it intercepted does. */
    public static void markLaunched(Entity object, LivingEntity user) {
        markRedirected(object);
        // A support potion still has to break on the ally it was dropped over.
        if (user instanceof Mob mob && !(object instanceof ThrownPotion)) {
            object.getPersistentData().putUUID(DIRECTED_BY, mob.getUUID());
        }
    }

    // Persistent data owns the save. Rebuild its client-side projection for arrows loaded from disk.
    static void restoreRedirected(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity() instanceof Projectile shot && redirected(shot)) {
            shot.setData(ChocolateDiscoAddon.REDIRECTED_PROJECTILE, true);
        }
    }

    public static boolean passesThroughImage(Projectile shot, Entity target) {
        if (!target.getType().is(GridSight.OPTICAL_IMAGES)) return false;
        return shot.level().isClientSide()
                ? Boolean.TRUE.equals(shot.getExistingDataOrNull(ChocolateDiscoAddon.REDIRECTED_PROJECTILE))
                : redirected(shot);
    }

    static boolean redirected(Entity object) {
        return object.getPersistentData().getBoolean(REDIRECTED);
    }

    static void onImpact(ProjectileImpactEvent event) {
        if (!event.getProjectile().level().isClientSide() && redirected(event.getProjectile())
                && event.getRayTraceResult() instanceof EntityHitResult hit
                && hit.getEntity() instanceof LivingEntity victim) {
            // Custom projectiles may bypass canHitEntity. A reflected shot also keeps its
            // original shooter, so check the redirector's friends independently.
            var tag = event.getProjectile().getPersistentData();
            if (victim.getType().is(GridSight.OPTICAL_IMAGES)
                    || (tag.hasUUID(DIRECTED_BY) && victim.level() instanceof ServerLevel server
                    && server.getEntity(tag.getUUID(DIRECTED_BY)) instanceof Mob mob && DiscoMob.friendly(mob, victim))) {
                event.setCanceled(true);
                return;
            }
            if (event.getProjectile().getOwner() instanceof Mob caster && DiscoMob.friendly(caster, victim)) return;
            victim.invulnerableTime = 0;
        }
    }
}
