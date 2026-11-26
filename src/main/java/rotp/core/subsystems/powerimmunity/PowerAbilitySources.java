package rotp.core.subsystems.powerimmunity;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerAbilityScope.Scope;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class PowerAbilitySources {
    private PowerAbilitySources() {}

    @Nullable
    public static Scope open(@Nullable LivingEntity user, Ability ability, @Nullable Entity direct) {
        return PowerAbilityScope.open(user, ability.abilityId.powerClass(), id(ability.abilityId), direct);
    }

    @Nullable
    public static Scope open(@Nullable EntityActionInstance action) {
        if (action == null) {
            return null;
        }
        LivingEntity performer = action.getPerformer();
        if (action.ability instanceof Ability ability) {
            return open(action.getPowerUser(), ability, performer);
        }
        return performer instanceof StandEntity stand
                ? PowerAbilityScope.open(stand.getUser(), PowerClass.STAND, stand.getStandType(), stand) : null;
    }

    @Nullable
    public static ResourceLocation id(AbilityId id) {
        ResourceLocation type = id.powerTypeId();
        if (type == null) {
            return ResourceLocation.tryParse(id.nameInMoveset());
        }
        var full = ResourceLocation.tryBuild(type.getNamespace(), type.getPath() + "/" + id.nameInMoveset());
        return full != null ? full : type;
    }

    public static ResourceLocation entityId(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
    }
}
