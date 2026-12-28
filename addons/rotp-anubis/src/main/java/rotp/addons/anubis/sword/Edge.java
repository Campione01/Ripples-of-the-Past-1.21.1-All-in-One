package rotp.addons.anubis.sword;

import java.util.List;
import java.util.stream.IntStream;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.SwordPart;

/** What our own steel does, piece by piece, and what rust takes from it. These numbers stand nowhere else. */
public final class Edge {
    private static final float DAMAGE_POINTS_OF_A_FIST = 1;
    private static final float STROKES_PER_SECOND_OF_A_FIST = 4;
    private static final float THROWN_DAMAGE_POINTS = 8;
    private static final float THROWN_WITH_THE_SPIRIT_DAMAGE_POINTS = 11;
    private static final ResourceLocation HALF_A_BLADE = AnubisAddon.id("half_a_blade");

    /** About as good as diamond, and a little faster. */
    private static final List<ItemAttributeModifiers> WHOLE = byRustStage(7, 1.8F, 0);
    /** Shorter: it is quicker, and one has to come closer. */
    private static final List<ItemAttributeModifiers> HILT = byRustStage(5, 2.2F, -1);
    private static final List<ItemAttributeModifiers> POINT = byRustStage(4, 2.4F, 0);

    private Edge() {}

    /** @param reachBlocks how much farther than any other sword it reaches */
    private static List<ItemAttributeModifiers> byRustStage(float damagePoints, float strokesPerSecond, double reachBlocks) {
        return IntStream.rangeClosed(0, AntiqueSwordState.MAX_RUST_STAGE)
                .mapToObj(stage -> modifiers(damagePoints * leftShare(stage), strokesPerSecond, reachBlocks)).toList();
    }

    private static ItemAttributeModifiers modifiers(float damagePoints, float strokesPerSecond, double reachBlocks) {
        ItemAttributeModifiers.Builder all = ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, more(Item.BASE_ATTACK_DAMAGE_ID, damagePoints - DAMAGE_POINTS_OF_A_FIST),
                        EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, more(Item.BASE_ATTACK_SPEED_ID, strokesPerSecond - STROKES_PER_SECOND_OF_A_FIST),
                        EquipmentSlotGroup.MAINHAND);
        if (reachBlocks != 0) {
            all.add(Attributes.ENTITY_INTERACTION_RANGE, more(HALF_A_BLADE, reachBlocks), EquipmentSlotGroup.MAINHAND);
        }
        return all.build();
    }

    private static AttributeModifier more(ResourceLocation id, double amount) {
        return new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE);
    }

    /** What is left of a blow. */
    private static float leftShare(int rustStage) {
        return switch (rustStage) {
            case 0 -> 1;
            case 1 -> 0.85F;
            case 2 -> 0.7F;
            default -> 0.5F;
        };
    }

    /** What this piece does in the main hand. */
    static ItemAttributeModifiers inHand(SwordPart part, int rustStage) {
        return (switch (part) {
            case WHOLE -> WHOLE;
            case HILT -> HILT;
            case POINT -> POINT;
        }).get(rustStage);
    }

    /** Health points that the thrown point takes from whomever it hits. */
    public static float thrownDamagePoints(boolean spiritLivesInIt, int rustStage) {
        return (spiritLivesInIt ? THROWN_WITH_THE_SPIRIT_DAMAGE_POINTS : THROWN_DAMAGE_POINTS) * leftShare(rustStage);
    }
}
