package rotp.addons.kingcrimson.gametest;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.api.FateVisions;
import rotp.addons.kingcrimson.state.KingCrimsonCreatureErase;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.core.api.entity.MobAiPause;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandPower;

/**
 * King Crimson's rows of the Disabler table (R773, KingCrimsonNullification). Gold Experience Requiem is not loaded: the
 * test posts the core's event as its Disabler does, from a caster with no Stand of its own, within 2 blocks of a spot.
 */
@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonNullificationGameTests {
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final String ERASE = "kingcrimson_timeerase";
    private static final double RADIUS = 2.0D;

    private KingCrimsonNullificationGameTests() {}

    private static Zombie caster(GameTestHelper helper, Vec3 at) {
        Zombie caster = EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(caster != null, "Setup: no zombie");
        caster.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        return caster;
    }

    private static <T extends Mob> T mob(GameTestHelper helper, KingCrimsonEraseFixture fixture, EntityType<T> type, double x,
            double z) {
        T mob = type.create(helper.getLevel());
        helper.assertTrue(mob != null, "Setup: no " + type);
        Vec3 at = helper.absoluteVec(new Vec3(x, 2.0D, z));
        mob.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        mob.setPersistenceRequired();
        // Kept from burning in the test's daylight.
        if (mob.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
            mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            mob.setDropChance(EquipmentSlot.HEAD, 0.0F);
        }
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Setup: the " + type + " was not added");
        return fixture.track(mob);
    }

    // R773 KC1, KC3, KC7: another user's erase in range is thrown out (cooldown kept, no refund, his blows called off) and
    // its decoy goes; a creature's erase in range too; the erases out of range go on
    @GameTest(template = "empty", timeoutTicks = 120, batch = "rotp_kingcrimson_stand_nullification_erase")
    public static void anotherUsersEraseInRangeIsThrownOut(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(18, 10);
        ServerPlayer near = fixture.player("kc-null-erase-near", 2.5D, 2.0D, 2.5D);
        ServerPlayer far = fixture.player("kc-null-erase-far", 14.5D, 2.0D, 8.5D);
        StandPower nearPower = fixture.kingCrimson(near, 4);
        fixture.kingCrimson(far, 4);
        Zombie creature = mob(helper, fixture, EntityType.ZOMBIE, 3.5D, 3.5D);
        Zombie farCreature = mob(helper, fixture, EntityType.ZOMBIE, 14.5D, 2.5D);
        creature.setNoAi(true);
        farCreature.setNoAi(true);
        StandPower creaturePower = KingCrimsonCreatureEraseGameTests.kingCrimson(helper, fixture, creature);
        KingCrimsonCreatureEraseGameTests.kingCrimson(helper, fixture, farCreature);
        fixture.onClose(() -> {
            KingCrimsonCreatureErase.end(creature);
            KingCrimsonCreatureErase.end(farCreature);
        });
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            helper.assertTrue(fixture.startFullErase(near).isActionSuccess && fixture.startFullErase(far).isActionSuccess,
                    "Setup: an erase key was refused");
            helper.assertTrue(KingCrimsonCreatureErase.begin(creature) && KingCrimsonCreatureErase.begin(farCreature),
                    "Setup: a creature's erase did not begin");
        }));
        helper.runAfterDelay(20, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonEraseFixture.erasing(near) && KingCrimsonEraseFixture.erasing(far)
                    && KingCrimsonCreatureErase.isErasing(creature) && KingCrimsonCreatureErase.isErasing(farCreature),
                    "Setup: the four erases do not all run");
            helper.assertTrue(!fixture.decoys(near).isEmpty() && fixture.decoys(far).size() == 1,
                    "Setup: the erases have no decoys");
            float stamina = nearPower.getStamina();
            ServerLevel level = helper.getLevel();
            StandNullificationEvent.post(caster(helper, near.position()), near.position(), RADIUS, DISABLER);
            fixture.guarded(() -> {
                helper.assertTrue(!KingCrimsonEraseFixture.erasing(near) && KingCrimsonEraseFixture.erasing(far),
                        "the erase in range " + (KingCrimsonEraseFixture.erasing(near) ? "runs on" : "ended")
                                + " and the one out of range " + (KingCrimsonEraseFixture.erasing(far) ? "runs on" : "ended"));
                helper.assertTrue(nearPower.getAbilityCooldown(ERASE) > 0 && nearPower.getStamina() <= stamina + 0.01F,
                        "the erase cut short has a cooldown of " + nearPower.getAbilityCooldown(ERASE)
                                + " and its bar went from " + stamina + " to " + nearPower.getStamina());
                helper.assertTrue(KingCrimsonEraseFixture.state(near).callsOffBlowBegunAt(level.getGameTime()),
                        "a blow begun in the erase cut short would still land");
                helper.assertTrue(fixture.decoys(near).isEmpty() && fixture.decoys(far).size() == 1, "decoys left: "
                        + fixture.decoys(near).size() + " of the erase in range, " + fixture.decoys(far).size()
                        + " of the one out of range");
                helper.assertTrue(!KingCrimsonCreatureErase.isErasing(creature) && KingCrimsonCreatureErase.isErasing(farCreature)
                        && creaturePower.getAbilityCooldown(ERASE) > 0, "the creature's erase in range "
                                + (KingCrimsonCreatureErase.isErasing(creature) ? "runs on" : "ended") + ", the one out of range "
                                + (KingCrimsonCreatureErase.isErasing(farCreature) ? "runs on" : "ended") + ", its cooldown "
                                + creaturePower.getAbilityCooldown(ERASE));
            });
            fixture.endErase(near);
            fixture.endErase(far);
            fixture.succeed();
        }));
    }

    // R773 KC2: another user's running time skip in range ends; one out of range goes on
    @GameTest(template = "empty", timeoutTicks = 60, batch = "rotp_kingcrimson_stand_nullification_skip")
    public static void anotherUsersSkipInRangeEnds(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(24, 14);
        ServerPlayer near = fixture.player("kc-null-skip-near", 2.5D, 2.0D, 2.5D);
        ServerPlayer far = fixture.player("kc-null-skip-far", 2.5D, 2.0D, 11.5D);
        fixture.kingCrimson(near, 4);
        fixture.kingCrimson(far, 4);
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            helper.assertTrue(KingCrimsonTemporalStateService.beginTimeSkip(near)
                    && KingCrimsonTemporalStateService.beginTimeSkip(far), "Setup: a time skip did not begin");
            long now = helper.getLevel().getGameTime();
            helper.assertTrue(KingCrimsonEraseFixture.state(near).isSkipping(now)
                    && KingCrimsonEraseFixture.state(far).isSkipping(now), "Setup: the two do not skip");
            // Where the skip took him.
            StandNullificationEvent.post(caster(helper, near.position()), near.position(), RADIUS, DISABLER);
            helper.assertTrue(KingCrimsonEraseFixture.state(near).isIdle() && KingCrimsonEraseFixture.state(far).isSkipping(now),
                    "the skip in range " + (KingCrimsonEraseFixture.state(near).isIdle() ? "ended" : "runs on")
                            + ", the one out of range " + (KingCrimsonEraseFixture.state(far).isSkipping(now) ? "runs on" : "ended"));
            fixture.succeed();
        }));
    }

    // R773 KC4: another user's prediction whose user is in range is called off; one out of range goes on, and a vision of
    // fate in range stays (only Time Erase and Return to Zero change it)
    @GameTest(template = "empty", timeoutTicks = 120, batch = "rotp_kingcrimson_stand_nullification_epitaph")
    public static void anotherUsersPredictionInRangeIsCalledOff(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-null-ep", 4, 20, 12);
        ServerPlayer user = fixture.user;
        ServerPlayer farUser = fixture.other("kc-null-ep-far", 16.5D, 9.5D);
        fixture.base.tickAsConnection(farUser);
        fixture.base.kingCrimson(farUser, 4);
        ServerPlayer seer = fixture.other("kc-null-ep-seer", 3.5D, 2.5D);
        fixture.base.tickAsConnection(seer);
        helper.runAfterDelay(5, () -> fixture.guarded(() -> {
            FateVisions.Vision vision = FateVisions.begin(new FateVisions.Cluster(List.of(seer), 0.0D, 0), FateVisions.Look.GOLD,
                    FateVisions.Lock.BOUND, 100);
            EpitaphSession own = EpitaphSessions.predict(user, List.of());
            EpitaphSession farOwn = EpitaphSessions.predict(farUser, List.of());
            helper.assertTrue(vision != null && own != null && farOwn != null, "Setup: a prediction or the vision did not begin");
            for (ServerPlayer player : List.of(user, farUser, seer)) {
                KingCrimsonEpitaphFixture.acceptTeleport(player);
            }
            StandNullificationEvent.post(caster(helper, user.position()), user.position(), RADIUS, DISABLER);
            fixture.rule(own.ended() && own.endedAs() == EpitaphEnd.CANCELLED, "the prediction in range ended as " + own.endedAs());
            fixture.rule(!farOwn.ended(), "the prediction out of range ended as " + farOwn.endedAs());
            fixture.rule(vision.running() && vision.walks(seer), "the vision of fate in range "
                    + (vision.running() ? "runs" : "ended") + " and " + (vision.walks(seer) ? "walks" : "let go of") + " its player");
            farOwn.end(EpitaphEnd.CANCELLED);
            vision.end(KingCrimsonAddon.id("nullification_of_a_test"));
            fixture.finish("Another user's prediction in range is called off");
        }));
    }

    // R773 KC5: King Crimson's wounds leave the creatures in range; out of range and the caster's own they stay
    @GameTest(template = "empty", timeoutTicks = 40, batch = "rotp_kingcrimson_stand_nullification_wounds")
    public static void theWoundsOfCreaturesInRangeHeal(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(14, 6);
        Pig near = mob(helper, fixture, EntityType.PIG, 2.5D, 2.5D);
        Pig far = mob(helper, fixture, EntityType.PIG, 11.5D, 2.5D);
        Zombie caster = mob(helper, fixture, EntityType.ZOMBIE, 3.5D, 2.5D);
        List<Mob> all = List.of(near, far, caster);
        for (Mob mob : all) {
            mob.setNoAi(true);
            mob.addEffect(new MobEffectInstance(KingCrimsonAddon.BLEEDING, 400));
            mob.addEffect(new MobEffectInstance(KingCrimsonAddon.GAPING_WOUND, 400));
            mob.addEffect(new MobEffectInstance(KingCrimsonAddon.MANGLED_BODY, 400));
            mob.addEffect(new MobEffectInstance(KingCrimsonAddon.HALF_BLINDNESS_LEFT, 400));
            mob.addEffect(new MobEffectInstance(KingCrimsonAddon.HALF_BLINDNESS_RIGHT, 400));
        }
        helper.runAfterDelay(2, () -> fixture.guarded(() -> {
            StandNullificationEvent.post(caster, near.position(), RADIUS, DISABLER);
            helper.assertTrue(!near.hasEffect(KingCrimsonAddon.BLEEDING) && !near.hasEffect(KingCrimsonAddon.GAPING_WOUND)
                    && !near.hasEffect(KingCrimsonAddon.MANGLED_BODY) && !near.hasEffect(KingCrimsonAddon.HALF_BLINDNESS_LEFT)
                    && !near.hasEffect(KingCrimsonAddon.HALF_BLINDNESS_RIGHT), "a creature in range keeps a wound: "
                            + near.getActiveEffects());
            helper.assertTrue(far.getActiveEffects().size() == 5 && caster.getActiveEffects().size() == 5, "out of range "
                    + far.getActiveEffects().size() + " wounds are left and on the caster " + caster.getActiveEffects().size()
                    + ", not 5 each");
            fixture.succeed();
        }));
    }

    // R773 KC6: the creatures in range dazed by another user's erase think again; out of range, and paused by anything
    // else, they stay paused
    @GameTest(template = "empty", timeoutTicks = 120, batch = "rotp_kingcrimson_stand_nullification_amnesia")
    public static void theAmnesiaOfCreaturesInRangeEnds(GameTestHelper helper) {
        KingCrimsonEraseFixture fixture = new KingCrimsonEraseFixture(helper);
        fixture.floor(16, 8);
        double amnesia = KingCrimsonConfig.TIME_ERASE_AMNESIA_SECONDS.get();
        int longest = KingCrimsonConfig.TIME_ERASE_MAX_SECONDS.get();
        fixture.onClose(() -> {
            KingCrimsonConfig.TIME_ERASE_AMNESIA_SECONDS.set(amnesia);
            KingCrimsonConfig.TIME_ERASE_MAX_SECONDS.set(longest);
        });
        // 2 s at the most and 10 s of daze after a full erase: 20 ticks erased give a daze of 100.
        KingCrimsonConfig.TIME_ERASE_AMNESIA_SECONDS.set(10.0D);
        KingCrimsonConfig.TIME_ERASE_MAX_SECONDS.set(2);
        ServerPlayer eraser = fixture.player("kc-null-daze", 8.5D, 2.0D, 6.5D);
        fixture.kingCrimson(eraser, 4);
        Pig near = mob(helper, fixture, EntityType.PIG, 2.5D, 2.5D);
        Pig far = mob(helper, fixture, EntityType.PIG, 13.5D, 2.5D);
        helper.runAfterDelay(2, () -> fixture.guarded(() -> helper.assertTrue(KingCrimsonTemporalStateService.beginTimeErase(eraser),
                "Setup: the erase did not begin")));
        helper.runAfterDelay(22, () -> fixture.guarded(() -> {
            KingCrimsonTemporalStateService.terminate(eraser);
            helper.assertTrue(MobAiPause.remainingTicks(near) > 20 && MobAiPause.remainingTicks(far) > 20,
                    "Setup: the end of the erase dazed the pigs for " + MobAiPause.remainingTicks(near) + " and "
                            + MobAiPause.remainingTicks(far) + " ticks");
            // Beside the dazed one, after the erase: a pause of something else.
            Pig other = mob(helper, fixture, EntityType.PIG, 3.5D, 2.5D);
            helper.assertTrue(MobAiPause.restart(other, 100), "Setup: the other pig was not paused");
            StandNullificationEvent.post(caster(helper, near.position()), near.position(), RADIUS, DISABLER);
            helper.assertTrue(MobAiPause.remainingTicks(near) == 0, "a creature in range is still dazed for "
                    + MobAiPause.remainingTicks(near) + " ticks");
            helper.assertTrue(MobAiPause.remainingTicks(far) > 20 && MobAiPause.remainingTicks(other) > 90, "the daze out of range"
                    + " has " + MobAiPause.remainingTicks(far) + " ticks left and the other pause in range "
                    + MobAiPause.remainingTicks(other));
            fixture.succeed();
        }));
    }
}
