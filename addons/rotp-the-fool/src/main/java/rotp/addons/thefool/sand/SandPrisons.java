package rotp.addons.thefool.sand;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import rotp.addons.thefool.TheFoolAddon;
import rotp.addons.thefool.TheFoolConfig;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The level's sand prisons (donor rotp_the_fool_prisons: Target, Owner, Group, Expire, X, Y, Z). */
public final class SandPrisons extends SavedData {
    public static final String NAME = "rotp_the_fool_prisons";
    private static final UUID UNKNOWN_GROUP = new UUID(0L, 0L);
    private static final SavedData.Factory<SandPrisons> FACTORY = new SavedData.Factory<>(SandPrisons::new, SandPrisons::load);
    private final Map<UUID, Prison> prisons = new HashMap<>();

    public static SandPrisons get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public boolean isImprisoned(UUID target) {
        return prisons.containsKey(target);
    }

    public boolean isOwnedBy(UUID target, UUID owner) {
        Prison prison = prisons.get(target);
        return prison != null && prison.owner.equals(owner);
    }

    @Nullable
    public UUID groupOf(UUID target) {
        Prison prison = prisons.get(target);
        return prison != null ? prison.group : null;
    }

    /** The shell around the target's box, floor and roof included, the inside left alone; false when no block could go up. */
    public boolean imprison(ServerLevel level, LivingEntity owner, LivingEntity target, int durationTicks) {
        if (prisons.containsKey(target.getUUID())) {
            return false;
        }
        UUID group = UUID.randomUUID();
        SandConstructs constructs = SandConstructs.get(level);
        AABB bb = target.getBoundingBox();
        int x0 = Mth.floor(bb.minX + 1.0E-4), x1 = Mth.floor(bb.maxX - 1.0E-4);
        int y0 = Mth.floor(bb.minY + 1.0E-4), y1 = Mth.floor(bb.maxY - 1.0E-4);
        int z0 = Mth.floor(bb.minZ + 1.0E-4), z1 = Mth.floor(bb.maxZ - 1.0E-4);
        int placed = 0;
        for (int x = x0 - 1; x <= x1 + 1; x++) {
            for (int y = y0 - 1; y <= y1 + 1; y++) {
                for (int z = z0 - 1; z <= z1 + 1; z++) {
                    boolean inside = x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!inside && SandUtil.mayBuild(owner, pos) && constructs.place(level, pos, durationTicks + 20, group)) {
                        placed++;
                    }
                }
            }
        }
        // Local correction: the donor counted a prison with no block at all as made and kept its sand.
        if (placed == 0) {
            return false;
        }
        Prison prison = new Prison();
        prison.owner = owner.getUUID();
        prison.group = group;
        prison.expire = level.getGameTime() + durationTicks;
        prison.x = target.getX();
        prison.y = target.getY();
        prison.z = target.getZ();
        prisons.put(target.getUUID(), prison);
        setDirty();
        return true;
    }

    public void release(ServerLevel level, UUID target) {
        Prison prison = prisons.remove(target);
        if (prison != null) {
            // A shared shell still belongs to its remaining prisoners. Old records without a group
            // cannot identify their shell and let the native construct timer remove it.
            if (!UNKNOWN_GROUP.equals(prison.group)
                    && prisons.values().stream().noneMatch(other -> prison.group.equals(other.group))) {
                SandConstructs.get(level).removeGroup(level, prison.group);
            }
            setDirty();
        }
    }

    public void releaseOnNullification(StandNullificationEvent.Others event, LivingEntity target) {
        UUID targetId = target.getUUID();
        Prison prison = prisons.get(targetId);
        if (prison != null && !event.isCaster(prison.owner)) {
            release(event.getLevel(), targetId);
            event.protectLanding(target);
        }
    }

    public void releaseAllOf(ServerLevel level, UUID owner) {
        List<UUID> targets = new ArrayList<>();
        prisons.forEach((target, prison) -> {
            if (prison.owner.equals(owner)) {
                targets.add(target);
            }
        });
        targets.forEach(target -> release(level, target));
    }

    public void onTargetHurtByStand(ServerLevel level, LivingEntity target, @Nullable LivingEntity attackerUser, float damage) {
        Prison prison = prisons.get(target.getUUID());
        if (prison == null || attackerUser != null && attackerUser.getUUID().equals(prison.owner)) {
            return;
        }
        if (damage >= TheFoolConfig.COMMON.prisonBreakDamage.get().floatValue()) {
            release(level, target.getUUID());
        }
    }

    public void tick(ServerLevel level) {
        if (prisons.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        List<UUID> toRelease = new ArrayList<>();
        prisons.forEach((targetId, prison) -> {
            Entity targetEntity = level.getEntity(targetId);
            if (!(targetEntity instanceof LivingEntity living) || !living.isAlive()) {
                toRelease.add(targetId);
            }
            else if (now < prison.expire && ownerStillValid(level, prison.owner)) {
                lock(living, prison);
            }
            else {
                toRelease.add(targetId);
            }
        });
        toRelease.forEach(target -> release(level, target));
    }

    private static boolean ownerStillValid(ServerLevel level, UUID ownerId) {
        Entity owner = level.getEntity(ownerId);
        if (!(owner instanceof LivingEntity living) || !living.isAlive()) {
            return false;
        }
        StandPower power = StandPower.get(living);
        return power != null && power.getPowerType() == TheFoolAddon.STAND.get();
    }

    private static void lock(LivingEntity target, Prison prison) {
        if (target instanceof StandEntity) {
            return;
        }
        double dx = target.getX() - prison.x;
        double dz = target.getZ() - prison.z;
        double dy = target.getY() - prison.y;
        boolean displaced = dx * dx + dz * dz > 0.04 || dy > 0.15 || dy < -0.5;
        if (target instanceof ServerPlayer player) {
            if (displaced && player.connection != null) {
                player.connection.teleport(prison.x, prison.y, prison.z, 0.0F, 0.0F,
                        EnumSet.of(RelativeMovement.X_ROT, RelativeMovement.Y_ROT));
            }
            player.setSprinting(false);
        }
        else {
            target.setDeltaMovement(0.0, Math.min(target.getDeltaMovement().y, 0.0), 0.0);
            if (displaced) {
                target.teleportTo(prison.x, prison.y, prison.z);
            }
            if (target instanceof Mob mob) {
                mob.getNavigation().stop();
            }
        }
    }

    public static SandPrisons load(CompoundTag nbt, HolderLookup.Provider registries) {
        SandPrisons data = new SandPrisons();
        ListTag list = nbt.getList("Prisons", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompound(i);
            if (tag.hasUUID("Target") && tag.hasUUID("Owner")) {
                Prison prison = new Prison();
                prison.owner = tag.getUUID("Owner");
                prison.group = tag.hasUUID("Group") ? tag.getUUID("Group") : UNKNOWN_GROUP;
                prison.expire = tag.getLong("Expire");
                prison.x = tag.getDouble("X");
                prison.y = tag.getDouble("Y");
                prison.z = tag.getDouble("Z");
                data.prisons.put(tag.getUUID("Target"), prison);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        prisons.forEach((target, prison) -> {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Target", target);
            tag.putUUID("Owner", prison.owner);
            tag.putUUID("Group", prison.group);
            tag.putLong("Expire", prison.expire);
            tag.putDouble("X", prison.x);
            tag.putDouble("Y", prison.y);
            tag.putDouble("Z", prison.z);
            list.add(tag);
        });
        nbt.put("Prisons", list);
        return nbt;
    }

    private static final class Prison {
        UUID owner;
        UUID group;
        long expire;
        double x;
        double y;
        double z;
    }
}
