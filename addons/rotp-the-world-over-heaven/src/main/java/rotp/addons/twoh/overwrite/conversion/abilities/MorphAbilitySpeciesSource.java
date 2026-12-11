package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import rotp.addons.twoh.overwrite.conversion.species.AbilitySlot;
import rotp.addons.twoh.overwrite.conversion.species.MorphSpecies;

final class MorphAbilitySpeciesSource {
    private MorphAbilitySpeciesSource() {}

    static List<MorphAbilitySpec> abilities(ServerPlayer player, EntityType<?> type) {
        var current = MorphSpecies.active(player).filter(form -> form.type() == type);
        if (current.isEmpty()) {
            return List.of();
        }
        var specs = new ArrayList<MorphAbilitySpec>(2);
        for (AbilitySlot slot : AbilitySlot.values()) {
            var ability = current.get().profile().ability(slot).orElse(null);
            if (ability == null) {
                continue;
            }
            var id = ResourceLocation.fromNamespaceAndPath("rotp_twoh", ability.type());
            var kind = MorphAbilitySpec.Type.fromId(id).orElse(null);
            if (kind == null) {
                continue;
            }

            JsonObject parameters = ability.settings().parameters();
            if (kind == MorphAbilitySpec.Type.SHOOT_PROJECTILE) {
                projectileDefaults(type, parameters);
            } else if (kind == MorphAbilitySpec.Type.SELF_EFFECT) {
                effectDefaults(type, parameters);
            }
            specs.add(new MorphAbilitySpec(kind, kind.passive() ? MorphAbilitySpec.PASSIVE : slot.ordinal(),
                    ability.cooldownTicks(), parameters));
        }
        return List.copyOf(specs);
    }

    private static void projectileDefaults(EntityType<?> species, JsonObject parameters) {
        String projectile = stringValue(parameters.get("projectile"));
        if ("minecraft:arrow".equals(projectile) && !stringValue(parameters.get("potion")).isEmpty()) {
            parameters.addProperty("projectile", "minecraft:tipped_arrow");
        } else if (species == EntityType.WITCH && "minecraft:potion".equals(projectile)
                && !parameters.has("potion") && !parameters.has("witch_dynamic")) {
            parameters.addProperty("witch_dynamic", true);
        }
    }

    private static void effectDefaults(EntityType<?> species, JsonObject parameters) {
        if (!(parameters.get("effects") instanceof JsonArray effects)) {
            return;
        }
        // The original generated entries used only IDs for these two vanilla presets.
        if (species == EntityType.ILLUSIONER && effects.size() == 1
                && "minecraft:invisibility".equals(stringValue(effects.get(0)))) {
            var blindness = new JsonObject();
            blindness.addProperty("effect", "minecraft:blindness");
            blindness.addProperty("target", "aim");
            blindness.addProperty("duration", 400);
            effects.add(blindness);
        } else if (species == EntityType.TURTLE && !parameters.has("amplifier")) {
            for (int i = 0; i < effects.size(); i++) {
                String effect = stringValue(effects.get(i));
                int amplifier = switch (effect) {
                    case "minecraft:resistance" -> 1;
                    case "minecraft:slowness" -> 2;
                    default -> -1;
                };
                if (amplifier >= 0) {
                    var shellEffect = new JsonObject();
                    shellEffect.addProperty("effect", effect);
                    shellEffect.addProperty("amplifier", amplifier);
                    effects.set(i, shellEffect);
                }
            }
        }
    }

    private static String stringValue(JsonElement value) {
        return value instanceof JsonPrimitive primitive && primitive.isString() ? primitive.getAsString() : "";
    }
}
