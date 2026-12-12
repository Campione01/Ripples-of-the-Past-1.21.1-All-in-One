package rotp.addons.stand_bearing_creatures.mechanics.virus;

import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.api.stand.StandVirusMobGiver;
import rotp.core.api.stand.StandVirusMobGiverContext;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

public final class GenericMobStandGiver
        implements StandVirusMobGiver {
    @Override
    public boolean matches(
            net.minecraft.world.entity.LivingEntity target) {
        return target instanceof Mob
                && MobPowerUtil.isEligibleMob(target);
    }

    @Override
    public float survivalChance(
            StandVirusMobGiverContext context) {
        LivingEntity target = context.target();
        int bonus = BossLikeEntities.is(target) ? 20
                : MobPowerUtil.isElite(target) ? 10
                : MobPowerUtil.isRare(target) ? 5 : 0;
        float base = Math.max(0.0F, MobPowerConfig.arrowAwakeningChance() - 15.0F * context.amplifier());
        return Math.min(100.0F, base + bonus) / 100.0F;
    }

    private static boolean ownerShootingMaid(StandVirusMobGiverContext context) {
        return context.arrowShooter() instanceof ServerPlayer player
                && context.target() instanceof OwnableEntity pet
                && player.getUUID().equals(pet.getOwnerUUID())
                && "touhou_little_maid:maid".equals(EntityType.getKey(context.target().getType()).toString());
    }

    @Override
    public boolean giveStand(
            StandVirusMobGiverContext context) {
        if (!(context.target() instanceof Mob mob)
                || !MobPowerUtil.isEligibleMob(mob)) {
            return false;
        }
        MobPowerUtil.attachPowers(mob);
        if (MobPowerUtil.hasStand(mob)
                || MobPowerUtil.keptFromBoyIIMan(mob)) {
            return false;
        }
        if (MobPowerUtil.convertBabyVillager(mob) != null) {
            return true;
        }
        var stand = MobPowerUtil.randomStand(mob, MobStandSource.ARROW);
        boolean granted = MobPowerUtil.grantStand(mob, stand, false);
        if (!granted && ownerShootingMaid(context) && context.arrowShooter() instanceof ServerPlayer owner) {
            owner.displayClientMessage(Component.translatable(stand == null
                    ? "rotp_mwp.maid_arrow.no_stand" : "rotp_mwp.maid_arrow.refused"), true);
        }
        return granted;
    }

    @Override
    public float stopHealth(
            StandVirusMobGiverContext context) {
        return 2.5F;
    }

    @Override
    public float extraDamage(
            StandVirusMobGiverContext context) {
        return (0.15F + context.amplifier() * 0.2F)
                * Math.min(
                        2.0F,
                        context.target().getHealth() - 0.001F);
    }
}
