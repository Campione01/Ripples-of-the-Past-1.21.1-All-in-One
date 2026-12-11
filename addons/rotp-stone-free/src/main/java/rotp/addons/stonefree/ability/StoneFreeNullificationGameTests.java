package rotp.addons.stonefree.ability;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stonefree.StoneFreeAddon;
import rotp.addons.stonefree.StoneFreeServices;
import rotp.addons.stonefree.entity.StoneFreeStandEntity;
import rotp.addons.stonefree.entity.StoneFreeStringEntity;
import rotp.addons.stonefree.entity.StoneFreeStringEntity.Kind;
import rotp.addons.stonefree.state.StoneFreeState;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder("rotp_sf_barrier_review")
@PrefixGameTestTemplate(false)
public final class StoneFreeNullificationGameTests {
    private static final String STRINGS_BATCH = "rotp_stone_free_stand_nullification_strings";
    private static final String EFFECTS_BATCH = "rotp_stone_free_stand_nullification_effects";
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final double RADIUS = 2.0D;

    private StoneFreeNullificationGameTests() {}

    // R773 SFR1: another user's grapple and open barrier in range go through the core's sweep and clear their user's state,
    // and the catch and the pulled user are asked to land; one out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", batch = STRINGS_BATCH, timeoutTicks = 40)
    public static void anotherUsersStringsInRangeEndWithTheirStateAndTheirCatchLands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 18.0D, 1.5D));
        List<Entity> created = new ArrayList<>();
        List<User> users = new ArrayList<>();
        try {
            User caster = user(helper, users, created, centre.add(0.0D, 0.0D, -1.5D));
            User other = user(helper, users, created, centre.add(4.0D, 0.0D, 0.0D));
            User far = user(helper, users, created, centre.add(4.0D, 0.0D, 4.0D));

            Cow castersCatch = cow(helper, created, centre.add(-1.0D, 0.0D, 0.0D));
            StoneFreeStringEntity castersGrapple = grapple(helper, created, caster, castersCatch);
            Cow othersCatch = cow(helper, created, centre.add(0.0D, 0.0D, 0.5D));
            StoneFreeStringEntity othersGrapple = grapple(helper, created, other, othersCatch);
            StoneFreeStringEntity othersBarrier = barrier(helper, created, other, centre.add(1.0D, 0.0D, -1.0D));
            Cow farCatch = cow(helper, created, centre.add(0.0D, 0.0D, 4.0D));
            StoneFreeStringEntity farGrapple = grapple(helper, created, far, farCatch);

            helper.assertTrue(StoneFreeState.get(other.cow).userGrapple().isPresent()
                            && StoneFreeState.get(other.cow).openBarrier().isPresent(),
                    "Setup: the other user holds a grapple and an open barrier");

            StandNullificationEvent.post(caster.cow, centre, RADIUS, DISABLER);

            helper.assertTrue(othersGrapple.isRemoved() && StoneFreeState.get(other.cow).userGrapple().isEmpty(),
                    "Another user's grapple in range was not ended with its state: removed=" + othersGrapple.isRemoved()
                            + " state=" + StoneFreeState.get(other.cow).userGrapple());
            helper.assertTrue(othersBarrier.isRemoved() && StoneFreeState.get(other.cow).openBarrier().isEmpty(),
                    "Another user's open barrier in range was not ended with its state: removed="
                            + othersBarrier.isRemoved() + " state=" + StoneFreeState.get(other.cow).openBarrier());
            helper.assertTrue(othersCatch.hasEffect(MobEffects.SLOW_FALLING),
                    "The creature another user's grapple held in the air was not asked to land");
            helper.assertTrue(other.cow.hasEffect(MobEffects.SLOW_FALLING),
                    "The user another user's grapple pulled through the air was not asked to land");
            helper.assertTrue(!farGrapple.isRemoved() && StoneFreeState.get(far.cow).userGrapple().isPresent()
                            && !farCatch.hasEffect(MobEffects.SLOW_FALLING),
                    "A grapple out of range changed: removed=" + farGrapple.isRemoved() + " state="
                            + StoneFreeState.get(far.cow).userGrapple() + " catch slow falling="
                            + farCatch.hasEffect(MobEffects.SLOW_FALLING));
            helper.assertTrue(!castersGrapple.isRemoved() && StoneFreeState.get(caster.cow).userGrapple().isPresent()
                            && !castersCatch.hasEffect(MobEffects.SLOW_FALLING)
                            && !caster.cow.hasEffect(MobEffects.SLOW_FALLING),
                    "The caster's own grapple changed: removed=" + castersGrapple.isRemoved() + " state="
                            + StoneFreeState.get(caster.cow).userGrapple());
            helper.succeed();
        }
        finally {
            clean(users, created);
        }
    }

    // R773 SFR2: String Shortage and the Mobius Strip effect leave the creatures in range but the caster.
    @GameTest(template = "empty", templateNamespace = "rotp_sf_barrier_review", batch = EFFECTS_BATCH, timeoutTicks = 40)
    public static void anotherUsersStringShortageAndMobiusStripEndInRangeOnly(GameTestHelper helper) {
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 18.0D, 1.5D));
        List<Entity> created = new ArrayList<>();
        try {
            Cow caster = cow(helper, created, centre.add(0.0D, 0.0D, -1.0D));
            Cow other = cow(helper, created, centre.add(0.0D, 0.0D, 0.5D));
            Cow far = cow(helper, created, centre.add(4.0D, 0.0D, 0.0D));
            for (Cow cow : List.of(caster, other, far)) {
                cow.addEffect(new MobEffectInstance(StoneFreeAddon.STRING_DECOMPOSITION, 400, 1));
                cow.addEffect(new MobEffectInstance(StoneFreeAddon.MOBIUS_STRIP, 400, 0));
            }

            StandNullificationEvent.post(caster, centre, RADIUS, DISABLER);

            helper.assertTrue(!other.hasEffect(StoneFreeAddon.STRING_DECOMPOSITION)
                            && !other.hasEffect(StoneFreeAddon.MOBIUS_STRIP),
                    "String Shortage or the Mobius Strip stayed on a creature in range");
            helper.assertTrue(far.hasEffect(StoneFreeAddon.STRING_DECOMPOSITION)
                            && far.hasEffect(StoneFreeAddon.MOBIUS_STRIP),
                    "A creature out of range lost String Shortage or the Mobius Strip");
            helper.assertTrue(caster.hasEffect(StoneFreeAddon.STRING_DECOMPOSITION)
                            && caster.hasEffect(StoneFreeAddon.MOBIUS_STRIP),
                    "The caster lost String Shortage or the Mobius Strip");
            helper.succeed();
        }
        finally {
            clean(List.of(), created);
        }
    }

    private record User(Cow cow, StandPower power, StoneFreeStandEntity stand) {}

    private static Cow cow(GameTestHelper helper, List<Entity> created, Vec3 pos) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        helper.assertTrue(cow != null, "Could not create a fixture cow");
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Could not add a fixture cow");
        created.add(cow);
        return cow;
    }

    private static User user(GameTestHelper helper, List<User> users, List<Entity> created, Vec3 pos) {
        Cow cow = cow(helper, created, pos);
        StandPower power = PowerClass.STAND.attachGet(cow);
        power.setStand(StoneFreeAddon.STONE_FREE.get());
        power.getStandInstance().orElseThrow().addPart(StandPart.ARMS);
        helper.assertTrue(StoneFreeAddon.STONE_FREE.get().summon(cow, power), "Could not summon Stone Free");
        StoneFreeStandEntity stand = StoneFreeServices.controller(cow);
        helper.assertTrue(stand != null, "Stone Free has no controller");
        stand.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        User user = new User(cow, power, stand);
        users.add(user);
        return user;
    }

    private static StoneFreeStringEntity grapple(GameTestHelper helper, List<Entity> created, User user, LivingEntity catchOf) {
        StoneFreeStringEntity string = new StoneFreeStringEntity(Kind.USER_GRAPPLE, user.stand, helper.getLevel());
        string.setPos(catchOf.position());
        helper.assertTrue(helper.getLevel().addFreshEntity(string), "Could not add a grapple");
        created.add(string);
        try {
            Method attach = StoneFreeStringEntity.class.getDeclaredMethod("attachToEntity", LivingEntity.class);
            attach.setAccessible(true);
            attach.invoke(string, catchOf);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not attach the grapple", e);
        }
        StoneFreeState.get(user.cow).setUserGrapple(user.cow, string.getUUID());
        helper.assertTrue(string.getEntityAttachedTo() == catchOf, "Setup: the grapple holds its catch");
        return string;
    }

    private static StoneFreeStringEntity barrier(GameTestHelper helper, List<Entity> created, User user, Vec3 pos) {
        StoneFreeStringEntity string = new StoneFreeStringEntity(Kind.USER_BARRIER, user.stand, helper.getLevel());
        string.setPos(pos);
        helper.assertTrue(helper.getLevel().addFreshEntity(string), "Could not add a barrier");
        created.add(string);
        StoneFreeState.get(user.cow).setOpenBarrier(user.cow, string.getUUID());
        return string;
    }

    private static void clean(List<User> users, List<Entity> created) {
        for (User user : users) {
            if (user.power.isSummoned()) {
                user.power.getPowerType().forceUnsummon(user.cow, user.power);
            }
        }
        created.forEach(Entity::discard);
    }
}
