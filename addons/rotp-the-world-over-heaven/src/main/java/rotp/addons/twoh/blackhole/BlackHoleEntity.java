package rotp.addons.twoh.blackhole;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public final class BlackHoleEntity extends Entity {
    private static final EntityDataAccessor<Integer> OWNER =
            SynchedEntityData.defineId(BlackHoleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> AGE =
            SynchedEntityData.defineId(BlackHoleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> PULL_RADIUS =
            SynchedEntityData.defineId(BlackHoleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> CORE_RADIUS =
            SynchedEntityData.defineId(BlackHoleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> ENDING =
            SynchedEntityData.defineId(BlackHoleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> COLLAPSE_LEFT =
            SynchedEntityData.defineId(BlackHoleEntity.class, EntityDataSerializers.INT);

    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.MOD_ID);
    private static final DeferredHolder<EntityType<?>, EntityType<BlackHoleEntity>> TYPE =
            TYPES.register("black_hole", id -> EntityType.Builder.of(BlackHoleEntity::new, MobCategory.MISC)
                    .noSave().sized(0, 0).clientTrackingRange(4).updateInterval(1).build(id.toString()));

    private BlackHoleEntity(EntityType<? extends BlackHoleEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    public static BlackHoleEntity create(ServerLevel level, LivingEntity caster, Vec3 centre, float castYaw,
            float pullRadius, float coreRadius) {
        var hole = new BlackHoleEntity(TYPE.get(), level);
        hole.setPos(centre);
        hole.setYRot(castYaw);
        hole.getEntityData().set(OWNER, caster.getId());
        hole.getEntityData().set(PULL_RADIUS, pullRadius);
        hole.getEntityData().set(CORE_RADIUS, coreRadius);
        return hole;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        data.define(OWNER, -1);
        data.define(AGE, 0);
        data.define(PULL_RADIUS, 0.0F);
        data.define(CORE_RADIUS, 0.0F);
        data.define(ENDING, false);
        data.define(COLLAPSE_LEFT, 0);
    }

    public int ownerId() {
        return getEntityData().get(OWNER);
    }

    public int age() {
        return getEntityData().get(AGE);
    }

    public float pullRadius() {
        return getEntityData().get(PULL_RADIUS);
    }

    public float coreRadius() {
        return getEntityData().get(CORE_RADIUS);
    }

    public boolean ending() {
        return getEntityData().get(ENDING);
    }

    public int collapseLeft() {
        return getEntityData().get(COLLAPSE_LEFT);
    }

    void setAge(int age) {
        getEntityData().set(AGE, age);
    }

    void beginEnding(int ticks) {
        setCollapseLeft(ticks);
        getEntityData().set(ENDING, true);
    }

    void setCollapseLeft(int ticks) {
        getEntityData().set(COLLAPSE_LEFT, ticks);
    }

    @Override
    public boolean canCollideWith(Entity other) {
        return false;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return false;
    }


    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
