package rotp.addons.rhcp;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.init.ModStatusEffects;

@GameTestHolder(RhcpAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RhcpDisablerLandingGameTests {
    private RhcpDisablerLandingGameTests() {}

    @GameTest(template = "empty", batch = "rhcp_passenger_lava", timeoutTicks = 40)
    public static void disablerReleasesThePassengerPastTheLava(GameTestHelper helper) {
        // Keep the test structure's roof out of the four-block landing search.
        RhcpPassengerExitGameTests.withCarriedGolem(helper, 20, (user, golem) -> {
            ServerLevel level = helper.getLevel();
            BlockPos lamp = golem.blockPosition();
            BlockPos lava = lamp.west(2);
            BlockState previous = level.getBlockState(lava);
            Zombie caster = EntityType.ZOMBIE.create(level);
            try {
                caster.setPos(Vec3.atBottomCenterOf(lamp.east(3)));
                helper.assertTrue(level.addFreshEntity(caster), "Could not add the caster");
                level.setBlockAndUpdate(lava, Blocks.LAVA.defaultBlockState());
                var nearest = golem.getDimensions(golem.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(lava));
                helper.assertTrue(level.noBlockCollision(golem, nearest) && level.containsAnyLiquid(nearest),
                        "The first exit wide enough for the golem must contain lava");
                float health = golem.getHealth();
                StandNullificationEvent.post(caster, caster.position(), 16.0D,
                        ResourceLocation.fromNamespaceAndPath("geraddon", "disabler"));
                helper.assertTrue(!golem.hasEffect(ModStatusEffects.FULL_INVISIBILITY)
                                && !golem.hasEffect(ModStatusEffects.IMMOBILIZE),
                        "The Disabler left the carry effects on the golem");
                // One more step would still leave its shoulder in the lava.
                RhcpPassengerExitGameTests.assertReleased(helper, user, golem, lamp.west(4), health);
            }
            finally {
                level.setBlockAndUpdate(lava, previous);
                caster.discard();
            }
        });
        helper.succeed();
    }
}
