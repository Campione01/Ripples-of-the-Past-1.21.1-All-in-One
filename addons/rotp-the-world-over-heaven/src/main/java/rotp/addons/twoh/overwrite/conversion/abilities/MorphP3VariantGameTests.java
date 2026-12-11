package rotp.addons.twoh.overwrite.conversion.abilities;

import java.util.Map;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("rotp_twoh")
@PrefixGameTestTemplate(false)
public final class MorphP3VariantGameTests {
    private MorphP3VariantGameTests() {}

    @GameTest(template = "empty", batch = "m4HorseJumpVariants")
    public static void morphHorseVariantsUseTheirOwnJumpStrength(GameTestHelper helper) {
        Map<EntityType<?>, Double> strength = Map.of(EntityType.HORSE, 0.7, EntityType.ZOMBIE_HORSE, 0.7,
                EntityType.SKELETON_HORSE, 0.7, EntityType.DONKEY, 0.5, EntityType.MULE, 0.5);
        for (var entry : strength.entrySet()) {
            var form = MorphAbilityFixtures.morph(helper, entry.getKey());
            helper.assertTrue(MorphAbilityService.cast(form, 0), "M4 horse-like form could not jump: " + entry.getKey());
            helper.assertTrue(Math.abs(form.getDeltaMovement().y - entry.getValue()) < 1.0E-6,
                    "M4 horse-like jump used the wrong native strength: " + entry.getKey());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4FoxPounce")
    public static void morphFoxPouncesForwardAndUpward(GameTestHelper helper) {
        var fox = MorphAbilityFixtures.morph(helper, EntityType.FOX);
        MorphAbilityFixtures.aim(fox, fox.getEyePosition().add(8, 0, 0));
        helper.assertTrue(MorphAbilityService.cast(fox, 0), "M4 fox could not pounce");
        var movement = fox.getDeltaMovement();
        helper.assertTrue(Math.abs(movement.x - 0.6) < 1.0E-3 && Math.abs(movement.y - 1.2) < 1.0E-6
                && Math.abs(movement.z) < 1.0E-3, "M4 fox did not pounce 1.2 up and 0.6 forward");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "m4CamelDash")
    public static void morphCamelDashesHorizontallyForFiveTicks(GameTestHelper helper) {
        var camel = MorphAbilityFixtures.morph(helper, EntityType.CAMEL);
        MorphAbilityFixtures.aim(camel, camel.getEyePosition().add(8, 8, 0));
        helper.assertTrue(MorphAbilityService.cast(camel, 0), "M4 camel could not dash");
        helper.runAfterDelay(4, () -> {
            var movement = camel.getDeltaMovement();
            helper.assertTrue(Math.abs(movement.x - 2.0) < 1.0E-3 && movement.y == 0,
                    "M4 camel did not keep its horizontal two-block dash");
        });
        helper.runAfterDelay(6, () -> {
            helper.assertValueEqual(camel.getDeltaMovement(), Vec3.ZERO, "M4 camel dash duration");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "m4P3SelfEffects")
    public static void morphTurtleAndTraderUseTheirSpeciesEffects(GameTestHelper helper) {
        var turtle = MorphAbilityFixtures.morph(helper, EntityType.TURTLE);
        var trader = MorphAbilityFixtures.morph(helper, EntityType.WANDERING_TRADER);
        helper.assertTrue(MorphAbilityService.cast(turtle, 0) && MorphAbilityService.cast(trader, 0),
                "M4 turtle or wandering trader refused the self effect");
        var resistance = turtle.getEffect(MobEffects.DAMAGE_RESISTANCE);
        var slowdown = turtle.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        var invisibility = trader.getEffect(MobEffects.INVISIBILITY);
        helper.assertTrue(resistance != null && resistance.getAmplifier() == 1 && resistance.getDuration() == 100
                        && slowdown != null && slowdown.getAmplifier() == 2 && slowdown.getDuration() == 100,
                "M4 turtle did not receive resistance II and slowness III for 100 ticks");
        helper.assertTrue(invisibility != null && invisibility.getAmplifier() == 0
                && invisibility.getDuration() == 1200, "M4 trader's invisibility duration changed");
        helper.succeed();
    }
}
