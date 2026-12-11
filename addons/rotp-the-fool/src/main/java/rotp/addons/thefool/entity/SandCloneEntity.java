package rotp.addons.thefool.entity;

import java.util.EnumSet;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import rotp.addons.thefool.TheFoolAddon;
import rotp.addons.thefool.TheFoolConfig;
import rotp.addons.thefool.sand.SandUtil;

/**
 * A sand copy of a living entity or a player. Only the copied type and the skin's identity are kept, never the original's data,
 * equipment or inventory. Decoy mode flees and draws hostile mobs off its owner; attack mode helps its owner fight.
 */
public class SandCloneEntity extends PathfinderMob implements IEntityWithComplexSpawn {
    public static final int MODE_DECOY = 0;
    public static final int MODE_ATTACK = 1;
    public static final String PLAYER_TYPE = "minecraft:player";
    private static final EntityDataAccessor<String> COPIED_TYPE = SynchedEntityData.defineId(SandCloneEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(SandCloneEntity.class, EntityDataSerializers.INT);
    @Nullable private UUID ownerId;
    @Nullable private UUID skinOwner;
    private String skinName = "";
    private int lifeTicks;

    public SandCloneEntity(EntityType<? extends SandCloneEntity> type, Level level) {
        super(type, level);
        xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 10.0)
                .add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.ATTACK_DAMAGE, 3.0)
                .add(Attributes.FOLLOW_RANGE, 24.0);
    }

    public static SandCloneEntity create(ServerLevel level, LivingEntity owner, String copiedType, @Nullable UUID skinOwner,
            String skinName, int mode) {
        SandCloneEntity clone = new SandCloneEntity(TheFoolAddon.SAND_CLONE.get(), level);
        clone.ownerId = owner.getUUID();
        clone.entityData.set(COPIED_TYPE, copiedType);
        clone.entityData.set(MODE, mode);
        clone.skinOwner = skinOwner;
        clone.skinName = skinName == null ? "" : skinName;
        TheFoolConfig cfg = TheFoolConfig.COMMON;
        clone.lifeTicks = cfg.cloneLifetimeTicks.get();
        double health = cfg.cloneHealth.get();
        clone.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        clone.setHealth((float) health);
        double dmg = cfg.cloneDamageMin.get() + level.random.nextDouble() * Math.max(cfg.cloneDamageMax.get() - cfg.cloneDamageMin.get(), 0.0);
        clone.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(dmg);
        return clone;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(COPIED_TYPE, "minecraft:pig");
        builder.define(MODE, MODE_DECOY);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (COPIED_TYPE.equals(key)) {
            refreshDimensions();
        }
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        if (entityData != null && !isPlayerCopy()) {
            EntityType<?> type = EntityType.byString(getCopiedType()).orElse(null);
            if (type != null && type != TheFoolAddon.SAND_CLONE.get()) {
                EntityDimensions d = type.getDimensions();
                return EntityDimensions.scalable(Math.min(d.width(), 3.0F), Math.min(d.height(), 3.5F));
            }
        }
        return super.getDefaultDimensions(pose);
    }

    public String getCopiedType() {
        return entityData.get(COPIED_TYPE);
    }

    public int getMode() {
        return entityData.get(MODE);
    }

    @Nullable
    public UUID getOwnerId() {
        return ownerId;
    }

    @Nullable
    public UUID getSkinOwner() {
        return skinOwner;
    }

    public String getSkinName() {
        return skinName;
    }

    public boolean isPlayerCopy() {
        return PLAYER_TYPE.equals(getCopiedType());
    }

    public int getLifeTicks() {
        return lifeTicks;
    }

    @Nullable
    public LivingEntity getOwnerEntity() {
        if (ownerId != null && level() instanceof ServerLevel serverLevel) {
            Entity e = serverLevel.getEntity(ownerId);
            return e instanceof LivingEntity living ? living : null;
        }
        return null;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new DecoyFleeGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.2, true) {
            @Override
            public boolean canUse() {
                return getMode() == MODE_ATTACK && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return getMode() == MODE_ATTACK && super.canContinueToUse();
            }
        });
        goalSelector.addGoal(3, new FollowOwnerGoal(this));
        goalSelector.addGoal(4, new RandomStrollGoal(this, 0.8));
        goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 8.0F));
        targetSelector.addGoal(1, new AssistOwnerGoal(this));
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            if (random.nextInt(4) == 0) {
                level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState()),
                        getRandomX(0.5), getRandomY(), getRandomZ(0.5), 0.0, -0.02, 0.0);
            }
            return;
        }
        if (--lifeTicks <= 0) {
            crumble();
            return;
        }
        LivingEntity owner = getOwnerEntity();
        // an owner gone from this level or dead takes its clones with it; an ordinary recall does not
        if (ownerId != null && (owner == null || !owner.isAlive())) {
            crumble();
            return;
        }
        if (getMode() == MODE_DECOY && tickCount % 20 == 0) {
            for (Mob mob : level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(10.0),
                    m -> m instanceof Enemy && m.getTarget() != null && m.getTarget().getUUID().equals(ownerId))) {
                mob.setTarget(this);
            }
        }
    }

    public void crumble() {
        if (!level().isClientSide() && isAlive()) {
            SandUtil.sandBurst(level(), getX(), getY() + getBbHeight() / 2.0F, getZ(), 30, 0.35, 0.06);
            SandUtil.crumbleSound(level(), getX(), getY(), getZ());
            discard();
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() != null && ownerId != null && source.getEntity().getUUID().equals(ownerId)) {
            return false;
        }
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide()) {
            SandUtil.sandBurst(level(), getX(), getY() + getBbHeight() / 2.0F, getZ(), 6, 0.2, 0.04);
        }
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide()) {
            SandUtil.sandBurst(level(), getX(), getY() + getBbHeight() / 2.0F, getZ(), 30, 0.35, 0.06);
        }
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {}

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {}

    @Override
    protected void dropExperience(@Nullable Entity attacker) {}

    @Override
    public boolean removeWhenFarAway(double distance) {
        return true;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SAND_HIT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SAND_BREAK;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag nbt) {
        super.addAdditionalSaveData(nbt);
        if (ownerId != null) {
            nbt.putUUID("Owner", ownerId);
        }
        if (skinOwner != null) {
            nbt.putUUID("SkinOwner", skinOwner);
        }
        nbt.putString("SkinName", skinName);
        nbt.putString("CopiedType", getCopiedType());
        nbt.putInt("Mode", getMode());
        nbt.putInt("Life", lifeTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        if (nbt.hasUUID("Owner")) {
            ownerId = nbt.getUUID("Owner");
        }
        if (nbt.hasUUID("SkinOwner")) {
            skinOwner = nbt.getUUID("SkinOwner");
        }
        skinName = nbt.getString("SkinName");
        if (nbt.contains("CopiedType")) {
            entityData.set(COPIED_TYPE, nbt.getString("CopiedType"));
        }
        entityData.set(MODE, nbt.getInt("Mode"));
        lifeTicks = nbt.contains("Life") ? nbt.getInt("Life") : TheFoolConfig.COMMON.cloneLifetimeTicks.get();
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buf) {
        buf.writeBoolean(skinOwner != null);
        if (skinOwner != null) {
            buf.writeUUID(skinOwner);
        }
        buf.writeUtf(skinName);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buf) {
        skinOwner = buf.readBoolean() ? buf.readUUID() : null;
        skinName = buf.readUtf();
    }

    private static final class AssistOwnerGoal extends Goal {
        private final SandCloneEntity clone;

        AssistOwnerGoal(SandCloneEntity clone) {
            this.clone = clone;
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            if (clone.getMode() != MODE_ATTACK) {
                return false;
            }
            LivingEntity owner = clone.getOwnerEntity();
            if (owner == null) {
                return false;
            }
            LivingEntity t = owner.getLastHurtMob();
            if (t == null || !t.isAlive() || t == clone || t.getUUID().equals(clone.ownerId) || t instanceof SandCloneEntity) {
                t = owner.getLastHurtByMob();
            }
            if (t == null || !t.isAlive() || t.getUUID().equals(clone.ownerId) || t instanceof SandCloneEntity) {
                return false;
            }
            if (t instanceof Player player && (player.isCreative() || player.isSpectator())) {
                return false;
            }
            clone.setTarget(t);
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity t = clone.getTarget();
            return t != null && t.isAlive() && clone.getMode() == MODE_ATTACK;
        }
    }

    private static final class DecoyFleeGoal extends Goal {
        private final SandCloneEntity clone;

        DecoyFleeGoal(SandCloneEntity clone) {
            this.clone = clone;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return clone.getMode() == MODE_DECOY && clone.getLastHurtByMob() != null && clone.tickCount % 5 == 0;
        }

        @Override
        public boolean canContinueToUse() {
            return clone.getMode() == MODE_DECOY && !clone.getNavigation().isDone();
        }

        @Override
        public void start() {
            LivingEntity from = clone.getLastHurtByMob();
            if (from != null) {
                double dx = clone.getX() - from.getX();
                double dz = clone.getZ() - from.getZ();
                double len = Math.max(Math.sqrt(dx * dx + dz * dz), 0.001);
                clone.getNavigation().moveTo(clone.getX() + dx / len * 10.0, clone.getY(), clone.getZ() + dz / len * 10.0, 1.3);
            }
        }
    }

    private static final class FollowOwnerGoal extends Goal {
        private final SandCloneEntity clone;

        FollowOwnerGoal(SandCloneEntity clone) {
            this.clone = clone;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity owner = clone.getOwnerEntity();
            return owner != null && clone.distanceToSqr(owner) > 36.0 && clone.getMode() == MODE_ATTACK;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity owner = clone.getOwnerEntity();
            return owner != null && clone.distanceToSqr(owner) > 9.0 && !clone.getNavigation().isDone();
        }

        @Override
        public void tick() {
            LivingEntity owner = clone.getOwnerEntity();
            if (owner != null) {
                clone.getNavigation().moveTo(owner, 1.1);
            }
        }
    }
}
