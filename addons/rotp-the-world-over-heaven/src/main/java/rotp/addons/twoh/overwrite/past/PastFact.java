package rotp.addons.twoh.overwrite.past;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

/**
 * Something that happened, for a view to put into words. The words are in the language files only, see {@link PastWords}.
 *
 * @param form which sentence tells it, for example {@code wound.blow}
 * @param who the other being in it
 * @param number points of health, hunger, or how many
 * @param thing the item, block, effect, species, Stand or name in it
 * @param place the dimension it speaks of
 */
public record PastFact(PastKind kind, String form, Optional<PastBeing> who, double number, Optional<Component> thing,
        Optional<ResourceLocation> place) {
    static final Codec<PastFact> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StringRepresentable.fromEnum(PastKind::values).fieldOf("kind").forGetter(PastFact::kind),
            Codec.STRING.fieldOf("form").forGetter(PastFact::form),
            PastBeing.CODEC.optionalFieldOf("who").forGetter(PastFact::who),
            Codec.DOUBLE.optionalFieldOf("number", 0D).forGetter(PastFact::number),
            ComponentSerialization.CODEC.optionalFieldOf("thing").forGetter(PastFact::thing),
            ResourceLocation.CODEC.optionalFieldOf("place").forGetter(PastFact::place)
    ).apply(instance, PastFact::new));

    static PastFact of(PastKind kind, String form) {
        return new PastFact(kind, form, Optional.empty(), 0, Optional.empty(), Optional.empty());
    }

    boolean is(PastForm told) {
        return form.equals(told.id());
    }

    /** Whether it names the same being, or neither of them names one. */
    boolean sameWho(PastFact other) {
        return who.map(PastBeing::id).equals(other.who.map(PastBeing::id));
    }

    /** Whether it names the same thing, or neither of them names one. */
    boolean sameThing(PastFact other) {
        return thing.map(Component::getString).equals(other.thing.map(Component::getString));
    }

    PastFact by(Optional<PastBeing> being) {
        return new PastFact(kind, form, being, number, thing, place);
    }

    PastFact by(PastBeing being) {
        return by(Optional.of(being));
    }

    PastFact number(double amount) {
        return new PastFact(kind, form, who, amount, thing, place);
    }

    PastFact thing(Component named) {
        return new PastFact(kind, form, who, number, Optional.of(named), place);
    }

    PastFact place(ResourceLocation dimension) {
        return new PastFact(kind, form, who, number, thing, Optional.of(dimension));
    }
}
