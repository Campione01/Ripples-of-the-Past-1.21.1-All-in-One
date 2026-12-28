package rotp.addons.twoh.overwrite.area;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Player;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteCost.LivingKind;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.history.AreaCounts;
import rotp.core.api.history.AreaShape;

/** The price of a place: that of its range, more for every boss in it, and less in the writer's own Heaven. */
final class AreaPrices {
    /** For a boss as heavy in souls as an ordinary being; it is multiplied by what a write on that boss counts. */
    private static final double SOULS_PER_BOSS_WORTH = 5;

    private AreaPrices() {}

    /** @return what the souls of the range are multiplied by */
    static double momentFactor(ServerPlayer writer, int radiusBlocks, double bossWorth) {
        double range = rangeSouls(radiusBlocks);
        return RealmPricing.processFactor(writer) * (range > 0 ? 1 + SOULS_PER_BOSS_WORTH * bossWorth / range : 1);
    }

    /** @return what the souls of a noted place of the smallest range are multiplied by; a boss counts twice there as well */
    static double notedFactor(ServerPlayer writer, int radiusBlocks, double bossWorth) {
        double smallest = rangeSouls(AreaOverwrites.RANGES_BLOCKS.getFirst());
        double range = smallest > 0 ? rangeSouls(radiusBlocks) / smallest : 1;
        var definition = OverwriteDefinitions.current().operation(AreaOverwrites.RETURN);
        double souls = definition == null ? 0 : definition.optionBaseCost("");
        return RealmPricing.processFactor(writer) * (range + (souls > 0 ? 2 * SOULS_PER_BOSS_WORTH * bossWorth / souls : 0));
    }

    /** A place noted with a range that is no longer offered costs as much as the smallest one offered now that holds it. */
    private static double rangeSouls(int radiusBlocks) {
        var definition = OverwriteDefinitions.current().operation(AreaOverwrites.REWIND);
        int offeredBlocks = AreaOverwrites.RANGES_BLOCKS.stream().filter(range -> range >= radiusBlocks).findFirst()
                .orElseGet(AreaOverwrites.RANGES_BLOCKS::getLast);
        return definition == null ? 0 : definition.optionBaseCost(AreaOverwrites.option(offeredBlocks));
    }

    /** What the bosses of the place count, those that would come back included. */
    static double bossWorth(ServerLevel level, AreaShape shape, AreaCounts counts) {
        var formula = new OverwriteCost(OverwriteDefinitions.current().tuning());
        double worth = 0;
        for (var boss : level.getEntitiesOfClass(LivingEntity.class, shape.bounds(), entity -> entity.isAlive()
                && !(entity instanceof Player) && BossLikeEntities.is(entity) && shape.contains(entity.blockPosition()))) {
            worth += formula.livingFactor(LivingKind.BOSS, boss.getMaxHealth(), false);
        }
        for (var returned : counts.creaturesReturned().entrySet()) {
            if (BossLikeEntities.is(returned.getKey())) {
                worth += returned.getValue() * formula.livingFactor(LivingKind.BOSS, maxHealth(returned.getKey()), false);
            }
        }
        return worth;
    }

    @SuppressWarnings("unchecked")
    private static double maxHealth(EntityType<?> type) {
        return DefaultAttributes.hasSupplier(type)
                ? DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type).getValue(Attributes.MAX_HEALTH) : 0;
    }
}
