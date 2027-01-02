package rotp.addons.whitesnake.ability;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Outcome;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;
import rotp.core.subsystems.target.AimingEntity;

import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * The show of {@link WhitesnakeDiscShows} (R773): Whitesnake's Stand disc removal as another add-on plays it, on the
 * server only. It runs under Whitesnake's own disc ability, so the clients build Whitesnake's own action for it and pose
 * the Stand as they do for that action; their copy holds its windup until the server's perform phase reaches them. Unlike
 * the ability's own action it has a fixed target, fires at the end of its windup, sets no cooldown, takes no stamina and
 * moves no disc: at the perform tick it answers its caller, who moves the data.
 */
@EventBusSubscriber(modid = WhitesnakeAddon.MOD_ID)
public final class WhitesnakeDiscShowAction extends EntityActionInstance {
    private static final Logger LOGGER = LogUtils.getLogger();
    // the shows that have not answered yet, by their Stand; server thread only
    private static final Map<StandEntity, WhitesnakeDiscShowAction> RUNNING = new IdentityHashMap<>();

    private final StandEntity stand;
    private final LivingEntity target;
    private final ActionTarget aim;
    private final Consumer<Outcome> atPerform;
    private boolean answered;

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        RUNNING.keySet().removeIf(stand -> stand.getServer() == event.getServer());
    }

    private WhitesnakeDiscShowAction(EntityActionType ability, StandEntity stand, LivingEntity target,
            Consumer<Outcome> atPerform) {
        super(ability);
        this.stand = stand;
        this.target = target;
        this.aim = new ActionTarget(target);
        this.atPerform = atPerform;
    }

    public static boolean start(StandEntity stand, LivingEntity target, int windupTicks, Consumer<Outcome> atPerform) {
        if (!canStart(stand)) {
            return false;
        }
        LivingEntity user = stand.getUser();
        if (target.level() != stand.level() || !target.isAlive() || target.isRemoved() || !inRange(user, target)) {
            return false;
        }
        WhitesnakeRemoveStandDiscAbility ability = discAbility(user);
        WhitesnakeDiscShowAction show = new WhitesnakeDiscShowAction(ability, stand, target, atPerform);
        show.phasesLength.put(ActionPhase.WINDUP, (float) windupTicks);
        ability.initActionFromConfig(show, stand.level(), user, stand);
        show.standRotationTarget = show.aim.copy();
        show.aimAs = AimingEntity.STAND;
        show.setStartingPhase();
        RUNNING.put(stand, show);
        LivingComponentAction.getComponent(stand, PowerClass.STAND).setAction(show, user, SyncType.TRACKING_AND_SELF);
        if (show.isOver() || LivingComponentAction.getCurEntityAction(stand, PowerClass.STAND) != show) {
            // never set: no answer, as for any other refusal
            show.answered = true;
            RUNNING.remove(stand, show);
            return false;
        }
        return true;
    }

    public static boolean canStart(@Nullable StandEntity stand) {
        if (stand == null || stand.level().isClientSide() || !stand.isAlive() || RUNNING.containsKey(stand)) {
            return false;
        }
        LivingEntity user = stand.getUser();
        StandPower power = user != null ? StandPower.get(user) : null;
        return user != null && user.isAlive() && power != null && power.getSummonedStandEntity() == stand
                && discAbility(user) != null;
    }

    public static boolean isRunning(@Nullable StandEntity stand) {
        return stand != null && RUNNING.containsKey(stand);
    }

    public static void cancelOn(@Nullable StandEntity stand) {
        WhitesnakeDiscShowAction show = stand != null ? RUNNING.get(stand) : null;
        if (show != null) {
            show.stop();
        }
    }

    // WhitesnakeRemoveStandDiscAbility's isValidTarget and isInStandRange, for a fixed target
    public static boolean inRange(@Nullable LivingEntity user, @Nullable LivingEntity target) {
        if (user == null || target == null) {
            return false;
        }
        if (target == user) {
            return true;
        }
        if (target.level() != user.level()) {
            return false;
        }
        double range = WhitesnakeRemoveStandDiscAbility.TARGET_RANGE * StandUserSize.stand(user).rangeScale();
        return target.getBoundingBox().distanceToSqr(ActionTargetRange.standLooker(user).getEyePosition()) <= range * range
                && ActionTargetRange.isEntityWithinRange(ActionTargetRange.standPerformer(user), target,
                        ActionTargetRange.DEFAULT_ENTITY_RANGE_SQ * Mth.square(StandUserSize.stand(user).reachScale()));
    }

    /**
     * Whitesnake's cancelHeldOnGettingAttacked, as the core applies it to a held action (EntityActionAbility
     * onUserGettingAttacked): a hit with a direct entity that got through to the user.
     */
    public static void onUserDamaged(LivingDamageEvent.Post event) {
        if (RUNNING.isEmpty()) {
            return;
        }
        LivingEntity hurt = event.getEntity();
        DamageSource source = event.getSource();
        if (hurt.level().isClientSide() || source.getDirectEntity() == null || damageBeforeArmor(event) <= 0
                || DamageSourceModified.isCountered(source, hurt)) {
            return;
        }
        for (WhitesnakeDiscShowAction show : List.copyOf(RUNNING.values())) {
            if (show.getPowerUser() == hurt) {
                show.stop();
            }
        }
    }

    public static void onEntityLeave(Entity entity) {
        if (RUNNING.isEmpty() || !(entity instanceof StandEntity left)) {
            return;
        }
        WhitesnakeDiscShowAction show = RUNNING.get(left);
        if (show != null) {
            show.answer(Outcome.CANCELLED);
        }
    }

    @Nullable
    private static WhitesnakeRemoveStandDiscAbility discAbility(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.hasPower()
                && power.getAbility(WhitesnakeDiscShows.ABILITY) instanceof WhitesnakeRemoveStandDiscAbility ability
                ? ability : null;
    }

    private static float damageBeforeArmor(LivingDamageEvent.Post event) {
        return event.getNewDamage()
                + event.getReduction(DamageContainer.Reduction.ARMOR)
                + event.getReduction(DamageContainer.Reduction.ENCHANTMENTS)
                + event.getReduction(DamageContainer.Reduction.MOB_EFFECTS)
                + event.getReduction(DamageContainer.Reduction.ABSORPTION);
    }

    @Override
    public void onActionSet(@Nullable EntityActionInstance previousAction) {
        LivingEntity user = getPowerUser();
        if (level().isClientSide() || user == null) {
            return;
        }
        if (target == user) {
            // standBeforeTarget would put the Stand inside its user
            if (!stand.isManuallyControlled()) {
                stand.setPos(user.position().add(Vec3.directionFromRotation(0.0F, user.getYRot())));
            }
        }
        else {
            WhitesnakeRemoveMemoryDiscAbility.standBeforeTarget(stand, user, aim);
        }
        turnToTarget();
        Ability.sayShoutOf(ability, user, WhitesnakeAddon.PUCCI_REMOVE_DISK);
    }

    @Override
    public void actionTick() {
        if (level().isClientSide() || answered) {
            return;
        }
        ActionPhase phase = getPhase();
        if (phase == ActionPhase.BUTTON_CHARGE || phase == ActionPhase.WINDUP) {
            if (!isStillOn()) {
                stop();
                return;
            }
            keepStandAimedAtTarget(aim);
            turnToTarget();
        }
    }

    // The core turns a Stand its action moves by itself only to the task's target, which this action does not hold: the
    // next punch would take it over, and it may be a friend.
    private void turnToTarget() {
        if (!stand.isManuallyControlled()) {
            stand.lookAtTarget(aim, true);
        }
    }

    @Override
    public void actionPerformStart() {
        if (level().isClientSide() || answered) {
            return;
        }
        syncPhaseChanges();
        // as Whitesnake's own perform: its sound at every perform
        StandUtil.playStandEntitySound(stand, WhitesnakeAddon.WHITESNAKE_REMOVE_DISC.get(), 1.0F, 1.0F);
        answer(isStillOn() ? Outcome.PERFORMED : Outcome.CANCELLED);
    }

    @Override
    public void onActionCleared(@Nullable EntityActionInstance newAction) {
        answer(Outcome.CANCELLED);
    }

    private boolean isStillOn() {
        LivingEntity user = getPowerUser();
        return user != null && user.isAlive() && stand.isAlive() && target.isAlive() && !target.isRemoved()
                && inRange(user, target);
    }

    private void stop() {
        answer(Outcome.CANCELLED);
        if (!isOver()) {
            forceStop();
            syncPhaseChanges();
        }
    }

    private void answer(Outcome outcome) {
        if (answered) {
            return;
        }
        answered = true;
        RUNNING.remove(stand, this);
        try {
            atPerform.accept(outcome);
        }
        catch (RuntimeException exception) {
            LOGGER.error("A Whitesnake disc show's caller failed on {}", outcome, exception);
        }
    }
}
