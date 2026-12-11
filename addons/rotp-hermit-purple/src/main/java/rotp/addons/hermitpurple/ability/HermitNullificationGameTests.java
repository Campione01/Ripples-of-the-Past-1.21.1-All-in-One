package rotp.addons.hermitpurple.ability;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.hermitpurple.HermitPurpleAddon;
import rotp.addons.hermitpurple.entity.HermitGrappleVineEntity;
import rotp.addons.hermitpurple.entity.HermitPurpleStandEntity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder("rotp_hp_lash")
@PrefixGameTestTemplate(false)
public final class HermitNullificationGameTests {
    private static final String BATCH = "rotp_zhp_stand_nullification";
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private HermitNullificationGameTests() {}

    // R773 HP1: another user's grapple vine in range goes through the core's sweep, its Stand forgets it, and the creature
    // it held in the air is asked to land; one out of range and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = "rotp_hp_lash", batch = BATCH, timeoutTicks = 40)
    public static void anotherUsersGrappleVineInRangeIsForgottenAndItsCatchLands(GameTestHelper helper) {
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 18.0D, 1.5D));
        List<Entity> created = new ArrayList<>();
        List<User> users = new ArrayList<>();
        try {
            User caster = user(helper, users, created, centre.add(0.0D, 0.0D, -1.5D));
            User other = user(helper, users, created, centre.add(4.0D, 0.0D, 0.0D));
            User far = user(helper, users, created, centre.add(4.0D, 0.0D, 4.0D));

            Cow castersCatch = cow(helper, created, centre.add(-1.0D, 0.0D, 0.0D));
            HermitGrappleVineEntity castersVine = hold(helper, created, caster, castersCatch);
            Cow othersCatch = cow(helper, created, centre.add(0.0D, 0.0D, 0.5D));
            HermitGrappleVineEntity othersVine = hold(helper, created, other, othersCatch);
            Cow farCatch = cow(helper, created, centre.add(0.0D, 0.0D, 4.0D));
            HermitGrappleVineEntity farVine = hold(helper, created, far, farCatch);

            StandNullificationEvent.post(caster.cow, centre, 2.0D, DISABLER);

            helper.assertTrue(othersVine.isRemoved() && other.stand.getHeldVine() == null,
                    "Another user's grapple vine in range was not ended and forgotten by its Stand: removed="
                            + othersVine.isRemoved() + " held=" + other.stand.getHeldVine());
            helper.assertTrue(othersCatch.hasEffect(MobEffects.SLOW_FALLING),
                    "The creature another user's grapple vine held in the air was not asked to land");
            helper.assertTrue(!farVine.isRemoved() && far.stand.getHeldVine() == farVine
                            && !farCatch.hasEffect(MobEffects.SLOW_FALLING),
                    "A grapple vine out of range changed: removed=" + farVine.isRemoved() + " held="
                            + far.stand.getHeldVine() + " catch slow falling=" + farCatch.hasEffect(MobEffects.SLOW_FALLING));
            helper.assertTrue(!castersVine.isRemoved() && caster.stand.getHeldVine() == castersVine
                            && !castersCatch.hasEffect(MobEffects.SLOW_FALLING),
                    "The caster's own grapple vine changed: removed=" + castersVine.isRemoved() + " held="
                            + caster.stand.getHeldVine());
            LogUtils.getLogger().info("R773_HP_NULLIFY_PASS grapple_landing");
            helper.succeed();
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

    private record User(Cow cow, StandPower power, HermitPurpleStandEntity stand) {}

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
        power.setStand(HermitPurpleAddon.HERMIT_PURPLE.get());
        power.skipProgression();
        helper.assertTrue(HermitPurpleAddon.HERMIT_PURPLE.get().summon(cow, power), "Normal Hermit summon failed");
        HermitPurpleStandEntity stand = HermitPurpleAddon.controller(cow);
        helper.assertTrue(stand != null, "Normal summon produced no Hermit controller");
        stand.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        User user = new User(cow, power, stand);
        users.add(user);
        return user;
    }

    private static HermitGrappleVineEntity hold(GameTestHelper helper, List<Entity> created, User user,
            LivingEntity catchOf) {
        ServerLevel level = helper.getLevel();
        HermitGrappleVineEntity vine = new HermitGrappleVineEntity(HermitPurpleAddon.HP_GRAPPLING_VINE_ENTITY.get(),
                user.stand, level, true, false, 0.0F);
        vine.setPos(catchOf.position());
        helper.assertTrue(level.addFreshEntity(vine), "Could not add a grapple vine");
        created.add(vine);
        user.stand.replaceHeldVine(vine);
        try {
            Method attach = HermitGrappleVineEntity.class.getDeclaredMethod("attachToEntity", LivingEntity.class);
            attach.setAccessible(true);
            attach.invoke(vine, catchOf);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not attach the grapple vine", e);
        }
        helper.assertTrue(user.stand.getHeldVine() == vine && vine.getEntityAttachedTo() == catchOf,
                "Setup: the Stand's grapple vine holds its catch");
        return vine;
    }
}
