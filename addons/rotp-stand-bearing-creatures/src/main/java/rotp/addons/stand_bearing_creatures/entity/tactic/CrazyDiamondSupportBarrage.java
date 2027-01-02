package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.api.gravity.DirectionalGravityTransforms;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModParticles;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.SpecialEntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.MathUtil;

/** The mob AI's healing action, played in the summoned Stand's own action slot. */
@EventBusSubscriber(modid = MobsWithPowersAddon.MOD_ID)
public final class CrazyDiamondSupportBarrage extends SpecialEntityActionType {
    private static final ResourceLocation DIAMOND = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "crazy_diamond");
    private static final ActionAnimIdentifier BARRAGE_ANIMATION = ActionAnimIdentifier.getOrCreate("barrage", false);
    private static final int TICKS_PER_PUNCH = 4;
    private static final int COMBAT_PUNCHES = 6;
    private static final int CALM_PUNCHES = 10;
    private static final float CALM_BASE_COST = 120.0F;
    private static final float CALM_PUNCH_COST = 12.0F;
    private static final double START_RANGE_SQUARED = 5.0D * 5.0D;
    private static final double CONTINUE_RANGE_SQUARED = 6.0D * 6.0D;

    private static final DeferredRegister<SpecialEntityActionType> ACTIONS =
            DeferredRegister.create(JojoRegistries.NON_POWER_ACTIONS_REG, MobsWithPowersAddon.MOD_ID);
    private static final Supplier<CrazyDiamondSupportBarrage> TYPE =
            ACTIONS.register("crazy_diamond_support_barrage", CrazyDiamondSupportBarrage::new);

    private CrazyDiamondSupportBarrage(ResourceLocation id) {
        super(null, id);
        animSet = DIAMOND;
        anim = BARRAGE_ANIMATION;
    }

    public static void register(IEventBus modBus) {
        ACTIONS.register(modBus);
    }

    @SubscribeEvent
    public static void onStandTickPre(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof StandEntity stand && !stand.level().isClientSide()
                && stand.getCurStandAction() instanceof Barrage barrage
                && (stand.summonLockTicks > 0 || ModStatusEffects.isStunned(stand))
                && !barrage.canContinue()) {
            // These two pauses skip the action slot's usual continuation check.
            stand.getStandActionComponent().setAction(null, stand.getUser(), SyncType.TRACKING);
        }
    }

    static boolean isActive(@Nullable StandEntity stand) {
        return stand != null && stand.getCurStandAction() instanceof Barrage barrage
                && !barrage.isOver() && barrage.canContinue();
    }

    static boolean start(Mob mob, StandPower power, LivingEntity target, boolean combat, boolean emergency,
            float staminaFloorRatio, Predicate<LivingEntity> stillEligible) {
        if (!canHeal(mob, target, START_RANGE_SQUARED) || !canAct(mob, power)
                || !stillEligible.test(target)
                || target.getHealth() >= target.getMaxHealth()
                || isBusy(LivingComponentAction.getCurEntityAction(mob, PowerClass.STAND))) {
            return false;
        }
        Cast cast = new Cast(mob, power, target, combat, emergency, staminaFloorRatio, stillEligible);
        if (!canAfford(power, cast.initialBudget(), staminaFloorRatio)) {
            return false;
        }
        if (!power.isSummoned() && !StandSlots.summon(mob, StandSlots.slotOf(power))) {
            return false;
        }
        StandEntity stand = power.getSummonedStandEntity();
        if (stand == null || !stand.isAlive() || stand.isBeingRetracted() || ModStatusEffects.isStunned(stand)
                || isBusy(stand.getCurStandAction())) {
            return false;
        }
        Barrage action = new Barrage(TYPE.get(), cast);
        action.standRotationTarget = new ActionTarget(target);
        action.phasesLength.put(ActionPhase.PERFORM, (float) (cast.punchCount() * TICKS_PER_PUNCH));
        action.setStartingPhase();
        return stand.getStandActionComponent().setAction(action, mob, SyncType.TRACKING) == action;
    }

    private static boolean canAct(Mob mob, StandPower power) {
        return mob.isAlive() && MobStandAI.think(mob) == MobStandAI.Think.PRESS
                && StandSlots.power(mob, StandSlots.slotOf(power)) == power
                && MobStandAI.maySummon(mob, power) && DIAMOND.equals(power.getPowerType().getId());
    }

    private static boolean canHeal(Mob mob, LivingEntity target, double rangeSquared) {
        return target != mob && target.isAlive() && target.level() == mob.level()
                && mob.distanceToSqr(target) <= rangeSquared;
    }

    private static boolean isBusy(@Nullable EntityActionInstance action) {
        return action != null && !action.isOver();
    }

    private static boolean canAfford(StandPower power, float nominal, float floorRatio) {
        float max = power.getMaxStamina();
        float scaled = nominal * max / 1000.0F;
        return power.isStaminaInfinite() || power.getStamina() >= max * floorRatio + power.getStaminaCostShare(scaled);
    }

    private static boolean payPunch(StandPower power, float nominal, float floorRatio) {
        if (power.isStaminaInfinite()) {
            return true;
        }
        float max = power.getMaxStamina();
        float scaled = nominal * max / 1000.0F;
        float price = power.getStaminaCostShare(scaled);
        float available = power.getStamina() - max * floorRatio;
        if (available >= price) {
            return power.consumeStamina(scaled);
        }
        // Six float deductions can leave an exact-budget cast a few ULPs short on its last punch.
        return available >= 0.0F && price - available <= Math.ulp(max) * COMBAT_PUNCHES
                && power.consumeStamina(Math.max(0.0F, Math.nextDown(scaled * (available / price))));
    }

    @Override
    public EntityActionInstance createActionObj() {
        return new Barrage(this, null);
    }

    @Override
    public boolean canContinueAction(EntityActionInstance action) {
        return ((Barrage) action).canContinue();
    }

    private record Cast(Mob mob, StandPower power, LivingEntity target, boolean combat, boolean emergency,
            float staminaFloorRatio, Predicate<LivingEntity> stillEligible) {
        int punchCount() {
            return combat ? COMBAT_PUNCHES : CALM_PUNCHES;
        }

        float initialBudget() {
            return combat ? emergency ? 220.0F : 180.0F : CALM_BASE_COST + CALM_PUNCH_COST;
        }

        float punchCost(int punch) {
            if (combat) {
                return initialBudget() / COMBAT_PUNCHES;
            }
            return punch == 1 ? CALM_BASE_COST + CALM_PUNCH_COST : CALM_PUNCH_COST;
        }

        float healAmount(int punch) {
            if (!combat) {
                return 2.0F;
            }
            return emergency && punch == COMBAT_PUNCHES ? 4.5F : 1.5F;
        }
    }

    private static final class Barrage extends EntityActionInstance {
        @Nullable private final Cast cast;
        @Nullable private Vec3 lastImpactPosition;
        private double nextImpactTick;

        Barrage(CrazyDiamondSupportBarrage type, @Nullable Cast cast) {
            super(type);
            this.cast = cast;
        }

        boolean canContinue() {
            return cast != null && cast.mob().isAlive() && getPerformer() instanceof StandEntity stand && stand.isAlive()
                    && !stand.isBeingRetracted() && cast.power().getSummonedStandEntity() == stand
                    && StandSlots.power(cast.mob(), StandSlots.slotOf(cast.power())) == cast.power()
                    && canHeal(cast.mob(), cast.target(), CONTINUE_RANGE_SQUARED)
                    && MobStandAI.use(cast.mob()) != MobStandAI.Use.DENY
                    && cast.stillEligible().test(cast.target())
                    && (cast.combat() || cast.target().getHealth() < cast.target().getMaxHealth());
        }

        @Override
        public void _tickAction() {
            // The Stand's own stun and summon lock pause its slot before this step. Pause the entire step for the
            // user's hold too, since the core advances the phase even if actionTick returns without a punch.
            if (cast != null && MobStandAI.think(cast.mob()) != MobStandAI.Think.PRESS) {
                if (!canContinue()) {
                    stopBarrage();
                }
                return;
            }
            super._tickAction();
        }

        @Override
        public void updateStandOffset(StandEntity stand) {
            LivingEntity user = stand.getUser();
            Entity target = standRotationTarget != null ? standRotationTarget.resolveEntityId(stand.level()).getEntity() : null;
            if (user == null || target == null || stand.isArmsOnlyMode()) {
                return;
            }
            Direction gravity = DirectionalGravityApi.getEffectiveDirection(user);
            Vec3 offset = DirectionalGravityTransforms.toLocal(gravity, target.position().subtract(user.position()));
            double distance = offset.horizontalDistance();
            if (distance > 0.0D) {
                double backAway = 1.0D + target.getBbWidth() * 0.5D;
                double scale = Math.max(0.0D, distance - backAway) / distance;
                offset = offset.multiply(scale, 1.0D, scale);
            }
            // Native offsets turn in the combat aim's frame while the mob's Stand-only AI has a target.
            Entity aiTarget = stand.getMobAITarget();
            float offsetYaw = aiTarget != null
                    ? MathUtil.yRotDegFromVec(aiTarget.getEyePosition().subtract(user.getEyePosition()))
                    : user.getYRot();
            _setStandOffset(stand, offset.yRot(offsetYaw * MathUtil.DEG_TO_RAD), StandOffsetFromUser.Rotations.HEAD,
                    false, false);
        }

        @Override
        public void actionTick() {
            if (cast == null || !(level() instanceof ServerLevel level) || !(getPerformer() instanceof StandEntity stand)) {
                return;
            }
            int tick = (int) getPhaseTick() + 1;
            LivingEntity target = cast.target();
            if (tick % TICKS_PER_PUNCH == 0) {
                int punch = tick / TICKS_PER_PUNCH;
                if (!payPunch(cast.power(), cast.punchCost(punch), cast.staminaFloorRatio())) {
                    stopBarrage();
                    return;
                }
                target.heal(cast.healAmount(punch));
                level.sendParticles(ModParticles.CD_RESTORATION.get(), target.getX(), target.getY(0.5D), target.getZ(),
                        6, target.getBbWidth() * 0.5D, target.getBbHeight() * 0.3D, target.getBbWidth() * 0.5D, 0.0D);
                lastImpactPosition = new Vec3(target.getX(), target.getY(0.5D), target.getZ());
            }
            tickImpactSound(level, stand, tick);
            if (!cast.combat() && target.getHealth() >= target.getMaxHealth()) {
                stopBarrage();
            }
        }

        private void tickImpactSound(ServerLevel level, StandEntity stand, int tick) {
            if (lastImpactPosition == null || stand.isSilent() || nextImpactTick > tick) {
                return;
            }
            // Match the core BarrageHitSoundHandler's gap and mix on the server's whole action ticks.
            RandomSource random = stand.getRandom();
            float meanGap = 250.0F / Math.max(40, StandStatFormulas.getBarrageHitsPerSecond(20 * stand.getStandEfficiency()));
            float gap = (float) random.nextGaussian() + meanGap;
            nextImpactTick = tick + (double) gap;
            StandUtil.playSoundToStandHearers(level, null, lastImpactPosition,
                    BuiltInRegistries.SOUND_EVENT.wrapAsHolder(ModSoundEvents.CRAZY_DIAMOND_PUNCH_BARRAGE.get()),
                    stand.getSoundSource(), 0.5F + random.nextFloat() * 0.25F, 0.85F + random.nextFloat() * 0.3F);
        }

        private void stopBarrage() {
            forceStop();
            syncPhaseChanges();
        }
    }
}
