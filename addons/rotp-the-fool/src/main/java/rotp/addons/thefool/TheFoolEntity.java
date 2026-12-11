package rotp.addons.thefool;

import javax.annotation.Nullable;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.thefool.sand.SandData;
import rotp.addons.thefool.sand.SandManager;
import rotp.addons.thefool.sand.SandUtil;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.impl.stands._entitybase.StandEntityBlockAbility;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The Fool's body. It is seen by everyone, takes no damage but the void's, passes none to its user, and pays for its punches,
 * barrage hits and guard with sand, as the donor's task hooks did.
 */
public class TheFoolEntity extends StandEntity {
    private static final EntityDataAccessor<Boolean> GLIDING = SynchedEntityData.defineId(TheFoolEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ARMORED = SynchedEntityData.defineId(TheFoolEntity.class, EntityDataSerializers.BOOLEAN);
    @Nullable private EntityActionInstance unpaidAction;

    public TheFoolEntity(EntityType<? extends TheFoolEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(GLIDING, false);
        builder.define(ARMORED, false);
    }

    public boolean isGliding() {
        return entityData.get(GLIDING);
    }

    public boolean isArmored() {
        return entityData.get(ARMORED);
    }

    @Override
    public boolean onlyVisibleToStandUsers() {
        return false;
    }

    /** The sand an action costs as it starts: the light punch (its combo too), the heavy punch and the charged heavy. */
    public static int initialCost(@Nullable EntityActionInstance action) {
        if (action == null) {
            return 0;
        }
        if (action.ability instanceof FoolPunchAbility) {
            return TheFoolConfig.COMMON.costPunch.get();
        }
        if (action.ability instanceof FoolHeavyPunchAbility || action.ability instanceof FoolChargedHeavyAbility) {
            return TheFoolConfig.COMMON.costHeavyPunch.get();
        }
        return 0;
    }

    private static int perHitCost(@Nullable EntityActionInstance action) {
        return action != null && action.ability instanceof StandEntityBarrageAbility ? TheFoolConfig.COMMON.costBarrageHit.get() : 0;
    }

    private static int perTickCost(@Nullable EntityActionInstance action) {
        return action != null && action.ability instanceof StandEntityBlockAbility ? TheFoolConfig.COMMON.costBlockTick.get() : 0;
    }

    @Override
    public boolean onActionSet(@Nullable EntityActionInstance action) {
        if (!level().isClientSide() && action != null && !action.isRestoringInputLifecycle()) {
            LivingEntity user = getUser();
            int cost = user != null ? initialCost(action) : 0;
            // the press was gated by the same check (FoolPunchAbility); a failure here ends the action on the next tick
            if (cost > 0 && !SandManager.consume(user, cost)) {
                unpaidAction = action;
            }
        }
        return super.onActionSet(action);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL)) {
            return super.hurt(source, amount);
        }
        if (!level().isClientSide() && amount > 0.0F) {
            SandUtil.sandBurst(level(), getX(), getY() + getBbHeight() * 0.6, getZ(), 5, 0.25, 0.04);
        }
        return false;
    }

    @Override
    public boolean hurtWithStandAttack(Entity target, DamageSource dmgSource, float dmgAmount) {
        if (level().isClientSide()) {
            return super.hurtWithStandAttack(target, dmgSource, dmgAmount);
        }
        LivingEntity user = getUser();
        EntityActionInstance action = getCurStandAction();
        int perHit = user != null ? perHitCost(action) : 0;
        if (perHit > 0 && !SandManager.canAfford(user, perHit)) {
            action.forceStop();
            return false;
        }
        boolean hurt = super.hurtWithStandAttack(target, dmgSource, dmgAmount);
        if (hurt) {
            if (perHit > 0) {
                SandManager.consume(user, perHit);
            }
            SandUtil.sandBurst(level(), target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 6, 0.2, 0.04);
        }
        return hurt;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide() || isRemoved()) {
            return;
        }
        LivingEntity user = getUser();
        if (user == null) {
            return;
        }
        EntityActionInstance action = getCurStandAction();
        if (action != null && action == unpaidAction) {
            unpaidAction = null;
            action.forceStop();
            action = getCurStandAction();
        }
        int perTick = perTickCost(action);
        if (perTick > 0 && !SandManager.consume(user, perTick)) {
            action.forceStop();
        }
        boolean gliding = SandData.isGliding(user);
        if (gliding != isGliding()) {
            entityData.set(GLIDING, gliding);
        }
        boolean armored = SandData.isArmorActive(user);
        if (armored != isArmored()) {
            entityData.set(ARMORED, armored);
        }
        if (tickCount % 6 == 0) {
            SandUtil.sandBurst(level(), getX(), getY() + getBbHeight() * 0.5, getZ(), 1, 0.3, 0.01);
        }
        // the donor's tickUser: with no sand left anywhere the manifested Fool crumbles (every 5 ticks of its user)
        if (user.tickCount % 5 == 0 && !SandManager.hasAnySand(user)) {
            StandPower power = getUserPower();
            TheFoolStandType.notifyNoSand(user);
            SandData.clearActiveStates(user);
            if (power != null && power.getPowerType() instanceof TheFoolStandType type) {
                type.forceUnsummon(user, power);
            }
        }
    }
}
