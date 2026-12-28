package rotp.addons.twoh.overwrite.conversion.species;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.npc.AbstractVillager;
import rotp.addons.twoh.overwrite.conversion.ConversionMorphTraits;
import rotp.addons.twoh.overwrite.race.RaceVanillaWeaknesses;

final class SpeciesInference {
    static final TagKey<EntityType<?>> PIGLINS = tag("rotp_twoh:overwrite/morph_piglin_family");
    static final TagKey<EntityType<?>> BOSSES = tag("c:bosses");

    private SpeciesInference() {}

    static SpeciesProfile base(ServerLevel level, EntityType<?> type, LivingEntity sample, String refusal) {
        var traits = new LinkedHashMap<String, SpeciesEntry>();
        var weaknesses = new LinkedHashMap<String, SpeciesEntry>();
        var allies = new ArrayList<String>();
        var hostile = new ArrayList<String>();
        for (String id : List.of("flight", "water_breathing", "fire_immunity", "fall_immunity", "freeze_immunity")) {
            if (ConversionMorphTraits.legacyGrants(type, id, sample)) put(traits, id);
        }
        if (type.is(tag("minecraft:powder_snow_walkable_mobs"))) put(traits, "powder_snow_walk");
        if (type.is(tag("minecraft:arthropod"))) put(traits, "arthropod");
        if (type.is(tag("minecraft:deflects_projectiles"))) put(traits, "projectile_deflect");
        if (type.is(tag("minecraft:freeze_hurts_extra_types"))) put(weaknesses, "freeze_extra");
        if (type.is(EntityTypeTags.UNDEAD) || type.is(tag("minecraft:inverted_healing_and_harm"))) {
            put(traits, "undead");
            put(weaknesses, "hamon");
            allies.add("#minecraft:undead");
        } else if (type.is(tag("minecraft:ignores_poison_and_regen"))) {
            var params = new JsonObject();
            var effects = new com.google.gson.JsonArray();
            effects.add("minecraft:poison");
            effects.add("minecraft:regeneration");
            params.add("effects", effects);
            traits.put("effect_immunity", new SpeciesEntry("effect_immunity", params));
        }
        if (type.is(tag("minecraft:raiders")) || type.is(tag("minecraft:illager_friends"))) {
            allies.add("#minecraft:raiders");
        }
        if (type.is(PIGLINS) || sample instanceof AbstractPiglin) allies.add("#rotp_twoh:overwrite/morph_piglin_family");
        if (type.is(tag("minecraft:wither_friends"))) allies.add("#minecraft:wither_friends");
        if (type.is(tag("minecraft:aquatic")) || sample instanceof WaterAnimal) {
            put(traits, "aquatic");
            if (sample instanceof WaterAnimal && !sample.canBreatheUnderwater()) {
                put(weaknesses, "needs_air");
            }
            if (sample instanceof WaterAnimal) put(weaknesses, "dries_out");
        }
        if (sample instanceof Spider) put(traits, "climb_walls");
        if (sample != null && !(sample instanceof Phantom) && RaceVanillaWeaknesses.burnsInDaylight(sample) || type.is(tag("walkers:burns_in_daylight"))) {
            put(weaknesses, "sun_burn");
        }
        if (sample != null && sample.isSensitiveToWater()) put(weaknesses, "water_damage");
        if (type.is(tag("walkers:flying"))) put(traits, "flight");
        if (type.is(tag("identity:lava_walking"))) put(traits, "lava_walk");
        ResourceLocation id = EntityType.getKey(type);
        if (!id.getNamespace().equals("minecraft")) {
            if (sample instanceof Enemy) hostile.addAll(List.of("minecraft:iron_golem", "minecraft:snow_golem"));
            if (sample instanceof AbstractVillager) hostile.addAll(List.of("#minecraft:zombies", "#minecraft:raiders"));
        }
        return new SpeciesProfile(id, refusal.isEmpty(), refusal, traits, weaknesses,
                new SpeciesRelations(allies, hostile, List.of(), sample instanceof net.minecraft.world.entity.NeutralMob),
                java.util.Map.of());
    }

    private static void put(java.util.Map<String, SpeciesEntry> values, String key) {
        values.put(key, new SpeciesEntry(key, new JsonObject()));
    }

    static TagKey<EntityType<?>> tag(String id) {
        return TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse(id));
    }
}
