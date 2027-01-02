package rotp.addons.ger.ability;

import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandStaminaCostFactors;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;

import rotp.addons.ger.GerSpecials;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerFieldEntity;
import rotp.addons.ger.entity.GerStandEntity;
import rotp.addons.ger.state.GerHitAnswerService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class GerDisablerAbility extends StandEntityAbility {
    public static final double LEGACY_RADIUS = 128.0D;
    public static final int LEGACY_DURATION_TICKS = 180;
    public static final int LEGACY_COOLDOWN_TICKS = 360;
    public static final float LEGACY_STAMINA_COST = 100.0F;
    public static final float VISUAL_RADIUS = 20.0F;
    public static final int VISUAL_LIFETIME_TICKS = 12;

    public GerDisablerAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, DisablerAction::new);
        // It takes effect on the first tick; the Stand's gesture is the client's and keeps nobody waiting.
        setDefaultPhaseLength(ActionPhase.PERFORM, 2);
        partsRequired(StandPart.MAIN_BODY);
        cooldown(LEGACY_COOLDOWN_TICKS);
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(
            EntityActionInstance action) {
        return GerActionAnimations.resolve(
                getAbilityId(), super.getEntityAnim(action));
    }

    @Override
    public ConditionCheck checkSpecificConditions(
            Power<?> context) {
        ConditionCheck base = super.checkSpecificConditions(context);
        if (!base.isPositive()) {
            return base;
        }
        LivingEntity user = context != null ? context.getUser() : null;
        if (user == null
                || GoldExperienceRequiemAddon.activeStand(user)
                        == null
                || !(context instanceof StandPower power)) {
            return ConditionCheck.NEGATIVE;
        }
        return checkStamina(power);
    }

    // 1.16 Disabler.checkSpecificConditions, which Resolve does not lift, as StandAbilityStamina.check would. Weighed as it
    // is paid: the settings and aging can make it dearer.
    private ConditionCheck checkStamina(StandPower power) {
        float cost = power.getStaminaCostShare(
                StandStaminaCostFactors.apply(this, power, LEGACY_STAMINA_COST, false));
        return power.usesStamina() && !power.isStaminaInfinite() && power.getStamina() < cost
                ? ConditionCheck.createNegative("no_stamina")
                : ConditionCheck.POSITIVE;
    }

    public static final class DisablerAction
            extends EntityActionInstance {
        public DisablerAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (!(level() instanceof ServerLevel serverLevel)
                    || !(getPowerUser()
                            instanceof ServerPlayer owner)
                    || !(getPerformer()
                            instanceof GerStandEntity stand)
                    || GoldExperienceRequiemAddon.activeStand(owner)
                            != stand
                    || !(ability instanceof GerDisablerAbility config)) {
                return;
            }
            StandPower power = StandPower.get(owner);
            // The stamina can be gone since the press: then nothing is taken, and the press's cooldown goes too.
            ConditionCheck stamina = config.checkStamina(power);
            if (!stamina.isPositive()) {
                ConditionCheck.sendActionFailedMessage(config, stamina, owner);
                power.restoreAbilityCooldown(config.name(), 0);
                return;
            }
            StandAbilityStamina.consume(
                    ability,
                    power,
                    LEGACY_STAMINA_COST,
                    false);

            // R773: every other Stand power in the box returns to zero first
            // (the core's nullification and the add-ons' answers), then the
            // 9 seconds hold the same box.
            Vec3 centre = owner.position();
            double radius = GerSpecials.DISABLER_RADIUS.get(power);
            int ticks = GerSpecials.DISABLER_SECONDS.ticks(power);
            StandNullificationEvent.post(
                    owner,
                    centre,
                    radius,
                    GoldExperienceRequiemAddon.id("disabler"));

            // The owner, 2026-11-08: never the user's own power; the
            // lifeforms he created stay affected. R775: nor that of a Stand
            // user who has the whole Saint's Corpse.
            serverLevel.getEntitiesOfClass(
                            LivingEntity.class,
                            new AABB(centre, centre).inflate(
                                    radius),
                            target -> target != owner
                                    && target != stand
                                    && target.isAlive()
                                    && !SaintCorpseHolders.isStandUserWithAll(target))
                    .forEach(target ->
                            GoldExperienceRequiemAddon
                                    .livingState(target)
                                    .applyDisabler(
                                            owner.getUUID(),
                                            ticks));
            GerHitAnswerService.startUntouchable(owner, ticks);

            StandUtil.playStandEntitySound(
                    stand,
                    GoldExperienceRequiemAddon.GER_DISABLER_SOUND,
                    1.0F,
                    1.0F);
            serverLevel.addFreshEntity(new GerFieldEntity(
                    owner,
                    GerFieldEntity.DISABLER,
                    VISUAL_RADIUS,
                    VISUAL_LIFETIME_TICKS));
        }
    }
}
