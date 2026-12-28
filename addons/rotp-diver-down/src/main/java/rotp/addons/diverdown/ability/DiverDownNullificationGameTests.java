package rotp.addons.diverdown.ability;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.diverdown.DiverDownAddon;
import rotp.addons.diverdown.entity.KineticTrapEntity;
import rotp.addons.diverdown.state.DiverDownAuthority;
import rotp.core.api.stand.StandNullificationEvent;

/**
 * R773: Diver Down's answers to Gold Experience Requiem's Disabler (DD1 to DD4). Each test posts the nullification with
 * the caster's own Diver Down user in the scene, so the caster's own state is told apart from another user's.
 */
@GameTestHolder(DiverDownAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DiverDownNullificationGameTests {
    private static final String TEMPLATES = "rotp_dd_review_fixes";
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");
    private static final double RADIUS = 2.0D;

    private DiverDownNullificationGameTests() {}

    // R773 DD1: the bomb of another user in the box ends by its authority path, with its record; the same bomb out of
    // the box and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "dd_nullify_bone_shard_bomb",
            timeoutTicks = GameTestPlacement.WAIT_TEST_TICKS + 60)
    public static void anotherUsersBoneShardBombEndsByItsAuthorityPath(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 0, placement -> {
            Users users = new Users(helper, placement);
            try {
                Cow inside = users.cow(users.other, users.centre);
                Cow outside = users.cow(users.far, users.outside);
                Cow own = users.cow(users.own, users.centre);
                bindBomb(helper, inside, users.other);
                bindBomb(helper, outside, users.far);
                bindBomb(helper, own, users.own);

                users.post();

                helper.assertTrue(!inside.hasEffect(DiverDownAddon.BONE_SHARD_BOMB_EFFECT),
                        "The bomb of another user stayed on the creature in the box");
                helper.assertTrue(DiverDownAuthority.ownerOf(inside, DiverDownAuthority.EffectKind.BONE_SHARD_BOMB) == null,
                        "The bomb's authority record outlived the bomb: ended by a bare effect removal");
                helper.assertTrue(outside.hasEffect(DiverDownAddon.BONE_SHARD_BOMB_EFFECT)
                                && DiverDownAuthority.ownerOf(outside, DiverDownAuthority.EffectKind.BONE_SHARD_BOMB)
                                        == users.far.owner,
                        "The bomb on the creature outside the box was ended");
                helper.assertTrue(own.hasEffect(DiverDownAddon.BONE_SHARD_BOMB_EFFECT)
                                && DiverDownAuthority.ownerOf(own, DiverDownAuthority.EffectKind.BONE_SHARD_BOMB)
                                        == users.own.owner,
                        "The caster's own bomb was ended");
                users.close();
                helper.succeed();
            } catch (Throwable error) {
                users.close();
                throw error;
            }
        });
    }

    // R773 DD2: the Kinetic Trap of another owner in the box is discarded; one out of the box and the caster's own stay.
    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "dd_nullify_kinetic_trap",
            timeoutTicks = GameTestPlacement.WAIT_TEST_TICKS + 60)
    public static void anotherOwnersKineticTrapIsDiscarded(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 0, placement -> {
            Users users = new Users(helper, placement);
            try {
                KineticTrapEntity inside = trap(helper, users.other, users.centre);
                KineticTrapEntity outside = trap(helper, users.far, users.outside);
                KineticTrapEntity own = trap(helper, users.own, users.centre);

                users.post();

                helper.assertTrue(inside.isRemoved(), "The trap of another owner stayed in the box");
                helper.assertTrue(!outside.isRemoved(), "The trap outside the box was discarded");
                helper.assertTrue(!own.isRemoved(), "The caster's own trap was discarded");
                users.close();
                helper.succeed();
            } catch (Throwable error) {
                users.close();
                throw error;
            }
        });
    }

    // R773 DD3: Spring Legs of another user ends by its authority path, and the Deform Dash debuff (all three of its
    // effects) comes off; out of the box, the caster's own Spring Legs and a lone Slowness II stay.
    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "dd_nullify_spring_legs_debuff",
            timeoutTicks = GameTestPlacement.WAIT_TEST_TICKS + 60)
    public static void anotherUsersSpringLegsAndTheDeformDashDebuffEnd(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 0, placement -> {
            Users users = new Users(helper, placement);
            try {
                Cow springInside = users.cow(users.other, users.centre);
                Cow springOutside = users.cow(users.far, users.outside);
                Cow springOwn = users.cow(users.own, users.centre);
                bindSpringLegs(helper, springInside, users.other);
                bindSpringLegs(helper, springOutside, users.far);
                bindSpringLegs(helper, springOwn, users.own);
                Cow debuffInside = users.cow(users.other, users.centre);
                Cow debuffOutside = users.cow(users.far, users.outside);
                Cow slowOnly = users.cow(users.other, users.centre);
                dashDebuff(debuffInside);
                dashDebuff(debuffOutside);
                slowOnly.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, DeformDashAbility.DEBUFF_TICKS,
                        DeformDashAbility.DEBUFF_AMPLIFIER));

                users.post();

                helper.assertTrue(!springInside.hasEffect(DiverDownAddon.SPRING_LEGS_EFFECT),
                        "Spring Legs of another user stayed on the creature in the box");
                helper.assertTrue(DiverDownAuthority.ownerOf(springInside, DiverDownAuthority.EffectKind.SPRING_LEGS) == null,
                        "The Spring Legs record outlived the effect: ended by a bare effect removal");
                helper.assertTrue(springOutside.hasEffect(DiverDownAddon.SPRING_LEGS_EFFECT),
                        "Spring Legs outside the box was ended");
                helper.assertTrue(springOwn.hasEffect(DiverDownAddon.SPRING_LEGS_EFFECT),
                        "The caster's own Spring Legs was ended");
                helper.assertTrue(!hasDashDebuff(debuffInside), "The Deform Dash debuff stayed on the creature in the box");
                helper.assertTrue(hasDashDebuff(debuffOutside), "The Deform Dash debuff outside the box was removed");
                helper.assertTrue(slowOnly.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                        "A Slowness II alone, which is not the dash's debuff, was removed");
                users.close();
                helper.succeed();
            } catch (Throwable error) {
                users.close();
                throw error;
            }
        });
    }

    // R773 DD4: a Diver Down of another user inside a creature in the box comes out as Retract does (it stays summoned);
    // one inside a creature out of the box and the caster's own stay in.
    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "dd_nullify_retract",
            timeoutTicks = GameTestPlacement.WAIT_TEST_TICKS + 60)
    public static void anotherUsersDiverDownInsideATargetIsRetracted(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 0, placement -> {
            Users users = new Users(helper, placement);
            try {
                Cow inside = users.cow(users.other, users.centre);
                Cow outside = users.cow(users.far, users.outside);
                Cow own = users.cow(users.own, users.centre);
                helper.assertTrue(users.other.stand.setEmbeddedTarget(inside)
                                && users.far.stand.setEmbeddedTarget(outside)
                                && users.own.stand.setEmbeddedTarget(own),
                        "Fixture: a Diver Down did not dive into its cow");

                users.post();

                helper.assertTrue(!users.other.stand.isEmbedded(),
                        "A Diver Down of another user stayed inside a creature in the box");
                helper.assertTrue(DiverDownAddon.activeStand(users.other.owner) == users.other.stand,
                        "The retracted Diver Down is gone: the core's sweep, not the answer, took it out");
                helper.assertTrue(users.far.stand.getEmbeddedTarget() == outside,
                        "A Diver Down inside a creature outside the box was retracted");
                helper.assertTrue(users.own.stand.getEmbeddedTarget() == own,
                        "The caster's own Diver Down was retracted");
                users.close();
                helper.succeed();
            } catch (Throwable error) {
                users.close();
                throw error;
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "dd_spare_inside_protection",
            timeoutTicks = GameTestPlacement.WAIT_TEST_TICKS + 60)
    public static void removingHarmKeepsInsideProtectionButEndsTheBomb(GameTestHelper helper) {
        GameTestPlacement.whenTicking(helper, 0, placement -> {
            Users users = new Users(helper, placement);
            try {
                Cow target = users.cow(users.other, users.centre);
                helper.assertTrue(users.other.stand.setEmbeddedTarget(target), "Diver Down did not enter the cow");
                bindBomb(helper, target, users.far);
                StandNullificationEvent.postStandHarm(users.own.owner, target, DISABLER);
                helper.assertTrue(users.other.stand.getEmbeddedTarget() == target,
                        "The protecting Diver Down must stay inside the target");
                helper.assertTrue(!target.hasEffect(DiverDownAddon.BONE_SHARD_BOMB_EFFECT)
                                && DiverDownAuthority.ownerOf(target, DiverDownAuthority.EffectKind.BONE_SHARD_BOMB) == null,
                        "The bomb and its authority must end");
            } finally {
                users.close();
            }
            helper.succeed();
        });
    }

    private static void bindBomb(GameTestHelper helper, Cow target, DiverDownWallsGameTests.Scene user) {
        helper.assertTrue(DiverDownAuthority.bindEffect(target, user.stand,
                        DiverDownAuthority.EffectKind.BONE_SHARD_BOMB, BoneShardBombAbility.DURATION_TICKS,
                        BoneShardBombAbility.AMPLIFIER),
                "Fixture: the bone shard bomb was not bound to the cow");
    }

    private static void bindSpringLegs(GameTestHelper helper, Cow target, DiverDownWallsGameTests.Scene user) {
        helper.assertTrue(DiverDownAuthority.bindEffect(target, user.stand,
                        DiverDownAuthority.EffectKind.SPRING_LEGS, SpringLegsAbility.DURATION_TICKS,
                        SpringLegsAbility.AMPLIFIER),
                "Fixture: Spring Legs was not bound to the cow");
    }

    private static KineticTrapEntity trap(GameTestHelper helper, DiverDownWallsGameTests.Scene user, Vec3 at) {
        KineticTrapEntity trap = new KineticTrapEntity(user.owner, user.stand, helper.getLevel());
        helper.assertTrue(!trap.isRemoved() && trap.getOwnerUuid() != null, "Fixture: the trap did not bind to its owner");
        trap.setPos(at.x, at.y, at.z);
        helper.assertTrue(helper.getLevel().addFreshEntity(trap), "Could not add a kinetic trap");
        user.extra.add(trap);
        return trap;
    }

    private static void dashDebuff(Cow target) {
        for (Holder<MobEffect> effect : List.of(MobEffects.MOVEMENT_SLOWDOWN, MobEffects.WEAKNESS,
                MobEffects.DIG_SLOWDOWN)) {
            target.addEffect(new MobEffectInstance(effect, DeformDashAbility.DEBUFF_TICKS,
                    DeformDashAbility.DEBUFF_AMPLIFIER));
        }
    }

    private static boolean hasDashDebuff(Cow target) {
        return target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && target.hasEffect(MobEffects.WEAKNESS)
                && target.hasEffect(MobEffects.DIG_SLOWDOWN);
    }

    /**
     * Three Diver Down users at the test's centre: the one whose state the press ends, another whose state is out of
     * the box (4 blocks away, in the same chunk), and the caster. The nullification sweeps the box of everything in it,
     * so each test has a batch of its own.
     */
    private static final class Users {
        final DiverDownWallsGameTests.Scene other;
        final DiverDownWallsGameTests.Scene far;
        final DiverDownWallsGameTests.Scene own;
        final Vec3 centre;
        final Vec3 outside;

        Users(GameTestHelper helper, GameTestPlacement placement) {
            DiverDownWallsGameTests.Scene first = new DiverDownWallsGameTests.Scene(helper, placement);
            DiverDownWallsGameTests.Scene second = null;
            DiverDownWallsGameTests.Scene third = null;
            try {
                second = new DiverDownWallsGameTests.Scene(helper, placement);
                third = new DiverDownWallsGameTests.Scene(helper, placement);
            } catch (Throwable error) {
                first.close();
                if (second != null) {
                    second.close();
                }
                throw error;
            }
            other = first;
            far = second;
            own = third;
            centre = first.origin;
            double chunkOffset = centre.x - Math.floor(centre.x / 16.0D) * 16.0D;
            outside = new Vec3(chunkOffset < 8.0D ? centre.x + 4.0D : centre.x - 4.0D, centre.y, centre.z);
        }

        Cow cow(DiverDownWallsGameTests.Scene on, Vec3 at) {
            Cow cow = EntityType.COW.create(other.helper.getLevel());
            other.helper.assertTrue(cow != null, "Could not create a cow");
            on.prepareMob(cow, at);
            return cow;
        }

        void post() {
            StandNullificationEvent.post(own.owner, centre, RADIUS, DISABLER);
        }

        void close() {
            other.close();
            far.close();
            own.close();
        }
    }
}
