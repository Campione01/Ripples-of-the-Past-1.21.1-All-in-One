package rotp.addons.diverdown;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.diverdown.ability.DeformDashAbility;
import rotp.addons.diverdown.entity.DiverDownStandEntity;
import rotp.addons.diverdown.entity.KineticTrapEntity;
import rotp.addons.diverdown.state.DiverDownAuthority;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Diver Down's rows of the Disabler table (R773), on the core's Stand nullification.
 * <ul>
 * <li>DD1: a Bone Shard Bomb of another user ends on the creature that carries it by its own authority path, with no
 * shards (they come only from the bombed creature being hurt). Shards in flight are the core's.</li>
 * <li>DD2: the Kinetic Traps of other owners in range are discarded.</li>
 * <li>DD3: Spring Legs of another user ends the same way as the bomb. The Deform Dash debuff is three vanilla effects
 * with no owner of their own, so it goes by its signature (Slowness, Weakness and Mining Fatigue, all at the dash's
 * amplifier and no longer than the dash gives); a single one of them stays.</li>
 * <li>DD4: a Diver Down of another user inside a creature in range comes out as Retract does.</li>
 * </ul>
 */
@EventBusSubscriber(modid = DiverDownAddon.MOD_ID)
public final class DiverDownNullification {
    private DiverDownNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (LivingEntity creature : level.getEntitiesOfClass(LivingEntity.class, event.getRegion())) {
            if (!event.sparesHelp()) {
                retractStandsInside(event, level, creature);
            }
            endBound(event, creature, DiverDownAddon.BONE_SHARD_BOMB_EFFECT,
                    DiverDownAuthority.EffectKind.BONE_SHARD_BOMB);
            endBound(event, creature, DiverDownAddon.SPRING_LEGS_EFFECT,
                    DiverDownAuthority.EffectKind.SPRING_LEGS);
            if (carriesDeformDashDebuff(creature)) {
                creature.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
                creature.removeEffect(MobEffects.WEAKNESS);
                creature.removeEffect(MobEffects.DIG_SLOWDOWN);
            }
        }
        for (KineticTrapEntity trap : level.getEntitiesOfClass(KineticTrapEntity.class, event.getRegion(),
                trap -> !trap.isRemoved() && !event.isCaster(trap.getOwnerUuid()))) {
            trap.discard();
        }
    }

    // a Stand lies where its target does, so the target decides the range (owner Q1)
    private static void retractStandsInside(StandNullificationEvent event, ServerLevel level, LivingEntity target) {
        for (DiverDownStandEntity stand : level.getEntitiesOfClass(DiverDownStandEntity.class,
                target.getBoundingBox().inflate(1.0D),
                stand -> !stand.isRemoved() && stand.getEmbeddedTarget() == target && !event.isCastersOwn(stand))) {
            stand.clearEmbeddedTarget();
        }
    }

    // the authority record keeps the owner; an effect whose owner is gone has none to keep and ends
    private static void endBound(StandNullificationEvent event, LivingEntity creature, Holder<MobEffect> effect,
            DiverDownAuthority.EffectKind kind) {
        if (!creature.hasEffect(effect)) {
            return;
        }
        LivingEntity owner = DiverDownAuthority.ownerOf(creature, kind);
        if (owner == null || !event.isCastersOwn(owner)) {
            DiverDownAuthority.clearEffectAuthority(creature, kind);
        }
    }

    private static boolean carriesDeformDashDebuff(LivingEntity creature) {
        return isDeformDashDebuff(creature.getEffect(MobEffects.MOVEMENT_SLOWDOWN))
                && isDeformDashDebuff(creature.getEffect(MobEffects.WEAKNESS))
                && isDeformDashDebuff(creature.getEffect(MobEffects.DIG_SLOWDOWN));
    }

    private static boolean isDeformDashDebuff(MobEffectInstance effect) {
        return effect != null
                && effect.getAmplifier() == DeformDashAbility.DEBUFF_AMPLIFIER
                && !effect.isInfiniteDuration()
                && effect.getDuration() <= DeformDashAbility.DEBUFF_TICKS;
    }
}
