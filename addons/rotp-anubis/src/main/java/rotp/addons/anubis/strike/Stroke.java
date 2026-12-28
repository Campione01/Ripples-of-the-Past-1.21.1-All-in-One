package rotp.addons.anubis.strike;

import java.util.List;
import java.util.stream.Stream;

import net.minecraft.resources.ResourceLocation;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.SlashShape;

/**
 * The strokes there are, with everything about the cut itself. How long each takes and what it costs stands with the moves.
 *
 * @param armourPassedShare how much of what armour would hold back gets through, 0 to 1
 * @param pushStrength as in {@code LivingEntity.knockback}, where an ordinary blow has 0.4
 * @param intoWindUpScale times the damage to somebody who is about to strike themself
 */
public record Stroke(SlashShape shape, float armourPassedShare, float pushStrength, float intoWindUpScale) {
    /** Every awake sword slides a little between the plates. */
    private static final float ORDINARY_ARMOUR_SHARE = 0.15F;
    private static final float PASSING_ARMOUR_SHARE = 0.5F;
    private static final float ORDINARY_PUSH = 0.3F;

    private static final ResourceLocation SLASH = move("slash");
    /** The three slashes of the combo, in their order. */
    public static final List<Stroke> SLASHES = List.of(
            new Stroke(new SlashShape(SLASH, 0, 110, 0.9F, false), ORDINARY_ARMOUR_SHARE, 0.2F),
            new Stroke(new SlashShape(SLASH, 0, 110, 0.9F, false), ORDINARY_ARMOUR_SHARE, 0.2F),
            new Stroke(new SlashShape(SLASH, 0, 150, 1.4F, false), ORDINARY_ARMOUR_SHARE, 0.6F));
    public static final Stroke FLURRY =
            new Stroke(new SlashShape(move("flurry"), 0, 80, 0.35F, false), ORDINARY_ARMOUR_SHARE, 0.05F);
    public static final Stroke PHASING =
            new Stroke(new SlashShape(move("phasing_slash"), 0.5, 60, 1.7F, true), PASSING_ARMOUR_SHARE, 0.4F);
    public static final Stroke DRAW_SLASH =
            new Stroke(new SlashShape(move("draw_slash"), 0, 120, 1.9F, false), 0.35F, 0.5F, 1.25F);
    private static final List<Stroke> ALL = Stream.concat(SLASHES.stream(), Stream.of(FLURRY, PHASING, DRAW_SLASH)).toList();

    private Stroke(SlashShape shape, float armourPassedShare, float pushStrength) {
        this(shape, armourPassedShare, pushStrength, 1);
    }

    /** Its id as a move, which is also the source of its damage for the core. */
    public static ResourceLocation move(String name) {
        return AnubisAddon.id("anubis/" + name);
    }

    /** The stroke with this shape; for a shape from elsewhere one that passes and pushes like an ordinary stroke of its kind. */
    static Stroke of(SlashShape shape) {
        return ALL.stream().filter(stroke -> stroke.shape().equals(shape)).findFirst().orElseGet(() -> new Stroke(shape,
                shape.passesMatter() ? PASSING_ARMOUR_SHARE : ORDINARY_ARMOUR_SHARE, ORDINARY_PUSH));
    }
}
