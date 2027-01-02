package rotp.addons.purplehaze.ability;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.purplehaze.PurpleHazeAddon;
import rotp.addons.purplehaze.effect.PurpleHazeVirusEffect;
import rotp.addons.purplehaze.entity.PurpleHazeCloudEntity;
import rotp.addons.purplehaze.entity.PurpleHazeEntity;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Purple Haze's row of Gold Experience Requiem's Disabler table (R773): PH1, the virus and the clouds in one test, the
 * aura in the other. Each posts the nullification with radius 2.0 around the cell's centre, in a batch of its own: the
 * core's sweep clears status effects and discards projectiles of everything in the box.
 */
@GameTestHolder(PurpleHazeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PurpleHazeNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final double FAR = 5.5D;

    private PurpleHazeNullificationGameTests() {}

    // R773 PH1: the virus on creatures in range and the clouds of other owners in range end; out of range and the
    // caster's own (his virus, his cloud) stay.
    @GameTest(template = "empty", batch = "ph_stand_nullification_virus", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void virusAndCloudsOfAnotherUserEnd(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> virusAndCloudsBody(h));
    }

    private static void virusAndCloudsBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Cow caster = mob(helper, EntityType.COW, centre);
        Pig sick = mob(helper, EntityType.PIG, centre.add(1.0D, 0.0D, 0.0D));
        Pig sickFar = mob(helper, EntityType.PIG, centre.add(FAR, 0.0D, 0.0D));
        Pig otherOwner = EntityType.PIG.create(level);
        PurpleHazeCloudEntity cloud = null;
        PurpleHazeCloudEntity cloudFar = null;
        PurpleHazeCloudEntity cloudCasters = null;
        try {
            for (Pig pig : List.of(sick, sickFar)) {
                helper.assertTrue(PurpleHazeVirusEffect.applyVirusUnattenuated(pig, 0, 400), "Setup: the virus did not take");
            }
            helper.assertTrue(PurpleHazeVirusEffect.applyVirusUnattenuated(caster, 0, 400, caster.getUUID(), null),
                    "Setup: the virus did not take");
            cloud = PurpleHazeCloudEntity.spawn(level, otherOwner, null, centre.add(0.0D, 0.0D, 1.0D), 1.0F);
            cloudFar = PurpleHazeCloudEntity.spawn(level, otherOwner, null, centre.add(FAR, 0.0D, 1.0D), 1.0F);
            cloudCasters = PurpleHazeCloudEntity.spawn(level, caster, null, centre.add(0.0D, 0.0D, -1.0D), 1.0F);

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(!sick.hasEffect(PurpleHazeAddon.PH_VIRUS), "The virus of a creature in range was not removed");
            helper.assertTrue(sickFar.hasEffect(PurpleHazeAddon.PH_VIRUS),
                    "The virus of a creature " + FAR + " blocks away (out of the box) was removed");
            helper.assertTrue(caster.hasEffect(PurpleHazeAddon.PH_VIRUS), "The caster's own virus was removed");
            helper.assertTrue(cloud.isRemoved(), "The cloud of another owner in range was not discarded");
            helper.assertTrue(!cloudFar.isRemoved(), "A cloud " + FAR + " blocks away (out of the box) was discarded");
            helper.assertTrue(!cloudCasters.isRemoved(), "The caster's own cloud was discarded");
        }
        finally {
            discard(caster, sick, sickFar, cloud, cloudFar, cloudCasters);
        }
        helper.succeed();
    }

    // Owner #856: who nullifies is rid of somebody else's virus too. The caster's own virus stays, on the caster and on
    // others: of a shared infection only the other's layer goes.
    @GameTest(template = "empty", batch = "ph_stand_nullification_self", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void whoNullifiesIsFreedOfAnothersVirus(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> selfBody(h));
    }

    private static void selfBody(GameTestHelper helper) {
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        Cow caster = mob(helper, EntityType.COW, centre);
        Pig victim = mob(helper, EntityType.PIG, centre.add(1.0D, 0.0D, 0.0D));
        UUID other = UUID.randomUUID();
        try {
            helper.assertTrue(PurpleHazeVirusEffect.applyVirusUnattenuated(caster, 0, 400, other, null),
                    "Setup: the virus did not take");
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            helper.assertTrue(!caster.hasEffect(PurpleHazeAddon.PH_VIRUS), "Somebody else's virus stayed on who nullifies");

            for (Mob infected : List.of(caster, victim)) {
                helper.assertTrue(PurpleHazeVirusEffect.applyVirusUnattenuated(infected, 0, 400, caster.getUUID(), null)
                                && PurpleHazeVirusEffect.applyVirusUnattenuated(infected, 2, 200, other, null),
                        "Setup: the two viruses did not take");
            }
            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);
            for (Mob infected : List.of(caster, victim)) {
                var virus = infected.getEffect(PurpleHazeAddon.PH_VIRUS);
                helper.assertTrue(virus != null && virus.getAmplifier() == 0,
                        "Of a shared infection only the caster's own virus must stay on " + infected + ": " + virus);
            }
        }
        finally {
            discard(caster, victim);
        }
        helper.succeed();
    }

    // R773 PH1: the virus aura of another user's Stand in range is switched off, and one that goes on from a user with
    // his Stand recalled is let go; out of range and the caster's own stay.
    @GameTest(template = "empty", batch = "ph_stand_nullification_aura", timeoutTicks = 60 + GameTestChunkTickets.WAIT_TICKS)
    public static void anotherUsersVirusAuraEnds(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> auraBody(h));
    }

    private static void auraBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        AABB box = new AABB(centre, centre).inflate(2.0D);
        FakePlayer caster = user(helper, "PHNullCaster", centre);
        FakePlayer other = user(helper, "PHNullOther", centre.add(0.5D, 0.0D, 0.0D));
        FakePlayer far = user(helper, "PHNullFar", centre.add(FAR, 0.0D, 0.0D));
        FakePlayer recalled = user(helper, "PHNullRecalled", centre.add(-0.5D, 0.0D, 0.0D));
        FakePlayer recalledFar = user(helper, "PHNullRecalledFar", centre.add(FAR, 0.0D, 2.0D));
        try {
            PurpleHazeEntity casterStand = summonWithAura(helper, caster);
            PurpleHazeEntity otherStand = summonWithAura(helper, other);
            PurpleHazeEntity farStand = summonWithAura(helper, far);
            helper.assertTrue(casterStand.getBoundingBox().intersects(box) && otherStand.getBoundingBox().intersects(box)
                            && !farStand.getBoundingBox().intersects(box),
                    "Setup: the Stands do not stand where the test needs them: " + casterStand.position() + ", "
                            + otherStand.position() + ", " + farStand.position());
            recalled.setData(PurpleHazeAddon.RECALLED_AURA, Boolean.TRUE);
            recalledFar.setData(PurpleHazeAddon.RECALLED_AURA, Boolean.TRUE);

            StandNullificationEvent.post(caster, centre, 2.0D, DISABLER);

            helper.assertTrue(!otherStand.hasAura(), "The aura of another user's Stand in range was not switched off");
            helper.assertTrue(farStand.hasAura(), "The aura of a Stand " + FAR + " blocks away (out of the box) was switched off");
            helper.assertTrue(casterStand.hasAura(), "The caster's own aura was switched off");
            helper.assertTrue(!recalled.hasData(PurpleHazeAddon.RECALLED_AURA),
                    "The aura of a user in range with his Stand recalled was not let go");
            helper.assertTrue(recalledFar.hasData(PurpleHazeAddon.RECALLED_AURA),
                    "The recalled aura of a user " + FAR + " blocks away (out of the box) was let go");
        }
        finally {
            for (FakePlayer user : List.of(caster, other, far, recalled, recalledFar)) {
                finish(level, user);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ph_stand_target_nullification", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void standTargetClearsOnlyExternalVirusAndRelievesSameField(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, PurpleHazeNullificationGameTests::targetBody);
    }

    private static void targetBody(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 centre = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        FakePlayer caster = user(helper, "PHTargetCaster", centre.add(FAR, 0.0D, 0.0D));
        FakePlayer target = user(helper, "PHTargetBody", centre);
        FakePlayer foreign = user(helper, "PHTargetForeign", centre.add(1.5D, 0.0D, 0.0D));
        Pig bystander = mob(helper, EntityType.PIG, centre.add(0.2D, 0.0D, 0.0D));
        PurpleHazeCloudEntity cloud = null;
        PurpleHazeCloudEntity nextCloud = null;
        try {
            caster.setData(PurpleHazeAddon.RECALLED_AURA, Boolean.TRUE);
            PurpleHazeEntity ownStand = summonWithAura(helper, target);
            cloud = PurpleHazeCloudEntity.spawn(level, foreign, null, centre, 1.0F);
            nextCloud = PurpleHazeCloudEntity.spawn(level, foreign, null, centre, 1.0F);
            for (int tick = 0; tick < 4; tick++) {
                cloud.tick();
            }
            helper.assertTrue(target.hasEffect(PurpleHazeAddon.PH_VIRUS) && bystander.hasEffect(PurpleHazeAddon.PH_VIRUS),
                    "Setup: the foreign fog did not infect the target and bystander");

            StandNullificationEvent.postStandTarget(caster, target, DISABLER);

            helper.assertTrue(!target.hasEffect(PurpleHazeAddon.PH_VIRUS),
                    "The tracked foreign virus remained on the selected target");
            helper.assertTrue(cloud.isAlive() && bystander.hasEffect(PurpleHazeAddon.PH_VIRUS)
                            && ownStand.hasAura() && caster.hasData(PurpleHazeAddon.RECALLED_AURA),
                    "Targeted dispel ended the cloud, a bystander's infection, or a maintained aura");
            cloud.tick();
            helper.assertTrue(!target.hasEffect(PurpleHazeAddon.PH_VIRUS),
                    "Same Purple Haze fog reapplied its virus to the released target");

            foreign.setData(PurpleHazeAddon.RECALLED_AURA, Boolean.TRUE);
            PurpleHazeEntity.tickRecalledAura(foreign);
            helper.assertTrue(target.hasEffect(PurpleHazeAddon.PH_VIRUS),
                    "The unrelated recalled aura could not infect the target");
            StandNullificationEvent.postStandTarget(caster, target, DISABLER);
            PurpleHazeEntity.tickRecalledAura(foreign);
            helper.assertTrue(!target.hasEffect(PurpleHazeAddon.PH_VIRUS) && foreign.hasData(PurpleHazeAddon.RECALLED_AURA),
                    "Targeted dispel failed to lift the same aura's virus while keeping the aura");

            helper.assertTrue(PurpleHazeVirusEffect.applyVirusUnattenuated(target, 1, 400),
                    "Setup: legacy virus did not take");
            StandNullificationEvent.postStandTarget(caster, target, DISABLER);
            helper.assertTrue(target.hasEffect(PurpleHazeAddon.PH_VIRUS),
                    "Targeted dispel cleared virus with no source evidence");
            PurpleHazeVirusEffect.applyVirusUnattenuated(target, 2, 240, caster.getUUID(), null);
            PurpleHazeVirusEffect.applyVirusUnattenuated(target, 3, 200, foreign.getUUID(), null);
            StandNullificationEvent.postStandTarget(caster, target, DISABLER);
            helper.assertTrue(target.hasEffect(PurpleHazeAddon.PH_VIRUS)
                            && target.getEffect(PurpleHazeAddon.PH_VIRUS).getAmplifier() == 2,
                    "Targeted dispel did not remove only the external layer of a shared infection");
            target.removeEffect(PurpleHazeAddon.PH_VIRUS);

            for (int tick = 0; tick < 4; tick++) {
                nextCloud.tick();
            }
            helper.assertTrue(target.hasEffect(PurpleHazeAddon.PH_VIRUS),
                    "An unrelated fog with the same owner could not infect the target");
        }
        finally {
            discard(bystander, cloud, nextCloud);
            for (FakePlayer player : List.of(caster, target, foreign)) {
                finish(level, player);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ph_local_sunlight", skyAccess = true,
            timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void localSunlightHalvesVirusExposureAtNight(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            ServerLevel level = h.getLevel();
            long previousTime = level.getDayTime();
            Vec3 centre = h.absoluteVec(new Vec3(1.5D, 40.0D, 1.5D));
            Cow source = mob(h, EntityType.COW, centre);
            Pig exposed = mob(h, EntityType.PIG, centre.add(1, 0, 0));
            Pig outside = mob(h, EntityType.PIG, centre.add(5, 0, 0));
            try {
                level.setDayTime(18000L);
                level.updateSkyBrightness();
                h.assertTrue(!level.isDay() && level.canSeeSky(exposed.blockPosition())
                                && level.canSeeSky(outside.blockPosition()),
                        "Expected open sky at night");
                Interplay.field(source, centre, 2.0D, Element.LIGHT, 5);
                h.assertTrue(PurpleHazeVirusEffect.applyVirus(exposed, 3, 101)
                                && PurpleHazeVirusEffect.applyVirus(outside, 3, 101),
                        "Expected both pigs to contract the virus");
                var lit = exposed.getEffect(PurpleHazeAddon.PH_VIRUS);
                var dark = outside.getEffect(PurpleHazeAddon.PH_VIRUS);
                h.assertTrue(lit != null && lit.getDuration() == 50 && lit.getAmplifier() == 2,
                        "Local light must use daylight duration and amplifier rounding");
                h.assertTrue(dark != null && dark.getDuration() == 101 && dark.getAmplifier() == 3,
                        "Local light attenuated an infection outside the field");
                h.assertTrue(PurpleHazeVirusEffect.applyVirusUnattenuated(source, 3, 101),
                        "Expected a direct infection");
                var direct = source.getEffect(PurpleHazeAddon.PH_VIRUS);
                h.assertTrue(direct != null && direct.getDuration() == 101 && direct.getAmplifier() == 3,
                        "Explicit direct infections must stay unattenuated");
            }
            finally {
                Interplay.clearField(source, Element.LIGHT);
                discard(source, exposed, outside);
                level.setDayTime(previousTime);
                level.updateSkyBrightness();
            }
            h.succeed();
        });
    }

    private static PurpleHazeEntity summonWithAura(GameTestHelper helper, FakePlayer user) {
        StandPower power = StandPower.get(user);
        helper.assertTrue(PurpleHazeAddon.PURPLE_HAZE.get().summon(user, power), "Could not summon Purple Haze");
        PurpleHazeEntity stand = (PurpleHazeEntity) power.getSummonedStandEntity();
        helper.assertTrue(stand != null, "Missing the Purple Haze Stand");
        stand.summonLockTicks = 0;
        stand.setAuraActive(true);
        helper.assertTrue(stand.hasAura(), "Setup: the aura did not go on");
        return stand;
    }

    private static FakePlayer user(GameTestHelper helper, String name, Vec3 at) {
        ServerLevel level = helper.getLevel();
        FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), name));
        user.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        user.setNoGravity(true);
        level.addNewPlayer(user);
        StandPower power = StandPower.get(user);
        helper.assertTrue(power != null, "The fake player has no Stand power");
        power.setStand(PurpleHazeAddon.PURPLE_HAZE.get());
        power.skipProgression();
        power.setStamina(power.getMaxStamina());
        return user;
    }

    private static void finish(ServerLevel level, FakePlayer user) {
        StandPower power = StandPower.get(user);
        if (power.hasPower() && power.isSummoned()) {
            power.getPowerType().forceUnsummon(user, power);
        }
        if (user.hasData(PurpleHazeAddon.RECALLED_AURA)) {
            PurpleHazeEntity.endRecalledAura(user);
        }
        level.removePlayerImmediately(user, Entity.RemovalReason.DISCARDED);
    }

    private static <T extends Mob> T mob(GameTestHelper helper, EntityType<T> type, Vec3 at) {
        T mob = type.create(helper.getLevel());
        helper.assertTrue(mob != null, "Missing fixture " + type);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Could not add fixture " + type);
        return mob;
    }

    private static void discard(Entity... entities) {
        for (Entity entity : entities) {
            if (entity != null) {
                entity.discard();
            }
        }
    }
}
