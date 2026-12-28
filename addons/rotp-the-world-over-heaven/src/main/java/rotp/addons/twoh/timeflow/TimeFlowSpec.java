package rotp.addons.twoh.timeflow;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;

/**
 * A fixed-rate edit. Explicit UUID choices take precedence over entity types and defaults.
 *
 * @param permanent he pays the full price for a place in his own Dark Dimension, where it ends with it all the same; it says
 *                  nothing of any other place and is not saved
 */
public record TimeFlowSpec(Scope scope, int radiusChunks, float multiplier, Thought thought,
        Map<UUID, Boolean> entities, Map<ResourceLocation, Boolean> types, boolean permanent) {
    public static final float MIN_MULTIPLIER = 0;
    public static final float FIRST_MOVING_RATE = 0.125F;
    public static final float MAX_MULTIPLIER = 8.0F;
    public static final int MAX_TYPE_ID_LENGTH = 256;
    public static final int MAX_RADIUS_CHUNKS = Integer.MAX_VALUE / 16;

    public enum Thought { DEFAULT, ENABLED, DISABLED }

    public TimeFlowSpec {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(thought, "thought");
        if (!Float.isFinite(multiplier) || radiusChunks < 0 || radiusChunks > MAX_RADIUS_CHUNKS
                || types.keySet().stream().anyMatch(id -> id.toString().length() > MAX_TYPE_ID_LENGTH)) {
            throw new IllegalArgumentException("Invalid time-flow request");
        }
        entities = index(entities);
        types = index(types);
    }

    public TimeFlowSpec(Scope scope, int radiusChunks, float multiplier, Thought thought, Map<UUID, Boolean> entities,
            Map<ResourceLocation, Boolean> types) {
        this(scope, radiusChunks, multiplier, thought, entities, types, false);
    }

    private static <K> Map<K, Boolean> index(Map<K, Boolean> choices) {
        if (choices.isEmpty()) return Map.of();
        var index = HashMap.<K, Boolean>newHashMap(choices.size());
        choices.forEach((key, affect) -> index.put(Objects.requireNonNull(key), Objects.requireNonNull(affect)));
        return Collections.unmodifiableMap(index);
    }

    public boolean thoughtEnabled() {
        return multiplier > 1 && thought != Thought.DISABLED;
    }

    public boolean still() {
        return multiplier == 0;
    }

    boolean validChoices() {
        return types.keySet().stream().allMatch(BuiltInRegistries.ENTITY_TYPE::containsKey);
    }

    /** A saved field still mounts with its original choices; new inscriptions use the current catalogue. */
    boolean validNewChoices(ServerLevel level) {
        return validChoices() && types.keySet().stream().noneMatch(id ->
                OverwriteEntityCatalogue.standProduct(BuiltInRegistries.ENTITY_TYPE.get(id), level));
    }

    boolean validShape() {
        return scope != Scope.SERVER && (scope == Scope.AREA ? radiusChunks > 0 : radiusChunks == 0)
                && (still() || multiplier >= FIRST_MOVING_RATE) && multiplier <= MAX_MULTIPLIER
                && (multiplier > 1 || thought != Thought.ENABLED);
    }

    boolean affects(Entity entity, UUID caster) {
        UUID id = entity.getUUID();
        boolean byDefault = multiplier > 1 ? !(entity instanceof Player) : !caster.equals(id);
        return affects(entities, types, id, entity.getType(), byDefault);
    }

    static boolean affects(Map<UUID, Boolean> entities, Map<ResourceLocation, Boolean> types, UUID id,
            EntityType<?> type, boolean byDefault) {
        Boolean exact = entities.get(id);
        if (exact != null) return exact;
        Boolean kind = types.get(BuiltInRegistries.ENTITY_TYPE.getKey(type));
        return kind != null ? kind : byDefault;
    }
}
