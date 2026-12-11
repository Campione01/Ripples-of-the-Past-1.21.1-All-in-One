package rotp.addons.diegosworld.gametest;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.diegosworld.DiegosTheWorldAddon;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("rotp_theworld_bleeding")
@PrefixGameTestTemplate(false)
public final class DiegoNullificationGameTests {
    // Own batch: the nullification sweeps the box of everything in it, so no other test's cell may stand inside.
    private static final String BATCH = "rotp_theworld_stand_nullification";
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private DiegoNullificationGameTests() {}

    // R773 DG2: Bleeding comes off a creature in the box and stays on one outside it.
    @GameTest(template = "empty", timeoutTicks = 40, batch = BATCH)
    public static void bleedingEndsOnCreaturesInTheBox(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        double chunkOffset = centre.x - Math.floor(centre.x / 16.0D) * 16.0D;
        double farX = chunkOffset < 8.0D ? centre.x + 4.0D : centre.x - 4.0D;
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
        Cow inside = cow(level, centre);
        Cow outside = cow(level, new Vec3(farX, centre.y, centre.z));
        try {
            inside.addEffect(new MobEffectInstance(DiegosTheWorldAddon.BLEEDING, 400, 0));
            outside.addEffect(new MobEffectInstance(DiegosTheWorldAddon.BLEEDING, 400, 0));
            helper.assertTrue(inside.hasEffect(DiegosTheWorldAddon.BLEEDING)
                            && outside.hasEffect(DiegosTheWorldAddon.BLEEDING),
                    "Fixture: Bleeding did not go on");

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(!inside.hasEffect(DiegosTheWorldAddon.BLEEDING),
                    "Bleeding stayed on the creature in the box");
            helper.assertTrue(outside.hasEffect(DiegosTheWorldAddon.BLEEDING),
                    "Bleeding came off a creature outside the box");
        }
        finally {
            inside.discard();
            outside.discard();
        }
        helper.succeed();
    }

    private static Cow cow(ServerLevel level, Vec3 at) {
        Cow cow = EntityType.COW.create(level);
        cow.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        level.addFreshEntity(cow);
        return cow;
    }
}
