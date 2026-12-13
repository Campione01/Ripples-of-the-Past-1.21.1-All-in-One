package rotp.core.api.interplay;

import java.util.EnumSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.core.init.ModDataAttachmentTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import rotp.core.customobjects.entity_projectile.DamagingEntity;

public final class Interplay {
    private static final Element[] ELEMENTS = Element.values();
    private Interplay() {}

    /** Publish or renew the source's spherical field. Durations are in server game ticks. */
    public static void field(Entity source, Vec3 center, double radius, Element element, int ttl) {
        field(source, center, radius, element, ttl, 0);
    }

    /** A nonzero height describes a vertical cylinder from center.y (inclusive) to center.y + height (exclusive). */
    public static void field(Entity source, Vec3 center, double radius, Element element, int ttl, double height) {
        Level level = source.level();
        if (level.isClientSide()) return;
        level.getData(ModDataAttachmentTypes.ELEMENT_FIELDS.get()).put(source.getUUID(),
                new ElementField(center, radius, height, element), level.getGameTime() + ttl);
    }

    public static void clearField(Entity source, Element element) {
        if (!source.level().isClientSide()) source.level().getData(ModDataAttachmentTypes.ELEMENT_FIELDS.get())
                .clear(source.getUUID(), element);
    }

    public static boolean fieldAt(Level level, BlockPos pos, Element element) {
        return fieldAt(level, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, element);
    }

    public static boolean fieldAt(Level level, Vec3 pos, Element element) {
        return fieldAt(level, pos.x, pos.y, pos.z, element);
    }

    private static boolean fieldAt(Level level, double x, double y, double z, Element element) {
        var type = ModDataAttachmentTypes.ELEMENT_FIELDS.get();
        return level.hasData(type) && level.getData(type).contains(level, x, y, z, element);
    }

    public static EnumSet<Element> elementsOf(DamageSource source) {
        EnumSet<Element> result = EnumSet.noneOf(Element.class);
        for (Element element : ELEMENTS) {
            if (source.is(ElementTags.damage(element))) result.add(element);
        }
        return result;
    }

    public static EnumSet<Element> elementsOf(BlockState block) {
        EnumSet<Element> result = EnumSet.noneOf(Element.class);
        for (Element element : ELEMENTS) {
            if (block.is(ElementTags.block(element))) result.add(element);
        }
        if (block.is(BlockTags.CAMPFIRES) && !block.getOptionalValue(BlockStateProperties.LIT).orElse(false)) {
            result.remove(Element.FIRE);
        }
        return result;
    }

    public static EnumSet<Element> elementsOf(Entity entity) {
        EnumSet<Element> result = EnumSet.noneOf(Element.class);
        for (Element element : ELEMENTS) {
            if (entity.getType().is(ElementTags.entity(element))) result.add(element);
        }
        if (entity instanceof LivingEntity living) {
            for (var effect : living.getActiveEffects()) {
                for (Element element : ELEMENTS) {
                    if (effect.getEffect().is(ElementTags.effect(element))) result.add(element);
                }
            }
        }
        if (entity.isOnFire() || entity instanceof DamagingEntity projectile && projectile.isFiery()) result.add(Element.FIRE);
        if (entity.getTicksFrozen() > 0) result.add(Element.COLD);
        return result;
    }
}
