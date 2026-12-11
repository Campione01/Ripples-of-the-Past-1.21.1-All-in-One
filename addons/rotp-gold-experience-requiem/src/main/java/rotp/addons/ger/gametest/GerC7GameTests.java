package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.addons.ger.state.GerRtzRewindService.Result;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.powersystem.ability.controls.InputMethod;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerC7GameTests {
    private static final String RTZ = GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME;
    private static final int MARK_RADIUS = GerMeleeGameTestScene.MARK_CHUNK_RADIUS;

    private GerC7GameTests() {}

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100,
            batch = "ger_c7_manual")
    public static void gerManualZeroingPostsCommittedMarkOnce(GameTestHelper helper) {
        new ZeroingSequence(helper).start();
    }

    private record Observation(ZeroingEvent event, float health, boolean markConsumed) {}

    private static final class ZeroingSequence extends Sequence {
        private final Vec3 pressPosition;
        private final List<Observation> events = new ArrayList<>();
        private Actor owner;
        private ChunkPos markChunk;
        private int pressTick;

        ZeroingSequence(GameTestHelper helper) {
            super(helper, "c7/manual", 80);
            this.pressPosition = scene.origin.add(16, 0, 0);
            scene.force(pressPosition);
        }

        @Override
        boolean step() {
            if (owner == null) {
                owner = scene.actor();
                helper.assertTrue(ZeroingAbilities.isRegistered(owner.type().getId(), RTZ),
                        "GER's actual Return to Zero moveset entry is not registered for zeroing");
                helper.assertTrue(!ZeroingAbilities.isRegistered(owner.type().getId(),
                                GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_MARK_NAME),
                        "The mark-setting ability was registered for zeroing");
                helper.assertTrue(WorldStateExemptions.isExempt(owner.user())
                                && WorldStateExemptions.isExempt(owner.stand()),
                        "The holder and the summoned Stand must both be exempt from world states");
                scene.listen(ZeroingEvent.class, event -> {
                    if (event.getUser() == owner.user()) {
                        events.add(new Observation(event, owner.user().getHealth(),
                                !GerRtzRewindService.hasMark(owner.user())));
                    }
                });
                markChunk = owner.user().chunkPosition();
                scene.premise(GerRtzRewindService.setMark(scene.level, owner.user(), MARK_RADIUS) == Result.SUCCESS,
                        "the return mark is set");
                return false;
            }
            if (pressTick == 0) {
                owner.user().teleportTo(pressPosition.x, pressPosition.y, pressPosition.z);
                scene.premise(!owner.user().chunkPosition().equals(markChunk),
                        "the user presses from a different chunk than the mark");
                owner.user().setHealth(170);
                pressTick = tick;
                scene.press(owner, null, RTZ, RTZ, InputMethod.CLICK, GerMeleeGameTestScene.RMB);
                return false;
            }
            if (tick < pressTick + 8) {
                return false;
            }
            helper.assertTrue(events.size() == 1, "A committed rewind must post exactly one ZeroingEvent");
            Observation observed = events.getFirst();
            AABB expected = new AABB(
                    (markChunk.x - MARK_RADIUS) * 16, scene.level.getMinBuildHeight(),
                    (markChunk.z - MARK_RADIUS) * 16, (markChunk.x + MARK_RADIUS + 1) * 16,
                    scene.level.getMaxBuildHeight(), (markChunk.z + MARK_RADIUS + 1) * 16);
            helper.assertTrue(observed.event().getLevel() == scene.level && observed.event().getRegion().equals(expected),
                    "ZeroingEvent did not carry the level and exact rewind mark region");
            helper.assertTrue(!observed.event().isAutomatic(), "A press posted a ZeroingEvent that is automatic");
            helper.assertTrue(observed.health() == 200 && observed.markConsumed(),
                    "The listener ran before the restored health and consumed mark were visible");
            return true;
        }
    }

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 150,
            batch = "ger_c7_refused")
    public static void gerRefusedZeroingPostsNothing(GameTestHelper helper) {
        new Sequence(helper, "c7/refused", 100) {
            private Actor owner;
            private Cow fallen;
            private int eventCount;
            private boolean refuseJoin;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.actor();
                    scene.listen(ZeroingEvent.class, event -> {
                        if (event.getUser() == owner.user()) {
                            eventCount++;
                        }
                    });
                    GerReturnToZeroAbility ability = (GerReturnToZeroAbility) owner.power().getAbility(RTZ);
                    helper.assertTrue(!ability.checkConditions(owner.power()).isPositive()
                                    && rewind() == Result.NO_MARK && eventCount == 0,
                            "A no-mark Return to Zero was admitted or posted an event");
                    fallen = EntityType.COW.create(scene.level);
                    fallen.setUUID(UUID.fromString("ffffffff-ffff-ffff-ffff-fffffffffffe"));
                    fallen.setNoAi(true);
                    scene.add(fallen, scene.origin.add(2, 0, 2));
                    scene.listen(EntityJoinLevelEvent.class, event -> {
                        if (refuseJoin && event.getEntity().getUUID().equals(fallen.getUUID())) {
                            event.setCanceled(true);
                        }
                    });
                    scene.premise(GerRtzRewindService.setMark(scene.level, owner.user(), MARK_RADIUS)
                                    == Result.SUCCESS,
                            "the return mark is set before the cow dies");
                    scene.premise(fallen.hurt(fallen.damageSources().generic(), 1000), "the cow dies");
                    return false;
                }
                if (scene.level.getEntity(fallen.getUUID()) != null) {
                    return false;
                }
                float stamina = owner.power().getStamina();
                refuseJoin = true;
                Result failed = rewind();
                refuseJoin = false;
                scene.premise(failed == Result.COMMIT_FAILED,
                        "the cancelled revival makes commit fail: " + GerRtzRewindService.lastRefusalForTests());
                helper.assertTrue(eventCount == 0 && GerRtzRewindService.hasMark(owner.user())
                                && owner.power().getStamina() == stamina,
                        "A failed commit posted zeroing, spent the mark, or lost stamina");
                scene.premise(rewind() == Result.SUCCESS, "retrying the same mark succeeds");
                scene.owned.add(scene.level.getEntity(fallen.getUUID()));
                helper.assertTrue(rewind() == Result.FORCE_CLOSED && eventCount == 1,
                        "Closing the successful presentation posted another event");
                return true;
            }

            private Result rewind() {
                return GerRtzRewindService.rewind(scene.level, owner.user(), owner.stand(), owner.power(),
                        GerReturnToZeroAbility.STAMINA_COST);
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 150,
            batch = "ger_c7_hit_answer")
    public static void gerExemptHitsEffectsAndKnockbackGoUnanswered(GameTestHelper helper) {
        new Sequence(helper, "c7/hit-answer", 100) {
            private Actor owner;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.actor();
                }
                if (!GerMeleeGameTestScene.pastSpawnGrace(owner.user())) {
                    return false;
                }
                Cow attacker = scene.cow(scene.origin.add(0, 0, 3));
                Cow ordinary = scene.cow(scene.origin.add(0, 0, -3));
                Arrow arrow = new Arrow(scene.level, attacker, new ItemStack(Items.ARROW), null);
                scene.add(arrow, scene.origin.add(0, 1, 1));
                var registration = HitAnswerExemptions.register(GoldExperienceRequiemAddon.id("gametest_c7_hit_answer"),
                        (victim, source) -> victim == owner.user() && source.getEntity() == attacker);
                scene.onClose(registration::close);

                float health = owner.user().getHealth();
                float stamina = owner.power().getStamina();
                owner.user().invulnerableTime = 0;
                helper.assertTrue(owner.user().hurt(scene.level.damageSources().arrow(arrow, attacker), 20)
                                && owner.user().getHealth() == health - 20,
                        "The exempt arrow's damage was answered");
                helper.assertTrue(owner.power().getStamina() == stamina && !arrow.isRemoved(),
                        "The exempt hit spent stamina or put its projectile back");

                helper.assertTrue(owner.user().addEffect(new MobEffectInstance(MobEffects.POISON, 200, 0), arrow)
                                && owner.user().hasEffect(MobEffects.POISON) && !arrow.isRemoved()
                                && owner.power().getStamina() == stamina,
                        "The exempt projectile's effect was answered or put its projectile back");

                owner.user().invulnerableTime = 0;
                helper.assertTrue(!owner.user().hurt(scene.level.damageSources().mobAttack(ordinary), 20)
                                && owner.power().getStamina() < stamina,
                        "An ordinary hit did not set up the same-tick GER answer");
                Vec3 push = new Vec3(1, 0, 0);
                helper.assertTrue(knockback(ordinary, push).equals(Vec3.ZERO),
                        "An ordinary explosion still pushed after a hit was answered");
                helper.assertTrue(knockback(attacker, push).equals(push),
                        "The exempt explosion's knockback was answered");
                return true;
            }

            private Vec3 knockback(Cow source, Vec3 push) {
                Explosion explosion = new Explosion(scene.level, source, source.getX(), source.getY(), source.getZ(),
                        1, false, Explosion.BlockInteraction.KEEP);
                var event = new ExplosionKnockbackEvent(scene.level, explosion, owner.user(), push);
                NeoForge.EVENT_BUS.post(event);
                return event.getKnockbackVelocity();
            }
        }.start();
    }
}
