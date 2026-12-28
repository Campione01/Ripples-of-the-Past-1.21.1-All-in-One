package rotp.addons.heyya.compat.mwp;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.heyya.ForesightPayload;
import rotp.addons.heyya.HeyYaGameTests;
import rotp.addons.heyya.HeyYaMod;
import rotp.addons.heyya.HeyYaState;
import rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.Relation;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder("rotp_heyya")
@PrefixGameTestTemplate(false)
public final class HeyYaMobGameTests {
    private static final String BATCH = "hey_ya_mob";
    private static final ResourceLocation TARGET = HeyYaMod.id("mob_test_target");

    private HeyYaMobGameTests() {}

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH, timeoutTicks = 40)
    public static void hostileMobCheersAndHitsWithItsOwnBody(GameTestHelper helper) {
        run(helper, scene -> {
            var husk = scene.husk(3.5, 3.5);
            var enemy = scene.add(EntityType.PILLAGER.create(helper.getLevel()), 4.5, 3.5);
            var type = HeyYaMod.HEY_YA.get();
            helper.assertTrue(MobStandRollAdjusters.adjust(husk, type, MobStandSource.SPAWN) == type,
                    "An existing Hey Ya! roll was replaced");
            StandPower power = scene.give(husk);
            husk.setTarget(enemy);
            enemy.setTarget(husk);
            helper.assertTrue(MobStandAI.target(husk) == enemy && !MobStandAI.standOnly(husk)
                    && husk.getAttributeValue(Attributes.ATTACK_DAMAGE) > 0 && husk.canAttack(enemy)
                    && husk.isWithinMeleeAttackRange(enemy), "The husk needs a valid melee target");
            float health = enemy.getHealth();
            think(husk);
            helper.assertTrue(power.isSummoned() && power.getSummonedStandEntity() == null,
                    "Hey Ya! should be on the husk's shoulder without a fighting entity");
            assertCheered(helper, husk);
            var hit = enemy.getLastDamageSource();
            helper.assertTrue(enemy.getHealth() < health && hit != null && hit.is(DamageTypes.MOB_ATTACK)
                    && hit.getDirectEntity() == husk && husk.getLastHurtMob() == enemy,
                    "The husk did not land its own ordinary melee attack");
            assertUnbuffed(helper, enemy);
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH, timeoutTicks = 40)
    public static void bondedMobWarnsAndCheersOwnerWithoutFriendlyFire(GameTestHelper helper) {
        run(helper, scene -> {
            var owner = scene.player();
            var observer = scene.player();
            observer.setPos(helper.absoluteVec(new Vec3(1.5, 2, 4.5)));
            var wolf = scene.pet(owner, 3.5, 2.5);
            var ally = scene.pet(owner, 4.5, 2.5);
            var enemy = scene.husk(5.5, 5.5);
            StandPower power = scene.give(wolf);
            owner.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 300));
            enemy.setTarget(owner);
            wolf.setTarget(enemy);
            helper.assertTrue(CreatureBonds.relation(wolf, owner) == Relation.OWNER
                    && CreatureBonds.relation(wolf, ally) == Relation.FRIEND
                    && CreatureBonds.relation(wolf, enemy) == Relation.HOSTILE
                    && MobStandAI.target(wolf) == enemy && enemy.getTarget() == owner,
                    "The bonded wolf needs an enemy pursuing its owner");
            float ownerHealth = owner.getHealth();
            float allyHealth = ally.getHealth();
            think(wolf);
            assertCheered(helper, owner);
            helper.assertTrue(!owner.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Cheer left the owner slowed");
            var mark = ForesightPayload.current(owner);
            helper.assertTrue(mark != null && mark.fromCompanion() && mark.owner().equals(owner.getUUID())
                    && mark.contact().filter(contact -> contact.id() == enemy.getId()
                            && contact.uuid().equals(enemy.getUUID())).isPresent(),
                    "The owner did not receive a warning identifying the attacking husk");
            helper.assertTrue(ForesightPayload.current(observer) == null && !enemy.isCurrentlyGlowing(),
                    "A bystander could see the owner's warning");
            assertUnbuffed(helper, enemy);

            wolf.setTarget(null);
            enemy.discard();
            helper.assertTrue(power.isAbilityOnCooldown("cheer_on") && !power.isAbilityOnCooldown("lucky_break"),
                    "Cheer must be cooling down while Lucky Break is still available");
            for (LivingEntity friend : List.of(owner, ally)) {
                MobStandAI.setTargetOverride(wolf, TARGET, ignored -> friend);
                helper.assertTrue(MobStandAI.target(wolf) == friend && wolf.isWithinMeleeAttackRange(friend),
                        "The forced friendly target must be in reach");
                think(wolf);
                helper.assertTrue(wolf.friendlyAttacks == 0 && owner.getHealth() == ownerHealth
                        && ally.getHealth() == allyHealth, "The wolf attacked its owner or a fellow pet");
                helper.assertTrue(HeyYaState.view(wolf).breakUntil() == 0 && !power.isAbilityOnCooldown("lucky_break"),
                        "A friendly target spent Lucky Break");
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = HeyYaMod.MOD_ID, batch = BATCH, timeoutTicks = 40)
    public static void bondedMobCheersSickAllyOverCloserEnemy(GameTestHelper helper) {
        run(helper, scene -> {
            var owner = scene.player();
            var wolf = scene.pet(owner, 3.5, 2.5);
            var enemy = scene.husk(3.5, 3.5);
            var ally = scene.pet(owner, 3.5, 5.5);
            scene.give(wolf);
            enemy.setTarget(ally);
            enemy.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300));
            ally.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300));
            helper.assertTrue(owner.getHealth() == owner.getMaxHealth() && MobStandAI.target(wolf) == null
                    && CreatureBonds.relation(wolf, ally) == Relation.FRIEND
                    && CreatureBonds.relation(wolf, enemy) == Relation.HOSTILE
                    && wolf.distanceToSqr(enemy) < wolf.distanceToSqr(ally),
                    "A closer enemy must threaten the sick ally while the wolf has no combat target");
            think(wolf);
            assertCheered(helper, ally);
            helper.assertTrue(!ally.hasEffect(MobEffects.WEAKNESS) && enemy.hasEffect(MobEffects.WEAKNESS),
                    "Cheer must cleanse only the fellow pet");
            assertUnbuffed(helper, enemy);
            assertUnbuffed(helper, owner);
        });
    }

    private static void assertCheered(GameTestHelper helper, LivingEntity recipient) {
        var speed = recipient.getEffect(MobEffects.MOVEMENT_SPEED);
        var haste = recipient.getEffect(MobEffects.DIG_SPEED);
        helper.assertTrue(speed != null && speed.getAmplifier() == 0 && haste != null && haste.getAmplifier() == 0
                && HeyYaState.encouraged(recipient), "Expected Cheer, Speed I and Haste I on " + recipient);
    }

    private static void assertUnbuffed(GameTestHelper helper, LivingEntity other) {
        helper.assertTrue(!other.hasEffect(MobEffects.MOVEMENT_SPEED) && !other.hasEffect(MobEffects.DIG_SPEED)
                && !HeyYaState.encouraged(other), "Cheer reached an unintended recipient " + other);
    }

    // Advance only the goal installed by MWP. A vanilla melee goal cannot land the hit for the tactic.
    private static void think(Mob mob) {
        var goal = mob.goalSelector.getAvailableGoals().stream().map(wrapped -> wrapped.getGoal())
                .filter(StandPowerMobGoal.class::isInstance).findFirst().orElseThrow();
        for (int tick = 0; tick < 20; tick++) goal.tick();
    }

    private static void run(GameTestHelper helper, Consumer<Scene> scenario) {
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(ModList.get().isLoaded("rotp_mwp"), "Missing MWP GameTest runtime");
            try (Scene scene = new Scene(helper)) {
                scenario.accept(scene);
            }
            helper.succeed();
        });
    }

    // Detect attempts even if the core's friendly fire protection cancels the damage.
    private static final class GuardWolf extends Wolf {
        int friendlyAttacks;

        GuardWolf(ServerPlayer owner) {
            super(EntityType.WOLF, owner.serverLevel());
            setOwnerUUID(owner.getUUID());
            setTame(true, false);
            setHealth(getMaxHealth());
        }

        @Override
        public boolean doHurtTarget(Entity target) {
            if (target instanceof LivingEntity living && CreatureBonds.relation(this, living).isFriendly()) {
                friendlyAttacks++;
            }
            return super.doHurtTarget(target);
        }
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final List<Mob> mobs = new ArrayList<>();
        final List<ServerPlayer> players = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
        }

        ServerPlayer player() {
            var player = HeyYaGameTests.player(helper);
            players.add(player);
            var power = StandPower.get(player);
            helper.assertTrue(power == null || !power.hasPower(), "The player must have no Stand");
            return player;
        }

        Husk husk(double x, double z) {
            return add(new Husk(EntityType.HUSK, helper.getLevel()), x, z);
        }

        GuardWolf pet(ServerPlayer owner, double x, double z) {
            var wolf = add(new GuardWolf(owner), x, z);
            CreatureBonds.invalidate(wolf);
            helper.assertTrue(CreatureBonds.isBondedTo(wolf, owner.getUUID()), "Missing wolf bond");
            return wolf;
        }

        <T extends Mob> T add(T mob, double x, double z) {
            mob.setPos(helper.absoluteVec(new Vec3(x, 2, z)));
            mob.setNoAi(true);
            mob.setNoGravity(true);
            mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
            helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Could not add " + mob);
            mobs.add(mob);
            return mob;
        }

        StandPower give(Mob user) {
            var power = PowerClass.STAND.attachGet(user);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(HeyYaMod.HEY_YA.get())).applied()
                    && MobStandTactics.has(power) && power.getPowerType().getId().equals(HeyYaMod.id("hey_ya")),
                    "Hey Ya! needs a registered mob tactic and an equipped user");
            power.setStamina(power.getMaxStamina());
            return power;
        }

        @Override
        public void close() {
            for (Mob mob : mobs) {
                if (mob.isRemoved()) continue;
                MobStandAI.clear(mob, TARGET);
                var power = StandPower.get(mob);
                if (power != null && power.isSummoned()) power.getPowerType().forceUnsummon(mob, power);
                mob.discard();
            }
            players.forEach(HeyYaGameTests::remove);
        }
    }
}
