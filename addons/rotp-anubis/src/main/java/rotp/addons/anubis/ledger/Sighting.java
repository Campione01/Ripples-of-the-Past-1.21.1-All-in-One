package rotp.addons.anubis.ledger;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Where the spirit was seen last, for whoever runs the server.
 *
 * @param sword what everybody calls the sword it lived in, whatever its owner may have named it
 * @param carrier who had it, or empty for one on the ground or in the air
 * @param epochMs real time in milliseconds
 */
public record Sighting(Component sword, Optional<Component> carrier, GlobalPos place, long epochMs) {
    static final Codec<Sighting> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ComponentSerialization.CODEC.fieldOf("sword").forGetter(Sighting::sword),
            ComponentSerialization.CODEC.optionalFieldOf("carrier").forGetter(Sighting::carrier),
            GlobalPos.CODEC.fieldOf("place").forGetter(Sighting::place),
            Codec.LONG.fieldOf("time").forGetter(Sighting::epochMs)
    ).apply(instance, Sighting::new));

    /** Now, with this being, or as this thing on the ground. */
    public static Sighting of(Entity where, ItemStack sword) {
        return new Sighting(sword.getItem().getName(sword),
                where instanceof LivingEntity ? Optional.of(where.getName()) : Optional.empty(),
                GlobalPos.of(where.level().dimension(), where.blockPosition()), System.currentTimeMillis());
    }
}
