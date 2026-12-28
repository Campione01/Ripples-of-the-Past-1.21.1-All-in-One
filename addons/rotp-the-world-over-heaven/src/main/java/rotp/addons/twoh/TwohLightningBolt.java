package rotp.addons.twoh;

import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.twoh.fx.TwohBoltColour;
import rotp.core.api.damage.LimitBreakingHits;

public final class TwohLightningBolt extends LightningBolt implements TwohBoltColour {
    private static final EntityDataAccessor<Boolean> RED =
            SynchedEntityData.defineId(TwohLightningBolt.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> SKY_OFFSET_X =
            SynchedEntityData.defineId(TwohLightningBolt.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SKY_OFFSET_Z =
            SynchedEntityData.defineId(TwohLightningBolt.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> CAST_ID =
            SynchedEntityData.defineId(TwohLightningBolt.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CAST_INDEX =
            SynchedEntityData.defineId(TwohLightningBolt.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CAST_COUNT =
            SynchedEntityData.defineId(TwohLightningBolt.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> CAST_CENTRE_X =
            SynchedEntityData.defineId(TwohLightningBolt.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> CAST_CENTRE_Y =
            SynchedEntityData.defineId(TwohLightningBolt.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> CAST_CENTRE_Z =
            SynchedEntityData.defineId(TwohLightningBolt.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> CAST_RADIUS =
            SynchedEntityData.defineId(TwohLightningBolt.class, EntityDataSerializers.FLOAT);
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.MOD_ID);
    private static final DeferredHolder<EntityType<?>, EntityType<TwohLightningBolt>> TYPE =
            ENTITY_TYPES.register("twoh_bolt", id -> EntityType.Builder.of(TwohLightningBolt::new, MobCategory.MISC)
                    .noSave().sized(0, 0).clientTrackingRange(16).updateInterval(Integer.MAX_VALUE)
                    .build(id.toString()));

    private int serverAge;
    @Nullable private DamageSource pendingDamage;
    @Nullable private LivingEntity pendingTarget;
    private boolean damageLanded;

    private TwohLightningBolt(EntityType<? extends TwohLightningBolt> type, Level level) {
        super(type, level);
        setVisualOnly(true);
    }

    static void register(IEventBus modBus) {
        ENTITY_TYPES.register(modBus);
    }

    /** Creates a positioned vertical bolt. */
    public static TwohLightningBolt create(ServerLevel level, Vec3 impact, boolean red) {
        return create(level, impact, red, 0.0F, 0.0F);
    }

    /** Sky offsets are relative to the impact and are set before the bolt is tracked. */
    public static TwohLightningBolt create(ServerLevel level, Vec3 impact, boolean red, float skyOffsetX, float skyOffsetZ) {
        var bolt = new TwohLightningBolt(TYPE.get(), level);
        bolt.setPos(impact);
        var data = bolt.getEntityData();
        data.set(RED, red);
        data.set(SKY_OFFSET_X, skyOffsetX);
        data.set(SKY_OFFSET_Z, skyOffsetZ);
        return bolt;
    }

    record ClusterCast(int id, int count, Vec3 centre, double radius) {}

    static TwohLightningBolt create(ServerLevel level, Vec3 impact, boolean red, float skyOffsetX, float skyOffsetZ,
            ClusterCast cast, int index) {
        var bolt = create(level, impact, red, skyOffsetX, skyOffsetZ);
        var data = bolt.getEntityData();
        Vec3 centreOffset = cast.centre().subtract(impact);
        data.set(CAST_ID, cast.id());
        data.set(CAST_INDEX, index);
        data.set(CAST_COUNT, cast.count());
        data.set(CAST_CENTRE_X, (float) centreOffset.x);
        data.set(CAST_CENTRE_Y, (float) centreOffset.y);
        data.set(CAST_CENTRE_Z, (float) centreOffset.z);
        data.set(CAST_RADIUS, (float) cast.radius());
        return bolt;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(RED, false);
        data.define(SKY_OFFSET_X, 0.0F);
        data.define(SKY_OFFSET_Z, 0.0F);
        data.define(CAST_ID, NO_CAST);
        data.define(CAST_INDEX, 0);
        data.define(CAST_COUNT, 1);
        data.define(CAST_CENTRE_X, 0.0F);
        data.define(CAST_CENTRE_Y, 0.0F);
        data.define(CAST_CENTRE_Z, 0.0F);
        data.define(CAST_RADIUS, 0.0F);
    }

    @Override
    public boolean twohRed() {
        return getEntityData().get(RED);
    }

    @Override
    public float twohSkyOffsetX() {
        return getEntityData().get(SKY_OFFSET_X);
    }

    @Override
    public float twohSkyOffsetZ() {
        return getEntityData().get(SKY_OFFSET_Z);
    }

    public float skyOffsetX() {
        return twohSkyOffsetX();
    }

    public float skyOffsetZ() {
        return twohSkyOffsetZ();
    }

    @Override
    public int twohCastId() {
        return getEntityData().get(CAST_ID);
    }

    @Override
    public int twohCastIndex() {
        return getEntityData().get(CAST_INDEX);
    }

    @Override
    public int twohCastCount() {
        return getEntityData().get(CAST_COUNT);
    }

    @Override
    public float twohCastCentreX() {
        return getEntityData().get(CAST_CENTRE_X);
    }

    @Override
    public float twohCastCentreY() {
        return getEntityData().get(CAST_CENTRE_Y);
    }

    @Override
    public float twohCastCentreZ() {
        return getEntityData().get(CAST_CENTRE_Z);
    }

    @Override
    public float twohCastRadius() {
        return getEntityData().get(CAST_RADIUS);
    }

    // Post damage precedes any native totem rescue or other recovery inside hurt().
    boolean hurtAndCheckDamage(LivingEntity target, DamageSource source, float amount) {
        pendingDamage = TwohTrueDamage.forSkillHit(target, source);
        pendingTarget = TwohTrueDamage.skillTarget(target, pendingDamage);
        damageLanded = false;
        try {
            LimitBreakingHits.hurt(pendingTarget, pendingDamage, amount);
            return damageLanded;
        } finally {
            pendingDamage = null;
            pendingTarget = null;
        }
    }

    void noteDamage(DamageSource source, LivingEntity target) {
        if (source == pendingDamage && target == pendingTarget) {
            damageLanded = true;
        }
    }

    @Override
    public void tick() {
        // Vanilla's server tick still powers rods and cleans copper for a visual-only bolt.
        if (level().isClientSide()) {
            super.tick();
        } else if (++serverAge >= TwohTuning.LIGHTNING_VISUAL_TICKS) {
            discard();
        }
    }
}
