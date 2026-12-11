package rotp.addons.neo_stand.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.neo_stand.ability.BulletTimeService;
import rotp.addons.neo_stand.entity.PlantAttackEntity;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * Neo Stand's rows of the Disabler table (R773, NeoStandNullification). Gold Experience Requiem is not loaded: the test
 * posts the core's event as its Disabler does, within 2 blocks of the test's spot.
 */
@GameTestHolder(NeoStandSimulationGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class NeoStandNullificationGameTests {
    private static final String NAMESPACE = NeoStandSimulationGameTests.NAMESPACE;
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final double RADIUS = 2.0D;

    private NeoStandNullificationGameTests() {}

    private static FakePlayer user(ServerLevel level, String name, Vec3 at) {
        FakePlayer user = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), name));
        user.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        return user;
    }

    // R773 NS1: another user's bullet time whose field meets the range ends; a field 400 blocks away and the caster's own
    // go on
    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = "neojojostand_stand_nullification_bullet_time",
            timeoutTicks = 40)
    public static void anotherUsersBulletTimeMeetingTheRangeEnds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        FakePlayer near = user(level, "neo-null-near", centre.add(100.0D, 0.0D, 0.0D));
        FakePlayer far = user(level, "neo-null-far", centre.add(400.0D, 0.0D, 0.0D));
        FakePlayer caster = user(level, "neo-null-caster", centre);
        List<FakePlayer> all = List.of(near, far, caster);
        try {
            for (FakePlayer one : all) {
                BulletTimeService.activate(one);
            }
            helper.assertTrue(BulletTimeService.isActive(near) && BulletTimeService.isActive(far)
                    && BulletTimeService.isActive(caster), "Setup: a bullet time did not begin");
            StandNullificationEvent.post(caster, centre, RADIUS, DISABLER);
            helper.assertTrue(!BulletTimeService.isActive(near), "a bullet time whose field covers the range runs on");
            helper.assertTrue(BulletTimeService.isActive(far) && BulletTimeService.isActive(caster), "the field 400 blocks away "
                    + (BulletTimeService.isActive(far) ? "runs" : "ended") + " and the caster's own "
                    + (BulletTimeService.isActive(caster) ? "runs" : "ended"));
        }
        finally {
            for (FakePlayer one : all) {
                BulletTimeService.cancel(one);
            }
        }
        helper.succeed();
    }

    // R773 NS2: another owner's plant attack in range goes; one out of range and the caster's own stay
    @GameTest(template = "empty", templateNamespace = NAMESPACE, batch = "neojojostand_stand_nullification_plant",
            timeoutTicks = 40)
    public static void anotherOwnersPlantAttackInRangeGoes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        List<Runnable> cleanups = new ArrayList<>();
        try {
            Pig owner = EntityType.PIG.create(level);
            Pig caster = EntityType.PIG.create(level);
            helper.assertTrue(owner != null && caster != null, "Setup: no pig");
            owner.setNoAi(true);
            caster.setNoAi(true);
            owner.moveTo(centre.x + 6.0D, centre.y, centre.z, 0.0F, 0.0F);
            caster.moveTo(centre.x, centre.y, centre.z, 0.0F, 0.0F);
            helper.assertTrue(level.addFreshEntity(owner) && level.addFreshEntity(caster), "Setup: a pig was not added");
            cleanups.add(owner::discard);
            cleanups.add(caster::discard);
            Vec3 forward = new Vec3(0.0D, 0.0D, 1.0D);
            PlantAttackEntity near = new PlantAttackEntity(level, centre, forward, 2.0D, 1.0F, 200, owner.getId());
            PlantAttackEntity far = new PlantAttackEntity(level, centre.add(12.0D, 0.0D, 0.0D), forward, 2.0D, 1.0F, 200,
                    owner.getId());
            PlantAttackEntity own = new PlantAttackEntity(level, centre, forward, 2.0D, 1.0F, 200, caster.getId());
            for (PlantAttackEntity plant : List.of(near, far, own)) {
                helper.assertTrue(level.addFreshEntity(plant), "Setup: a plant attack was not added");
                cleanups.add(plant::discard);
            }
            StandNullificationEvent.post(caster, centre, RADIUS, DISABLER);
            helper.assertTrue(near.isRemoved(), "another owner's plant attack in range stays");
            helper.assertTrue(!far.isRemoved() && !own.isRemoved(), "the plant attack out of range "
                    + (far.isRemoved() ? "went" : "stays") + " and the caster's own " + (own.isRemoved() ? "went" : "stays"));
        }
        finally {
            for (Runnable cleanup : cleanups) {
                cleanup.run();
            }
        }
        helper.succeed();
    }
}
