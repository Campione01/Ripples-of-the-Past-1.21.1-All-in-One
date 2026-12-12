package rotp.addons.scarymonsters.gametest;

import java.util.EnumSet;
import java.util.Set;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.ScaryMonstersService.Made;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.Instinct;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKind.Profile;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.addons.scarymonsters.skill.CostClass;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel.Progress;
import rotp.addons.scarymonsters.skill.MakeDinosaurCosts;
import rotp.addons.scarymonsters.skill.MakeTarget;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Phase L2 (owner 2026-11-25: 「視使用對象不同而消耗不同，同時不同種類的轉化有上限，但可以隨覺悟進化而增加」, design 0.6.4): a conversion
 * costs stamina by its classes, paid when it succeeds; each class has a cap that rises with Resolve, counting the
 * user's live skill dinosaurs; the virus stays free and uncapped.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryCostGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 200;

    private ScaryCostGameTests() {}

    @GameTest(template = "empty", batch = "scary_l_costs", timeoutTicks = 40 + GameTestChunkTickets.WAIT_TICKS)
    public static void costsAndCapsFollowTheClassesAndResolve(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            // a TNT minecart is a medium object, a vehicle and an explosive
            Set<CostClass> cart = MakeDinosaurCosts.classesOf(KindList.OBJECT, ScaryDinosaurType.MEDIUM,
                    EnumSet.of(SourceClass.VEHICLE, SourceClass.EXPLOSIVE), null);
            h.assertTrue(cart.equals(EnumSet.of(CostClass.OBJECT_MEDIUM, CostClass.VEHICLE, CostClass.EXPLOSIVE)),
                    "A TNT minecart does not count as a medium object, a vehicle and an explosive: " + cart);
            h.assertTrue(MakeDinosaurCosts.stamina(cart, false) == 60.0F && MakeDinosaurCosts.stamina(cart, true) == 90.0F,
                    "A TNT minecart does not cost 20 + 10 + 30, half again when uncommon: "
                            + MakeDinosaurCosts.stamina(cart, false) + ", " + MakeDinosaurCosts.stamina(cart, true));
            h.assertTrue(MakeDinosaurCosts.classesOf(KindList.OBJECT, ScaryDinosaurType.SMALL,
                            EnumSet.of(SourceClass.CONTAINER, SourceClass.SLEEPABLE, SourceClass.LIGHT), null)
                            .equals(EnumSet.of(CostClass.OBJECT_SMALL, CostClass.CONTAINER, CostClass.SLEEPABLE)),
                    "A container and a sleepable are not counted, or a light is");
            h.assertTrue(MakeDinosaurCosts.classesOf(KindList.LIVING, ScaryDinosaurType.SMALL,
                            EnumSet.of(SourceClass.MOUNT), null).equals(EnumSet.of(CostClass.LIVING_SMALL))
                            && MakeDinosaurCosts.stamina(EnumSet.of(CostClass.LIVING_LARGE), false) == 60.0F,
                    "A creature's class is not its size's alone");
            DinosaurKind rider = new DinosaurKind(DinosaurKinds.id("test_rider"), KindList.LIVING, Body.FLYING,
                    Set.of(ScaryDinosaurType.LARGE), DinosaurKinds.id("dinosaur_test_rider"), EntityDimensions.scalable(2, 2),
                    1.0D, 1.0D, 1.0D, 0.0D, 1, true, Instinct.NONE, Profile.of(Body.FLYING));
            h.assertTrue(MakeDinosaurCosts.classesOf(KindList.LIVING, ScaryDinosaurType.LARGE, Set.of(), rider)
                            .contains(CostClass.RIDE_FLIGHT)
                            && !MakeDinosaurCosts.classesOf(KindList.LIVING, ScaryDinosaurType.MEDIUM, Set.of(), rider)
                                    .contains(CostClass.RIDE_FLIGHT),
                    "A large rideable flyer is not ride-flight, or a medium one is");
            int[] large = new int[5];
            for (int resolve = 0; resolve <= 4; resolve++) large[resolve] = MakeDinosaurCosts.cap(CostClass.LIVING_LARGE, resolve);
            h.assertTrue(java.util.Arrays.equals(large, new int[]{1, 1, 2, 2, 3})
                            && MakeDinosaurCosts.cap(CostClass.LIVING_SMALL, 0) == 4 && MakeDinosaurCosts.cap(CostClass.LIVING_SMALL, 4) == 8
                            && MakeDinosaurCosts.cap(CostClass.OBJECT_MEDIUM, 0) == 3 && MakeDinosaurCosts.cap(CostClass.OBJECT_MEDIUM, 4) == 7
                            && MakeDinosaurCosts.cap(CostClass.VEHICLE, 4) == 4
                            && MakeDinosaurCosts.cap(CostClass.RIDE_FLIGHT, 3) == 1 && MakeDinosaurCosts.cap(CostClass.RIDE_FLIGHT, 4) == 2,
                    "The caps do not rise with Resolve as the table says: large " + java.util.Arrays.toString(large));
            h.assertTrue(MakeDinosaurCosts.nextRise(CostClass.LIVING_LARGE, 0) == 2 && MakeDinosaurCosts.nextRise(CostClass.LIVING_LARGE, 2) == 4
                            && MakeDinosaurCosts.nextRise(CostClass.LIVING_LARGE, 4) == -1,
                    "The next Resolve that raises a cap is wrong");
            LOGGER.info("R773_SCARY_L_COSTS_PASS");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_l_caps", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aUserMayHaveAsManyAsHisResolveAllowsAndPaysOnSuccess(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "LCaps");
            StandPower power = StandPower.get(f.owner);
            int resolve = power != null ? power.getResolveLevel() : 0;
            try {
                h.assertTrue(power != null, "fixture: the owner has no Stand power");
                power.setResolveLevel(0);
                Cow first = large(f, f.at(2.0D, 0.0D, 0.0D));
                ScaryMakeDinosaurGameTests.aim(f, first.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.CREATURE
                                && MakeDinosaurCosts.used(f.owner, CostClass.LIVING_LARGE) == 1,
                        "The first large creature was not made or not counted");
                ScaryDinosaurEntity made = f.dinosaurFrom(first);
                Cow second = large(f, f.at(-2.0D, 0.0D, 0.0D));
                ScaryMakeDinosaurGameTests.aim(f, second.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.CAP && second.isAlive(),
                        "A second large creature went over the cap of 1 at Resolve 0");
                power.setResolveLevel(2);
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.CREATURE
                                && MakeDinosaurCosts.used(f.owner, CostClass.LIVING_LARGE) == 2,
                        "Resolve 2 did not allow a second large creature");
                h.assertTrue(ScaryMonstersService.cureDinosaur(made) && MakeDinosaurCosts.used(f.owner, CostClass.LIVING_LARGE) == 1,
                        "A dinosaur that turned back still counts");
                // the virus is free and uncapped: its dinosaurs never count
                Cow virus = large(f, f.at(0.0D, 0.0D, -2.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), virus);
                h.assertTrue(virus.isRemoved() && MakeDinosaurCosts.used(f.owner, CostClass.LIVING_LARGE) == 1,
                        "A virus dinosaur counted against the skill's cap");
                // paid by its class when it succeeds: a medium creature, 30
                Cow medium = f.mob(EntityType.COW, f.at(0.0D, 0.0D, 2.0D));
                maxHealth(medium, 20.0F);
                medium.setHealth(5.0F);
                ScaryMakeDinosaurGameTests.aim(f, medium.getBoundingBox().getCenter());
                h.assertTrue(MakeDinosaurChannel.start(f.owner), "fixture: no channel on the medium cow");
                h.assertTrue(MakeDinosaurChannel.active(f.owner).cost() == 30.0F,
                        "A medium creature does not cost 30: " + MakeDinosaurChannel.active(f.owner).cost());
                float stamina = power.getStamina();
                Progress progress = Progress.RUNNING;
                for (int tick = 0; tick < 200 && progress == Progress.RUNNING; tick++) progress = MakeDinosaurChannel.tick(f.owner);
                h.assertTrue(progress == Progress.DONE && medium.isRemoved(), "fixture: the medium channel did not finish");
                h.assertTrue(power.isStaminaInfinite()
                                || Math.abs(stamina - power.getStamina() - power.getStaminaCostShare(30.0F)) < 0.01F,
                        "The conversion was not paid by its class: " + stamina + " -> " + power.getStamina());
                // an object counts too, against each class it belongs to
                net.minecraft.core.BlockPos chest = net.minecraft.core.BlockPos.containing(f.at(2.0D, 0.0D, 2.5D));
                f.level.setBlock(chest, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
                ScaryMakeDinosaurGameTests.aim(f, net.minecraft.world.phys.Vec3.atCenterOf(chest));
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.OBJECT
                                && MakeDinosaurCosts.used(f.owner, CostClass.OBJECT_MEDIUM) == 1
                                && MakeDinosaurCosts.used(f.owner, CostClass.CONTAINER) == 1,
                        "A chest dinosaur did not count as a medium object and a container");
                // a class filled while a channel ran stops it at its end: nothing made, nothing paid
                power.setResolveLevel(0);
                Cow third = f.mob(EntityType.COW, f.at(2.0D, 0.0D, -1.5D));
                maxHealth(third, 20.0F);
                third.setHealth(5.0F);
                ScaryMakeDinosaurGameTests.aim(f, third.getBoundingBox().getCenter());
                h.assertTrue(MakeDinosaurChannel.start(f.owner), "fixture: no channel on the third cow");
                Cow fourth = f.mob(EntityType.COW, f.at(-2.5D, 0.0D, 2.5D));
                maxHealth(fourth, 20.0F);
                fourth.setHealth(5.0F);
                ScaryMakeDinosaurGameTests.aim(f, fourth.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.CREATURE
                                && MakeDinosaurCosts.used(f.owner, CostClass.LIVING_MEDIUM) == 2,
                        "fixture: the fourth cow did not fill the medium class");
                ScaryMakeDinosaurGameTests.aim(f, third.getBoundingBox().getCenter());
                float before = power.getStamina();
                progress = Progress.RUNNING;
                for (int tick = 0; tick < 200 && progress == Progress.RUNNING; tick++) progress = MakeDinosaurChannel.tick(f.owner);
                h.assertTrue(progress == Progress.BROKEN && third.isAlive() && power.getStamina() == before,
                        "A channel ended over its class's cap: " + progress);
                f.level.setBlock(chest, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                LOGGER.info("R773_SCARY_L_CAPS_PASS");
            }
            finally {
                if (power != null) power.setResolveLevel(resolve);
                MakeDinosaurChannel.forget(f.owner);
                f.close();
            }
            h.succeed();
        });
    }

    /** Phase L3: the numbers the user's screens show - each class's cost and count, and the channel's line. */
    @GameTest(template = "empty", batch = "scary_l_screens", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theScreensAreToldTheCostsAndTheChannel(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "LScreens");
            StandPower power = StandPower.get(f.owner);
            int resolve = power != null ? power.getResolveLevel() : 0;
            try {
                h.assertTrue(power != null, "fixture: the owner has no Stand power");
                power.setResolveLevel(1);
                var chicken = f.mob(EntityType.CHICKEN, f.at(2.0D, 0.0D, 0.0D));
                ScaryMakeDinosaurGameTests.aim(f, chicken.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.makeDinosaur(f.owner) == Made.CREATURE, "fixture: the chicken was not made");
                var costs = rotp.addons.scarymonsters.network.MakeDinosaurCostsPayload.of(f.owner);
                var small = costs.lines().get(CostClass.LIVING_SMALL);
                var large = costs.lines().get(CostClass.LIVING_LARGE);
                h.assertTrue(costs.lines().size() == CostClass.values().length
                                && small.cost() == 15.0F && small.used() == 1 && small.cap() == 5 && small.nextRise() == 2
                                && large.cost() == 60.0F && large.used() == 0 && large.cap() == 1 && large.nextRise() == 2,
                        "The Choose Dinosaur screen is not told the classes' costs, counts and caps: " + costs.lines());
                var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),
                        f.level.registryAccess());
                rotp.addons.scarymonsters.network.MakeDinosaurCostsPayload.STREAM_CODEC.encode(buffer, costs);
                h.assertTrue(rotp.addons.scarymonsters.network.MakeDinosaurCostsPayload.STREAM_CODEC.decode(buffer)
                                .lines().equals(costs.lines()) && buffer.readableBytes() == 0,
                        "The costs changed on their way to the client");
                Cow medium = f.mob(EntityType.COW, f.at(-2.0D, 0.0D, 0.0D));
                maxHealth(medium, 20.0F);
                medium.setHealth(5.0F);
                ScaryMakeDinosaurGameTests.aim(f, medium.getBoundingBox().getCenter());
                h.assertTrue(MakeDinosaurChannel.start(f.owner), "fixture: no channel on the medium cow");
                var status = MakeDinosaurChannel.status(f.owner);
                // A-HUD: the line goes to the action bar as the server builds it
                var line = net.minecraft.network.chat.Component.translatable("scary_monsters.make_dinosaur.channel_line",
                        net.minecraft.network.chat.Component.translatable(CostClass.LIVING_MEDIUM.translationKey()), 30, 0, 3);
                h.assertTrue(status.equals(new rotp.addons.scarymonsters.network.ChannelPayload(20, line)),
                        "The channel's line is not its class, cost and count against the cap: " + status);
                buffer.clear();
                rotp.addons.scarymonsters.network.ChannelPayload.STREAM_CODEC.encode(buffer, status);
                h.assertTrue(rotp.addons.scarymonsters.network.ChannelPayload.STREAM_CODEC.decode(buffer).equals(status)
                                && buffer.readableBytes() == 0,
                        "The channel changed on its way to the client");
                MakeDinosaurChannel.stop(f.owner, MakeDinosaurChannel.Broken.RELEASED);
                h.assertTrue(MakeDinosaurChannel.status(f.owner).totalTicks() == 0, "A stopped channel still shows");
                LOGGER.info("R773_SCARY_L_SCREENS_PASS");
            }
            finally {
                if (power != null) power.setResolveLevel(resolve);
                MakeDinosaurChannel.forget(f.owner);
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_make_stamina", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void conversionRequiresEnoughStaminaToStart(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "MakeStart")) {
                var cow = f.mob(EntityType.COW, f.at(2.0D, 0.0D, 0.0D));
                maxHealth(cow, 20.0F);
                cow.setHealth(5.0F);
                ScaryMakeDinosaurGameTests.aim(f, cow.getBoundingBox().getCenter());
                float shortOfCost = f.power.getStaminaCostShare(30.0F) * 0.5F;
                f.power.setStamina(shortOfCost);
                try {
                    h.assertTrue(!f.power.isStaminaInfinite(), "The survival fixture has infinite stamina");
                    h.assertTrue(!MakeDinosaurChannel.start(f.owner) && MakeDinosaurChannel.active(f.owner) == null
                                    && cow.isAlive() && f.power.getStamina() == shortOfCost,
                            "The channel started without the scaled stamina cost");

                    f.owner.setGameMode(GameType.CREATIVE);
                    h.assertTrue(MakeDinosaurChannel.start(f.owner), "Infinite stamina did not permit conversion");
                    MakeDinosaurChannel.forget(f.owner);
                    f.owner.setGameMode(GameType.SURVIVAL);
                    f.power.setStamina(shortOfCost);
                    f.owner.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 100));
                    h.assertTrue(MakeDinosaurChannel.start(f.owner), "Active Resolve did not permit conversion");
                } finally {
                    MakeDinosaurChannel.forget(f.owner);
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_make_stamina", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void conversionRechecksStaminaJustBeforeItChangesTheSource(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "MakeFinish")) {
                var cow = f.mob(EntityType.COW, f.at(2.0D, 0.0D, 0.0D));
                maxHealth(cow, 20.0F);
                cow.setHealth(5.0F);
                ScaryMakeDinosaurGameTests.aim(f, cow.getBoundingBox().getCenter());
                f.power.setStamina(f.power.getMaxStamina());
                try {
                    h.assertTrue(MakeDinosaurChannel.start(f.owner), "The fixture channel did not start");
                    int duration = MakeDinosaurChannel.active(f.owner).total();
                    for (int tick = 1; tick < duration; tick++) {
                        h.assertTrue(MakeDinosaurChannel.tick(f.owner) == Progress.RUNNING, "The fixture ended early");
                    }
                    float remaining = f.power.getStaminaCostShare(30.0F) * 0.5F;
                    f.power.setStamina(remaining);
                    h.assertTrue(MakeDinosaurChannel.tick(f.owner) == Progress.BROKEN
                                    && cow.isAlive() && f.dinosaurs().isEmpty() && f.power.getStamina() == remaining,
                            "A channel committed or charged stamina after its stamina fell short");
                } finally {
                    MakeDinosaurChannel.forget(f.owner);
                }
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_make_targets", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aDinosaurAndABossHaveTheirOwnConversionRefusals(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "MakeRefusal")) {
                var dinosaur = ScaryInstinctGameTests.made(f, EntityType.CHICKEN, "compsognathus", f.at(2, 0, 0));
                ScaryMakeDinosaurGameTests.aim(f, dinosaur.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.aim(f.owner, 3) instanceof MakeTarget.Refused refused
                                && "ALREADY_DINOSAUR".equals(refused.made().name()),
                        "Make Dinosaur did not distinguish an existing dinosaur from a boss");

                var boss = f.mob(EntityType.WARDEN, f.at(-2, 0, 0));
                ScaryMakeDinosaurGameTests.aim(f, boss.getBoundingBox().getCenter());
                h.assertTrue(ScaryMonstersService.aim(f.owner, 3) instanceof MakeTarget.Refused refused
                                && refused.refusal() != null
                                && "scary_monsters.make_dinosaur.refused.boss".equals(refused.refusal().translationKey()),
                        "Make Dinosaur lost the boss-specific refusal");
            }
            h.succeed();
        });
    }

    private static Cow large(Fixture f, net.minecraft.world.phys.Vec3 at) {
        Cow cow = f.mob(EntityType.COW, at);
        maxHealth(cow, 120.0F);
        cow.setHealth(30.0F);
        return cow;
    }

    private static void maxHealth(LivingEntity entity, float maximum) {
        entity.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maximum);
        entity.setHealth(maximum);
    }
}
