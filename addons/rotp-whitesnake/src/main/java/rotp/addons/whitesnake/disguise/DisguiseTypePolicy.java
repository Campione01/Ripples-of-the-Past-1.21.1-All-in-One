package rotp.addons.whitesnake.disguise;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.mod.LogOnce;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public final class DisguiseTypePolicy {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final float MAX_DISGUISE_WIDTH = 4.0F;
    public static final float MAX_DISGUISE_HEIGHT = 4.0F;
    public static final float MAX_DISGUISE_HEALTH = 200.0F;

    private static final Set<EntityType<?>> DANGEROUS_TYPES = Set.of(
            EntityType.ENDER_DRAGON,
            EntityType.WITHER,
            EntityType.WARDEN,
            EntityType.GIANT);

    /**
     * Types a mod registers as creatures that are no disguise, such as clones and summons. Each mod fills it for its
     * own types.
     */
    public static final TagKey<EntityType<?>> EXCLUDED = TagKey.create(
            Registries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "disguise_excluded"));

    private DisguiseTypePolicy() {}

    public static List<EntityType<?>> collectAllowed(Level level) {
        return BuiltInRegistries.ENTITY_TYPE.stream()
                .filter(type -> isAllowed(type, level))
                .sorted(Comparator.comparing(
                        type -> EntityType.getKey(type).toString()))
                .toList();
    }

    public static boolean isAllowed(
            EntityType<?> entityType, Level level) {
        LivingEntity probe = createAllowedInstance(entityType, level);
        if (probe == null) {
            return false;
        }
        probe.remove(Entity.RemovalReason.DISCARDED);
        return true;
    }

    @Nullable
    public static LivingEntity createAllowedInstance(
            EntityType<?> entityType, Level level) {
        if (!isMetadataAllowed(entityType)) {
            return null;
        }

        try {
            Entity entity = entityType.create(level);
            if (!(entity instanceof LivingEntity living)
                    || living instanceof Player
                    || living instanceof StandEntity
                    || living.isMultipartEntity()
                    || living.getBbWidth() <= 0.0F
                    || living.getBbHeight() <= 0.0F
                    || living.getBbWidth() > MAX_DISGUISE_WIDTH
                    || living.getBbHeight() > MAX_DISGUISE_HEIGHT
                    || living.getMaxHealth() > MAX_DISGUISE_HEALTH) {
                if (entity != null) {
                    entity.remove(Entity.RemovalReason.DISCARDED);
                }
                return null;
            }
            return living;
        }
        catch (RuntimeException | LinkageError exception) {
            LogOnce.warn(LOGGER, entityType, "{} cannot be created and is not offered as a disguise",
                    EntityType.getKey(entityType), exception);
            return null;
        }
    }

    public static boolean isMetadataAllowed(EntityType<?> entityType) {
        if (entityType == null
                || !entityType.canSummon()
                || DANGEROUS_TYPES.contains(entityType)
                || entityType.is(EXCLUDED)) {
            return false;
        }
        MobCategory category = entityType.getCategory();
        return category == MobCategory.CREATURE
                || category == MobCategory.MONSTER;
    }
}
