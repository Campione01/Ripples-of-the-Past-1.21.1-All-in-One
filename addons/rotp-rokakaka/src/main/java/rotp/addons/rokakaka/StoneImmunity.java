package rotp.addons.rokakaka;

import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

final class StoneImmunity {
    private static final TagKey<PlayerPowerType<?>> POWERS =
            TagKey.create(JojoRegistries.PLAYER_POWER_TYPES_REG_KEY, RokakakaAddon.id("immune"));
    private static final TagKey<StandType> STANDS =
            TagKey.create(JojoRegistries.DEFAULT_STANDS_REG_KEY, RokakakaAddon.id("immune"));

    private StoneImmunity() {}

    static boolean applies(LivingEntity entity) {
        var power = PlayerPower.getOptional(entity).orElse(null);
        if (power != null && power.heldTypes().stream().anyMatch(type -> JojoRegistries.PLAYER_POWER_TYPES_REG
                .getHolder(type.getId()).map(holder -> holder.is(POWERS)).orElse(false))) return true;
        var stand = StandPower.getOptional(entity).filter(StandPower::hasPower).map(StandPower::getPowerType).orElse(null);
        return stand != null && JojoRegistries.DEFAULT_STANDS_REG.getHolder(stand.getId())
                .map(holder -> holder.is(STANDS)).orElse(false);
    }

    // Only this attachment is cleansed. Core stone form, paid exchanges and fusion history have separate lifetimes.
    static boolean cleanse(LivingEntity entity, RokakakaState state) {
        if (state.rockDiseaseStage == 0 && !StoneRepairs.damaged(state)) return false;
        if (!applies(entity)) return false;
        state.clearStone();
        state.disease(0);
        state.onlineTicks = 0;
        return true;
    }
}
