package rotp.addons.planetwaves;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.planetwaves.ability.MeteorAttractionAbility;
import rotp.addons.planetwaves.entity.MeteoriteEntity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(PlanetWavesAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlanetWavesNullificationGameTests {
    private static final String BATCH = "rotp_pw_stand_nullification";
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private PlanetWavesNullificationGameTests() {}

    // R773 PW1: another user's meteor in range is discarded, and so are the meteors still due of his shower and of a
    // shower whose maker stands in range; a shower out of range and the caster's own stay.
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 40)
    public static void anotherUsersMeteorsAndDueShowerMeteorsInRangeAreEnded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 18.0D, 1.5D));
        List<Entity> created = new ArrayList<>();
        List<User> users = new ArrayList<>();
        List<Object> due = new ArrayList<>();
        try {
            // his Stand and his user are out of range: only his meteor is in it
            User other = user(helper, users, created, centre.add(4.0D, 0.0D, 0.0D));
            User idle = user(helper, users, created, centre.add(0.0D, 0.0D, -1.0D));
            User far = user(helper, users, created, centre.add(4.0D, 0.0D, 4.0D));
            User caster = user(helper, users, created, centre.add(-1.0D, 0.0D, 0.0D));

            MeteoriteEntity othersMeteor = meteor(helper, created, other, centre.add(0.0D, 0.0D, 1.0D));
            MeteoriteEntity farMeteor = meteor(helper, created, far, centre.add(4.0D, 0.0D, 4.0D));
            MeteoriteEntity castersMeteor = meteor(helper, created, caster, centre.add(1.0D, 0.0D, 0.0D));

            Object othersDue = dueShower(helper, due, level, other);
            Object idleDue = dueShower(helper, due, level, idle);
            Object farDue = dueShower(helper, due, level, far);
            Object castersDue = dueShower(helper, due, level, caster);

            StandNullificationEvent.post(caster.cow, centre, 2.0D, DISABLER);

            helper.assertTrue(othersMeteor.isRemoved(), "Another user's meteor in range was not discarded");
            helper.assertTrue(!farMeteor.isRemoved(), "A meteor out of range was discarded");
            helper.assertTrue(!castersMeteor.isRemoved(), "The caster's own meteor was discarded");
            helper.assertTrue(spawned(helper, othersDue) == 3 && !listed(helper, othersDue),
                    "The meteors still due of another user's shower whose meteor was in range were not ended");
            helper.assertTrue(spawned(helper, idleDue) == 3 && !listed(helper, idleDue),
                    "The meteors still due of a shower whose maker stands in range were not ended");
            helper.assertTrue(spawned(helper, farDue) == 1 && listed(helper, farDue),
                    "The meteors still due of a shower out of range changed");
            helper.assertTrue(spawned(helper, castersDue) == 1 && listed(helper, castersDue),
                    "The meteors still due of the caster's own shower changed");
            helper.succeed();
        }
        finally {
            try {
                dueList(helper).removeAll(due);
            }
            finally {
                for (User user : users) {
                    if (user.power.isSummoned()) {
                        user.power.getPowerType().forceUnsummon(user.cow, user.power);
                    }
                }
                created.forEach(Entity::discard);
            }
        }
    }

    private record User(Cow cow, StandPower power, StandEntity stand) {}

    private static User user(GameTestHelper helper, List<User> users, List<Entity> created, Vec3 pos) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "Setup: no cow");
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Setup: the cow could not be added");
        created.add(cow);
        StandPower power = PowerClass.STAND.attachGet(cow);
        power.setStand(PlanetWavesAddon.PLANET_WAVES.get());
        helper.assertTrue(PlanetWavesAddon.PLANET_WAVES.get().summon(cow, power), "Setup: Planet Waves could not be summoned");
        StandEntity stand = power.getSummonedStandEntity();
        helper.assertTrue(stand != null, "Setup: no summoned Planet Waves");
        stand.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        User user = new User(cow, power, stand);
        users.add(user);
        return user;
    }

    private static MeteoriteEntity meteor(GameTestHelper helper, List<Entity> created, User user, Vec3 pos) {
        MeteoriteEntity meteor = new MeteoriteEntity(PlanetWavesAddon.METEORITE.get(), helper.getLevel());
        meteor.moveTo(pos.x, pos.y, pos.z, 0.0F, 90.0F);
        meteor.initialize(user.stand, user.cow, false, MeteoriteEntity.LEGACY_SIZE);
        helper.assertTrue(helper.getLevel().addFreshEntity(meteor), "Setup: the meteor could not be added");
        created.add(meteor);
        return meteor;
    }

    // The shower's pending meteors are a private list of the ability, due far beyond the test.
    private static Object dueShower(GameTestHelper helper, List<Object> due, ServerLevel level, User user) {
        try {
            MeteorAttractionAbility.MeteorAction action = new MeteorAttractionAbility.MeteorAction(
                    (EntityActionType) user.power.getAbility("vertical_shower"),
                    MeteorAttractionAbility.Trajectory.VERTICAL, true);
            Field spawned = MeteorAttractionAbility.MeteorAction.class.getDeclaredField("spawned");
            spawned.setAccessible(true);
            spawned.setInt(action, 1);
            Constructor<?> constructor = Class.forName(MeteorAttractionAbility.class.getName() + "$DueShowerMeteor")
                    .getDeclaredConstructors()[0];
            constructor.setAccessible(true);
            Object entry = constructor.newInstance(action, level, user.stand, user.cow, 2, level.getGameTime() + 100_000L);
            dueList(helper).add(entry);
            due.add(entry);
            return entry;
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not queue a due shower meteor", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object> dueList(GameTestHelper helper) {
        try {
            Field list = MeteorAttractionAbility.class.getDeclaredField("DUE_SHOWER_METEORS");
            list.setAccessible(true);
            return (List<Object>) list.get(null);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read the due shower meteors", e);
        }
    }

    private static boolean listed(GameTestHelper helper, Object entry) {
        return dueList(helper).contains(entry);
    }

    private static int spawned(GameTestHelper helper, Object entry) {
        try {
            Method accessor = entry.getClass().getDeclaredMethod("action");
            accessor.setAccessible(true);
            Object action = accessor.invoke(entry);
            Field spawned = MeteorAttractionAbility.MeteorAction.class.getDeclaredField("spawned");
            spawned.setAccessible(true);
            return spawned.getInt(action);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not read a due shower's progress", e);
        }
    }
}
