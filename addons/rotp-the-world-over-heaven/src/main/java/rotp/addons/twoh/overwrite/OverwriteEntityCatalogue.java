package rotp.addons.twoh.overwrite;

import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.customobjects.EntityStandVisibility;
import rotp.core.customobjects.EntityWithStandSkin;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.powersystem.standpower.type.SummonedStand;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

/** Stand bodies and ability output types are not autonomous forms. */
public final class OverwriteEntityCatalogue {
    private static final TagKey<EntityType<?>> STAND_PRODUCTS =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("stand_products"));
    private static final TagKey<EntityType<?>> FORBIDDEN_FORMS =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/form_forbidden"));

    private OverwriteEntityCatalogue() {}

    public static boolean standProduct(EntityType<?> type, ServerLevel level) {
        if (type == EntityType.PLAYER) {
            return false;
        }
        if (type.is(STAND_PRODUCTS)
                || type.builtInRegistryHolder().tags().anyMatch(tag -> tag.location().getPath().equals("summons"))) {
            return true;
        }
        // Reuse the core's detached type sample. Some Stands use an ordinary or no-op renderer.
        var probe = EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), level.getServer().overworld());
        return probe instanceof SummonedStand
                || probe instanceof LivingEntity && probe instanceof EntityWithStandSkin
                || probe instanceof EntityStandVisibility visible && visible.onlyVisibleToStandUsers()
                || probe instanceof DamagingEntity projectile && projectile.hasStandAbilitySource();
    }

    public static boolean formResult(EntityType<?> type, ServerLevel level) {
        return formKind(type, level.enabledFeatures()) && !standProduct(type, level);
    }

    /**
     * A form's kind before the Stand test, which only the server can run (it sends the client the kinds that fail it):
     * the client's form picker offers what passes this and is not on that list (final acceptance H1-D21).
     */
    public static boolean formKind(EntityType<?> type, FeatureFlagSet enabled) {
        return type != EntityType.PLAYER && type != EntityType.ITEM && type.canSummon() && type.isEnabled(enabled)
                && !type.is(FORBIDDEN_FORMS);
    }

    public static List<ResourceLocation> excludedKinds(ServerLevel level) {
        return BuiltInRegistries.ENTITY_TYPE.stream().filter(type -> standProduct(type, level))
                .map(EntityType::getKey).sorted().toList();
    }
}
