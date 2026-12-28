package rotp.addons.twoh.overwrite.conversion;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import virtuoel.pehkui.util.ScaleUtils;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE;

/**
 * The reach a player gains in the body of a large creature: as many blocks as the ground beside that body is farther from its
 * eyes than from a person's. So he always reaches past his own feet as far as a person does; in a smaller body nothing changes.
 */
public final class FormReach {
    /** From the eyes of a person to the ground beside him, in blocks: what the game's own reach is made for. */
    private static final double PERSON_BLOCKS = groundBeside(EntityType.PLAYER.getDimensions());
    private static final List<Holder<Attribute>> REACHES = List.of(Attributes.BLOCK_INTERACTION_RANGE, Attributes.ENTITY_INTERACTION_RANGE);

    private FormReach() {}

    /** From the eyes to the ground at the edge of the body, in blocks. */
    private static double groundBeside(EntityDimensions body) {
        return Math.hypot(body.eyeHeight(), body.width() / 2);
    }

    /**
     * What a body adds to a reach, in blocks and never negative. Either side.
     *
     * @param body       as it stands, with every change of its size
     * @param multiplier what the finished reach is multiplied by afterwards, because the size was changed; 0 for no reach at all
     */
    static double extraBlocks(EntityDimensions body, double multiplier) {
        return multiplier > 0 ? Math.max(0, groundBeside(body) / multiplier - PERSON_BLOCKS) : 0;
    }

    /** Fits both reaches to the body the player wears, in its present size. Server side; for one who wears a form. */
    static void fit(Player player) {
        EntityDimensions body = player.getDimensions(Pose.STANDING);
        for (var attribute : REACHES) {
            AttributeInstance reach = player.getAttribute(attribute);
            if (reach == null) continue;
            var key = ConversionMorphs.modifierId(attribute);
            // Pehkui multiplies what the attribute comes to.
            double amount = extraBlocks(body, attribute.is(Attributes.BLOCK_INTERACTION_RANGE)
                    ? ScaleUtils.getBlockReachScale(player) : ScaleUtils.getEntityReachScale(player));
            var current = reach.getModifier(key);
            if (amount == 0) {
                reach.removeModifier(key);
            } else if (current == null || !ConversionMorphs.closeEnough(amount, current.amount())) {
                reach.addOrReplacePermanentModifier(new AttributeModifier(key, amount, ADD_VALUE));
            }
        }
    }

    /** Takes back what the form gave; whether there was anything. */
    static boolean remove(Player player) {
        boolean changed = false;
        for (var attribute : REACHES) {
            AttributeInstance reach = player.getAttribute(attribute);
            changed |= reach != null && reach.removeModifier(ConversionMorphs.modifierId(attribute));
        }
        return changed;
    }

    /**
     * This attribute as it would be without the form, for whoever measures the player by himself. The instance itself where the
     * form gives it nothing; null for null. Either side.
     */
    @Nullable
    public static AttributeInstance withoutForm(@Nullable AttributeInstance reach) {
        if (reach == null) return null;
        var key = ConversionMorphs.modifierId(reach.getAttribute());
        if (reach.getModifier(key) == null) return reach;
        var own = new AttributeInstance(reach.getAttribute(), ignored -> {});
        own.replaceFrom(reach);
        own.removeModifier(key);
        return own;
    }
}
