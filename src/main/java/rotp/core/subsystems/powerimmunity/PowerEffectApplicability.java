package rotp.core.subsystems.powerimmunity;

import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class PowerEffectApplicability {
    public static final TagKey<MobEffect> POWER_INFLICTED = TagKey.create(Registries.MOB_EFFECT, JojoMod.resLoc("power_inflicted"));

    private PowerEffectApplicability() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onApplicable(MobEffectEvent.Applicable event) {
        LivingEntity target = event.getEntity();
        if (!PowerEffectImmunity.isProtected(target) || PowerEffectImmunity.isAfterPass(target, Kind.STATE)
                || event.getResult() == MobEffectEvent.Applicable.Result.DO_NOT_APPLY) {
            return;
        }
        Entity direct = event.getEffectSource();
        LivingEntity source = StandNullificationEvent.standUserOf(direct);
        var scope = PowerAbilityScope.current();
        var effect = event.getEffectInstance();
        Query query;
        if (scope != null && source != null && source == scope.user()) {
            query = new Query(target, scope.user(), scope.powerClass(), scope.sourceId(), Kind.STATE,
                    PowerAbilityGuards.intentOf(effect), false, direct != null ? direct : scope.direct());
        } else if (direct != null && isPowerEntity(direct)) {
            var powerClass = direct instanceof StandEntity ? PowerClass.STAND
                    : direct instanceof DamagingEntity projectile ? projectile.immunityPowerClass() : null;
            query = new Query(target, source, powerClass, PowerAbilitySources.entityId(direct), Kind.STATE,
                    PowerAbilityGuards.intentOf(effect), false, direct);
        } else if (effect.getEffect().is(POWER_INFLICTED) || effect.getEffect().unwrapKey()
                .map(key -> foreignPowerType(target, key.location().getNamespace())).orElse(false)) {
            query = new Query(target, null, null, null, Kind.STATE, PowerAbilityGuards.intentOf(effect), false, null);
        } else {
            return;
        }
        if (PowerEffectImmunity.resolve(query) != Verdict.PASS) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    private static boolean isPowerEntity(Entity direct) {
        return direct instanceof StandEntity || direct instanceof DamagingEntity
                || !(direct instanceof LivingEntity) && isPowerNamespace(PowerAbilitySources.entityId(direct).getNamespace());
    }

    private static boolean foreignPowerType(LivingEntity target, String namespace) {
        // The core namespace also holds vanilla-style lifecycle effects; the audited tag covers its ability effects.
        if (namespace.equals(JojoMod.MOD_ID) || !isPowerNamespace(namespace)) {
            return false;
        }
        LivingEntity user = StandNullificationEvent.standUserOf(target);
        var stand = user == null ? null : StandPower.get(user);
        var power = user == null ? null : PlayerPower.get(user);
        return (stand == null || !namespaceOf(stand.getPowerType(), namespace))
                && (power == null || power.heldTypes().stream().noneMatch(type -> namespaceOf(type, namespace)));
    }

    private static boolean namespaceOf(@Nullable rotp.core.powersystem.PowerType type, String namespace) {
        return type != null && type.getId().getNamespace().equals(namespace);
    }

    private static boolean isPowerNamespace(String namespace) {
        return JojoRegistries.DEFAULT_STANDS_REG.keySet().stream().anyMatch(id -> id.getNamespace().equals(namespace))
                || JojoRegistries.PLAYER_POWER_TYPES_REG.keySet().stream().anyMatch(id -> id.getNamespace().equals(namespace));
    }
}
