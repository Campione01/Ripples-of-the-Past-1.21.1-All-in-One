package rotp.addons.twoh.overwrite.conversion.abilities;

import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.neoforge.event.EventHooks;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.powersystem.PowerClass;

final class MorphInfection {
    private MorphInfection() {}

    static void tryInfect(ServerPlayer actor, LivingEntity victim, MorphAbilitySpec ability) {
        var level = actor.serverLevel();
        var difficulty = level.getDifficulty();
        if (!(victim instanceof Villager villager) || victim.level() != level
                || difficulty != Difficulty.NORMAL && difficulty != Difficulty.HARD
                || !EventHooks.canLivingConvert(villager, EntityType.ZOMBIE_VILLAGER, timer -> {})
                || difficulty == Difficulty.NORMAL && actor.getRandom().nextBoolean()
                || PowerEffectImmunity.isImmune(villager, actor, PowerClass.PLAYER_POWER,
                        ability.type().scopeId(), PowerEffectImmunity.Kind.TRANSFORM)) {
            return;
        }

        PowerEffectImmunity.runAfterPass(villager, PowerEffectImmunity.Kind.TRANSFORM, () -> {
            var converted = villager.convertTo(EntityType.ZOMBIE_VILLAGER, false);
            if (converted != null) {
                converted.finalizeSpawn(level, level.getCurrentDifficultyAt(converted.blockPosition()),
                        MobSpawnType.CONVERSION, new Zombie.ZombieGroupData(false, true));
                converted.setVillagerData(villager.getVillagerData());
                converted.setGossips(villager.getGossips().store(NbtOps.INSTANCE));
                converted.setTradeOffers(villager.getOffers().copy());
                converted.setVillagerXp(villager.getVillagerXp());
                EventHooks.onLivingConvert(villager, converted);
                if (!actor.isSilent()) {
                    level.levelEvent(null, 1026, actor.blockPosition(), 0);
                }
            }
        });
    }
}
