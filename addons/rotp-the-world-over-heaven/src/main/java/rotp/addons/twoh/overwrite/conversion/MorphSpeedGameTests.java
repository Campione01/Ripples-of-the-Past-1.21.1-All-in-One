package rotp.addons.twoh.overwrite.conversion;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;

/**
 * M6 (12-03): a form's speed stays the species' own under the multipliers a player's speed takes. A Warden form in a x4
 * time-flow field crossed it at 0.3 while a human went four times as fast; sprinting and Speed did nothing either.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MorphSpeedGameTests {
    private static final String BATCH = "twohMorphSpeed";
    /** The core's time-flow field modifier (TimeFlowPlayerActions: ADD_MULTIPLIED_TOTAL, rate - 1). */
    private static final ResourceLocation TIME_FLOW = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "time_flow");
    private static final double WARDEN = 0.3;
    private static final double EPSILON = 1.0E-6;

    private MorphSpeedGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void morphSpeedTakesTimeFlowSprintAndSpeedLikeAPlayer(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        helper.assertTrue(ConversionMorphs.apply(player, EntityType.WARDEN, false), "Could not apply a TWOH Warden form");
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        helper.assertTrue(speed != null, "No movement speed");
        near(helper, "the Warden form's own speed", WARDEN, speed.getValue());

        field(player, speed, 4.0);
        near(helper, "a x4 field", WARDEN * 4.0, speed.getValue());
        field(player, speed, 0.25);
        near(helper, "a x1/4 field", WARDEN * 0.25, speed.getValue());
        field(player, speed, 0.0);
        near(helper, "a frozen field", 0.0, speed.getValue());
        speed.removeModifier(TIME_FLOW);
        ConversionMorphs.refresh(player);
        near(helper, "leaving the field", WARDEN, speed.getValue());

        player.setSprinting(true);
        ConversionMorphs.refresh(player);
        near(helper, "sprinting", WARDEN * 1.3, speed.getValue());
        player.setSprinting(false);
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200, 0));
        ConversionMorphs.refresh(player);
        near(helper, "Speed I", WARDEN * 1.2, speed.getValue());
        player.removeEffect(MobEffects.MOVEMENT_SPEED);
        ConversionMorphs.refresh(player);
        near(helper, "after the effect", WARDEN, speed.getValue());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
    public static void morphKeepsItsExactHealthUnderAFieldAndTicksWithoutRewriting(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        helper.assertTrue(ConversionMorphs.apply(player, EntityType.WOLF, false), "Could not apply a TWOH wolf form");
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        double health = player.getMaxHealth();
        field(player, speed, 4.0);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("rotp_twoh",
                "form/" + Attributes.MOVEMENT_SPEED.unwrapKey().orElseThrow().location().getPath());
        AttributeModifier form = speed.getModifier(id);
        helper.assertTrue(form != null, "The form's speed modifier is missing");
        ConversionMorphs.refresh(player);
        helper.assertTrue(speed.getModifier(id) == form, "A tick in the same field rewrote the form's speed modifier");
        helper.assertTrue(Math.abs(player.getMaxHealth() - health) < EPSILON, "The field changed the form's health");
        helper.succeed();
    }

    private static void field(ServerPlayer player, AttributeInstance speed, double rate) {
        speed.addOrUpdateTransientModifier(new AttributeModifier(TIME_FLOW, rate - 1.0, ADD_MULTIPLIED_TOTAL));
        ConversionMorphs.refresh(player);
    }

    private static void near(GameTestHelper helper, String what, double want, double got) {
        helper.assertTrue(Math.abs(want - got) < EPSILON, what + ": want " + want + ", got " + got);
    }

    private static ServerPlayer player(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        player.setGameMode(GameType.SURVIVAL);
        player.setNoGravity(true);
        player.setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        helper.getLevel().addNewPlayer(player);
        return player;
    }
}
