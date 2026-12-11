package rotp.addons.sexpistols.compat.mwp;

import java.util.Comparator;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import rotp.addons.sexpistols.content.sexpistols.SexPistolsKicks;
import rotp.addons.stand_bearing_creatures.api.MobStandTactic;
import rotp.addons.stand_bearing_creatures.api.MobStandTacticContext;

final class SexPistolsMobTactic implements MobStandTactic {
    private static final double RANGE = 16.0D;
    private static final Comparator<AbstractArrow> NEWEST = Comparator
            .comparingInt((AbstractArrow arrow) -> arrow.tickCount)
            .thenComparing(Comparator.comparingInt(AbstractArrow::getId).reversed());

    @Override
    public boolean think(MobStandTacticContext context) {
        var mob = context.mob();
        var target = context.target();
        if (!context.inCombat() || target == null || !target.isAlive()
                || !(mob.level() instanceof ServerLevel level) || !canShoot(mob)) {
            return false;
        }
        return level.getEntitiesOfClass(AbstractArrow.class, mob.getBoundingBox().inflate(RANGE),
                arrow -> arrow.getOwner() == mob && arrow.distanceToSqr(mob) <= RANGE * RANGE
                        && SexPistolsKicks.isFlyingArrow(arrow))
                .stream().min(NEWEST).map(arrow -> SexPistolsKicks.redirect(mob, arrow, target)).orElse(false);
    }

    private static boolean canShoot(Mob mob) {
        return mob instanceof AbstractSkeleton || mob instanceof Pillager
                || isBowOrCrossbow(mob.getMainHandItem()) || isBowOrCrossbow(mob.getOffhandItem());
    }

    private static boolean isBowOrCrossbow(ItemStack stack) {
        return stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem;
    }
}
