package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.ability.GerReturnToZeroAbility;
import rotp.addons.ger.creature.GerCreatures;
import rotp.addons.ger.creature.ZeroGuardOrder;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerLivingState;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.item.LivingHandUseBlockers;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.customobjects.entity_projectile.TommyGunBulletEntity;
import rotp.core.impl.powers.hamon.entity.HamonCutterEntity;
import rotp.core.impl.stands.silverchariot.SCRapierEntity;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/**
 * R773, the Disabler table's GER rows on a nullification posted straight: what another user's Requiem keeps up in the
 * box ends, the caster's own and what lies outside the box stay. The box is 2 blocks around the cell; "far" stands 6
 * blocks above it. The caster is a mob that is never added, as only his identity counts here; only for Return to Zero,
 * which players alone can light, he is a holder too.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerNullificationGameTests {
    private static final String BATCH = "ger_stand_nullification";
    private static final double RADIUS = 2.0D;
    private static final Vec3 CENTRE = new Vec3(0.5D, 2.0D, 0.5D);
    private static final Vec3 FAR = new Vec3(0.5D, 8.0D, 0.5D);

    private GerNullificationGameTests() {}

    @GameTest(template = "empty", batch = "ger_nullification_help", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS)
    public static void clearingHarmKeepsAnotherRequiemsLifeformAndItsGuardOrder(GameTestHelper helper) {
        new Sequence(helper, "nullification/guard", 40) {
            @Override
            boolean step() {
                Actor creator = scene.actor();
                Wolf wolf = scene.add(new Wolf(EntityType.WOLF, scene.level), scene.origin.add(1, 0, 0));
                wolf.setNoAi(true);
                var life = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(scene.level);
                life.setSourceItem(new ItemStack(Items.STICK));
                life.withTarget(wolf);
                creator.power().userStandEffects.addEffect(life);
                CreatureBonds.invalidate(wolf);
                scene.premise(CreatureOrders.issue(creator.user(), wolf, GerCreatures.ZERO_GUARD.get(), OrderParam.NONE)
                        .isOrdered() && ZeroGuardOrder.guards(wolf, creator.user()), "the wolf guards its creator");
                state(wolf).applyDisabler(UUID.randomUUID(), 180);
                StandNullificationEvent.postStandHarm(caster(helper), wolf, GerRtzRewindService.RETURN_TO_ZERO_SOURCE);
                helper.assertTrue(!state(wolf).disablerActive() && wolf.isAlive() && !life.isStopped()
                                && ZeroGuardOrder.guards(wolf, creator.user()),
                        "Clearing the Disabler also ended a lifeform or its order");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void anotherRequiemsBlockAndLockdownInRangeEnd(GameTestHelper helper) {
        List<Entity> added = new ArrayList<>();
        try {
            Zombie caster = caster(helper);
            UUID other = UUID.randomUUID();
            Cow blocked = cow(helper, added, CENTRE);
            Cow ownBlock = cow(helper, added, CENTRE);
            Cow farBlocked = cow(helper, added, FAR);
            state(blocked).applyDisabler(other, 180);
            state(ownBlock).applyDisabler(caster.getUUID(), 180);
            state(farBlocked).applyDisabler(other, 180);
            Cow locked = cow(helper, added, CENTRE);
            Cow ownLock = cow(helper, added, CENTRE);
            Cow farLocked = cow(helper, added, FAR);
            state(locked).startReturnToZeroDisable(other, locked, 40);
            state(ownLock).startReturnToZeroDisable(caster.getUUID(), ownLock, 40);
            state(farLocked).startReturnToZeroDisable(other, farLocked, 40);

            nullify(helper, caster);

            helper.assertTrue(!state(blocked).disablerActive(), "Another Requiem's Disabler block in range stayed");
            helper.assertTrue(state(ownBlock).disablerActive(), "The caster's own Disabler block ended");
            helper.assertTrue(state(farBlocked).disablerActive(), "A Disabler block above the range ended");
            helper.assertTrue(!state(locked).returnToZeroDisabled(),
                    "Another user's Return to Zero lockdown in range stayed");
            helper.assertTrue(state(ownLock).returnToZeroDisabled(), "The caster's own lockdown ended");
            helper.assertTrue(state(farLocked).returnToZeroDisabled(), "A lockdown above the range ended");
            helper.succeed();
        }
        finally {
            added.forEach(Entity::discard);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void anotherRequiemsDeathLoopInRangeLetsItsVictimsGo(GameTestHelper helper) {
        List<Entity> added = new ArrayList<>();
        try {
            Zombie caster = caster(helper);
            UUID other = UUID.randomUUID();
            Cow looping = cow(helper, added, CENTRE);
            Cow dying = cow(helper, added, CENTRE);
            Cow ownVictim = cow(helper, added, CENTRE);
            Cow farVictim = cow(helper, added, FAR);
            state(looping).armUndie(other);
            state(dying).armUndie(other);
            // as a lethal hit leaves a loop victim: held just above 0 health until its dying starts
            state(dying).acceptUndieDeath();
            dying.setHealth(Float.MIN_VALUE);
            state(ownVictim).armUndie(caster.getUUID());
            state(farVictim).armUndie(other);
            helper.assertTrue(!LivingHandUseBlockers.canUseHand(dying, InteractionHand.MAIN_HAND)
                            && LivingHandUseBlockers.canUseHand(looping, InteractionHand.MAIN_HAND),
                    "A gun must not fire from the hand of a body in its loop death, and only from that of a living one");

            nullify(helper, caster);

            helper.assertTrue(!state(looping).undieActive(), "Another user's death loop in range held on");
            helper.assertTrue(!state(dying).undieActive() && !state(dying).inUndieDeath()
                            && dying.isAlive() && dying.getHealth() >= 1.0F,
                    "A victim in a loop death was not let go standing: health " + dying.getHealth());
            helper.assertTrue(LivingHandUseBlockers.canUseHand(dying, InteractionHand.MAIN_HAND),
                    "A victim let go of its loop death fires no gun");
            helper.assertTrue(state(ownVictim).undieActive(), "The caster's own death loop ended");
            helper.assertTrue(state(farVictim).undieActive(), "A death loop above the range ended");
            helper.succeed();
        }
        finally {
            added.forEach(entity -> {
                if (entity instanceof LivingEntity living) {
                    state(living).clearUndie();
                }
                entity.discard();
            });
        }
    }

    /** Three holders have lit theirs; the chunks of the third one's do not reach the box. */
    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100,
            batch = "ger_stand_nullification_rtz")
    public static void anotherUsersReturnToZeroMarkInRangeEnds(GameTestHelper helper) {
        new Sequence(helper, "nullification/rtz", 60) {
            private final Vec3 beyond = scene.origin.add(16.0D * (GerReturnToZeroAbility.CHUNK_RADIUS + 3), 0, 0);
            private List<Actor> holders;
            private List<GerRtzUses> uses;

            {
                scene.force(beyond);
            }

            @Override
            boolean step() {
                if (holders == null) {
                    holders = List.of(scene.actor(), scene.actor(scene.origin.add(2, 0, 0), 0, null),
                            scene.actor(beyond, 0, null));
                    uses = holders.stream().map(holder -> new GerRtzUses(scene, holder)).toList();
                    return false;
                }
                if (uses.stream().filter(GerRtzUses::begun).count() < uses.size()) {
                    return false;
                }
                Actor caster = holders.getFirst();
                Actor other = holders.get(1);
                StandNullificationEvent.post(caster.user(), scene.origin, RADIUS,
                        GoldExperienceRequiemAddon.id("disabler"));

                helper.assertTrue(!GerRtzRewindService.isRunning(other.user())
                                && GoldExperienceRequiemAddon.playerState(other.user()).returnToZeroEndsAt() == 0L
                                && other.power().getAbilityCooldown(GoldExperienceRequiemAddon.GER_RETURN_TO_ZERO_NAME) == 0
                                && other.power().getStamina() == other.power().getMaxStamina(),
                        "Another user's Return to Zero in range stayed lit, or took something as it went out");
                helper.assertTrue(GerRtzRewindService.isRunning(caster.user()), "The caster's own went out");
                helper.assertTrue(GerRtzRewindService.isRunning(holders.getLast().user()),
                        "One whose chunks do not reach the box went out");
                return true;
            }
        }.start();
    }

    // R773 evidence row 53 (HM1, owner Q8): a Hamon cutter and a Tommy gun bullet are no Stand's and fly on, even from a
    // user who also has a Stand, through the core's tag jojo_ripples:nullification_exempt; his Stand's rapier beside them goes.
    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aHamonCutterAndATommyGunBulletFlyOnWhileTheirOwnersStandProjectileGoes(GameTestHelper helper) {
        List<Entity> added = new ArrayList<>();
        try {
            Zombie caster = caster(helper);
            Cow owner = cow(helper, added, new Vec3(1.5D, 2.0D, 1.5D));
            StandPower power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.THE_WORLD.get())).applied()
                    && power.hasPower(), "Premise: the cutter's owner has a Stand too");
            HamonCutterEntity cutter = projectile(helper, added,
                    new HamonCutterEntity(owner, helper.getLevel(), new ItemStack(Items.POTION)), new Vec3(0.5D, 3.0D, 0.5D));
            TommyGunBulletEntity bullet = projectile(helper, added,
                    new TommyGunBulletEntity(owner, helper.getLevel()), new Vec3(1.5D, 3.0D, 0.5D));
            SCRapierEntity rapier = projectile(helper, added,
                    new SCRapierEntity(owner, helper.getLevel()), new Vec3(0.5D, 3.0D, 1.5D));

            nullify(helper, caster);

            helper.assertTrue(rapier.isRemoved(), "Premise: the owner's Stand projectile in range stayed");
            helper.assertTrue(!cutter.isRemoved(), "A Hamon cutter in range was discarded: Hamon is no Stand's (Q8)");
            helper.assertTrue(!bullet.isRemoved(), "A Tommy gun bullet in range was discarded: it is no Stand's (Q8)");
            helper.succeed();
        }
        finally {
            added.forEach(entity -> {
                if (!entity.isRemoved()) {
                    entity.discard();
                }
            });
        }
    }

    private static <T extends Entity> T projectile(GameTestHelper helper, List<Entity> added, T projectile, Vec3 relative) {
        Vec3 at = helper.absoluteVec(relative);
        projectile.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        helper.assertTrue(helper.getLevel().addFreshEntity(projectile), "Fixture: " + projectile + " was not added");
        added.add(projectile);
        return projectile;
    }

    private static void nullify(GameTestHelper helper, LivingEntity caster) {
        StandNullificationEvent.post(caster, helper.absoluteVec(CENTRE), RADIUS,
                GoldExperienceRequiemAddon.id("disabler"));
    }

    private static Zombie caster(GameTestHelper helper) {
        Zombie caster = EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(caster != null, "Fixture: no caster");
        Vec3 at = helper.absoluteVec(CENTRE);
        caster.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        return caster;
    }

    private static Cow cow(GameTestHelper helper, List<Entity> added, Vec3 relative) {
        Cow cow = helper.spawn(EntityType.COW, relative);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        added.add(cow);
        return cow;
    }

    private static GerLivingState state(LivingEntity entity) {
        return GoldExperienceRequiemAddon.livingState(entity);
    }
}
