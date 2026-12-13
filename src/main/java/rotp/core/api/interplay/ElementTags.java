package rotp.core.api.interplay;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import rotp.core.core.JojoMod;

public final class ElementTags {
    private ElementTags() {}

    private static <T> Map<Element, TagKey<T>> keys(ResourceKey<Registry<T>> registry) {
        var keys = new EnumMap<Element, TagKey<T>>(Element.class);
        for (Element element : Element.values()) {
            keys.put(element, TagKey.create(registry, JojoMod.resLoc("element/" + element.id())));
        }
        return keys;
    }

    private static final Map<Element, TagKey<DamageType>> DAMAGE = keys(Registries.DAMAGE_TYPE);
    private static final Map<Element, TagKey<EntityType<?>>> ENTITY = keys(Registries.ENTITY_TYPE);
    private static final Map<Element, TagKey<Block>> BLOCK = keys(Registries.BLOCK);
    private static final Map<Element, TagKey<MobEffect>> EFFECT = keys(Registries.MOB_EFFECT);
    public static final TagKey<Block> MELTS_BY_FIRE = TagKey.create(Registries.BLOCK, JojoMod.resLoc("element/melts_by_fire"));

    public static TagKey<DamageType> damage(Element id) { return DAMAGE.get(id); }
    public static TagKey<EntityType<?>> entity(Element id) { return ENTITY.get(id); }
    public static TagKey<Block> block(Element id) { return BLOCK.get(id); }
    public static TagKey<MobEffect> effect(Element id) { return EFFECT.get(id); }
}
