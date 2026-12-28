package rotp.addons.tusk.gametest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import rotp.addons.tusk.GameTestChunkTickets;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.TuskShockwave;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.util.ExecutionShot;
import rotp.core.init.ModDamageTypes;

/**
 * Tusk against The Twilight Forest's Hydra, whose body entity refuses every hit that does not bypass invulnerability
 * and takes damage only through its parts (TF's Hydra.hurt and Hydra.attackEntityFromPart). The tests exist only when
 * The Twilight Forest is loaded.
 */
@GameTestHolder(TuskAddon.MOD_ID)
public final class TuskTwilightForestGameTests {
    private static final String TWILIGHT_FOREST = "twilightforest";
    private static final int IDLE = 0;
    private static final int NAIL_BARRAGE = 3;

    private TuskTwilightForestGameTests() {}

    @GameTestGenerator
    public static Collection<TestFunction> twilightForestTests() {
        if (!ModList.get().isLoaded(TWILIGHT_FOREST)) {
            if (Boolean.getBoolean("tusk.requireTwilightForest")) {
                throw new IllegalStateException("The Hydra tests require Twilight Forest");
            }
            return List.of();
        }
        return List.of(
                test("hydratakesinfinitespinpulses", TuskTwilightForestGameTests::hydraTakesInfiniteSpinPulses),
                test("hydratakesthenailassault", TuskTwilightForestGameTests::hydraTakesTheNailAssault),
                test("hydratakesholecontact", TuskTwilightForestGameTests::hydraTakesHoleContact),
                test("hydratakesthescratchshockwave", helper -> hydraTakesTheScratchShockwave(helper, false)),
                test("hydratakestheadvancebarrage", helper -> hydraTakesTheAdvanceBarrage(helper, false)),
                test("scratchacrosschunkborder", helper -> hydraTakesTheScratchShockwave(helper, true)),
                test("advanceacrosschunkborder", helper -> hydraTakesTheAdvanceBarrage(helper, true)),
                test("executionaimshydraleg", helper -> executionAim(helper, "hydra")),
                test("executionaimsnagasegment", helper -> executionAim(helper, "naga")),
                test("executionaimsurghast", helper -> executionAim(helper, "ur_ghast")));
    }

    private static void executionAim(GameTestHelper helper, String species) {
        BlockPos origin = helper.absolutePos(new BlockPos(1, 12, 1));
        Vec3 feet = new Vec3((origin.getX() & ~15) + 10.5, origin.getY(), origin.getZ() + 0.5);
        GameTestChunkTickets.aroundOrigin(helper).coverBox(feet.x, feet.z, feet.x + 12, feet.z + 12)
                .whenTicking(() -> {}, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskAimBoss");
            fixture.owner.moveTo(feet.x, feet.y, feet.z, 0, 0);
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(
                    ResourceLocation.fromNamespaceAndPath(TWILIGHT_FOREST, species)).orElseThrow();
            Mob boss = (Mob) type.create(fixture.level);
            boss.setNoAi(true);
            boss.setNoGravity(true);
            boss.setPos(feet.add(species.equals("hydra") ? 9 : 6, 0, 10));
            helper.assertTrue(fixture.level.addFreshEntity(boss), "Could not spawn " + species);
            TuskAct4NailGameTests.onFinish(helper, boss::discard);
            Entity contact = boss;
            if (boss.isMultipartEntity()) {
                for (Entity part : boss.getParts()) part.setPos(boss.position());
                contact = boss.getParts()[species.equals("hydra") ? 1 : 0];
                if (species.equals("naga")) {
                    try {
                        contact.getClass().getMethod("activate").invoke(contact);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                }
                contact.setPos(feet.add(0, 0, 3));
            }
            Vec3 eye = fixture.owner.getEyePosition();
            Vec3 hit = contact.getBoundingBox().clip(eye, eye.add(0, 0, 64)).orElseThrow();
            var aim = ExecutionShot.directAim(fixture.owner, eye);
            helper.assertTrue(aim.target() == boss && aim.point().distanceToSqr(hit) < 1.0E-6,
                    "Execution missed the actual " + species + " contact at " + hit + ": " + aim);
            helper.succeed();
        });
    }

    private static TestFunction test(String name, Consumer<GameTestHelper> body) {
        return new TestFunction("tusk_tf_" + name, "tusktwilightforestgametests." + name,
                (Boolean.getBoolean("tusk.requireTwilightForest") ? "rotp_t_twilight" : TuskAddon.MOD_ID) + ":empty",
                Rotation.NONE, TuskFixture.TIMEOUT_TICKS, 0L, true, body);
    }

    private static void hydraTakesInfiniteSpinPulses(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskHydraSpin");
            var hydra = hydra(helper, fixture, fixture.feet.add(0, 0, 8));
            var pulses = incoming(helper, hydra, source -> source.is(InfiniteSpinEffect.DAMAGE));
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(hydra));
            float before = hydra.getHealth();
            InfiniteSpinEffect.apply(hydra, fixture.owner);
            helper.assertTrue(InfiniteSpinEffect.active(hydra), "Setup: Infinite Spin did not start on the Hydra");
            long end = helper.getTick() + 100;
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(helper.getTick() >= end, "Waiting for ten Infinite Spin pulses");
            }).thenExecute(() -> {
                helper.assertTrue(!pulses.isEmpty() && hydra.getHealth() < before,
                        "Infinite Spin never hurt the Hydra: health " + before + " -> " + hydra.getHealth()
                                + ", pulses that reached it " + pulses);
            }).thenSucceed();
        });
    }

    private static void hydraTakesTheNailAssault(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskHydraNail");
            var stand = fixture.stand();
            var hydra = hydra(helper, fixture, fixture.feet.add(0, 0, 8));
            var hits = incoming(helper, hydra, source -> source.getDirectEntity() == stand
                    && source.is(ModDamageTypes.STAND_ATTACK));
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(hydra));
            Entity struck = hydra.getParts()[0];
            struck.setPos(hydra.position());

            var nail = TuskAddon.NAIL_ENTITY.get().create(fixture.level);
            helper.assertTrue(nail != null, "Could not create the nail carrier");
            nail.setPos(fixture.feet.add(0, 1, 2));
            stand.attachNailCarrier(nail);
            boolean started = stand.beginNailImpact(nail, struck, false);
            nail.discard();
            helper.assertTrue(started && stand.getNailPhase() == NAIL_BARRAGE,
                    "Nail Barrage did not start on the Hydra's part");
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(stand.getNailPhase() == IDLE, "The Hydra's nail assault has not finished");
            }).thenExecute(() -> {
                helper.assertTrue(hits.size() >= 2 && InfiniteSpinEffect.active(hydra)
                                && InfiniteSpinEffect.appliedBy(hydra, fixture.owner.getUUID()),
                        "The nail assault's barrage and impact punch did not reach the Hydra: hits " + hits
                                + ", Infinite Spin " + InfiniteSpinEffect.active(hydra));
            }).thenSucceed();
        });
    }

    private static void hydraTakesHoleContact(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskNailGameTests.summon(helper, "TuskHydraHole", TuskAddon.ACT_3, 3);
            var hydra = hydra(helper, fixture, fixture.feet.add(0, 0, 8));
            var hits = incoming(helper, hydra, source -> source.is(ModDamageTypes.STAND_ATTACK)
                    && source.getEntity() == fixture.owner && source.getDirectEntity() instanceof NailHoleEntity);
            BlockPos floor = BlockPos.containing(fixture.feet).below();
            fixture.level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            var hole = new NailHoleEntity(fixture.owner,
                    new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false), false, 48.0F);
            hole.setAct3();
            // A hole hits through the body's hurt cooldown and leaves it as it was (DamageUtil.hurtThroughInvulTicks).
            hydra.invulnerableTime = 20;
            hydra.lastHurt = 1000.0F;
            boolean hurt = hole.hurtContact(fixture.owner, hydra);
            helper.assertTrue(hurt && hits.size() == 1,
                    "An Act 3 hole's contact hit did not reach the Hydra: returned " + hurt + ", hits " + hits);
            helper.assertTrue(hydra.invulnerableTime == 20 && hydra.lastHurt == 1000.0F,
                    "The hole hit did not leave the Hydra's hurt cooldown as it was: " + hydra.invulnerableTime
                            + " ticks, last hurt " + hydra.lastHurt);
            helper.succeed();
        });
    }

    private static void hydraTakesTheScratchShockwave(GameTestHelper helper, boolean across) {
        withAttackPosition(helper, across, feet -> {
            var fixture = TuskNailGameTests.summon(helper, "TuskHydraScratch", TuskAddon.ACT_1, 3);
            var hydra = placeOpponents(helper, fixture, feet, 8);
            var hits = incoming(helper, hydra, source -> source.is(ModDamageTypes.STAND_ATTACK)
                    && source.getEntity() == fixture.owner);
            TuskShockwave.release(fixture.owner);
            helper.assertTrue(hits.size() == 1, "The Act 1 scratch shockwave did not reach the Hydra: hits " + hits);
            helper.succeed();
        });
    }

    private static void hydraTakesTheAdvanceBarrage(GameTestHelper helper, boolean across) {
        withAttackPosition(helper, across, feet -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskHydraAdvance");
            var stand = fixture.stand();
            var hydra = placeOpponents(helper, fixture, feet, 11);
            var hits = incoming(helper, hydra, source -> source.getDirectEntity() == stand
                    && source.is(ModDamageTypes.STAND_ATTACK));
            fixture.click("tusk_advance");
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(hits.size() >= 2, "Waiting for two Advance Barrage hits on the Hydra, got " + hits
                        + " in nail phase " + stand.getNailPhase());
            }).thenSucceed();
        });
    }

    private static void withAttackPosition(GameTestHelper helper, boolean across, Consumer<Vec3> test) {
        // At local Z 8.5 the Hydra's body overlaps both attacks, but its centre lies in the next section.
        // At 1.5 the same distances keep it in the user's section, where it must not be hit twice.
        BlockPos origin = helper.absolutePos(new BlockPos(1, 12, 1));
        int z = (origin.getZ() & ~15) + (across ? 8 : 1);
        Vec3 feet = Vec3.atBottomCenterOf(new BlockPos(origin.getX(), origin.getY(), z));
        GameTestChunkTickets.aroundOrigin(helper).coverBox(feet.x, feet.z, feet.x, feet.z + 11)
                .whenTicking(() -> {}, () -> test.accept(feet));
    }

    private static LivingEntity placeOpponents(GameTestHelper helper, TuskFixture fixture, Vec3 feet, int distance) {
        fixture.owner.moveTo(feet.x, feet.y, feet.z, 0, 0);
        fixture.stand().setPos(feet);
        return hydra(helper, fixture, feet.add(0, 0, distance));
    }

    private static LivingEntity hydra(GameTestHelper helper, TuskFixture fixture, Vec3 at) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(
                ResourceLocation.fromNamespaceAndPath(TWILIGHT_FOREST, "hydra")).orElse(null);
        helper.assertTrue(type != null, "The Twilight Forest registers no hydra");
        Entity created = type.create(fixture.level);
        helper.assertTrue(created instanceof Mob, "Could not create the Hydra: " + created);
        Mob hydra = (Mob) created;
        hydra.setNoAi(true);
        hydra.setNoGravity(true);
        hydra.setPersistenceRequired();
        hydra.moveTo(at.x, at.y, at.z, 180.0F, 0.0F);
        helper.assertTrue(fixture.level.addFreshEntity(hydra), "Could not add the Hydra");
        TuskAct4NailGameTests.onFinish(helper, hydra::discard);
        helper.assertTrue(hydra.isMultipartEntity() && !hydra.isPickable() && hydra.getParts() != null
                        && hydra.getParts().length > 0,
                "Setup: the Hydra is no longer a body that is hit only through its parts");
        helper.assertTrue(!hydra.hurt(fixture.owner.damageSources().playerAttack(fixture.owner), 1.0F),
                "Setup: the Hydra's body entity took a direct player hit");
        return hydra;
    }

    private static List<String> incoming(GameTestHelper helper, LivingEntity target, Predicate<DamageSource> wanted) {
        var hits = new ArrayList<String>();
        Consumer<LivingIncomingDamageEvent> listener = event -> {
            if (event.getEntity() == target && wanted.test(event.getSource())) {
                hits.add(event.getSource().getMsgId() + "=" + event.getAmount());
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingIncomingDamageEvent.class, listener);
        TuskAct4NailGameTests.onFinish(helper, () -> NeoForge.EVENT_BUS.unregister(listener));
        return hits;
    }
}
