package rotp.addons.oasis.melt;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisConfig;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.ability.OasisBarrageAbility;
import rotp.addons.oasis.ability.OasisPunchAbility;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandProofItems;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

/** Who is melted, by a blow or at the guard, and how far. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID)
public final class MeltSteps {
    private MeltSteps() {}

    /** How far somebody is melted now, 0 to {@link OasisSpec#MELT_STEPS}. On both sides. */
    public static int stepOf(LivingEntity body) {
        MobEffectInstance melting = body.getEffect(OasisAddon.MELTING);
        return melting == null ? 0 : melting.getAmplifier() + 1;
    }

    /**
     * Server: a blow of this Stand has hurt somebody, any blow of it.
     *
     * @param contact what the fist met, which may be a part of a body
     */
    public static void struck(OasisControllerEntity stand, Entity contact) {
        double chance = chanceOf(LivingComponentAction.getCurEntityAction(stand));
        if (chance > 0 && stand.getRandom().nextDouble() < chance && TargetContacts.owner(contact) instanceof LivingEntity struck) {
            melt(stand, struck);
        }
    }

    private static double chanceOf(@Nullable EntityActionInstance action) {
        if (action != null && action.ability instanceof OasisPunchAbility) {
            return OasisConfig.punchMeltChance();
        }
        // The fists of one tick arrive as one blow.
        return action instanceof StandEntityBarrage barrage && action.ability instanceof OasisBarrageAbility
                ? 1 - Math.pow(1 - OasisConfig.barrageMeltChance(), Math.max(1, barrage.hitsThisTick)) : 0;
    }

    /** One step further. What a Stand has touched or been touched by, its user feels. Does nothing to whoever cannot be melted. */
    private static void melt(OasisControllerEntity stand, LivingEntity struck) {
        LivingEntity wearer = stand.getUser();
        LivingEntity body = StandUtil.getStandUser(struck);
        if (!(body.level() instanceof ServerLevel level) || wearer == null || body == wearer || body instanceof StandEntity || !body.isAlive()
                || !stand.canAttack(body) || PowerEffectImmunity.isImmune(body, wearer, PowerEffectImmunity.Kind.STATE)) {
            return;
        }
        int before = stepOf(body);
        int step = Math.min(before + 1, OasisSpec.MELT_STEPS);
        PowerEffectImmunity.runAfterPass(body, PowerEffectImmunity.Kind.STATE, () -> {
            // The game keeps the longer and weaker of two hidden below the other and comes back to it: so they wear off one by one.
            // Without its swirls, which would lie over the mud that runs off whoever melts.
            for (int i = 1; i <= step; i++) {
                body.addEffect(new MobEffectInstance(OasisAddon.MELTING, (step - i + 1) * OasisSpec.MELT_STEP_TICKS, i - 1,
                        false, false, true), wearer);
            }
        });
        if (stepOf(body) < step) {
            return;
        }
        if (step > before && !body.hasInfiniteMaterials()) {
            wearArmor(body);
        }
        level.playSound(null, body.getX(), body.getY(), body.getZ(), OasisAddon.MELT.get(), body.getSoundSource(), 1, 1);
    }

    private static void wearArmor(LivingEntity body) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack worn = slot.isArmor() ? body.getItemBySlot(slot) : ItemStack.EMPTY;
            // One that hangs by its last thread already is left at that.
            int most = worn.getMaxDamage() - 1;
            if (worn.isDamageableItem() && worn.getDamageValue() < most && !StandProofItems.isProtected(worn)) {
                worn.setDamageValue(Math.min(worn.getDamageValue() + Mth.ceil(worn.getMaxDamage() * OasisSpec.MELT_ARMOR_WEAR_SHARE), most));
            }
        }
    }

    // ---- the guard

    // The last to hear of it: this hit lands, on the wearer or, passed on by the core's guard, on the suit itself.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity hit = event.getEntity();
        DamageSource source = event.getSource();
        if (hit.level().isClientSide() || !(source.getDirectEntity() instanceof LivingEntity striker) || !isByHand(source)) {
            return;
        }
        OasisControllerEntity stand = hit instanceof OasisControllerEntity suit ? suit : OasisAddon.controller(hit);
        if (stand != null && stand.isWorn() && stand.isStandBlocking() && stand.canBlockDamage(source)
                && stand.canBlockFromAngle(source.getSourcePosition()) && !hasJustMelted(StandUtil.getStandUser(striker))) {
            melt(stand, striker);
        }
    }

    // A creeper, a bearer of thorns and a Stand that passes its hurt on to its user are the direct ones too, without a blow.
    private static boolean isByHand(DamageSource source) {
        return !(source instanceof StandLinkDamageSource) && !source.is(DamageTypeTags.IS_EXPLOSION)
                && !source.is(DamageTypeTags.IS_PROJECTILE) && !source.is(DamageTypes.THORNS);
    }

    private static boolean hasJustMelted(LivingEntity body) {
        MobEffectInstance melting = body.getEffect(OasisAddon.MELTING);
        return melting != null && melting.getDuration() > OasisSpec.MELT_STEP_TICKS - OasisSpec.GUARD_MELTS_EVERY_TICKS;
    }

    // ----

    // The core itself ends it on players only. Its wearer is not noted, so this asks for the melted one alone.
    @SubscribeEvent
    public static void onNullification(StandNullificationEvent.Others event) {
        List<LivingEntity> melted = event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                body -> body.hasEffect(OasisAddon.MELTING) && event.isInRange(body));
        melted.forEach(body -> body.removeEffect(OasisAddon.MELTING));
    }
}
