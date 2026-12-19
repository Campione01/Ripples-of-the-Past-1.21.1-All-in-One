package rotp.core.api.interplay;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class Interplay {
    private static final Element[] ELEMENTS = Element.values();
    private Interplay() {}

    public static int heatOf(Entity entity) { return HeatSources.heatOf(entity); }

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

    public static void charge(Entity entity, Element element, int strength, int ticks, UUID source) {
        if (entity.level().isClientSide()) return;
        long now = entity.level().getGameTime();
        var key = ModDataAttachmentTypes.ELEMENT_CHARGES.get();
        var charge = new ElementCharge(element, strength, now + ticks, source);
        // A wide contact repeats the same charge for every block in one tick; each write is sent to every tracker.
        if (entity.hasData(key) && charge.equals(entity.getData(key).get(element))) return;
        var next = new EnumMap<Element, ElementCharge>(Element.class);
        if (entity.hasData(key)) {
            for (var previous : entity.getData(key).values()) {
                if (previous.expiresAt() > now) next.put(previous.element(), previous);
            }
        }
        next.put(element, charge);
        entity.setData(key, next);
    }

    public static java.util.Optional<ElementCharge> chargeOf(Entity entity, Element element) {
        var key = ModDataAttachmentTypes.ELEMENT_CHARGES.get();
        if (!entity.hasData(key)) return java.util.Optional.empty();
        ElementCharge charge = entity.getData(key).get(element);
        return charge != null && charge.expiresAt() > entity.level().getGameTime()
                ? java.util.Optional.of(charge) : java.util.Optional.empty();
    }

    public static int strength(Entity entity, Element element) {
        var charge = chargeOf(entity, element);
        if (charge.isPresent()) return charge.get().strength();
        if (element == Element.SPIN && legacySpin(entity) == 2) return 2;
        return elementsOf(entity).contains(element) ? 1 : 0;
    }

    // Compatibility for projectiles launched by pre-element add-ons, for one release.
    private static int legacySpin(Entity entity) {
        if (entity.getTags().contains("rotp_golden_spin")) return 2;
        return entity.getTags().contains("rotp_spin_nail") ? 1 : 0;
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
        if (entity instanceof StandEntity stand && stand.isSilverChariotRapierOnFire()) result.add(Element.FIRE);
        if (legacySpin(entity) != 0) result.add(Element.SPIN);
        var charges = ModDataAttachmentTypes.ELEMENT_CHARGES.get();
        if (entity.hasData(charges)) {
            for (ElementCharge charge : entity.getData(charges).values()) {
                if (charge.expiresAt() > entity.level().getGameTime()) result.add(charge.element());
            }
        }
        return result;
    }
}
