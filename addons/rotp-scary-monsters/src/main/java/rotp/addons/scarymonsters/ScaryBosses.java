package rotp.addons.scarymonsters;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.core.api.entity.BossLikeEntities;

/**
 * The one definition of a boss for Scary Monsters (owner, 2026-11-24): the core's shared set (BossLikeEntities: the
 * common tag {@code c:bosses}, the four vanilla bosses, the tag {@code jojo_ripples:boss_like}), plus the config's
 * {@code bosses.bossEntities} list of entity ids and {@code #tags} for other mods' bosses. Bosses take neither the
 * Dragon Form's roar, nor the virus, nor Make Dinosaur.
 */
public final class ScaryBosses {
    private static final Map<ModConfigSpec.ConfigValue<List<? extends String>>, Configured> LISTS = new ConcurrentHashMap<>();

    private ScaryBosses() {}

    public static boolean isBoss(@Nullable Entity entity) {
        return entity != null && isBoss(entity.getType());
    }

    public static boolean isBoss(EntityType<?> type) {
        return BossLikeEntities.is(type) || listed(ScaryMonstersConfig.BOSS_ENTITIES, type);
    }

    /** Whether a config entry names an entity type ({@code modid:name}) or an entity type tag ({@code #modid:tag}). */
    public static boolean isEntry(Object entry) {
        return entry instanceof String text && ResourceLocation.tryParse(text.startsWith("#") ? text.substring(1) : text) != null;
    }

    /** Whether a config list of entity ids and {@code #tags} (as {@code bossEntities}) names this type. */
    public static boolean listed(ModConfigSpec.ConfigValue<List<? extends String>> list, EntityType<?> type) {
        if (!ScaryMonstersConfig.SPEC.isLoaded()) return false;
        List<? extends String> entries = list.get();
        Configured current = LISTS.get(list);
        // The config hands back the same list until the file or a set() changes it.
        if (current == null || current.source() != entries) {
            current = Configured.parse(entries);
            LISTS.put(list, current);
        }
        return current.matches(type);
    }

    private record Configured(List<? extends String> source, Set<ResourceLocation> ids,
            List<TagKey<EntityType<?>>> tags) {
        static Configured parse(List<? extends String> entries) {
            Set<ResourceLocation> ids = new HashSet<>();
            List<TagKey<EntityType<?>>> tags = new ArrayList<>();
            for (String entry : entries) {
                if (!isEntry(entry)) continue;
                if (entry.startsWith("#")) {
                    tags.add(TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse(entry.substring(1))));
                } else {
                    ids.add(ResourceLocation.parse(entry));
                }
            }
            return new Configured(entries, Set.copyOf(ids), List.copyOf(tags));
        }

        boolean matches(EntityType<?> type) {
            if (!ids.isEmpty() && ids.contains(BuiltInRegistries.ENTITY_TYPE.getKey(type))) return true;
            for (TagKey<EntityType<?>> tag : tags) {
                if (type.is(tag)) return true;
            }
            return false;
        }
    }
}
