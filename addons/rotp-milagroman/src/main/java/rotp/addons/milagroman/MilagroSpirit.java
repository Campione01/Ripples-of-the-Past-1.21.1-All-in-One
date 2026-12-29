package rotp.addons.milagroman;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Milagro Man beside the host for three seconds, looking where they look. */
public final class MilagroSpirit extends Entity {
    public static final int LIFE_TICKS = 60;
    private static final double BESIDE_BLOCKS = 1.15;

    @Nullable private UUID host;

    public MilagroSpirit(EntityType<? extends MilagroSpirit> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
        setSilent(true);
    }

    static void appearBeside(ServerPlayer host) {
        var spirit = new MilagroSpirit(Content.SPIRIT.get(), host.level());
        spirit.host = host.getUUID();
        spirit.stay(host);
        spirit.setOldPosAndRot();
        host.level().addFreshEntity(spirit);
    }

    private void stay(Player beside) {
        Vec3 ahead = Vec3.directionFromRotation(0, beside.getYRot());
        setPos(beside.getX() - ahead.z * BESIDE_BLOCKS, beside.getY(), beside.getZ() + ahead.x * BESIDE_BLOCKS);
        setYRot(beside.getYRot());
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) return;
        if (tickCount >= LIFE_TICKS || host == null) {
            discard();
            return;
        }
        Player beside = level().getPlayerByUUID(host);
        if (beside != null && beside.isAlive()) stay(beside);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    // Never saved with the world, but a copy that somebody else makes of it has to know whose it is.
    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        host = tag.hasUUID("Host") ? tag.getUUID("Host") : null;
        tickCount = tag.getInt("Age");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (host != null) tag.putUUID("Host", host);
        tag.putInt("Age", tickCount);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }
}
