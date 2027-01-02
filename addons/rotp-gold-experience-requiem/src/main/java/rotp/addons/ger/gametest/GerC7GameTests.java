package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.api.stand.ZeroingStartEvent;

@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerC7GameTests {
    private static final String RTZ = GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME;

    private GerC7GameTests() {}

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100,
            batch = "ger_c7_manual")
    public static void gerManualZeroingPostsCommittedMarkOnce(GameTestHelper helper) {
        new ZeroingSequence(helper).start();
    }

    private record Observation(ZeroingEvent event, float health, boolean over) {}

    private static final class ZeroingSequence extends Sequence {
        private static final int WATCHED_TICKS = 8;
        private final Vec3 pressPosition;
        private final List<Observation> events = new ArrayList<>();
        private final List<AABB> starts = new ArrayList<>();
        private Actor owner;
        private GerRtzUses uses;
        private ChunkPos markChunk;
        private boolean moved;
        private int zeroedAt;

        ZeroingSequence(GameTestHelper helper) {
            super(helper, "c7/manual", 80);
            this.pressPosition = scene.origin.add(16, 0, 0);
            scene.force(pressPosition);
        }

        @Override
        boolean step() {
            if (owner == null) {
                owner = scene.listedActor();
                uses = new GerRtzUses(scene, owner);
                helper.assertTrue(ZeroingAbilities.isRegistered(owner.type().getId(), RTZ),
                        "GER's actual Return to Zero moveset entry is not registered for zeroing");
                helper.assertTrue(WorldStateExemptions.isExempt(owner.user())
                                && WorldStateExemptions.isExempt(owner.stand()),
                        "The holder and the summoned Stand must both be exempt from world states");
                scene.listen(ZeroingStartEvent.class, event -> {
                    if (event.getUser() == owner.user()) starts.add(event.getRegion());
                });
                scene.listen(ZeroingEvent.class, event -> {
                    if (event.getUser() == owner.user()) {
                        events.add(new Observation(event, owner.user().getHealth(),
                                !GerRtzRewindService.isRunning(owner.user())));
                    }
                });
                markChunk = owner.user().chunkPosition();
                return false;
            }
            if (!moved) {
                if (uses.begun()) {
                    helper.assertTrue(events.isEmpty(), "The first use posted a ZeroingEvent");
                    owner.user().teleportTo(pressPosition.x, pressPosition.y, pressPosition.z);
                    scene.premise(!owner.user().chunkPosition().equals(markChunk),
                            "the user zeroes from a different chunk than that of the first use");
                    owner.user().setHealth(170);
                    moved = true;
                }
                return false;
            }
            if (!uses.zeroed()) {
                return false;
            }
            if (zeroedAt == 0) {
                zeroedAt = tick;
            }
            if (tick < zeroedAt + WATCHED_TICKS) {
                return false;
            }
            helper.assertTrue(events.size() == 1, "A zero must post exactly one ZeroingEvent, not " + events.size());
            Observation observed = events.getFirst();
            int radius = GerReturnToZeroAbility.CHUNK_RADIUS;
            AABB expected = new AABB(
                    (markChunk.x - radius) * 16, scene.level.getMinBuildHeight(),
                    (markChunk.z - radius) * 16, (markChunk.x + radius + 1) * 16,
                    scene.level.getMaxBuildHeight(), (markChunk.z + radius + 1) * 16);
            helper.assertTrue(starts.equals(List.of(expected)),
                    "ZeroingStartEvent did not cover exactly the chunks of the first use");
            helper.assertTrue(observed.event().getLevel() == scene.level && observed.event().getRegion().equals(expected),
                    "ZeroingEvent did not carry the level and exactly the chunks of the first use");
            helper.assertTrue(!observed.event().isAutomatic(), "A press posted a ZeroingEvent that is automatic");
            helper.assertTrue(observed.health() == 200 && observed.over(),
                    "The listener ran before the restored health and the end of Return to Zero were visible");
            return true;
        }
    }

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 150,
            batch = "ger_c7_refused")
    public static void gerRefusedZeroingPostsNothing(GameTestHelper helper) {
        new Sequence(helper, "c7/refused", 150) {
            private Actor owner;
            private GerRtzUses uses;
            private int eventCount;
            private GerReturnBlocker blocker;
            private boolean failed;
            private int zeroedAt;

            @Override
            boolean step() {
                if (owner == null) {
                    owner = scene.actor();
                    uses = new GerRtzUses(scene, owner);
                    scene.listen(ZeroingEvent.class, event -> {
                        if (event.getUser() == owner.user()) {
                            eventCount++;
                        }
                    });
                    blocker = new GerReturnBlocker(scene,
                            scene.listedClient(scene.origin.add(2, 0, 2)).player().getUUID());
                    blocker.arm();
                    return false;
                }
                if (!failed) {
                    if (!uses.over()) {
                        return false;
                    }
                    failed = true;
                    scene.premise(blocker.hasFailedAReturn(),
                            "the zero failed as the other player was put back: "
                                    + GerRtzRewindService.lastRefusalForTests());
                    helper.assertTrue(eventCount == 0
                                    && owner.power().getStamina() == owner.power().getMaxStamina()
                                    && owner.power().getAbilityCooldown(RTZ) == 0,
                            "A zero that failed posted zeroing, or took stamina or time for it");
                    helper.assertTrue(GerRtzRewindService.isRunning(owner.user()), "A zero that failed took its mark");
                    uses.tryAgain();
                    return false;
                }
                // the show is as long, and may be ended only after its first ticks
                if (!uses.hasRunFor(GerRtzUses.TICKS_TO_A_LASTING_LOCKDOWN) || !uses.zeroed()) {
                    return false;
                }
                helper.assertTrue(eventCount == 1, "The zero after the failed one posted " + eventCount + " events");
                if (zeroedAt == 0) {
                    zeroedAt = tick;
                }
                if (tick - zeroedAt < GerRtzRewindService.SHOW_HASTE_TICKS) {
                    return false;
                }
                GerRtzTimeStatesGameTests.releaseReturnToZero(owner);
                helper.assertTrue(GerRtzTimeStatesGameTests.pressReturnToZero(scene, owner)
                                && !GerRtzRewindService.hasActivePresentation(owner.user()) && eventCount == 1,
                        "The press that closes the presentation did not, or posted another event");
                return true;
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
                blockedKnockback(ordinary, push);
                return true;
            }

            private void blockedKnockback(Cow source, Vec3 push) {
                try (var ignored = GerBlockedDimension.block(scene.level)) {
                    helper.assertTrue(knockback(source, push).equals(push),
                            "A same-tick answer outside the blocked dimension suppressed knockback inside it");
                }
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
