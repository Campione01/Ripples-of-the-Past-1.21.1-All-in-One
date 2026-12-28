package rotp.addons.twoh.overwrite.taken;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.locale.Language;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.CaveSpider;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.RealityOverwriteEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.core.api.damage.LimitBreakingHits;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import rotp.core.util.functions.DamageUtil;

/** Which damage is one blow, whose it is, and what it is called. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TakenHitGameTests {
    static final String BATCH = "twohTakenHit";
    static final ResourceLocation TEST = TheWorldOverHeavenAddon.id("hit_taken_test");
    private static final short ATTACK = 93;

    private TakenHitGameTests() {}

    static void scene(GameTestHelper helper, Consumer<Body> test) {
        try (var victim = new Body(helper, "HitTaken", 0)) {
            victim.stand(TheWorldOverHeavenAddon.TWOH.get());
            test.accept(victim);
        }
        helper.succeed();
    }

    static void same(GameTestHelper helper, double actual, double expected, String what) {
        helper.assertTrue(Math.abs(actual - expected) < 0.011, what + ": expected " + expected + ", got " + actual);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitIsNamedAndMeasuredAndItsReturnKeepsEverythingElse(GameTestHelper helper) {
        scene(helper, victim -> {
            var first = victim.foe("First");
            var second = victim.foe("Second");
            float full = victim.getHealth();
            float taken = victim.hitBy(first);
            var view = victim.offered();
            helper.assertTrue(taken > 1.5F && view.hits() == 1 && view.kind() == HitKind.BLOW && !view.paused()
                    && view.who().equals(Optional.of(first.getDisplayName())) && view.what().equals(HitKind.BLOW.words()),
                    "The blow is not told as it was: " + view);
            same(helper, view.taken(), taken, "Points taken");
            same(helper, view.back(), taken, "Points that come back");
            helper.assertValueEqual(view.ticksLeft(), TakenHitRules.current().windowTicks() - 1, "Ticks left after one tick");

            helper.assertTrue(TakenHits.hold(victim, view.id()).isPresent(), "The blow on offer could not be held");
            victim.pass(20);
            float later = victim.hitBy(second);
            victim.heal(1);
            helper.assertValueEqual(victim.offered().id(), view.id(), "A new blow replaced the held one");
            var result = TakenHits.undo(victim).orElseThrow();
            same(helper, result.points(), taken, "Points given back");
            helper.assertValueEqual(result.price(), view.price(), "Price of what came back");
            same(helper, victim.getHealth(), full - later + 1, "Health with the later blow and the healing kept");

            var next = victim.offered();
            helper.assertTrue(next.who().equals(Optional.of(second.getDisplayName())), "The later blow is not on offer");
            TakenHits.undo(victim).orElseThrow();
            same(helper, victim.getHealth(), full, "Health never rises above what it was before the blow");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitThatHealedAlreadyIsNoOffer(GameTestHelper helper) {
        scene(helper, victim -> {
            victim.setHealth(10);
            victim.pass(1);
            victim.hitBy(victim.foe("First"));
            victim.heal(8);
            float now = victim.getHealth();
            helper.assertTrue(now > 10 && TakenHits.offer(victim).isEmpty() && TakenHits.undo(victim).isEmpty(),
                    "A blow with nothing left to give back is on offer");
            same(helper, victim.getHealth(), now, "Health after an empty write");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitsOfOneAttackerJoinWithinHalfASecond(GameTestHelper helper) {
        scene(helper, victim -> {
            var foe = victim.foe("First");
            float full = victim.getHealth();
            victim.hitBy(foe);
            victim.pass(9);
            victim.hitBy(foe);
            helper.assertValueEqual(victim.offered().hits(), 2, "Hits ten ticks apart");
            same(helper, victim.offered().taken(), full - victim.getHealth(), "Points of both hits");
            victim.pass(10);
            float last = victim.hitBy(foe);
            helper.assertValueEqual(victim.offered().hits(), 1, "A hit eleven ticks later is a blow of its own");
            same(helper, victim.offered().taken(), last, "Points of the later blow");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitsOfTwoAttackersStayApartAndTheOlderIsOver(GameTestHelper helper) {
        scene(helper, victim -> {
            victim.body(100);
            var first = victim.foe("First");
            var second = victim.foe("Second");
            float mine = victim.hitBy(first);
            victim.hitBy(second);
            mine += victim.hitBy(first);
            var view = victim.offered();
            helper.assertTrue(view.hits() == 2 && view.who().equals(Optional.of(first.getDisplayName())),
                    "Two attackers at once were mixed: " + view);
            same(helper, view.taken(), mine, "Points of one attacker");
            float before = victim.getHealth();
            TakenHits.undo(victim).orElseThrow();
            same(helper, victim.getHealth(), before + mine, "Health after the newest blow");
            helper.assertTrue(TakenHits.offer(victim).isEmpty() && TakenHits.undo(victim).isEmpty(),
                    "A blow was used twice, or an older one came back on offer");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitCoversAWholeStandBarrage(GameTestHelper helper) {
        for (var type : List.of(ModStands.STAR_PLATINUM.get(), TheWorldOverHeavenAddon.TWOH.get())) {
            try (var victim = new Body(helper, "HitTaken", 0); var attacker = new Body(helper, "HitTakenFoe", 0)) {
                victim.stand(TheWorldOverHeavenAddon.TWOH.get());
                victim.body(1000);
                attacker.stand(type);
                attacker.barrage(victim, 14);
                var view = victim.offered();
                helper.assertTrue(view.hits() > 3 && view.kind() == HitKind.STAND && view.what().getString().equals("Punch Barrage")
                        && view.who().equals(Optional.of(attacker.getDisplayName())), type.getId() + " barrage: " + view);
                same(helper, view.taken(), 1000 - victim.getHealth(), type.getId() + " barrage points");
                TakenHits.undo(victim).orElseThrow();
                same(helper, victim.getHealth(), 1000, type.getId() + " barrage taken back");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenMoveWithoutAPlainNameGoesByItsStandsName(GameTestHelper helper) {
        scene(helper, victim -> {
            try (var attacker = new Body(helper, "HitTakenFoe", 0)) {
                var type = ModStands.STAR_PLATINUM.get();
                var fist = attacker.summon(type);
                var power = StandPower.get(attacker);
                String stand = type.getName(power).getString();
                for (String move : List.of("grab_uppercut", "time_stop")) {
                    victim.invulnerableTime = 0;
                    attacker.fights(() -> PowerAbilityScope.run(attacker, PowerClass.STAND, type.getId().withSuffix("/" + move),
                            () -> victim.hurt(DamageUtil.make(victim.serverLevel(), ModDamageTypes.STAND_ATTACK, fist, attacker), 4)));
                    victim.pass(1);
                    String text = Language.getInstance().getOrDefault(power.getMoveset().getAbility(move).getTranslationKey(), stand);
                    helper.assertTrue(move.equals("time_stop") == text.contains("%s"), "Setup: the text of " + move + " is " + text);
                    helper.assertValueEqual(victim.offered().what().getString(), text.contains("%s") ? stand : text, "Name of " + move);
                }
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitOnTheStandIsItsUsersBlow(GameTestHelper helper) {
        scene(helper, victim -> {
            victim.body(200);
            try (var attacker = new Body(helper, "HitTakenFoe", 0)) {
                var fist = attacker.summon(ModStands.STAR_PLATINUM.get());
                var stand = victim.summon(TheWorldOverHeavenAddon.TWOH.get());
                victim.pass(1);
                attacker.fights(() -> stand.hurt(DamageUtil.make(victim.serverLevel(), ModDamageTypes.STAND_ATTACK, fist, attacker), 60));
                victim.pass(1);
                var view = victim.offered();
                helper.assertTrue(victim.getHealth() < 200 && view.kind() == HitKind.STAND
                        && view.who().equals(Optional.of(attacker.getDisplayName()))
                        && view.what().equals(ModStands.STAR_PLATINUM.get().getName(StandPower.get(attacker))), "Passed on: " + view);
                TakenHits.undo(victim).orElseThrow();
                same(helper, victim.getHealth(), 200, "Health after the damage that the Stand passed on");
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBurningArrowIsOneBlowWithItsFire(GameTestHelper helper) {
        scene(helper, victim -> {
            var archer = victim.foe(EntityType.SKELETON, "Archer");
            float full = victim.getHealth();
            var arrow = new Arrow(victim.serverLevel(), archer, new ItemStack(Items.ARROW), null);
            arrow.setPos(victim.position().add(0, 1, -2));
            arrow.igniteForSeconds(100);
            arrow.shoot(0, 0, 1, 1.6F, 0);
            for (int tick = 0; tick < 5 && !arrow.isRemoved(); tick++) arrow.tick();
            victim.pass(1);
            float shot = victim.offered().taken();
            helper.assertTrue(shot > 0 && victim.getRemainingFireTicks() > 40, "The burning arrow did not land");
            victim.live(45);
            var view = victim.offered();
            helper.assertTrue(view.hits() == 1 && view.kind() == HitKind.ARROW && view.taken() >= shot + 2
                    && view.who().equals(Optional.of(archer.getDisplayName())) && view.what().equals(arrow.getName()),
                    "The fire of the arrow is not part of its blow: " + view);
            helper.assertValueEqual(view.ticksLeft(), TakenHitRules.current().windowTicks() - 46, "Burning began the time anew");
            TakenHits.undo(victim).orElseThrow();
            same(helper, victim.getHealth(), full, "Health after arrow and fire");
            helper.assertTrue(victim.getRemainingFireTicks() <= 0, "The arrow's fire still burns");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenFireOfNobodyIsItsOwnBlow(GameTestHelper helper) {
        scene(helper, victim -> {
            float full = victim.getHealth();
            victim.igniteForSeconds(5);
            victim.live(25);
            var view = victim.offered();
            helper.assertTrue(view.kind() == HitKind.FIRE && view.who().isEmpty() && view.taken() >= 2, "Fire alone: " + view);
            TakenHits.undo(victim).orElseThrow();
            same(helper, victim.getHealth(), full, "Health after the fire");
            helper.assertTrue(victim.getRemainingFireTicks() <= 0, "The fire still burns");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenPoisonBelongsToTheBiteThatBroughtIt(GameTestHelper helper) {
        scene(helper, victim -> {
            float full = victim.getHealth();
            float bite = victim.hitBy(victim.foe(EntityType.CAVE_SPIDER, "Spider"));
            helper.assertTrue(victim.hasEffect(MobEffects.POISON), "The spider did not poison");
            victim.live(60);
            var view = victim.offered();
            helper.assertTrue(view.hits() == 1 && view.kind() == HitKind.BLOW && view.taken() >= bite + 2, "Bite and poison: " + view);
            helper.assertValueEqual(view.ticksLeft(), TakenHitRules.current().windowTicks() - 61, "The poison began the time anew");
            TakenHits.undo(victim).orElseThrow();
            same(helper, victim.getHealth(), full, "Health after bite and poison");
            helper.assertFalse(victim.hasEffect(MobEffects.POISON), "The poison of the bite goes on");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenPoisonOfAnOlderBlowDoesNotReplaceTheNewer(GameTestHelper helper) {
        scene(helper, victim -> {
            victim.hitBy(victim.foe(EntityType.CAVE_SPIDER, "Spider"));
            victim.live(12);
            var foe = victim.foe("Second");
            float taken = victim.hitBy(foe);
            float after = victim.getHealth();
            victim.live(60);
            var view = victim.offered();
            helper.assertTrue(victim.getHealth() < after && view.who().equals(Optional.of(foe.getDisplayName())),
                    "Older poison replaced the newer blow: " + view);
            same(helper, view.taken(), taken, "The newer blow got the points of the older poison");
            float poisoned = victim.getHealth();
            TakenHits.undo(victim).orElseThrow();
            same(helper, victim.getHealth(), poisoned + taken, "Only the newer blow comes back");
            helper.assertTrue(victim.hasEffect(MobEffects.POISON), "The older blow's poison ended with the newer blow");

            victim.live(30);
            var alone = victim.offered();
            helper.assertTrue(alone.kind() == HitKind.EFFECT && alone.what().equals(MobEffects.POISON.value().getDisplayName()),
                    "Poison without a blow of its own: " + alone);
            TakenHits.undo(victim).orElseThrow();
            helper.assertFalse(victim.hasEffect(MobEffects.POISON), "Poison that was taken back goes on");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenBlowsTakenBackInTurnLeaveNothingOfEither(GameTestHelper helper) {
        scene(helper, victim -> {
            victim.body(100);
            var first = victim.foe(EntityType.CAVE_SPIDER, "First");
            var second = victim.foe(EntityType.CAVE_SPIDER, "Second");
            Consumer<LivingDamageEvent.Post> burden = event -> {
                if (event.getEntity() != victim || !(event.getSource().getEntity() instanceof CaveSpider)) return;
                victim.igniteForSeconds(5);
                victim.getFoodData().setFoodLevel(victim.getFoodData().getFoodLevel() - 3);
            };
            NeoForge.EVENT_BUS.addListener(burden);
            try {
                victim.hitBy(first);
                TakenHits.hold(victim, victim.offered().id()).orElseThrow();
                victim.live(15);
                victim.hitBy(second);
            } finally {
                NeoForge.EVENT_BUS.unregister(burden);
            }
            helper.assertValueEqual(victim.getFoodData().getFoodLevel(), 11, "Food after both blows");
            TakenHits.undo(victim).orElseThrow();
            helper.assertTrue(victim.hasEffect(MobEffects.POISON) && victim.getRemainingFireTicks() > 0
                    && victim.getFoodData().getFoodLevel() == 14, "The first write took something of the later blow along");
            victim.pass(1);
            TakenHits.undo(victim).orElseThrow();
            helper.assertFalse(victim.hasEffect(MobEffects.POISON), "The poison of a blow that never landed came back");
            helper.assertTrue(victim.getRemainingFireTicks() <= 0, "The fire of a blow that never landed came back");
            helper.assertValueEqual(victim.getFoodData().getFoodLevel(), 17, "Food after both writes");
            same(helper, victim.getHealth(), 100, "Health after both writes");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenFireThatWasTakenBackDoesNotReturnWithALaterOne(GameTestHelper helper) {
        scene(helper, victim -> {
            var foe = victim.foe("First");
            victim.igniteForSeconds(4);
            victim.live(1);
            TakenHits.hold(victim, victim.offered().id()).orElseThrow();
            Consumer<LivingDamageEvent.Post> kindling = event -> {
                if (event.getEntity() == victim) victim.igniteForSeconds(8);
            };
            NeoForge.EVENT_BUS.addListener(kindling);
            try {
                victim.hitBy(foe);
            } finally {
                NeoForge.EVENT_BUS.unregister(kindling);
            }
            TakenHits.undo(victim).orElseThrow();
            helper.assertTrue(victim.getRemainingFireTicks() > 80, "The later blow's fire went out with the one before it");
            victim.pass(1);
            TakenHits.undo(victim).orElseThrow();
            helper.assertTrue(victim.getRemainingFireTicks() <= 0, "A fire that was taken back returned with a later write");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenFallAfterAThrowBelongsToTheThrower(GameTestHelper helper) {
        scene(helper, victim -> {
            var foe = victim.foe("First");
            float full = victim.getHealth();
            victim.hitBy(foe);
            victim.setOnGround(false);
            for (int step = 1; step <= 12; step++) {
                victim.setPos(victim.home.add(step * 0.25, step < 7 ? step * 0.5 : (13 - step) * 0.5, 0));
                victim.pass(1);
            }
            victim.setPos(victim.home.add(3, 0, 0));
            victim.setOnGround(true);
            victim.invulnerableTime = 0;
            helper.assertTrue(victim.causeFallDamage(7, 1, victim.damageSources().fall()), "The fall did not hurt");
            victim.pass(1);
            var view = victim.offered();
            helper.assertTrue(view.hits() == 2 && view.kind() == HitKind.BLOW
                    && view.who().equals(Optional.of(foe.getDisplayName())), "Throw and fall: " + view);
            same(helper, view.taken(), full - victim.getHealth(), "Points of throw and fall");
            victim.pass(3);
            helper.assertFalse(TakenHits.undo(victim).orElseThrow().placeLeft(), "The throw could not be taken back");
            same(helper, victim.getHealth(), full, "Health after throw and fall");
            same(helper, victim.position().distanceTo(victim.home), 0, "Way from where the blow began");

            victim.pass(20);
            victim.invulnerableTime = 0;
            victim.causeFallDamage(5, 1, victim.damageSources().fall());
            victim.pass(1);
            helper.assertTrue(victim.offered().kind() == HitKind.FALL && victim.offered().who().isEmpty(),
                    "A fall of one's own: " + victim.offered());
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenExplosionThrowsAndIsTakenBackWithItsThrow(GameTestHelper helper) {
        scene(helper, victim -> {
            float full = victim.getHealth();
            Vec3 at = victim.position().add(-2, 0.5, 0);
            victim.serverLevel().explode(null, at.x, at.y, at.z, 2, Level.ExplosionInteraction.NONE);
            victim.pass(1);
            var view = victim.offered();
            helper.assertTrue(view.kind() == HitKind.BLAST && view.who().isEmpty() && view.taken() > 0, "Explosion: " + view);
            victim.setOnGround(false);
            victim.setPos(victim.home.add(2, 1, 0));
            victim.pass(2);
            victim.setPos(victim.home.add(3, 0, 0));
            victim.setOnGround(true);
            victim.pass(4);
            TakenHits.undo(victim).orElseThrow();
            same(helper, victim.getHealth(), full, "Health after the explosion");
            same(helper, victim.position().distanceTo(victim.home), 0, "Way from where the explosion found the victim");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenSurroundingsJoinOverTheirSlowerBeat(GameTestHelper helper) {
        scene(helper, victim -> {
            for (int hit = 0; hit < 3; hit++) {
                victim.pass(hit == 0 ? 0 : 39);
                victim.invulnerableTime = 0;
                victim.hurt(victim.damageSources().drown(), 2);
                victim.pass(1);
            }
            var view = victim.offered();
            helper.assertTrue(view.hits() == 3 && view.kind() == HitKind.DROWNING && view.who().isEmpty()
                    && view.what().equals(HitKind.DROWNING.words()), "Drowning: " + view);
            same(helper, view.taken(), 6, "Points of one drowning");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenRawLossBelongsToTheBlowJustBeforeOrIsItsOwn(GameTestHelper helper) {
        scene(helper, victim -> {
            var foe = victim.foe("First");
            float taken = victim.hitBy(foe);
            victim.pass(5);
            victim.setHealth(victim.getHealth() - 3);
            victim.pass(1);
            helper.assertTrue(victim.offered().who().equals(Optional.of(foe.getDisplayName())), "Late loss: " + victim.offered());
            same(helper, victim.offered().taken(), taken + 3, "Points with the late loss");
            victim.pass(20);
            victim.setHealth(victim.getHealth() - 4);
            victim.pass(1);
            var alone = victim.offered();
            helper.assertTrue(alone.kind() == HitKind.OTHER && alone.who().isEmpty(), "Loss of nobody: " + alone);
            same(helper, alone.taken(), 4, "Points of a loss of nobody");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitIsNotAFormALowerMaximumOrAnOwnWrite(GameTestHelper helper) {
        scene(helper, victim -> {
            NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(victim, TEST, victim, 1));
            victim.setHealth(15);
            NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(victim, TEST, victim, 1));
            victim.pass(1);
            helper.assertTrue(TakenHits.offer(victim).isEmpty(), "A write on one's own body counts as a blow");
            victim.body(12);
            victim.pass(1);
            helper.assertTrue(TakenHits.offer(victim).isEmpty(), "A lower maximum counts as a blow");
            helper.assertTrue(PlayerForms.set(victim, new PlayerForms.Form(TEST, EntityType.ZOMBIE, true, false)), "No form");
            victim.setHealth(6);
            victim.pass(1);
            helper.assertTrue(TakenHits.offer(victim).isEmpty(), "Another form counts as a blow");
            PlayerForms.clear(victim, TEST);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitScalesWithTheFormTakenSince(GameTestHelper helper) {
        scene(helper, victim -> {
            float taken = victim.hitBy(victim.foe("First"));
            helper.assertTrue(PlayerForms.set(victim, new PlayerForms.Form(TEST, EntityType.ZOMBIE, true, false)), "No form");
            victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
            victim.setHealth(3 * victim.getHealth());
            victim.pass(1);
            same(helper, victim.offered().taken(), taken, "Points taken");
            same(helper, victim.offered().back(), 3 * taken, "Points that come back in a form with three times the health");
            TakenHits.undo(victim).orElseThrow();
            same(helper, victim.getHealth(), 60, "Health of the other form");
            PlayerForms.clear(victim, TEST);
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitIsNotAPriceACommandOrTheVoid(GameTestHelper helper) {
        scene(helper, victim -> {
            var sources = victim.damageSources();
            for (var source : List.of(sources.genericKill(), sources.fellOutOfWorld(), sources.playerAttack(victim),
                    DamageUtil.make(victim.serverLevel(), ModDamageTypes.BLOOD_GIFT))) {
                victim.invulnerableTime = 0;
                float before = victim.getHealth();
                victim.fights(() -> victim.hurt(source, 2));
                victim.pass(1);
                helper.assertTrue(victim.getHealth() < before && TakenHits.offer(victim).isEmpty(), source.getMsgId() + " counts as a blow");
            }
            victim.invulnerableTime = 0;
            float before = victim.getHealth();
            PowerAbilityScope.run(victim, PowerClass.STAND, TEST, () -> victim.hurt(sources.generic(), 2));
            victim.pass(1);
            helper.assertTrue(victim.getHealth() < before && TakenHits.offer(victim).isEmpty(), "The price of an own move counts as a blow");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenOwnArrowCountsWithoutAnAttacker(GameTestHelper helper) {
        scene(helper, victim -> {
            var arrow = new Arrow(victim.serverLevel(), victim, new ItemStack(Items.ARROW), null);
            victim.fights(() -> victim.hurt(victim.damageSources().arrow(arrow, victim), 3));
            victim.pass(1);
            var view = victim.offered();
            helper.assertTrue(view.kind() == HitKind.ARROW && view.who().isEmpty() && view.what().equals(arrow.getName()), "Own arrow: " + view);
            same(helper, view.taken(), 3, "Points of an own arrow");

            var trident = new ThrownTrident(victim.serverLevel(), victim, new ItemStack(Items.TRIDENT));
            victim.invulnerableTime = 0;
            victim.fights(() -> victim.hurt(victim.damageSources().trident(trident, victim), 3));
            victim.pass(1);
            helper.assertTrue(victim.offered().kind() == HitKind.SHOT, "A trident counts as an arrow: " + victim.offered());
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenLimitBreakingHitKeepsTheNameOfAnAttackerWhoLeft(GameTestHelper helper) {
        scene(helper, victim -> {
            victim.hurt(new Away(victim.serverLevel()), 4);
            victim.pass(1);
            var view = victim.offered();
            helper.assertTrue(view.who().equals(Optional.of(Component.literal("Someone away"))), "Attacker who left: " + view);
            same(helper, view.taken(), 4, "Points of a hit whose attacker left");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitThatNeverLandedIsNoBlow(GameTestHelper helper) {
        scene(helper, victim -> {
            victim.summon(TheWorldOverHeavenAddon.TWOH.get());
            var foe = victim.foe("First");
            float full = victim.getHealth();
            victim.invulnerableTime = 0;
            foe.doHurtTarget(victim);
            victim.pass(1);
            helper.assertTrue(victim.getHealth() == full && TakenHits.offer(victim).isEmpty(), "A hit that the Stand stopped is on offer");

            victim.invulnerableTime = 0;
            foe.doHurtTarget(victim);
            victim.jumpFromGround();
            victim.setOnGround(false);
            for (int step = 1; step <= 4; step++) {
                victim.pass(1);
                victim.setPos(victim.home.add(step * 0.6, 1, 0));
            }
            victim.setOnGround(true);
            victim.pass(4);
            helper.assertTrue(TakenHits.offer(victim).isEmpty(), "The victim's own jump counts as the throw of a stopped hit");
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void takenHitsAreWatchedForHoldersOnly(GameTestHelper helper) {
        try (var other = new Body(helper, "HitTakenOther", 0)) {
            other.stand(ModStands.STAR_PLATINUM.get());
            var foe = other.foe("First");
            other.invulnerableTime = 0;
            helper.assertTrue(foe.doHurtTarget(other), "The blow did not land");
            helper.assertTrue(TakenHits.of(other) == null && TakenHits.offer(other).isEmpty() && TakenHits.hold(other, 1).isEmpty()
                    && TakenHits.undo(other).isEmpty(), "A blow was kept for somebody without the Stand");
            other.stand(TheWorldOverHeavenAddon.TWOH.get());
            other.hitBy(foe);
            helper.assertTrue(TakenHits.offer(other).isPresent(), "A new holder is not watched");
            StandPower.get(other).setStand(null);
            helper.assertTrue(TakenHits.of(other) == null && TakenHits.undo(other).isEmpty(), "A blow outlived the Stand");
        }
        // Nobody ever takes a player of a machine off the list again.
        var machine = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "HitTakenMachine"));
        try (var ignored = StandUniqueness.override()) {
            PowerClass.STAND.attachGet(machine).setStand(TheWorldOverHeavenAddon.TWOH.get());
        }
        helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(machine) && TakenHits.of(machine) == null, "A machine's player is watched");
        StandPower.get(machine).setStand(null);
        helper.succeed();
    }

    private static final class Away extends DamageSource implements LimitBreakingHits.Attribution {
        private final UUID id = UUID.randomUUID();

        Away(ServerLevel level) { super(level.damageSources().generic().typeHolder()); }

        @Override public UUID attackerId() { return id; }
        @Override public String attackerName() { return "Someone away"; }
        @Override public LivingEntity attacker() { return null; }
        @Override public float intended(float supplied) { return supplied; }
    }

    /** Somebody among the server's own players, high above the other tests, whose ticks a test runs by itself. */
    static final class Body extends ServerPlayer implements AutoCloseable, GameTestListener {
        private static final int FLOOR = 5;

        final GameTestHelper helper;
        final Vec3 home;
        /** The pictures of writes that {@link #lines} came past. */
        final List<OverwriteFxPayload> pictures = new ArrayList<>();
        private final EmbeddedChannel channel;
        private final List<Entity> others = new ArrayList<>();
        private final List<BlockPos> blocks = new ArrayList<>();

        Body(GameTestHelper helper, String name, double x) {
            this(helper, name, x, 0);
        }

        Body(GameTestHelper helper, String name, double x, int delayMilliseconds) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
            this.helper = helper;
            home = helper.absoluteVec(new Vec3(0.5 + x, 40, 0.5));
            var floor = BlockPos.containing(home).below();
            BlockPos.betweenClosed(floor.offset(-FLOOR, 0, -FLOOR), floor.offset(FLOOR, 0, FLOOR))
                    .forEach(pos -> block(pos.immutable(), Blocks.STONE.defaultBlockState()));
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            server.getPlayerList().placeNewPlayer(connection, this,
                    new CommonListenerCookie(getGameProfile(), delayMilliseconds, ClientInformation.createDefault(), false,
                            ConnectionType.NEOFORGE));
            TwohTestIsolation.of(helper).guard(this);
            setGameMode(GameType.SURVIVAL);
            setPos(home);
            setOnGround(true);
            // A newcomer is safe for three seconds, other mods give them presents, and an empty stomach heals nobody.
            for (int tick = 0; tick <= 60; tick++) tick();
            getInventory().clearContent();
            getFoodData().setFoodLevel(17);
            getFoodData().setSaturation(0);
        }

        void block(BlockPos pos, BlockState state) {
            serverLevel().setBlockAndUpdate(pos, state);
            blocks.add(pos);
        }

        void body(float maximum) {
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(maximum);
            setHealth(maximum);
        }

        void stand(StandType type) {
            try (var ignored = StandUniqueness.override()) {
                PowerClass.STAND.attachGet(this).setStand(type);
            }
            // A server has looked at every holder at the end of the tick before.
            if (TakenHits.of(this) != null) pass(1);
        }

        /** Goes to another dimension, and its client says that it arrived. */
        void travel(ServerLevel level, Vec3 to) {
            changeDimension(new DimensionTransition(level, to, Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
            hasChangedDimension();
        }

        StandEntity summon(StandType type) {
            stand(type);
            var power = StandPower.get(this);
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(type.summon(this, power), "Could not summon " + type.getId());
            var stand = power.getSummonedStandEntity();
            stand.summonLockTicks = 0;
            stand.gradualSummonWeaknessTicks = 0;
            StandEntity.updateStandStatAttributes(stand, this);
            stand.updateStrengthMultipliers();
            return stand;
        }

        /** Another player may be hurt meanwhile, which a test server does not allow by itself. */
        void fights(Runnable fight) {
            boolean before = server.isPvpAllowed();
            server.setPvpAllowed(true);
            try {
                fight.run();
            } finally {
                server.setPvpAllowed(before);
            }
        }

        /** Lets the Stand strike by its own input. */
        void barrage(Body victim, int ticks) {
            var stand = summon(StandPower.get(this).getPowerType());
            setPos(victim.position().add(0, 0, -1.5));
            stand.moveTo(getX(), getY(), getZ(), 0, 0);
            var power = StandPower.get(this);
            var aim = new ActionTarget(victim);
            LivingComponentAction.getComponent(this).entityAim.setTarget(aim);
            LivingComponentAction.getComponent(stand).entityAim.setTarget(aim);
            lookAt(Anchor.EYES, victim.getBoundingBox().getCenter());
            stand.lookAt(Anchor.EYES, victim.getBoundingBox().getCenter());
            var base = power.getAbility("barrage");
            var selected = power.recomputeAvailableMoves().getContextVariationContainer(base);
            helper.assertTrue(AbilityInput.withConditionCheck(selected, this, InputMethod.HOLD), "The barrage was refused");
            var state = BufferingState.clickOnly();
            AbilityInput.keyPress(ATTACK, selected.ability, this, null, InputMethod.HOLD, 0, state, base.getAbilityId());
            helper.assertTrue(state.isActionSuccess && stand.getCurStandAction() != null, "The barrage did not begin");
            fights(() -> {
                for (int tick = 0; tick < ticks; tick++) {
                    LivingComponentAction.getComponent(stand).tick();
                    victim.pass(1);
                }
            });
            AbilityInput.keyRelease(ATTACK, this);
        }

        Vindicator foe(String name) {
            return foe(EntityType.VINDICATOR, name);
        }

        <T extends Mob> T foe(EntityType<T> type, String name) {
            T mob = type.create(serverLevel());
            mob.setCustomName(Component.literal(name));
            mob.setPos(home.add(0, 0, 1.5));
            mob.removeFreeWill();
            TwohTestIsolation.of(helper).allow(mob);
            serverLevel().addFreshEntity(mob);
            others.add(mob);
            return mob;
        }

        /** One hit of the creature's own, and the points it took. */
        float hitBy(Mob mob) {
            invulnerableTime = 0;
            float before = getHealth() + getAbsorptionAmount();
            helper.assertTrue(mob.doHurtTarget(this), mob.getName().getString() + " did not hit");
            pass(1);
            return before - getHealth() - getAbsorptionAmount();
        }

        /** A hit that throws this body, which flies for five ticks and then stands that far from its home. */
        void thrownBy(Mob mob, Vec3 way) {
            hitBy(mob);
            // Until its client has heard of the push, the server sees it stand.
            pass(connection.latency() / 50);
            setOnGround(false);
            for (int step = 1; step < 5; step++) {
                setPos(home.add(way.scale(step / 5.0)).add(0, 1, 0));
                pass(1);
            }
            setPos(home.add(way));
            setOnGround(true);
            pass(2);
        }

        TakenHitView offered() {
            return TakenHits.offer(this).orElseThrow(() -> new GameTestAssertException("No blow is on offer"));
        }

        /** Only the record's own ticks. */
        void pass(int ticks) {
            for (int tick = 0; tick < ticks; tick++) TakenHits.of(this).tickEnd();
        }

        /** Whole ticks of this body, with its effects and its fire. Only its client moves it, and this one stands still. */
        void live(int ticks) {
            for (int tick = 0; tick < ticks; tick++) {
                Vec3 stands = position();
                tick();
                doTick();
                setPos(stands);
                pass(1);
            }
        }

        /** What this player's client was told since the last look. */
        List<TakenHitPayload> told() {
            List<TakenHitPayload> told = new ArrayList<>();
            channel.runPendingTasks();
            for (Object packet; (packet = channel.readOutbound()) != null;) {
                if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof TakenHitPayload hit) told.add(hit);
            }
            return told;
        }

        /** The lines over the hotbar since the last look. The server holds a player's packets back until its tick ends. */
        List<Component> lines() {
            List<Component> lines = new ArrayList<>();
            channel.flushOutbound();
            for (Object packet; (packet = channel.readOutbound()) != null;) {
                if (packet instanceof ClientboundSystemChatPacket line && line.overlay()) lines.add(line.content());
                if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof OverwriteFxPayload fx) pictures.add(fx);
            }
            return lines;
        }

        @Override
        public void close() {
            others.forEach(Entity::discard);
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(home, home).inflate(FLOOR)).forEach(Entity::discard);
            var power = StandPower.get(this);
            if (power != null) {
                if (power.isSummoned()) power.getPowerType().forceUnsummon(this, power);
                power.setStand(null);
            }
            if (server.getPlayerList().getPlayer(getUUID()) == this) server.getPlayerList().remove(this);
            discard();
            channel.finishAndReleaseAll();
            blocks.forEach(pos -> helper.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()));
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
