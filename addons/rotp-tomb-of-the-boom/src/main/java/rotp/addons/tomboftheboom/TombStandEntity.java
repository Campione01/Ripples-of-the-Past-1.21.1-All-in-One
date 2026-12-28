package rotp.addons.tomboftheboom;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import rotp.core.api.stand.MeleeReachProfile;
import rotp.core.init.ModEntityAttributes;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class TombStandEntity extends StandEntity {
    private static final EntityDataAccessor<String> CLIP =
            SynchedEntityData.defineId(TombStandEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Long> START =
            SynchedEntityData.defineId(TombStandEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> GRIND =
            SynchedEntityData.defineId(TombStandEntity.class, EntityDataSerializers.BOOLEAN);
    private int clipLength;
    private boolean leftClaw;

    String nextClaw() {
        leftClaw = !leftClaw;
        return leftClaw ? "slash" : "slash_left";
    }

    public TombStandEntity(EntityType<? extends TombStandEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(CLIP, "");
        data.define(START, 0L);
        data.define(GRIND, false);
    }

    public void animateTomb(String clip, int ticks) {
        entityData.set(CLIP, clip);
        entityData.set(START, level().getGameTime());
        clipLength = ticks;
    }

    public String tombAnimation() {
        return entityData.get(CLIP);
    }

    public int tombAnimationTicks() {
        return (int) Math.max(0, level().getGameTime() - entityData.get(START));
    }

    public void setDisassembly(boolean active) {
        entityData.set(GRIND, active);
        animateTomb(disassembling() ? "disassemble_guard" : "", 14);
    }

    public boolean disassembling() {
        return entityData.get(GRIND);
    }

    static boolean canDisassemble(StandPower power) {
        return TombConfig.SPEC.isLoaded() && (power.isStaminaInfinite()
                || power.getStamina() >= power.getStaminaCostShare(TombConfig.GRIND_COST.get().floatValue()));
    }

    private static final ResourceLocation CHASE_REACH = TombOfTheBoomAddon.id("chase_reach");

    // The core chooses effective or maximum range from the user's movement setting.
    // Only the autonomous run uses the skill's reach. Never change the user's base stats.
    void setChaseReach(boolean active) {
        chaseReach(getAttribute(ModEntityAttributes.STAND_EFFECTIVE_RANGE), active);
        chaseReach(getAttribute(ModEntityAttributes.STAND_MAX_RANGE), active);
    }

    private static void chaseReach(AttributeInstance attribute, boolean active) {
        if (active) {
            attribute.addOrUpdateTransientModifier(new AttributeModifier(CHASE_REACH,
                    TombConfig.CHASE_RANGE.get() - attribute.getBaseValue(), AttributeModifier.Operation.ADD_VALUE));
        } else {
            attribute.removeModifier(CHASE_REACH);
        }
    }

    // owner 2026-12-17: the chase keeps its own reach, outside the melee reach rule and its settings
    @Override
    public MeleeReachProfile getMeleeReachProfile() {
        AttributeInstance range = getAttribute(ModEntityAttributes.STAND_MAX_RANGE);
        return range != null && range.hasModifier(CHASE_REACH) ? MeleeReachProfile.NOT_MELEE : null;
    }

    @Override
    public void setManuallyControlled(boolean value) {
        super.setManuallyControlled(value);
        if (!level().isClientSide() && getCurStandAction() instanceof TombAbility.Chase) {
            setChaseReach(!value);
        }
    }

    @Override
    public boolean onActionSet(EntityActionInstance action) {
        if (super.onActionSet(action)) return true;
        if (action != null && !level().isClientSide() && ModList.get().isLoaded("rotp_anubis")) {
            AnubisBond.aim(this, action);
        }
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide() || isRemoved()) return;
        if (!tombAnimation().isEmpty() && tombAnimationTicks() >= clipLength) animateTomb("", 0);
        if (!disassembling()) return;
        LivingEntity user = getUser();
        StandPower power = getUserPower();
        if (user == null || power == null || !canDisassemble(power)
                || !power.consumeStamina(TombConfig.GRIND_COST.get().floatValue(), true)) {
            setDisassembly(false);
            if (getCurStandAction() instanceof TombAbility.Grind grind) grind.exhaust();
            return;
        }
        Iron.grind(user);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide() && getUser() != null) Magnetism.onRecall(getUser(), this);
        super.remove(reason);
    }
}
