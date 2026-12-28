package rotp.addons.tomboftheboom;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.util.functions.DamageUtil;

/** Each caster owns the slow and the extraction interval on each coated target. */
final class IronSandCoating {
    private static final List<Holder<Attribute>> ATTRIBUTES = List.of(Attributes.MOVEMENT_SPEED,
            Attributes.JUMP_STRENGTH, Attributes.ATTACK_SPEED, Attributes.BLOCK_BREAK_SPEED);
    private static final ResourceKey<DamageType> EXTRACTION =
            ResourceKey.create(Registries.DAMAGE_TYPE, TombOfTheBoomAddon.id("artery_extraction"));

    private final ResourceLocation id;
    private double previous;
    private int ticks;

    IronSandCoating(UUID owner) { id = TombOfTheBoomAddon.id("coating/" + owner); }

    void tick(ServerLevel level, LivingEntity user, LivingEntity target) {
        Iron.Terrain nearby = Iron.terrain(level, target);
        Iron.Terrain source = nearby.rich() ? nearby : Iron.terrain(level, user);
        double factor = StandStatFormulas.rangeStrengthFactor(TombCombat.range(user, IronConfig.effectiveRange.get()),
                TombCombat.range(user, TombConfig.coatingRange()), user.distanceTo(target));
        double strength = IronConfig.slowBase.get() + nearby.density() * factor;
        if (source.rich()) strength *= 1 + IronConfig.coatingBonus.get();
        double slow = Math.min(IronConfig.slowCap.get(), strength);
        if (slow != previous) {
            var modifier = new AttributeModifier(id, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            for (var attribute : ATTRIBUTES) {
                var instance = target.getAttribute(attribute);
                if (instance != null) instance.addOrUpdateTransientModifier(modifier);
            }
            previous = slow;
        }
        if (level.getGameTime() % 4 == 0) {
            level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), target.getX(), target.getY() + 0.25,
                    target.getZ(), 6, 0.25, 0.2, 0.25, 0.01);
        }
        if (level.getGameTime() % 20 == 0 && source.rich()) source.lift(level, user);
        if (++ticks >= IronConfig.arteryTicks.get()) {
            ticks = 0;
            extract(level, user, target);
        }
    }

    private static void extract(ServerLevel level, LivingEntity user, LivingEntity target) {
        if (target == user || target instanceof StandEntity || !JojoDefinitions.canBleed(target)
                || !DamageUtil.isNotFriendlyFire(user, target)) return;
        int tier = Blood.tier(user, target);
        if (tier == 0 && !target.hasEffect(ModStatusEffects.BLEEDING)) return;
        StandPower power = StandPower.get(user);
        StandEntity stand = power.getSummonedStandEntity();
        if (stand != null && !stand.canAttackEntity(target)) return;
        float damage = switch (tier) {
            case 3 -> IronConfig.arterySaturated.get().floatValue();
            case 2 -> IronConfig.arteryHeavy.get().floatValue();
            default -> IronConfig.arteryLight.get().floatValue();
        };
        var source = DamageUtil.make(level, EXTRACTION, stand == null ? user : stand, user);
        if (damage <= 0 || !DamageUtil.hurtThroughInvulTicks(target, source, damage)) return;
        power.setStamina(power.getStamina() + IronConfig.arteryGain.get().floatValue());
        Blood.particles(target, user);
        Iron.stream(level, target.getBoundingBox().getCenter(), user.getBoundingBox().getCenter());
        level.playSound(null, target.blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.55F, 0.8F);
    }

    void remove(LivingEntity target) {
        for (var attribute : ATTRIBUTES) {
            var instance = target.getAttribute(attribute);
            if (instance != null) instance.removeModifier(id);
        }
    }
}
