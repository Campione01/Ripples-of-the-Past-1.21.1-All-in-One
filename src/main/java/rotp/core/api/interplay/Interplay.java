package rotp.core.api.interplay;

import java.util.EnumSet;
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
