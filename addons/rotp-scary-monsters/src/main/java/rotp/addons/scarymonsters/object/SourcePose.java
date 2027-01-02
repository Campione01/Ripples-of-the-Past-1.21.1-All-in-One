package rotp.addons.scarymonsters.object;

import java.util.Comparator;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.scarymonsters.ScaryBosses;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.api.DinosaurTurnEvent;
import rotp.addons.scarymonsters.command.DinosaurOrders;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderBehaviour;
import rotp.core.api.creature.OrderContext;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.Relation;

public final class SourcePose implements OrderBehaviour {
    public static final String ON_USE = "on_use";
    public static final String ON_APPROACH = "on_approach";
    public static final String ON_ORDER = "on_order";
    private static final String POSE = "ScarySourcePose";
    private static final String HOLDER = "ScarySourceDinosaur";
    private static final String LOST = "ScaryPoseLostSource";
    private static final String TAKEN = "ScaryPoseSourceTaken";
    private static final String BLOCK = "Block";
    private static final String OTHER = "Other";
    private static final String ENTITY = "Entity";
    private static final int SENSE_INTERVAL = 10;

    public static boolean canPose(ScaryDinosaurEntity dinosaur) {
        return dinosaur.hasObjectSource() && !dinosaur.isPlayerControlled() && !dinosaur.isVehicle();
    }

    public static boolean isPosed(ScaryDinosaurEntity dinosaur) {
        return dinosaur.getPersistentData().contains(POSE, Tag.TAG_COMPOUND);
    }

    public static boolean lostSource(ScaryDinosaurEntity dinosaur) {
        return dinosaur.getPersistentData().getBoolean(LOST);
    }

    private static CompoundTag pose(ScaryDinosaurEntity dinosaur) {
        return dinosaur.getPersistentData().getCompound(POSE);
    }

    @Override
    @Nullable
    public String refusal(ServerPlayer issuer, Mob creature, OrderParam param) {
        if (!(creature instanceof ScaryDinosaurEntity dinosaur) || !canPose(dinosaur)) {
            return CreatureOrders.REFUSED_NOT_FOR_KIND;
        }
        if (ObjectSources.ITEM.equals(dinosaur.getObjectSource().getString("Kind"))) {
            return "pose_carried_item";
        }
        return switch (param.mode()) {
            case ON_USE, ON_APPROACH, ON_ORDER -> null;
            default -> CreatureOrders.REFUSED_BAD_PARAM;
        };
    }

    @Override
    public void start(OrderContext order, boolean resumed) {
        if (!(order.creature() instanceof ScaryDinosaurEntity dinosaur)
                || !(dinosaur.level() instanceof ServerLevel level)) return;
        if (resumed || isPosed(dinosaur)) return;
        CompoundTag source = dinosaur.getObjectSource();
        CompoundTag pose = new CompoundTag();
        pose.putString("Mode", order.param().mode());
        if (ObjectSources.BLOCK.equals(source.getString("Kind"))) {
            BlockPos pos = ObjectSources.placeBlockAt(level, source.getCompound("Data"), dinosaur.position());
            if (pos == null) return;
            var state = level.getBlockState(pos);
            pose.putLong(BLOCK, pos.asLong());
            pose.putString("BlockId", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
            BlockPos other = ObjectSources.otherHalf(pos, state);
            if (source.getCompound("Data").contains(ObjectSources.OTHER_HALF) && other != null) {
                pose.putLong(OTHER, other.asLong());
            }
            CreatureDisguise.hold(dinosaur, pos);
            dinosaur.setObjectSource(ObjectSources.BLOCK, new CompoundTag());
            DinosaurTurnEvent.tellPosesAsBlock(dinosaur, pos);
        } else if (ObjectSources.ENTITY.equals(source.getString("Kind"))) {
            Entity entity = ObjectSources.returnEntity(level, dinosaur.getSourceEntityNbt(), dinosaur.position(),
                    CreatureDisguise::canHideIn);
            if (entity == null) return;
            pose.putUUID(ENTITY, entity.getUUID());
            entity.getPersistentData().putUUID(HOLDER, dinosaur.getUUID());
            CreatureDisguise.hold(dinosaur, entity);
            dinosaur.setSourceEntityNbt(null);
            DinosaurTurnEvent.tell(dinosaur, entity);
        } else {
            return;
        }
        dinosaur.getPersistentData().put(POSE, pose);
        bindBlocks(level, dinosaur, pose, true);
    }

    @Override
    public OrderEndReason tick(OrderContext order) {
        if (!(order.creature() instanceof ScaryDinosaurEntity dinosaur) || !isPosed(dinosaur)) {
            return OrderEndReason.COMPLETED;
        }
        if (!CreatureDisguise.isHeld(dinosaur)) return OrderEndReason.PLACE_LOST;
        if ((dinosaur.tickCount + dinosaur.getId()) % SENSE_INTERVAL != 0) return null;
        var level = (ServerLevel) dinosaur.level();
        CompoundTag pose = pose(dinosaur);
        String mode = pose.getString("Mode");
        if (ON_ORDER.equals(mode)) return null;

        Entity source = entitySource(level, pose);
        AABB box;
        if (source != null) {
            box = source.getBoundingBox();
        } else if (pose.contains(BLOCK)) {
            box = new AABB(BlockPos.of(pose.getLong(BLOCK)));
            if (pose.contains(OTHER)) box = box.minmax(new AABB(BlockPos.of(pose.getLong(OTHER))));
        } else {
            return null;
        }
        boolean approach = ON_APPROACH.equals(mode);
        Vec3 centre = box.getCenter();
        LivingEntity target = level.getEntitiesOfClass(LivingEntity.class, box.inflate(CreatureDisguise.TRIGGER_RANGE),
                        other -> mayStrike(dinosaur, other) && (approach && (other instanceof Player || other instanceof Enemy
                                || CreatureBonds.relation(dinosaur, other) == Relation.HOSTILE)
                                || !approach && (isSleeper(pose, other) || source != null && other.getVehicle() == source)))
                .stream().min(Comparator.comparingDouble(other -> other.distanceToSqr(centre))).orElse(null);
        if (target == null) return null;
        strike(dinosaur, target);
        return OrderEndReason.TRIGGERED;
    }

    @Override
    public void stop(OrderContext order, OrderEndReason reason) {
        if (order.creature() instanceof ScaryDinosaurEntity dinosaur) takeBack(dinosaur);
    }

    @Override
    public void suspend(OrderContext order) {
        stop(order, OrderEndReason.REPLACED);
    }

    public static void onJoin(ServerLevel level, ScaryDinosaurEntity dinosaur) {
        if (isPosed(dinosaur)) bindBlocks(level, dinosaur, pose(dinosaur), true);
    }

    public static void chunkLoad(ServerLevel level, long chunk) {
        var index = PoseBlockIndex.get(level);
        if (index.chunks.containsKey(chunk)) index.loading.add(chunk);
    }

    public static void chunkUnload(ServerLevel level, long chunk) {
        PoseBlockIndex.get(level).loading.remove(chunk);
    }

    public static void reconcileLoadedChunks(ServerLevel level) {
        var index = PoseBlockIndex.get(level);
        index.loading.removeIf(chunk -> {
            if (!level.areEntitiesLoaded(chunk)) return false;
            index.loadedChunk(level, chunk);
            return true;
        });
    }

    private static void bindBlocks(ServerLevel level, ScaryDinosaurEntity dinosaur, CompoundTag pose, boolean binding) {
        if (!pose.contains(BLOCK)) return;
        BlockPos pos = BlockPos.of(pose.getLong(BLOCK));
        var index = PoseBlockIndex.get(level);
        var link = new PoseBlockIndex.Link(dinosaur.getUUID(), pos);
        if (binding) {
            index.bind(pos, link);
            if (pose.contains(OTHER)) index.bind(BlockPos.of(pose.getLong(OTHER)), link);
        } else {
            index.unbind(pos, link);
            if (pose.contains(OTHER)) index.unbind(BlockPos.of(pose.getLong(OTHER)), link);
        }
    }

    public static boolean leaveSource(ScaryDinosaurEntity dinosaur) {
        if (!(dinosaur.level() instanceof ServerLevel level) || !isPosed(dinosaur)) return false;
        CompoundTag pose = pose(dinosaur);
        dinosaur.getPersistentData().remove(POSE);
        bindBlocks(level, dinosaur, pose, false);
        Entity entity = entitySource(level, pose);
        if (entity != null) entity.getPersistentData().remove(HOLDER);
        return true;
    }

    public static boolean reveal(ScaryDinosaurEntity dinosaur) {
        if (!isPosed(dinosaur)) return false;
        unpose(dinosaur, null, OrderEndReason.CANCELLED);
        return true;
    }

    public static void spring(ScaryDinosaurEntity dinosaur) {
        unpose(dinosaur, null, OrderEndReason.TRIGGERED);
    }

    private static void unpose(ScaryDinosaurEntity dinosaur, @Nullable LivingEntity cause, OrderEndReason reason) {
        if (cause != null && mayStrike(dinosaur, cause)) strike(dinosaur, cause);
        else takeBack(dinosaur);
        CreatureOrders.end(dinosaur, DinosaurOrders.POSE_AS_SOURCE.getId(), reason);
    }

    private static boolean mayStrike(ScaryDinosaurEntity dinosaur, LivingEntity target) {
        if (target == dinosaur || !target.isAlive() || target.isSpectator() || ScaryBosses.isBoss(target)
                || CreatureBonds.relation(dinosaur, target).isFriendly()) return false;
        if (target instanceof Player player) {
            Player owner = dinosaur.level().getPlayerByUUID(dinosaur.getOwnerUuid());
            return !player.isCreative() && owner != null && owner.canHarmPlayer(player);
        }
        return true;
    }

    private static boolean isSleeper(CompoundTag pose, LivingEntity target) {
        return target.getSleepingPos().filter(pos -> pose.contains(BLOCK) && pos.asLong() == pose.getLong(BLOCK)
                || pose.contains(OTHER) && pos.asLong() == pose.getLong(OTHER)).isPresent();
    }

    private static void strike(ScaryDinosaurEntity dinosaur, LivingEntity target) {
        boolean sleeping = isSleeper(pose(dinosaur), target);
        if (sleeping) target.stopSleeping();
        if (!takeBack(dinosaur)) return;
        double attack = dinosaur.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        double multiplier = sleeping ? ScaryMonstersConfig.AMBUSH_SLEEPER_MULTIPLIER.get() : ScaryMonstersConfig.AMBUSH_MULTIPLIER.get();
        target.hurt(dinosaur.damageSources().mobAttack(dinosaur), (float) (attack * multiplier));
        if (target.isAlive()) dinosaur.setTarget(target);
    }

    @Nullable
    private static Entity entitySource(ServerLevel level, CompoundTag pose) {
        return pose.hasUUID(ENTITY) ? level.getEntity(pose.getUUID(ENTITY)) : null;
    }

    public static boolean takeBack(ScaryDinosaurEntity dinosaur) {
        if (!(dinosaur.level() instanceof ServerLevel level) || !isPosed(dinosaur)) return false;
        CompoundTag pose = pose(dinosaur);
        if (pose.contains(BLOCK) && !level.isLoaded(BlockPos.of(pose.getLong(BLOCK)))
                || pose.contains(OTHER) && !level.isLoaded(BlockPos.of(pose.getLong(OTHER)))) return false;
        dinosaur.getPersistentData().remove(POSE);
        bindBlocks(level, dinosaur, pose, false);
        CompoundTag look = new CompoundTag();
        if (pose.contains(BLOCK)) {
            captureBlock(level, dinosaur, pose, look);
        } else {
            Entity entity = entitySource(level, pose);
            if (entity != null) captureEntity(level, dinosaur, entity, look);
        }
        // it is gone, or it could not be kept again and stays in the world
        if (look.isEmpty()) dinosaur.getPersistentData().putBoolean(LOST, true);
        CreatureDisguise.release(dinosaur);
        dinosaur.markEmerged(look);
        return true;
    }

    private static void captureEntity(ServerLevel level, ScaryDinosaurEntity dinosaur, Entity entity,
            CompoundTag look) {
        entity.getPersistentData().remove(HOLDER);
        entity.ejectPassengers();
        entity.stopRiding();
        CompoundTag snapshot = ObjectSources.captureEntity(level, entity);
        if (snapshot == null) return;
        dinosaur.setSourceEntityNbt(snapshot);
        look.putString("EntityType", EntityType.getKey(entity.getType()).toString());
        CompoundTag rendered = new CompoundTag();
        // a hanging entity's own block and facing: from its centre alone an even-sized painting lands a block off
        for (String key : java.util.List.of("Pos", "Rotation", "Type", "variant", "Variant", "Facing", "Item",
                "ItemRotation", "Invisible", "Small", "ShowArms", "NoBasePlate", "Pose", "ArmorItems",
                "HandItems", "DisplayState", "DisplayOffset", "CustomDisplayTile", "CustomName", "facing",
                "TileX", "TileY", "TileZ")) {
            Tag entry = snapshot.get(key);
            if (entry != null) rendered.put(key, entry.copy());
        }
        look.put("Entity", rendered);
        entity.getPersistentData().putBoolean(TAKEN, true);
        DinosaurTurnEvent.tell(entity, dinosaur);
        ObjectSources.removeEntity(entity);
    }

    private static void captureBlock(ServerLevel level, ScaryDinosaurEntity dinosaur, CompoundTag pose, CompoundTag look) {
        BlockPos pos = BlockPos.of(pose.getLong(BLOCK));
        var state = level.getBlockState(pos);
        if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(pose.getString("BlockId"))) {
            if (!pose.contains(OTHER)) return;
            BlockPos other = BlockPos.of(pose.getLong(OTHER));
            if (!level.isLoaded(other)) return;
            pos = other;
            state = level.getBlockState(pos);
            if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(pose.getString("BlockId"))) return;
        }
        var snapshot = ObjectSources.captureBlock(level, pos, state);
        if (snapshot == null) return;
        dinosaur.setObjectSource(ObjectSources.BLOCK, snapshot);
        DinosaurTurnEvent.tellBlockTurned(pos, dinosaur);
        look.putInt("BlockState", Block.getId(state));
        look.putLong("BlockPos", pos.asLong());
        ObjectSources.removeBlock(level, pos, state);
    }

    public static void placeLost(ScaryDinosaurEntity dinosaur) {
        if (isPosed(dinosaur)) unpose(dinosaur, null, OrderEndReason.PLACE_LOST);
    }

    @Nullable
    public static ScaryDinosaurEntity blockDinosaur(ServerLevel level, BlockPos pos) {
        var link = PoseBlockIndex.get(level).linkAt(level, pos);
        return link != null && level.getEntity(link.dinosaur()) instanceof ScaryDinosaurEntity dino ? dino : null;
    }

    public static boolean isBoundBlock(ServerLevel level, BlockPos pos) {
        return PoseBlockIndex.get(level).linkAt(level, pos) != null;
    }

    public static boolean hasBoundBlocks(ServerLevel level) {
        return !PoseBlockIndex.get(level).isEmpty();
    }

    public static boolean breakBlock(ServerLevel level, BlockPos pos, @Nullable Entity source) {
        if (!isBoundBlock(level, pos)) return false;
        var dino = blockDinosaur(level, pos);
        if (dino != null) unpose(dino, source instanceof LivingEntity living ? living : null, OrderEndReason.TRIGGERED);
        return true;
    }

    public static boolean replaceBlock(ServerLevel level, BlockPos pos, Block block) {
        return isBoundBlock(level, pos) && !level.getBlockState(pos).is(block) && breakBlock(level, pos, null);
    }

    private static boolean ownsEntity(Entity source) {
        return source.level() instanceof ServerLevel && source.getPersistentData().hasUUID(HOLDER);
    }

    @Nullable
    private static ScaryDinosaurEntity entityDinosaur(ServerLevel level, Entity source) {
        if (!ownsEntity(source)) return null;
        UUID uuid = source.getPersistentData().getUUID(HOLDER);
        Entity found = level.getEntity(uuid);
        if (found instanceof ScaryDinosaurEntity dino && isPosed(dino)
                && pose(dino).hasUUID(ENTITY) && source.getUUID().equals(pose(dino).getUUID(ENTITY))) return dino;
        if (level.areEntitiesLoaded(new ChunkPos(source.blockPosition()).toLong())) source.getPersistentData().remove(HOLDER);
        return null;
    }

    public static boolean breakEntity(Entity source, @Nullable DamageSource damage) {
        if (!(source.level() instanceof ServerLevel level) || !ownsEntity(source)) return false;
        var dinosaur = entityDinosaur(level, source);
        if (dinosaur == null) return ownsEntity(source);
        if (damage != null && damage.getEntity() instanceof LivingEntity living) {
            unpose(dinosaur, living, OrderEndReason.TRIGGERED);
        } else {
            unpose(dinosaur, null, OrderEndReason.TRIGGERED);
        }
        return true;
    }

    public static boolean sourceTaken(Entity source) {
        return source.level() instanceof ServerLevel && source.isRemoved() && source.getPersistentData().getBoolean(TAKEN);
    }

    public static void usedBlock(ServerLevel level, BlockPos pos, LivingEntity user) {
        var dinosaur = blockDinosaur(level, pos);
        if (dinosaur != null && !(level.getBlockState(pos).getBlock() instanceof BedBlock)) used(dinosaur, user);
    }

    public static void usedEntity(Entity source, LivingEntity user) {
        if (source.level() instanceof ServerLevel level && ownsEntity(source)) {
            var dinosaur = entityDinosaur(level, source);
            if (dinosaur != null) used(dinosaur, user);
        }
    }

    private static void used(ScaryDinosaurEntity dinosaur, LivingEntity user) {
        if (ON_USE.equals(pose(dinosaur).getString("Mode")) && mayStrike(dinosaur, user)) {
            unpose(dinosaur, user, OrderEndReason.TRIGGERED);
        }
    }
}
