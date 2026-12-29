package rotp.addons.softandwet.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetTuning;
import rotp.addons.softandwet.entity.GoBeyondEntity;
import rotp.addons.softandwet.gametest.SoftAndWetGameTests.User;
import rotp.addons.thehand.TheHandAddon;
import rotp.addons.thehand.ability.TheHandCombat;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.HoleRecallTransit;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.state.HoleControl;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.entity.EntityStandType;

@GameTestHolder(SoftAndWetAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoBeyondSpinGameTests {
    private GoBeyondSpinGameTests() {}

    @GameTest(template = "empty")
    public static void bubbleCrossesCarriersAndClearsThroughAnInvulnerableStand(GameTestHelper test) {
        test.assertTrue(ModList.get().isLoaded("rotp_t"), "Missing Tusk for the flight test");
        try (User shooter = new User(test); User victim = new User(test)) {
            victim.player.setPos(shooter.player.position().add(0, 0, 7));
            Spin.flight(test, shooter, victim);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void aShotNailDoesNotSlipThroughTheBubble(GameTestHelper test) {
        test.assertTrue(ModList.get().isLoaded("rotp_t"), "Missing Tusk for the flight test");
        try (User shooter = new User(test); User victim = new User(test)) {
            victim.player.setPos(shooter.player.position().add(0, 0, 14));
            Spin.nails(test, shooter, victim);
        }
        test.succeed();
    }

    @GameTest(template = "empty")
    public static void theHandAndGoBeyondLeaveHoleTravelIntact(GameTestHelper test) {
        test.assertTrue(ModList.get().isLoaded("rotp_t") && ModList.get().isLoaded("rotp_the_hand"),
                "Missing Tusk or The Hand for the travel test");
        try (User shooter = new User(test); User traveller = new User(test); User hand = new User(test)) {
            shooter.player.setPos(traveller.player.position().add(0, 0, -7));
            hand.player.setPos(traveller.player.position().add(2, 0, 0));
            Spin.travel(test, shooter, traveller, hand);
        }
        test.succeed();
    }

    private static final class Spin {
        static void flight(GameTestHelper test, User shooter, User victim) {
            give(test, victim, TuskAddon.TUSK.get());
            TuskAddon.state(victim.player).restoreActForMigration(TuskAddon.ACT_4);
            test.assertTrue(TuskAddon.TUSK.get().summon(victim.player, victim.power), "Could not summon ACT4");
            var stand = victim.power.getSummonedStandEntity();
            stand.setPos(victim.player.position());
            stand.setInvulnerable(true);
            victim.player.setInvulnerable(true);
            float health = victim.player.getHealth();
            GoBeyondEntity bubble = launch(test, shooter, stand);
            Vec3 point = bubble.position().lerp(stand.getEyePosition(), 0.25);
            var hit = new BlockHitResult(point, Direction.UP, BlockPos.containing(point).below(), false);
            var nail = new NailEntity(victim.player, victim.level);
            nail.setInfiniteNail(true, true);
            nail.setPos(point);
            var ordinary = new NailEntity(victim.player, victim.level);
            ordinary.setPos(point);
            var hole = new NailHoleEntity(victim.player, hit, true);
            hole.setAct4(true);
            var plain = new NailHoleEntity(victim.player, hit, false);
            plain.setAct4(false);
            List<Entity> carriers = List.of(nail, ordinary, hole, plain);
            try {
                for (Entity carrier : carriers) {
                    test.assertTrue(victim.level.addFreshEntity(carrier), "Could not add " + carrier);
                }
                InfiniteSpinEffect.applyNail(victim.player, shooter.player, true);
                test.assertTrue(stand.hasEffect(TuskAddon.INFINITE_SPIN), "Missing rotation on ACT4");
                advance(bubble, SoftAndWetTuning.GO_BEYOND_ARM_TICKS - 1);
                test.assertTrue(nail.isRemoved() && hole.isRemoved() && !ordinary.isRemoved() && !plain.isRemoved()
                        && !bubble.isRemoved() && TuskSpinApi.isInfiniteSpinning(victim.player),
                        "Go Beyond must cross only the spin carriers before it can hit");
                advance(bubble, 30);
                test.assertTrue(bubble.isRemoved() && victim.player.getHealth() == health
                        && !TuskSpinApi.isInfiniteSpinning(victim.player) && !stand.hasEffect(TuskAddon.INFINITE_SPIN),
                        "An unharmed Stand and its user kept the rotation");
            } finally {
                TuskSpinApi.clearInfiniteSpin(victim.player);
                carriers.stream().filter(carrier -> !carrier.isRemoved()).forEach(Entity::discard);
            }
        }

        static void nails(GameTestHelper test, User shooter, User victim) {
            give(test, victim, TuskAddon.TUSK.get());
            TuskAddon.state(victim.player).restoreActForMigration(TuskAddon.ACT_4);
            // The nail flies 3.3 blocks a tick, so where the two meet within one hangs on where it was shot from.
            for (double distance = 3.5; distance < 7; distance += 0.4) {
                meet(test, shooter, victim, distance);
            }
        }

        private static void meet(GameTestHelper test, User shooter, User victim, double distance) {
            GoBeyondEntity bubble = launch(test, shooter, victim.player);
            advance(bubble, 8);
            Vec3 way = bubble.getDeltaMovement().normalize();
            var nail = new NailEntity(victim.player, victim.level);
            nail.setInfiniteNail(true, true);
            nail.moveTo(bubble.position().add(way.scale(distance)));
            nail.shoot(-way.x, -way.y, -way.z, Act2Nails.speed(Act2Nails.FULL_CHARGE), 0);
            try {
                test.assertTrue(victim.level.addFreshEntity(nail), "Could not shoot the nail");
                while (!nail.isRemoved() && nail.position().subtract(bubble.position()).dot(way) > 0) {
                    nail.setOldPosAndRot();
                    nail.tickCount++;
                    nail.tick();
                    test.assertTrue(!nail.isRemoved(), "The nail ended before the bubble met it, shot from " + distance);
                    advance(bubble, bubble.tickCount + 1);
                }
                test.assertTrue(nail.isRemoved() && !bubble.isRemoved() && !TuskSpinApi.isInfiniteSpinning(shooter.player),
                        "The nail slipped through the bubble, shot from " + distance);
            } finally {
                nail.discard();
                bubble.discard();
            }
        }

        static void travel(GameTestHelper test, User shooter, User traveller, User hand) {
            give(test, traveller, TuskAddon.TUSK.get());
            var state = TuskAddon.state(traveller.player);
            state.restoreActForMigration(TuskAddon.ACT_3);
            test.assertTrue(TuskAddon.TUSK.get().summon(traveller.player, traveller.power), "Could not summon ACT3");
            give(test, hand, TheHandAddon.THE_HAND.get());
            test.assertTrue(TheHandAddon.THE_HAND.get().summon(hand.player, hand.power), "Could not summon The Hand");
            var sweep = hand.power.getSummonedStandEntity();
            var control = state.holes();
            BlockPos floor = traveller.player.blockPosition().below();
            var previous = traveller.level.getBlockState(floor);
            traveller.level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            traveller.player.setOnGround(true);
            traveller.player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            traveller.player.setHealth(100);
            NailHoleEntity hole = null;
            try {
                test.assertTrue(control.startSelf(), "Could not enter the hole");
                var body = control.projection();
                hole = control.hole();
                var entry = control.entryHole();
                test.assertTrue(body != null && hole != null && entry != null, "Incomplete hole travel");
                InfiniteSpinEffect.applyNail(traveller.player, shooter.player, true);
                sweep.setPos(hole.position());
                TheHandCombat.eraseSweep(sweep, 1, 0);
                test.assertTrue(!hole.isRemoved() && !entry.isRemoved() && !body.isRemoved()
                        && TuskSpinApi.isInfiniteSpinning(traveller.player), "The Hand broke travel or cured the user");
                GoBeyondEntity bubble = launch(test, shooter, body);
                advance(bubble, 30);
                test.assertTrue(bubble.isRemoved() && !TuskSpinApi.isInfiniteSpinning(traveller.player)
                        && control.active() && !hole.isRemoved() && !entry.isRemoved() && !body.isRemoved(),
                        "Go Beyond must clear the projected user's rotation without breaking travel");
                sweep.setPos(hand.player.position());
                for (int i = 0; i < 12; i++) control.tick();
                Vec3 exit = HoleControl.exitPosition(traveller.player, hole);
                control.input(Vec3.ZERO, Direction.UP, control.look(), true, false);
                control.tick();
                control.finishServerTick();
                test.assertTrue(control.isWarping(), "The user could not start leaving the hole");
                for (int i = 0; i < HoleRecallTransit.IN_TICKS; i++) control.finishServerTick();
                test.assertTrue(!control.active() && body.isRemoved() && entry.isRemoved() && !hole.isControlled()
                        && traveller.player.position().distanceToSqr(exit) < 1.0E-6, "The user did not emerge normally");
            } finally {
                control.stop(true);
                if (hole != null) hole.discard();
                TuskSpinApi.clearInfiniteSpin(traveller.player);
                traveller.level.setBlockAndUpdate(floor, previous);
            }
        }

        private static void give(GameTestHelper test, User user, EntityStandType type) {
            test.assertTrue(StandPowerTransitions.extract(user.power, SoftAndWetAddon.SOFT_AND_WET.getId()).status()
                    == StandPowerTransitions.Status.APPLIED, "Could not release the fixture Stand");
            test.assertTrue(StandPowerTransitions.insert(user.power, new StandInstance(type)).status()
                    == StandPowerTransitions.Status.APPLIED, "Could not grant " + type);
            user.power.setResolveLevel(4);
            user.power.setStamina(user.power.getMaxStamina());
        }

        private static GoBeyondEntity launch(GameTestHelper test, User shooter, LivingEntity target) {
            var bubble = new GoBeyondEntity(SoftAndWetAddon.GO_BEYOND.get(), shooter.level);
            bubble.launch(shooter.player, target);
            test.assertTrue(shooter.level.addFreshEntity(bubble), "Could not launch Go Beyond");
            return bubble;
        }

        private static void advance(GoBeyondEntity bubble, int until) {
            while (!bubble.isRemoved() && bubble.tickCount < until) {
                bubble.tickCount++;
                bubble.tick();
            }
        }
    }
}
