package rotp.addons.aquanecklace.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.aquanecklace.AquaNecklaceAddon;
import rotp.addons.aquanecklace.entity.AquaNecklaceEntity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/**
 * R773 AQ1 and AQ2: the possession and the fluid guard of another user's Aqua Necklace end when a Stand nullification
 * reaches its host or the Stand. Each test has a batch of its own and posts the nullification of a caster in the middle
 * of its chunk, high over the test level: the sweep covers whatever stands in the box. The users are creatures: the
 * answer reads the Stand, not its user.
 */
@GameTestHolder(AquaNecklaceAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AquaNecklaceNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final int HEIGHT = 40;

    private AquaNecklaceNullificationGameTests() {}

    // R773 AQ1: another user's Stand inside a host in range lets it go, and its fluid guard goes with it, wherever its
    // user stands; one whose host is out of range stays inside it, and the caster's own stays
    @GameTest(template = "empty", templateNamespace = AquaNecklaceAddon.MOD_ID,
            batch = "rotp_aqua_necklace_nullify_possession", timeoutTicks = 40)
    public static void anotherUsersPossessionEndsWhenItsHostIsInRange(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        try {
            Held own = f.possessing(0.0D, 0.0D, 0.5D, 0.0D);
            Held hostNear = f.possessing(6.0D, 0.0D, 1.0D, 0.0D);
            Held hostFar = f.possessing(-1.0D, 1.0D, -6.0D, 1.0D);
            for (Held held : List.of(own, hostNear, hostFar)) {
                held.stand.setFluidGuarding(true);
            }

            StandNullificationEvent.post(own.user, f.centre, 2.0D, DISABLER);

            helper.assertTrue(!hostNear.stand.isPossessing() && !hostNear.stand.isFluidGuarding(),
                    "The Stand of another user stayed inside a host in range: possessing "
                            + hostNear.stand.isPossessing() + ", guarding " + hostNear.stand.isFluidGuarding());
            helper.assertTrue(hostNear.host.isAlive(), "The host was hurt");
            helper.assertTrue(hostFar.stand.getPossessedTarget() == hostFar.host,
                    "A Stand let go of a host out of range though its user stood in range");
            helper.assertTrue(own.stand.getPossessedTarget() == own.host,
                    "The caster's own Stand let go of its host");
        }
        finally {
            f.close();
        }
        helper.succeed();
    }

    // R773 AQ2: the fluid guard of another user's Stand in range goes; one out of range and the caster's own stay
    @GameTest(template = "empty", templateNamespace = AquaNecklaceAddon.MOD_ID,
            batch = "rotp_aqua_necklace_nullify_guard", timeoutTicks = 40)
    public static void anotherUsersFluidGuardEnds(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        try {
            Held own = f.guarding(0.0D, 0.0D);
            Held near = f.guarding(1.0D, 1.0D);
            Held far = f.guarding(6.0D, 0.0D);

            StandNullificationEvent.post(own.user, f.centre, 2.0D, DISABLER);

            helper.assertTrue(!near.stand.isFluidGuarding(), "The fluid guard of another user in range stayed");
            helper.assertTrue(far.stand.isFluidGuarding(), "A fluid guard out of range ended");
            helper.assertTrue(own.stand.isFluidGuarding(), "The caster's own fluid guard ended");
        }
        finally {
            f.close();
        }
        helper.succeed();
    }

    private record Held(Cow user, AquaNecklaceEntity stand, Cow host) {}

    private static final class Fixture {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 centre;
        final List<Entity> entities = new ArrayList<>();
        final List<StandPower> summoned = new ArrayList<>();

        // the middle of the template's chunk, so that what stands up to 6 blocks off is in the same chunk
        Fixture(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            BlockPos cell = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(cell);
            centre = new Vec3(chunk.getMiddleBlockX() + 0.5D, cell.getY() + HEIGHT, chunk.getMiddleBlockZ() + 0.5D);
        }

        /** A user whose Stand is out, guarding or not as the caller sets it. */
        Held guarding(double x, double z) {
            Cow user = cow(x, z);
            AquaNecklaceEntity stand = summon(user);
            stand.setFluidGuarding(true);
            helper.assertTrue(stand.isFluidGuarding(), "Premise: the Stand guards");
            return new Held(user, stand, null);
        }

        /** A user whose Stand is inside a host, riding it as its tick leaves the Stand. */
        Held possessing(double userX, double userZ, double hostX, double hostZ) {
            Cow user = cow(userX, userZ);
            Cow host = cow(hostX, hostZ);
            AquaNecklaceEntity stand = summon(user);
            helper.assertTrue(stand.attachTo(host) && stand.getPossessedTarget() == host,
                    "Premise: the Stand is inside its host");
            stand.setPos(host.getX(), host.getY() + host.getBbHeight() * 0.42D, host.getZ());
            return new Held(user, stand, host);
        }

        private Cow cow(double x, double z) {
            Cow cow = EntityType.COW.create(level);
            helper.assertTrue(cow != null, "Premise: no cow");
            cow.moveTo(centre.x + x, centre.y, centre.z + z, 0.0F, 0.0F);
            cow.setPersistenceRequired();
            cow.setNoAi(true);
            cow.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(cow), "Premise: the cow was not added");
            entities.add(cow);
            return cow;
        }

        private AquaNecklaceEntity summon(Cow user) {
            StandPower power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(StandPowerTransitions.insert(power,
                            new StandInstance(AquaNecklaceAddon.AQUA_NECKLACE.get())).status()
                            == StandPowerTransitions.Status.APPLIED,
                    "Premise: a creature can hold Aqua Necklace");
            power.setResolveLevel(power.getMaxResolveLevel());
            helper.assertTrue(AquaNecklaceAddon.AQUA_NECKLACE.get().summon(user, power)
                            && AquaNecklaceAddon.activeStand(user) != null,
                    "Premise: Aqua Necklace summoned");
            summoned.add(power);
            AquaNecklaceEntity stand = AquaNecklaceAddon.activeStand(user);
            stand.setPos(user.getX(), user.getY(), user.getZ());
            return stand;
        }

        void close() {
            for (StandPower power : summoned) {
                if (power.isSummoned() && power.getUser() != null) {
                    AquaNecklaceAddon.AQUA_NECKLACE.get().forceUnsummon(power.getUser(), power);
                }
            }
            entities.forEach(Entity::discard);
        }
    }
}
