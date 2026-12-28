package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import rotp.core.api.entity.TargetContacts;

/** The native area loops only accept LivingEntity, so they cannot pass damage to a limb. */
public final class MorphPartImpacts {
    private static final String CONTACTS = "rotp_twoh:morph_part_contacts";

    private MorphPartImpacts() {}

    static void mark(Entity attack) {
        attack.getPersistentData().putBoolean(CONTACTS, true);
    }

    public static List<LivingEntity> lineFangs(EvokerFangs fangs, List<LivingEntity> targets) {
        if (!fangs.getPersistentData().getBoolean(CONTACTS) || !(fangs.level() instanceof ServerLevel level)) {
            return targets;
        }
        var caster = fangs.getOwner();
        AABB area = fangs.getBoundingBox().inflate(0.2, 0, 0.2);
        for (var hit : TargetContacts.partContacts(level, area, fangs.position(), MorphPartImpacts::multipart)) {
            LivingEntity owner = (LivingEntity) hit.owner();
            if (owner == caster || owner.isInvulnerable() || caster != null && caster.isAlliedTo(owner)) continue;
            var source = fangs.damageSources().indirectMagic(fangs, caster);
            if (hit.contact().hurt(source, 6.0F) && caster != null) {
                EnchantmentHelper.doPostAttackEffects(level, owner, source);
            }
        }
        return ordinary(targets);
    }

    public static List<LivingEntity> splash(ThrownPotion potion, List<LivingEntity> targets,
            Iterable<MobEffectInstance> effects, @Nullable Entity struck) {
        if (!potion.getPersistentData().getBoolean(CONTACTS)) return targets;
        Entity caster = potion.getOwner();
        AABB area = potion.getBoundingBox().inflate(4, 2, 4);
        for (var hit : TargetContacts.partContacts(potion.level(), area, potion.position(), MorphPartImpacts::multipart)) {
            LivingEntity owner = (LivingEntity) hit.owner();
            if (!owner.isAffectedByPotions()) continue;
            boolean direct = struck != null && TargetContacts.owner(struck) == owner;
            double strength = direct ? 1.0 : 1.0 - Math.sqrt(hit.distanceSq()) / 4.0;
            if (strength <= 0) continue;
            for (MobEffectInstance effect : effects) {
                var type = effect.getEffect();
                if (effect.is(MobEffects.HARM) && !owner.isInvertedHealAndHarm()) {
                    // The witch's instant damage uses the same rounding and indirect source as vanilla.
                    int damage = (int) (strength * (6 << effect.getAmplifier()) + 0.5);
                    Entity contact = direct ? struck : hit.contact();
                    contact.hurt(potion.damageSources().indirectMagic(potion, caster), damage);
                } else if (type.value().isInstantenous()) {
                    type.value().applyInstantenousEffect(potion, caster, owner, effect.getAmplifier(), strength);
                } else {
                    var applied = new MobEffectInstance(type, effect.mapDuration(t -> (int) (strength * t + 0.5)),
                            effect.getAmplifier(), effect.isAmbient(), effect.isVisible());
                    if (!applied.endsWithin(20)) owner.addEffect(applied, caster == null ? potion : caster);
                }
            }
        }
        return ordinary(targets);
    }

    private static boolean multipart(Entity contact, Entity owner) {
        return owner instanceof LivingEntity && owner.isMultipartEntity() && owner.isAlive() && contact.isPickable();
    }

    private static List<LivingEntity> ordinary(List<LivingEntity> targets) {
        if (targets.stream().noneMatch(Entity::isMultipartEntity)) return targets;
        var result = new ArrayList<>(targets);
        result.removeIf(Entity::isMultipartEntity);
        return result;
    }
}
