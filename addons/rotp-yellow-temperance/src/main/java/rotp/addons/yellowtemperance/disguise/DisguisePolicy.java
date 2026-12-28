package rotp.addons.yellowtemperance.disguise;

import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.mod.LogOnce;

import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.YellowTemperanceConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public final class DisguisePolicy {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Types a mod marks as no disguise, such as D4C's clones and summons (Whitesnake's list reads it too). */
    public static final TagKey<EntityType<?>> EXCLUDED = TagKey.create(
            Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "disguise_excluded"));

    // These controllers draw through their owner, equipment or separate units. The disguise has none of them.
    private static final TagKey<EntityType<?>> WITHOUT_BODY = TagKey.create(
            Registries.ENTITY_TYPE, YellowTemperanceAddon.id("stand_without_body"));

    private DisguisePolicy() {}

    public static boolean isAllowedEntity(
            EntityType<?> type, Level level) {
        if (type == null || level == null
                || type == EntityType.PLAYER
                || type == EntityType.ENDER_DRAGON
                || type.is(EXCLUDED)
                || !hasDisguiseCategory(type)) {
            return false;
        }
        EntityDimensions dimensions = type.getDimensions();
        ResourceLocation id = EntityType.getKey(type);
        if (YellowTemperanceConfig
                        .ENTITY_DISGUISE_BLACKLIST.get()
                        .contains(id.toString())
                || isProjectileId(id.toString())
                || dimensions.height()
                        < YellowTemperanceConfig.MIN_ENTITY_HEIGHT
                                .get()
                || dimensions.height()
                        > YellowTemperanceConfig.MAX_ENTITY_HEIGHT
                                .get()
                || dimensions.width()
                        < YellowTemperanceConfig.MIN_ENTITY_WIDTH
                                .get()
                || dimensions.width()
                        > YellowTemperanceConfig.MAX_ENTITY_WIDTH
                                .get()) {
            return false;
        }
        Entity created = null;
        try {
            created = type.create(level);
            return created instanceof LivingEntity
                    && !(created instanceof Player)
                    && !(created instanceof StandEntity);
        }
        catch (RuntimeException | LinkageError broken) {
            LogOnce.warn(LOGGER, type, "{} cannot be created and is not offered as a disguise",
                    EntityType.getKey(type), broken);
            return false;
        }
        finally {
            if (created != null) {
                created.remove(Entity.RemovalReason.DISCARDED);
            }
        }
    }

    // 1.16 EntityDisguiseRegistry: creatures and monsters, and of the MISC types only these four.
    public static boolean hasDisguiseCategory(EntityType<?> type) {
        MobCategory category = type.getCategory();
        return category == MobCategory.CREATURE
                || category == MobCategory.MONSTER
                || category == MobCategory.MISC
                        && (type == EntityType.IRON_GOLEM
                                || type == EntityType.SNOW_GOLEM
                                || type == EntityType.VILLAGER
                                || type == EntityType.WANDERING_TRADER);
    }

    private static boolean isProjectileId(String id) {
        return id.contains("fireball") || id.contains("bullet")
                || id.contains("arrow") || id.contains("projectile");
    }

    public static EntityType<?> entityType(
            ResourceLocation id, Level level) {
        EntityType<?> type = id != null
                ? BuiltInRegistries.ENTITY_TYPE
                        .getOptional(id).orElse(null)
                : null;
        return isAllowedEntity(type, level) ? type : null;
    }

    public static boolean isAllowedStand(
            ResourceLocation id, Object standType) {
        return standType instanceof EntityStandType entityStandType
                && id != null
                && !YellowTemperanceConfig
                        .STAND_DISGUISE_BLACKLIST.get()
                        .contains(id.toString())
                && standType
                        != YellowTemperanceAddon
                                .YELLOW_TEMPERANCE.get()
                && entityStandType.getEntityType() != null
                && !entityStandType.getEntityType().is(WITHOUT_BODY);
    }
}
