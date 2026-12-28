package rotp.addons.scarymonsters.client;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.client.render.PlayerFormRenderer;

/** Styling for the full form's client-only body. */
final class DinosaurFormMorph {
    private static final float SOURCE_SIZE_FACTOR = DinosaurPresentation.FORM_SIZE;
    /** The donor proxy's movement speed drives the controlled walk clip. */
    private static final double CONTROLLED_MOVEMENT_SPEED = 1.3D;

    private DinosaurFormMorph() {}

    static void register() {
        PlayerFormRenderer.registerStyle(ScaryMonstersAddon.DINOSAUR_FORM_SOURCE,
                DinosaurFormMorph::initialize, DinosaurFormMorph::prepare);
    }

    private static void initialize(LivingEntity body) {
        if (body instanceof ScaryDinosaurEntity dinosaur) {
            dinosaur.setPlayerControlled(true);
            AttributeInstance speed = dinosaur.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) speed.setBaseValue(CONTROLLED_MOVEMENT_SPEED);
        }
    }

    private static void prepare(Player player, LivingEntity body) {
        if (body instanceof ScaryDinosaurEntity dinosaur) {
            dinosaur.setSourceSize(player.getBbWidth() * SOURCE_SIZE_FACTOR, player.getBbHeight() * SOURCE_SIZE_FACTOR);
        }
    }
}
