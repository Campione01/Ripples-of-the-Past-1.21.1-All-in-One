package rotp.addons.d4c.ability;

import rotp.core.api.interplay.Elements;
import net.minecraft.world.damagesource.DamageTypes;
import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CConfig;
import rotp.addons.d4c.D4CCorpseEvents;
import rotp.addons.d4c.D4CPhase2BService;
import rotp.addons.d4c.D4CSaintCorpse;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * D4C's {@code corpse_extract} (R773 corpse design, section 2; Valentine took the parts out of bodies): held for
 * {@code extractHoldTicks} on a player within {@code extractRange} blocks in the look direction, it pulls one random
 * absorbed part out as a stack into the D4C user's inventory and deals {@code extractDamage} magic damage; cooldown
 * {@code extractCooldownTicks}. A target in Love Train is refused.
 */
public final class D4CCorpseExtractAbility extends StandEntityAbility {
    public D4CCorpseExtractAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, ExtractAction::new);
        usageGroup = AbilityUsageGroup.UTILITY;
        setDefaultPhaseLength(ActionPhase.BUTTON_CHARGE, 40);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
        cooldown(0, 600, 1.0F);
        standAutoSummonMode(AutoSummonMode.FULL);
        partsRequired(StandPart.ARMS);
    }

    @Override
    public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity powerUser,
            LivingEntity performer) {
        action.phasesLength.put(ActionPhase.BUTTON_CHARGE, (float) D4CConfig.extractHoldTicks());
        super.initActionFromConfig(action, level, powerUser, performer);
    }

    @Override
    public int getCooldown(Power<?> context, int ticksHeld) {
        int configured = D4CConfig.extractCooldownTicks();
        if (cooldownAdditionalTicks != configured) {
            cooldown(0, configured, 1.0F);
        }
        return super.getCooldown(context, ticksHeld);
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return false;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive()) {
            return check;
        }
        // the target is the server's to judge, as for D4C's other targeted skills
        return context.getUser() instanceof ServerPlayer user ? targetCheck(user) : ConditionCheck.POSITIVE;
    }

    @Override
    protected ConditionCheck checkHeldSpecificConditions(EntityActionInstance action, Power<?> context) {
        return context.getUser() instanceof ServerPlayer user ? targetCheck(user) : ConditionCheck.POSITIVE;
    }

    private static ConditionCheck targetCheck(ServerPlayer user) {
        ServerPlayer target = findTarget(user);
        if (target == null) {
            return ConditionCheck.createNegative(Component.translatable("message.rotp_d4c.corpse_extract.no_target"));
        }
        if (target.hasEffect(D4CAddon.LOVE_TRAIN)) {
            return ConditionCheck.createNegative(
                    Component.translatable("message.rotp_d4c.corpse_extract.love_train"));
        }
        return ConditionCheck.POSITIVE;
    }

    /** A player with absorbed parts within reach in the look direction. */
    @Nullable
    public static ServerPlayer findTarget(ServerPlayer user) {
        double range = D4CConfig.extractRange() * StandUserSize.stand(user).reachScale();
        LivingEntity looked = D4CPhase2BService.findLookTarget(user, range, true);
        return looked instanceof ServerPlayer target && target != user && target.isAlive()
                && !D4CSaintCorpse.absorbed(target).isEmpty()
                && user.getEyePosition().distanceTo(target.getBoundingBox().getCenter())
                        <= range + target.getBbWidth()
                ? target : null;
    }

    /** One random absorbed part from the target to the user; false if there is none or the target rides Love Train. */
    public static boolean extract(ServerPlayer user, ServerPlayer target) {
        if (target.hasEffect(D4CAddon.LOVE_TRAIN)) {
            return false;
        }
        List<ResourceLocation> absorbed = new ArrayList<>(D4CSaintCorpse.absorbed(target));
        if (absorbed.isEmpty()) {
            return false;
        }
        Item part = D4CSaintCorpse.part(absorbed.get(user.getRandom().nextInt(absorbed.size())));
        if (part == null) {
            return false;
        }
        ServerLevel level = user.serverLevel();
        ItemStack stack = D4CCorpseEvents.takeOut(level, target.getUUID(), target, part, user, user.blockPosition());
        if (stack.isEmpty()) {
            return false;
        }
        D4CCorpseEvents.give(user, stack);
        StandPower power = StandPower.get(user);
        try (var running = StandDamageContext.enter(
                power != null && power.getPowerType() == D4CAddon.D4C.get() ? power : null)) {
            Elements.hurtAs(target, DamageTypes.MAGIC, D4CConfig.extractDamage(), user,
                    power != null && power.getSummonedStandEntity() != null ? power.getSummonedStandEntity() : user);
        }
        level.playSound(null, target.getX(), target.getY(), target.getZ(), D4CAddon.D4C_MELT_HEART.get(),
                SoundSource.PLAYERS, 1.0F, 1.0F);
        level.sendParticles(D4CAddon.GOLD_LIGHT.get(), target.getX(), target.getY(1.0D), target.getZ(),
                30, 0.3D, 0.5D, 0.3D, 0.05D);
        target.displayClientMessage(Component.translatable("message.rotp_d4c.corpse_extract.lost",
                stack.getHoverName()), true);
        return true;
    }

    public static final class ExtractAction extends EntityActionInstance {
        private boolean performed;

        public ExtractAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (performed) {
                return;
            }
            performed = true;
            if (level().isClientSide()
                    || !(getPowerUser() instanceof ServerPlayer user)
                    || !(ability instanceof D4CCorpseExtractAbility extractAbility)) {
                return;
            }
            ServerPlayer target = findTarget(user);
            if (target == null || !extract(user, target)) {
                ConditionCheck.sendActionFailedMessage(extractAbility,
                        ConditionCheck.createNegative(Component.translatable(
                                "message.rotp_d4c.corpse_extract.no_target")), user);
                clearAction();
                return;
            }
            StandPower power = StandPower.get(user);
            if (power != null) {
                extractAbility.setCooldownOnUse(power);
            }
        }

        @Override
        public void onButtonStopHold() {
            if (getPhase() == ActionPhase.BUTTON_CHARGE) {
                clearAction();
            }
        }

        private void clearAction() {
            LivingEntity performer = getPerformer();
            if (performer != null) {
                LivingComponentAction.getComponent(performer).setAction(null, SyncType.TRACKING_AND_SELF);
            }
        }
    }
}
