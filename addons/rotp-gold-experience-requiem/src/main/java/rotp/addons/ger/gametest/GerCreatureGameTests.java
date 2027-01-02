package rotp.addons.ger.gametest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.creature.GerCreatures;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.creature.ZeroGuardOrder;
import rotp.addons.ger.state.GerSides;
import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformGenes;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.creature.LifeformReflection;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.creature.OrderEndReason;
import rotp.core.api.creature.OrderLimits;
import rotp.core.api.creature.OrderParam;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceCommandLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

/**
 * Requiem's lifeforms on the core's creature layer (the owner: better than Gold Experience's in kind and in numbers):
 * its tier and profile numbers, the Order ability and the Followers page, his creatures of any bond as his own, his and
 * his friends' hits spared while a foe's goes back as Requiem's damage, Zero Guard taking a hit meant for him, and a
 * Life Shot's lifeform born with its creator's birth orders.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerCreatureGameTests {
    private static final String BATCH = "ger_creatures";
    // past the spawn grace of the scene's player (ServerPlayer#spawnInvulnerableTime)
    private static final int GRACE_TICKS = 70;

    private GerCreatureGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS)
    public static void requiemKeepsItsLifeformsByItsTierAndProfile(GameTestHelper helper) {
        GerMeleeGameTestScene scene = new GerMeleeGameTestScene(helper, "creatures/tier");
        GerMeleeGameTestScene.Actor actor = scene.actor();
        ServerPlayer user = actor.user();
        StandPower power = actor.power();
        LifeformTier tier = LifeformTier.of(power);
        helper.assertTrue(tier.pointCap() == 90 && tier.createsHumanoids()
                && tier.leash() == LifeformTier.NO_LEASH && tier.birthHealthFactor() == 1.5F
                && tier.defenceRadius() == 32.0D && tier.orderTimeFactor() == 3.0F && tier.tieStaminaFactor() == 0.5F
                && tier.creationTimeFactor() == 0.5F && tier.effectBoost() == 1
                && LifeformBudgets.of(power).cap() == 90,
                "Requiem's lifeforms are not kept by its tier: " + tier);
        helper.assertTrue(power.getMoveset().abilities.values().stream()
                        .anyMatch(ability -> ability instanceof GoldExperienceCommandLifeformAbility && ability.isAbilityUnlocked(power))
                        && CreaturePanels.isCommandingStand(GerCreatures.STAND),
                "Requiem has no Order ability or no Followers page");
        var geneProfile = LifeformCopies.profile(power);
        var extract = power.getAbility("gene_extract");
        helper.assertTrue(geneProfile.requiem() && geneProfile.libraryCap() == 32 && geneProfile.baseSeconds() == 60.0D
                        && geneProfile.bossHealth() == 0.25D && geneProfile.bossAttack() == 0.5D
                        && geneProfile.bossTimeFactor() == 0.5D && extract != null
                        && extract.abilityType == ModStandAbilities.GE_EXTRACT_GENE.get() && extract.isAbilityUnlocked(power),
                "Requiem's gene profile or starting extraction ability is missing");

        Pig born = scene.add(new Pig(EntityType.PIG, scene.level), scene.origin.add(2, 0, 1));
        float kindHealth = born.getMaxHealth();
        GECreatedLifeformEffect record = lifeform(power, born);
        power.userStandEffects.tick();
        helper.assertTrue(born.getMaxHealth() == kindHealth * 1.5F && CreatureBonds.bondOf(born) != null
                && CreatureBonds.bondOf(born).defenceRadius() == 32.0D && !record.isStopped(),
                "Requiem's lifeform is not born stronger or does not defend wider: " + born.getMaxHealth() + " of "
                        + kindHealth + ", " + CreatureBonds.bondOf(born));

        CommanderProfile profile = CreatureOrders.profileFor(user, born);
        CommanderProfile ge = CreatureOrders.profile(GoldExperienceOrders.PROFILE);
        OrderLimits follow = profile != null ? profile.limits(CoreOrders.FOLLOW.getId(), user) : null;
        OrderLimits geFollow = ge.limits(CoreOrders.FOLLOW.getId(), user);
        OrderLimits attack = profile != null ? profile.limits(CoreOrders.ATTACK.getId(), user) : null;
        OrderLimits geAttack = ge.limits(CoreOrders.ATTACK.getId(), user);
        helper.assertTrue(profile != null && GerCreatures.PROFILE.equals(profile.id())
                && profile.maxCreaturesPerOrder(user) == 32 && profile.recallTeleport() == GerCreatures.RECALL_TELEPORT
                && follow.maxTicks() == geFollow.maxTicks() * 3 && attack.cooldownTicks() == Math.round(geAttack.cooldownTicks() * 0.5D)
                && attack.stamina() == geAttack.stamina() * 0.5F && profile.offers(GerCreatures.ZERO_GUARD.getId()),
                "Requiem does not order its lifeforms by its own profile: " + (profile != null ? profile.id() : null)
                        + ", follow " + follow + " of " + geFollow + ", attack " + attack + " of " + geAttack);
        helper.assertTrue(profile.offers(GoldExperienceOrders.PRESIDENT_ROOM.getId()),
                "Requiem must inherit the President Room order from Gold Experience");

        HungryZombieEntity hungry = scene.add(ModEntityTypes.HUNGRY_ZOMBIE.get().create(scene.level), scene.origin.add(-3, 0, 2));
        hungry.setNoAi(true);
        hungry.setOwner(user);
        CreatureBonds.invalidate(hungry);
        helper.assertTrue(GerSides.isOwn(user, hungry) && !GerSides.isHostile(user, hungry),
                "A creature bonded to the Requiem user is not his own");
        scene.close();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS)
    public static void requiemSparesItsUserAndZeroGuardTakesTheHitMeantForHim(GameTestHelper helper) {
        GerMeleeGameTestScene scene = new GerMeleeGameTestScene(helper, "creatures/guard");
        GerMeleeGameTestScene.Actor actor = scene.actor();
        ServerPlayer user = actor.user();
        StandPower power = actor.power();
        Wolf wolf = scene.add(new Wolf(EntityType.WOLF, scene.level), scene.origin.add(1, 0, 0));
        wolf.setNoAi(true);
        lifeform(power, wolf);
        Zombie zombie = scene.add(new Zombie(EntityType.ZOMBIE, scene.level), scene.origin.add(2, 0, 1));
        zombie.setNoAi(true);
        helper.runAfterDelay(GRACE_TICKS, () -> {
            float wolfHealth = wolf.getHealth();
            float userHealth = user.getHealth();
            wolf.hurt(scene.level.damageSources().playerAttack(user), 2.0F);
            helper.assertTrue(wolf.getHealth() == wolfHealth && user.getHealth() == userHealth,
                    "Requiem's user's hit on his counting lifeform was not spared: wolf " + wolf.getHealth() + "/"
                            + wolfHealth + ", user " + user.getHealth() + "/" + userHealth);
            // the core's rule for him and his friends (「也會反彈，黃鎮除外」): spared, not turned back
            helper.assertTrue(LifeformReflection.sparesCreatorAndFriends(power),
                    "Requiem's lifeforms do not spare their creator and his friends");
            helper.assertTrue(CreatureOrders.issue(user, wolf, GerCreatures.ZERO_GUARD.get(), OrderParam.NONE).isOrdered()
                    && ZeroGuardOrder.guards(wolf, user), "Zero Guard was refused");
            float zombieHealth = zombie.getHealth();
            user.hurt(scene.level.damageSources().mobAttack(zombie), 4.0F);
            helper.assertTrue(user.getHealth() == userHealth && wolf.getHealth() == wolfHealth
                    && zombie.getHealth() <= zombieHealth - 4.0F + 1.0E-4F,
                    "Zero Guard did not take the hit meant for its ward and turn it back as Requiem's damage: user "
                            + user.getHealth() + "/" + userHealth + ", wolf " + wolf.getHealth() + "/" + wolfHealth + ", zombie "
                            + zombie.getHealth() + "/" + zombieHealth);
            CreatureOrders.cancel(user, wolf, GerCreatures.ZERO_GUARD.getId());
            helper.assertTrue(!ZeroGuardOrder.guards(wolf, user), "a cancelled Zero Guard still guards");
            scene.close();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "ger_zero_guard_cycle", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS)
    public static void mutualZeroGuardsPassAFreshHitOnlyOnce(GameTestHelper helper) {
        new Sequence(helper, "creatures/guard-cycle", 20) {
            @Override
            boolean step() {
                Actor owner = scene.actor();
                Actor foe = scene.actor(scene.origin.add(-3, 0, 0), 0, null);
                Wolf first = guardingWolf(scene, owner, scene.origin.add(1, 0, 0));
                Wolf second = guardingWolf(scene, owner, scene.origin.add(2, 0, 0));
                // Hits from another counting lifeform bypass reflection and reach both Guard orders.
                Wolf attacker = guardingWolf(scene, foe, scene.origin.add(1, 0, 1));
                var zeroGuard = GerCreatures.ZERO_GUARD.get();
                OrderParam wardForFirst = OrderParam.entity(second);
                OrderParam wardForSecond = OrderParam.entity(first);
                scene.premise(CreatureOrders.refusal(owner.user(), first, zeroGuard, wardForFirst) == null
                                && CreatureOrders.refusal(owner.user(), second, zeroGuard, wardForSecond) == null,
                        "each creature is a valid ward for the other");
                // Stage both orders together without waiting for the common issuer cooldown.
                CreatureOrders.impose(first, zeroGuard, wardForFirst, owner.user().getUUID(), GerCreatures.PROFILE,
                        1200, false, false);
                CreatureOrders.impose(second, zeroGuard, wardForSecond, owner.user().getUUID(), GerCreatures.PROFILE,
                        1200, false, false);
                scene.premise(ZeroGuardOrder.guards(first, second) && ZeroGuardOrder.guards(second, first),
                        "the two friendly lifeforms are guarding one another");
                scene.premise(!CreatureBonds.isFriendlyFire(attacker, first) && !CreatureBonds.isFriendlyFire(attacker, second),
                        "the attacker's hit passes the friendly fire check on both guards");
                float firstHealth = first.getHealth();
                float secondHealth = second.getHealth();
                try {
                    first.hurt(scene.level.damageSources().mobAttack(attacker), 4.0F);
                }
                catch (StackOverflowError error) {
                    helper.fail("Mutual Zero Guard overflowed the stack while redirecting one eligible hit");
                }
                helper.assertTrue(first.getHealth() == firstHealth && second.getHealth() < secondHealth,
                        "Mutual Zero Guard should land the hit on the first interceptor once");
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", batch = "ger_zero_guard_reach", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS)
    public static void zeroGuardUsesWardDistanceForMeleeAndProjectiles(GameTestHelper helper) {
        GerMeleeGameTestScene scene = new GerMeleeGameTestScene(helper, "creatures/guard-reach");
        Actor owner = scene.actor();
        Vec3 at = scene.origin;
        Wolf guard = guardingWolf(scene, owner, at.add(2, 0, 0));
        Zombie flanker = scene.add(new Zombie(EntityType.ZOMBIE, scene.level), at.add(-2, 0, 0));
        flanker.setNoAi(true);
        Skeleton shooter = scene.add(new Skeleton(EntityType.SKELETON, scene.level), at.add(0, 0, 6));
        shooter.setNoAi(true);
        Arrow arrow = new Arrow(EntityType.ARROW, scene.level);
        arrow.setOwner(shooter);
        DamageSource melee = scene.level.damageSources().mobAttack(flanker);
        DamageSource ranged = scene.level.damageSources().arrow(arrow, shooter);
        List<DamageSource> redirected = new ArrayList<>();
        scene.listen(LivingIncomingDamageEvent.class, event -> {
            if (event.getEntity() == guard) {
                redirected.add(event.getSource());
            }
        });
        helper.runAfterDelay(GRACE_TICKS, () -> {
            ServerPlayer ward = owner.user();
            scene.premise(CreatureOrders.issue(ward, guard, GerCreatures.ZERO_GUARD.get(), OrderParam.NONE).isOrdered()
                            && ZeroGuardOrder.guards(guard, ward), "the lifeform is guarding its owner");
            ward.hurt(melee, 2.0F);
            ward.invulnerableTime = 0;
            ward.hurt(ranged, 2.0F);
            // Bring the flanker beside the guard, with both well away from the ward.
            guard.setPos(at.x + 6, at.y, at.z);
            flanker.setPos(at.x + 6, at.y, at.z + 1);
            guard.invulnerableTime = 0;
            ward.invulnerableTime = 0;
            ward.hurt(melee, 2.0F);
            helper.assertTrue(redirected.equals(List.of(melee, ranged)),
                    "Zero Guard must intercept the flanking hit and the distant shot only while near its ward: "
                            + redirected);
            scene.close();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "ger_zero_guard_lifecycle", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS)
    public static void zeroGuardUnregistersOnSuspensionAndEntityDeparture(GameTestHelper helper) {
        new Sequence(helper, "creatures/guard-lifecycle", 20) {
            @Override
            boolean step() {
                Actor owner = scene.actor();
                ServerPlayer user = owner.user();
                Wolf guard = guardingWolf(scene, owner, scene.origin.add(1, 0, 0));
                Wolf ward = guardingWolf(scene, owner, scene.origin.add(2, 0, 0));
                Wolf other = guardingWolf(scene, owner, scene.origin.add(0, 0, 2));
                scene.premise(CreatureOrders.issue(user, List.of(guard, other), GerCreatures.ZERO_GUARD.get(), OrderParam.entity(ward))
                                .isOrdered()
                                && ZeroGuardOrder.guards(guard, ward) && ZeroGuardOrder.guards(other, ward),
                        "the two Zero Guard orders are running");
                OrderParam point = OrderParam.position(scene.level.dimension(), scene.origin.add(4, 0, 0));
                scene.premise(CreatureOrders.issue(user, guard, CoreOrders.GO_TO.get(), point).isOrdered(),
                        "Go to puts Zero Guard aside");
                boolean removedWhileSuspended = !ZeroGuardOrder.guards(guard, ward);
                CreatureOrders.end(guard, CoreOrders.GO_TO.getId(), OrderEndReason.COMPLETED);
                scene.premise(ZeroGuardOrder.guards(guard, ward), "the completed Go to resumes Zero Guard");
                other.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                boolean removedWithGuard = !ZeroGuardOrder.guards(other, ward) && ZeroGuardOrder.guards(guard, ward);
                ward.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                boolean removedWithWard = !ZeroGuardOrder.guards(guard, ward);
                helper.assertTrue(removedWhileSuspended && removedWithWard && removedWithGuard,
                        "Inactive Zero Guard was retained: suspended=" + !removedWhileSuspended
                                + ", ward unloaded=" + !removedWithWard + ", guard unloaded=" + !removedWithGuard);
                return true;
            }
        }.start();
    }

    private static Wolf guardingWolf(GerMeleeGameTestScene scene, Actor owner, Vec3 position) {
        Wolf wolf = scene.add(new Wolf(EntityType.WOLF, scene.level), position);
        wolf.setNoAi(true);
        lifeform(owner.power(), wolf);
        return wolf;
    }

    /** A Life Shot's lifeform is born with its creator's birth orders, as one made by Create Lifeform. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200)
    public static void aLifeShotsLifeformIsBornWithItsCreatorsBirthOrders(GameTestHelper helper) {
        new Sequence(helper, "creatures/life-shot-preset", 150) {
            private Actor actor;
            private int stage;

            @Override
            boolean step() {
                switch (stage) {
                    case 0 -> {
                        actor = scene.actor();
                        scene.cow(scene.origin.add(0, 0, 4));
                        scene.wallBefore(scene.origin);
                        actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIRT, 2));
                        GoldExperienceLifeformState lifeforms = GoldExperienceLifeformState.get(actor.user());
                        lifeforms.learnAllValidLifeforms(scene.level);
                        lifeforms.setSelected(lifeforms.selectedOrFirstMetId(scene.level));
                        scene.premise(GoldExperienceCreateLifeformAbility.hasSelectedLifeform(actor.user()),
                                "a lifeform is chosen");
                        List<BirthOrder> orders = List.of(new BirthOrder(CoreOrders.STANCE.getId(), OrderParam.mode("defensive")),
                                new BirthOrder(GoldExperienceOrders.TIMED_RETURN.getId(), OrderParam.ticks(200)));
                        helper.assertTrue(CreatureOrders.REFUSED_TOO_MANY.equals(
                                CreatureOrders.setBirthPreset(actor.user(), GoldExperienceOrders.PROFILE, orders)),
                                "Gold Experience accepted two birth slots");
                        helper.assertTrue(CreatureOrders.setBirthPreset(actor.user(), GerCreatures.PROFILE, orders) == null,
                                "Requiem did not accept two birth slots");
                        stage = 1;
                    }
                    case 1 -> {
                        scene.pressAction(actor, null, "ger_life_shot", "ger_life_shot", InputMethod.CLICK,
                                GerMeleeGameTestScene.SPECIAL);
                        AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                        stage = 2;
                    }
                    case 2 -> {
                        Mob born = actor.power().userStandEffects
                                .getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
                                .map(GECreatedLifeformEffect::getTarget)
                                .filter(target -> target instanceof Mob)
                                .map(Mob.class::cast)
                                .findFirst().orElse(null);
                        return born != null && CreatureOrders.has(born, CoreOrders.STANCE.getId())
                                && CreatureOrders.has(born, GoldExperienceOrders.TIMED_RETURN.getId());
                    }
                    default -> throw new IllegalStateException();
                }
                return false;
            }
        }.start();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 200)
    public static void lifeShotWithBossSourceAmmunitionStillCreatesTheSelectedOrdinaryForm(GameTestHelper helper) {
        new Sequence(helper, "creatures/life-shot-boss-ammo", 150) {
            private final List<Item> ammunition = List.of(Items.NETHER_STAR, Items.DRAGON_HEAD);
            private Actor actor;
            private boolean fired;
            private int tested;

            @Override
            boolean step() {
                Item ammo = ammunition.get(tested);
                if (actor == null) {
                    var at = scene.origin.add(tested == 0 ? -3 : 3, 0, 0);
                    actor = scene.actor(at, 0, null);
                    var cow = scene.cow(at.add(0, 0, 4));
                    scene.wallBefore(at);
                    actor.user().setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ammo));
                    GoldExperienceLifeformState lifeforms = GoldExperienceLifeformState.get(actor.user());
                    lifeforms.learnLifeformId("minecraft:pig");
                    lifeforms.setSelected("minecraft:pig");
                    var gene = LifeformGenes.extract(actor.user(), cow).orElseThrow();
                    scene.premise(lifeforms.selectGene(gene.id()), "a cow gene is selected alongside the ordinary pig");
                    return false;
                }
                if (!fired) {
                    scene.pressAction(actor, null, "ger_life_shot", "ger_life_shot", InputMethod.CLICK,
                            GerMeleeGameTestScene.SPECIAL);
                    AbilityInput.keyRelease(GerMeleeGameTestScene.SPECIAL, actor.user());
                    fired = true;
                    return false;
                }
                GECreatedLifeformEffect effect = actor.power().userStandEffects
                        .getEffectsOfType(ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get())
                        .filter(record -> record.getTarget() instanceof Mob).findFirst().orElse(null);
                if (effect == null) {
                    return false;
                }
                var lifeform = effect.getTarget();
                scene.onClose(lifeform::discard);
                helper.assertTrue(lifeform.getType() == EntityType.PIG && !effect.isGeneCopy()
                                && effect.getItemView().is(ammo) && actor.user().getOffhandItem().isEmpty(),
                        "Life Shot with " + ammo + " must consume it and create the selected pig");
                int points = LifeformPoints.of(EntitySubtype.base(EntityType.PIG), scene.level);
                var saved = effect.toNBT();
                helper.assertTrue("minecraft:pig".equals(saved.getString("GELifeformKind"))
                                && saved.getInt("GELifeformPoints") == points
                                && LifeformBudgets.of(actor.power()).used() == points,
                        "The shot must save the ordinary pig kind and point cost");
                scene.log("selected ordinary form from ammo=" + ammo);
                lifeform.discard();
                actor = null;
                fired = false;
                return ++tested == ammunition.size();
            }
        }.start();
    }

    private static GECreatedLifeformEffect lifeform(StandPower power, Mob creature) {
        GECreatedLifeformEffect effect = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(creature.level());
        effect.setSourceItem(new ItemStack(Items.STICK));
        effect.withTarget(creature);
        power.userStandEffects.addEffect(effect);
        CreatureBonds.invalidate(creature);
        return effect;
    }
}
