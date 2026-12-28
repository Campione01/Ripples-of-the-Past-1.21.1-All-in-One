package rotp.addons.anubis.ledger;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.GlobalPos;
import net.minecraft.util.StringRepresentable;

/**
 * How the spirit came into this world. As long as this stands in the ledger, nothing in nature brings it a second time.
 *
 * @param gameDay the day of the overworld, as the game itself counts it
 */
public record Arrival(Way way, GlobalPos place, long gameDay) {
    public enum Way implements StringRepresentable {
        /** Somebody came to a ruin in the desert. */
        RUIN("ruin"),
        /** Somebody met the creature that carried it. */
        CREATURE("creature"),
        /** A command, the creative tab, or a sword this ledger had lost. */
        HAND("hand");

        private static final Codec<Way> CODEC = StringRepresentable.fromEnum(Way::values);

        private final String name;

        Way(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    static final Codec<Arrival> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Way.CODEC.fieldOf("way").forGetter(Arrival::way),
            GlobalPos.CODEC.fieldOf("place").forGetter(Arrival::place),
            Codec.LONG.fieldOf("day").forGetter(Arrival::gameDay)
    ).apply(instance, Arrival::new));
}
