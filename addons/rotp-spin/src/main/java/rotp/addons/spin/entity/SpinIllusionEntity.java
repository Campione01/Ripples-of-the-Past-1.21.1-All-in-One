package rotp.addons.spin.entity;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.Util;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.spin.ability.SpinOpticalIllusion;

public final class SpinIllusionEntity extends Mob {
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(SpinIllusionEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    public SpinIllusionEntity(EntityType<? extends SpinIllusionEntity> type, Level level) {
        super(type, level);
        setNoAi(true);
        setNoGravity(true);
        setInvulnerable(true);
        noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, Optional.empty());
    }

    public UUID ownerId() {
        return entityData.get(OWNER).orElse(Util.NIL_UUID);
    }

    public void placeBeside(Player player) {
        entityData.set(OWNER, Optional.of(player.getUUID()));
        Vec3 side = Vec3.directionFromRotation(0, player.getYRot() + 90);
        Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 offset = player.position();
        for (Vec3 direction : new Vec3[]{side, side.scale(-1), forward, forward.scale(-1)}) {
            Vec3 candidate = player.position().add(direction.scale(2.5));
            if (level().noCollision(this, getBoundingBox().move(candidate.subtract(position())))) {
                offset = candidate;
                break;
            }
        }
        moveTo(offset.x, offset.y, offset.z, player.getYRot(), player.getXRot());
        setYHeadRot(player.getYHeadRot());
        setYBodyRot(player.getYRot());
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && tickCount >= SpinOpticalIllusion.DURATION) discard();
    }

    @Override
    public boolean isPushable() {
        return false;
    }
}
