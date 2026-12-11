package rotp.addons.cmoon.field;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import net.minecraft.server.level.ServerLevel;
import rotp.addons.cmoon.CMoonAddon;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.stand.WorldEffects.Effect;

/** The level-local index of C-Moon's running area effects. */
public final class GravityWorldEffects {
    private final Map<String, Function<String, Effect>> active = new LinkedHashMap<>();

    public static void register() {
        WorldEffects.register(CMoonAddon.MOD_ID, GravityWorldEffects::list);
    }

    public static Runnable publish(ServerLevel level, Function<String, Effect> snapshot) {
        GravityWorldEffects fields = level.getData(CMoonAddon.ACTIVE_GRAVITY_FIELDS);
        String id = UUID.randomUUID().toString();
        fields.active.put(id, snapshot);
        return () -> fields.active.remove(id);
    }

    private static List<Effect> list(ServerLevel level) {
        return level.getExistingData(CMoonAddon.ACTIVE_GRAVITY_FIELDS)
                .map(fields -> fields.active.entrySet().stream()
                        .map(entry -> entry.getValue().apply(entry.getKey()))
                        .filter(Objects::nonNull)
                        .toList())
                .orElseGet(List::of);
    }
}
