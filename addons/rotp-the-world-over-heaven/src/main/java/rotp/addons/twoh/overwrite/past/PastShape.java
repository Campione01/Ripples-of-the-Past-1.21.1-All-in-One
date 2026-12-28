package rotp.addons.twoh.overwrite.past;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import rotp.core.api.entity.EntityStateRestore;

/**
 * What makes a being one of its kind: its build, its mind and what only that kind has, as the game saves it. Its name, its
 * things, its wounds and all that others wrote on it are no part of it, since they stay with the being in every shape.
 */
record PastShape(ResourceLocation type, CompoundTag tag) {
    static final Codec<PastShape> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceLocation.CODEC.fieldOf("type").forGetter(PastShape::type),
            CompoundTag.CODEC.fieldOf("tag").forGetter(PastShape::tag)
    ).apply(instance, PastShape::new));

    /** What only the moment it was saved in knows. */
    static final List<String> PASSING = List.of("DeathTime", "HurtTime", "HurtByTimestamp", "Air", "Fire", "HasVisualFire", "TicksFrozen",
            "FallDistance", "Motion", "Passengers");
    private static final List<String> PLACE_AND_STATE = List.of("Pos", "OnGround", "Health", "FallFlying", "SleepingX", "SleepingY", "SleepingZ",
            "leash");
    private static final List<String> OF_THE_BEING = List.of("UUID", "Tags", "CustomName", "CustomNameVisible", "Silent", "Glowing", "NoGravity",
            "Invulnerable", "NeoForgeData", AttachmentHolder.ATTACHMENTS_NBT_KEY, "NoAI", "PersistenceRequired", "PortalCooldown", "Rotation",
            "AbsorptionAmount");
    private static final List<String> WORN = List.of("ArmorItems", "ArmorDropChances", "body_armor_item", "body_armor_drop_chance");
    private static final String HELD = "HandItems";
    private static final String HELD_DROP_CHANCES = "HandDropChances";
    private static final String GOSSIPS = "Gossips";
    /** A villager and the zombie that it becomes keep these under the same names. */
    private static final List<String> TRADE = List.of("VillagerData", "Offers", GOSSIPS, "Xp");

    static ResourceLocation typeOf(Entity being) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(being.getType());
    }

    static PastShape of(Mob being) {
        return of(typeOf(being), EntityStateRestore.capture(being).tag());
    }

    static PastShape of(PastBody body) {
        return of(body.type(), body.tag().copy());
    }

    private static PastShape of(ResourceLocation type, CompoundTag tag) {
        tag.remove(Entity.ID_TAG);
        for (List<String> others : List.of(PASSING, PLACE_AND_STATE, OF_THE_BEING, WORN)) others.forEach(tag::remove);
        tag.remove(HELD);
        return new PastShape(type, tag);
    }

    EntityType<?> kind() {
        return BuiltInRegistries.ENTITY_TYPE.get(type);
    }

    /** This being in this shape, for the game to load. */
    CompoundTag on(Mob being) {
        CompoundTag now = EntityStateRestore.capture(being).tag();
        CompoundTag made = tag.copy();
        made.putString(Entity.ID_TAG, type.toString());
        carry(OF_THE_BEING, now, made);
        carry(WORN, now, made);
        // A villager only shows what it deals in with its hands.
        if (!(being instanceof AbstractVillager) && kind() != EntityType.VILLAGER) carry(List.of(HELD, HELD_DROP_CHANCES), now, made);
        // One that never was a villager before keeps the trade it came with, until somebody has dealt with it as a villager.
        if (now.contains(GOSSIPS) && (made.contains(GOSSIPS) || being instanceof Villager villager && PastTrade.of(villager).isUsed())) {
            carry(TRADE, now, made);
        }
        return made;
    }

    private static void carry(List<String> keys, CompoundTag from, CompoundTag to) {
        for (String key : keys) {
            if (from.contains(key)) to.put(key, from.get(key));
        }
    }
}
