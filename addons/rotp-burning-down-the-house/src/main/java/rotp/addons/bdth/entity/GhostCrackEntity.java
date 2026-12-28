package rotp.addons.bdth.entity;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.room.GhostCracks;
import rotp.addons.bdth.room.GhostCreatureVisits;
import rotp.addons.bdth.room.GhostRoomService;
import rotp.core.api.simulation.EntitySimulations;

public class GhostCrackEntity extends Entity {
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(GhostCrackEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> ROOM_EXIT =
            SynchedEntityData.defineId(GhostCrackEntity.class, EntityDataSerializers.BOOLEAN);

    private boolean creatureEntrance;
    @Nullable private Mob creatureVisitor;

    public GhostCrackEntity(EntityType<? extends GhostCrackEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        setNoGravity(true);
    }

    /** A crack on {@code wall}'s face {@code normal}, not yet added to the level. */
    public static GhostCrackEntity create(Level level, UUID owner, BlockPos wall, Direction normal, boolean roomExit) {
        GhostCrackEntity crack = new GhostCrackEntity(BdthAddon.GHOST_CRACK.get(), level);
        crack.setOwnerId(owner);
        crack.entityData.set(ROOM_EXIT, roomExit);
        crack.moveTo(wall.getX() + 0.5 + normal.getStepX() * 0.52, wall.getY(),
                wall.getZ() + 0.5 + normal.getStepZ() * 0.52, normal.toYRot(), 0.0F);
        return crack;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, Optional.empty());
        builder.define(ROOM_EXIT, false);
    }

    @Nullable
    public UUID getOwnerId() {
        return entityData.get(OWNER).orElse(null);
    }

    public void setOwnerId(@Nullable UUID owner) {
        entityData.set(OWNER, Optional.ofNullable(owner));
    }

    public boolean isRoomExit() {
        return entityData.get(ROOM_EXIT);
    }

    public Direction getNormal() {
        return Direction.fromYRot(getYRot());
    }

    public Vec3 getFrontPos() {
        Direction normal = getNormal();
        return new Vec3(getX() + normal.getStepX() * 0.4, getY(), getZ() + normal.getStepZ() * 0.4);
    }

    public void setCreatureVisitor(Mob visitor) {
        creatureVisitor = visitor;
    }

    @Nullable
    public Mob getCreatureVisitor() {
        return creatureVisitor;
    }

    public void markCreatureEntrance() {
        creatureEntrance = true;
    }

    @Override
    public void tick() {
        super.tick();
        if (creatureEntrance && level() instanceof ServerLevel source) {
            if (!EntitySimulations.isSimulated(this)) {
                GhostCreatureVisits.tickEntrance(this, source);
            }
            return;
        }
        if (!level().isClientSide() && !isRoomExit() && (tickCount == 1 || tickCount % 20 == 0)) {
            // an endpoint loaded back from a chunk after its owner opened another one (or closed it) is stale; a copy that
            // King Crimson's Epitaph room ticks (EntitySimulations) has a UUID no record names, and its removal is replayed
            if (!GhostCracks.isActiveCrack(this) && !EntitySimulations.isSimulated(this)) {
                discard();
                return;
            }
            Direction normal = getNormal();
            BlockPos wall = BlockPos.containing(getX() - normal.getStepX() * 0.52, getY() + 0.5,
                    getZ() - normal.getStepZ() * 0.52);
            BlockPos front = wall.relative(normal);
            var chunks = level().getChunkSource();
            if (chunks.getChunkNow(wall.getX() >> 4, wall.getZ() >> 4) == null
                    || chunks.getChunkNow(front.getX() >> 4, front.getZ() >> 4) == null) return;
            if (!GhostCracks.canHoldCrack(level(), wall, normal)) {
                discard();
            }
        }
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        GhostRoomService.useCrack(this, player);
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag nbt) {
        UUID owner = getOwnerId();
        if (owner != null) {
            nbt.putUUID("Owner", owner);
        }
        nbt.putBoolean("RoomExit", isRoomExit());
        nbt.putBoolean("CreatureEntrance", creatureEntrance);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag nbt) {
        setOwnerId(nbt.hasUUID("Owner") ? nbt.getUUID("Owner") : null);
        entityData.set(ROOM_EXIT, nbt.getBoolean("RoomExit"));
        creatureEntrance = nbt.getBoolean("CreatureEntrance");
    }
}
