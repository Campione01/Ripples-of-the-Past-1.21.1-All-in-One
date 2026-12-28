package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.entity.goal.MobCreatureAIGameTests;
import rotp.addons.stand_bearing_creatures.entity.goal.StandPowerMobGoal;
import rotp.addons.stand_bearing_creatures.entity.tactic.FriendlyStandSupport.Kind;
import rotp.addons.stand_bearing_creatures.gametest.TemplateChunkLayout;
import rotp.addons.stand_bearing_creatures.gametest.MobStandPoolGameTests;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FriendlySupportSwitchGameTests {
    private static final String BATCH = "mwp_friendly_support_switch";
    private static final ResourceLocation POLICY = ResourceLocation.fromNamespaceAndPath(MobsWithPowersAddon.MOD_ID, BATCH);
    private static final ResourceLocation STAR = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
    private static final Kind CREAM = Kind.CREAM_STARTER;
    private static final Kind PEARL = Kind.PEARL_JAM;
    private static final Kind DIAMOND = Kind.CRAZY_DIAMOND;
    private static final Kind GOLD = Kind.GOLD_EXPERIENCE;

    private FriendlySupportSwitchGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_star_cream", timeoutTicks = 425)
    public static void starPlatinumReturnsAndAttacksThroughItsSwitchLock(GameTestHelper helper) {
        combatCycle(helper, STAR, CREAM, 2.0, 200);
    }

    @GameTest(template = "empty", batch = BATCH + "_diamond_pearl", timeoutTicks = 555)
    public static void crazyDiamondReturnsFromPearlJamAndAttacksAgain(GameTestHelper helper) {
        combatCycle(helper, DIAMOND.id, PEARL, 6.0, 320);
    }

    @GameTest(template = "empty", batch = BATCH + "_gold_cream", timeoutTicks = 425)
    public static void goldExperienceReturnsFromCreamStarterAndAttacksAgain(GameTestHelper helper) {
        combatCycle(helper, GOLD.id, CREAM, 6.5, 200);
    }

    private static void combatCycle(GameTestHelper helper, ResourceLocation fighter, Kind healer, double distance, int cooldown) {
        Scene scene = new Scene(helper, fighter, healer.id, distance);
        int targetReturns = cooldown - 40;
        int firstReturn = targetReturns + 1;
        int secondTreatment = targetReturns + 80;
        scene.watchdog(secondTreatment + 165);
        scene.beginBattle();
        scene.wound(5);
        long[] casts = { -1, -1 };
        scene.observe(sample -> {
            if (casts[0] < 0 && sample.cast(healer) > 0) {
                casts[0] = sample.cast(healer) - cooldown;
                scene.check(scene.samples.values().stream().anyMatch(prior -> prior.time() < casts[0] && prior.firstOut()),
                        "Fixture battle Stand was never manifested before the first support cast");
                scene.check(!sample.firstOut() && sample.secondOut() && sample.ownerHealth() == 9,
                        "The first emergency did not switch from the battle Stand and heal four");
                // Keep the owner threatened while the wolf waits for the support cooldown to nearly finish.
                MobStandAI.setTargetOverride(scene.wolf, POLICY, ignored -> null);
            }
            if (casts[0] < 0) {
                scene.check(sample.time() < scene.started + 45, "The scheduled goal missed the first emergency: " + scene.diagnose());
                return;
            }

            long sinceFirst = sample.time() - casts[0];
            if (sinceFirst >= 1 && sinceFirst < firstReturn) {
                scene.check(!sample.firstOut() && sample.secondOut(), "The battle slot returned early: " + sample);
            }
            if (sinceFirst == targetReturns) {
                scene.supplyBattleTarget();
            }
            if (sinceFirst == firstReturn) {
                scene.check(sample.firstOut() && !sample.secondOut(), "The battle Stand missed its first legal return: " + sample);
            }
            if (sinceFirst == firstReturn + 59) {
                scene.check(scene.attacked(casts[0] + firstReturn, sample.time(), true),
                        "The returning battle Stand could not attack during its renewed switch lock");
            }
            if (sinceFirst == firstReturn) {
                scene.check(!scene.readyAt(scene.wolf, healer.casterKey, sample.time())
                                && scene.readyAt(scene.owner, healer.recipientKey, sample.time()),
                        "Fixture expected only the longer caster cooldown to remain before the second wound");
                scene.wound(5);
            }
            if (sinceFirst >= cooldown && sinceFirst < secondTreatment) {
                scene.check(scene.readyAt(scene.wolf, healer.casterKey, sample.time())
                                && sample.firstOut() && !sample.secondOut() && sample.ownerHealth() == 5,
                        "The battle Stand yielded to ready support before the reverse lock ended: " + sample);
            }
            if (casts[1] < 0 && sample.cast(healer) > casts[0] + cooldown) {
                casts[1] = sample.cast(healer) - cooldown;
                scene.check(!sample.firstOut() && sample.secondOut() && sample.ownerHealth() == 9
                                && sinceFirst == secondTreatment,
                        "The renewed emergency did not switch back to support at the expected poll: " + sample);
            }
            if (casts[1] < 0) {
                scene.check(sinceFirst < secondTreatment,
                        "The second emergency was missed after the natural caster cooldown: " + sample);
                return;
            }

            long sinceSecond = sample.time() - casts[1];
            if (sinceSecond < 60) {
                scene.check(!sample.firstOut() && sample.secondOut(), "The second support switch did not renew the tick 60 lock");
            }
            if (sinceSecond == 60) {
                scene.check(sample.firstOut() && !sample.secondOut(), "The battle Stand did not return at the second tick 60: " + sample);
            }
            if (sinceSecond == 110) {
                scene.check(scene.attacked(casts[1] + 60, sample.time(), true), "The battle Stand did not attack after its second return");
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_diamond_star", timeoutTicks = 220)
    public static void hybridDiamondSupportReturnsToPureCombatStarPlatinum(GameTestHelper helper) {
        Scene scene = new Scene(helper, STAR, DIAMOND.id, 2.0);
        scene.watchdog(205);
        scene.beginBattle();
        scene.wound(12);
        long[] castAt = { -1 };
        scene.observe(sample -> {
            if (castAt[0] < 0 && sample.diamondCast() > 0) {
                castAt[0] = sample.diamondCast() - 280;
                scene.check(!sample.firstOut() && sample.secondOut(),
                        "Crazy Diamond did not take the slot for its support barrage");
            }
            if (castAt[0] < 0) {
                scene.check(sample.time() < scene.started + 45, "Crazy Diamond missed the combat treatment");
                return;
            }

            long elapsed = sample.time() - castAt[0];
            if (elapsed < 60) {
                scene.check(!sample.firstOut() && sample.secondOut(), "Pure combat replaced hybrid support before tick 60");
            }
            if (elapsed == 60) {
                scene.check(sample.ownerHealth() == scene.owner.getMaxHealth(), "The hybrid's barrage did not heal the owner");
                scene.check(sample.firstOut() && !sample.secondOut(), "Hybrid Crazy Diamond did not return the slot to pure combat: " + sample);
            }
            if (elapsed == 115) {
                scene.check(scene.attacked(castAt[0] + 60, sample.time(), true),
                        "Star Platinum could not attack within the hybrid return's switch lock");
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_pearl_cream", timeoutTicks = 530)
    public static void pearlJamAndCreamStarterStayOutUntilDemandAndRenewTheLock(GameTestHelper helper) {
        Scene scene = new Scene(helper, PEARL.id, CREAM.id, 7.5);
        scene.watchdog(510);
        scene.beginBattle();
        scene.wound(5);
        long[] pearlAt = { -1 };
        long[] pearlBackAt = { -1 };
        scene.observe(sample -> {
            if (pearlAt[0] < 0 && sample.pearlCast() > 0) {
                pearlAt[0] = sample.pearlCast() - 320;
                scene.check(sample.firstOut() && !sample.secondOut() && sample.ownerHealth() == 9,
                        "Pearl Jam did not manifest for the first out-of-Cream-range emergency");
                scene.moveOwner(2);
                scene.owner.setHealth(12);
            }
            if (pearlAt[0] < 0) {
                scene.check(sample.time() < scene.started + 45, "Pearl Jam did not treat the first emergency");
                return;
            }
            long sincePearl = sample.time() - pearlAt[0];
            if (sincePearl == 20) {
                scene.check(sample.creamCast() == sample.time() + 200 && !sample.firstOut() && sample.secondOut()
                                && sample.ownerHealth() == 16,
                        "First manifestation started a false switch lock and blocked Cream Starter's ordinary wound");
                scene.owner.setHealth(scene.owner.getMaxHealth());
            }
            if (sincePearl > 20 && sincePearl < 320) {
                scene.check(!sample.firstOut() && sample.secondOut(), "Two pure supports did not keep their current slot without a valid treatment: " + sample);
            }
            if (sincePearl == 319) {
                scene.check(!scene.readyAt(scene.wolf, PEARL.casterKey, sample.time())
                                && scene.readyAt(scene.wolf, CREAM.casterKey, sample.time())
                                && scene.readyAt(scene.owner, PEARL.recipientKey, sample.time()),
                        "Fixture expected Pearl Jam's 320-tick caster cooldown to finish last");
                scene.moveOwner(7.5);
                scene.wound(5);
            }
            if (pearlBackAt[0] < 0 && sample.pearlCast() > pearlAt[0] + 320) {
                pearlBackAt[0] = sample.pearlCast() - 320;
                scene.check(sample.firstOut() && !sample.secondOut() && sample.ownerHealth() == 9,
                        "The new emergency did not switch back to ready Pearl Jam");
                scene.moveOwner(2);
                scene.owner.setHealth(12);
                // Shift the next eligible fight polls to +39, +59 and +79.
                // The husk continues targeting the owner through this brief loss of the wolf's own target.
                MobStandAI.setTargetOverride(scene.wolf, POLICY, ignored -> null);
            }
            if (pearlBackAt[0] < 0) {
                scene.check(sincePearl < 341, "The Pearl Jam return missed its first eligible combat window");
                return;
            }
            long sinceReturn = sample.time() - pearlBackAt[0];
            if (sinceReturn == 19) {
                scene.supplyBattleTarget();
                scene.wound(5);
            }
            if (sinceReturn > 0 && sinceReturn < 79) {
                float expectedHealth = sinceReturn <= 19 ? 12 : 5;
                scene.check(sample.firstOut() && !sample.secondOut() && sample.ownerHealth() == expectedHealth,
                        "The reverse switch escaped the lock before the next legal poll, elapsed " + sinceReturn);
            }
            if (sinceReturn == 79) {
                scene.check(!sample.firstOut() && sample.secondOut() && sample.ownerHealth() == 9
                                && sample.creamCast() == sample.time() + 200,
                        "Cream Starter did not resume treatment at the first combat poll following reverse switch tick 60");
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_cream_star", timeoutTicks = 360)
    public static void returningStarPlatinumLocksTheSlotWithReadyCreamStarter(GameTestHelper helper) {
        Scene scene = new Scene(helper, CREAM.id, STAR, 2.0);
        scene.watchdog(345);
        scene.beginBattle();
        scene.wound(5);
        long[] castAt = { -1 };
        scene.observe(sample -> {
            if (castAt[0] < 0 && sample.creamCast() > 0) {
                castAt[0] = sample.creamCast() - 200;
                scene.check(sample.firstOut() && !sample.secondOut(), "Fixture did not switch to Cream Starter");
                MobCreatureAIGameTests.refuseSummons(scene.wolf, false, true);
                scene.owner.setHealth(scene.owner.getMaxHealth());
            }
            if (castAt[0] < 0) {
                scene.check(sample.time() < scene.started + 45, "The scheduled goal missed the first emergency");
                return;
            }

            long sinceCast = sample.time() - castAt[0];
            if (sinceCast == 179) {
                scene.check(sample.firstOut() && !sample.secondOut(), "Fixture did not defer the battle slot's return");
                MobCreatureAIGameTests.refuseSummons(scene.wolf, false, false);
            }
            if (sinceCast == 180) {
                scene.check(!sample.firstOut() && sample.secondOut(), "Star Platinum did not return after its summon became legal");
                scene.wound(5);
            }
            if (sinceCast >= 200 && sinceCast < 240) {
                scene.check(scene.readyAt(scene.wolf, CREAM.casterKey, sample.time())
                                && scene.readyAt(scene.owner, CREAM.recipientKey, sample.time())
                                && !sample.firstOut() && sample.secondOut() && sample.ownerHealth() == 5,
                        "The new battle slot lock yielded to a ready support slot before tick 60");
            }
            if (sinceCast == 239) {
                scene.check(scene.attacked(castAt[0] + 180, sample.time(), false),
                        "The renewed lock prevented Star Platinum from attacking while Cream Starter was ready");
            }
            if (sinceCast == 240) {
                scene.check(sample.firstOut() && !sample.secondOut() && sample.ownerHealth() == 9,
                        "Ready Cream Starter missed the exact tick its battle-slot lock expired");
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_calm", timeoutTicks = 125)
    public static void initialCalmSupportKeepsExactlyFiftyTicksWithoutASwitch(GameTestHelper helper) {
        Scene scene = new Scene(helper, CREAM.id, STAR, 2.0);
        scene.watchdog(115);
        scene.owner.setHealth(12);
        long[] castAt = { -1 };
        scene.observe(sample -> {
            if (castAt[0] < 0 && sample.creamCast() > 0) {
                castAt[0] = sample.creamCast() - 240;
                scene.check(sample.firstOut() && !sample.secondOut() && sample.ownerHealth() == 18,
                        "Fixture did not start with a calm first manifestation");
            }
            if (castAt[0] < 0) {
                scene.check(sample.time() < scene.started + 45, "The installed goal did not use calm support");
                return;
            }

            long elapsed = sample.time() - castAt[0];
            if (elapsed < 50) {
                scene.check(sample.firstOut() && !sample.secondOut(), "Calm visibility ended before tick 50");
            }
            if (elapsed == 50) {
                scene.check(!sample.firstOut() && !sample.secondOut(),
                        "Calm visibility lasted beyond tick 50 with no previous manifested slot");
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_expired", timeoutTicks = 240)
    public static void expiredCalmDiamondSupportDoesNotOwnTheNextBattle(GameTestHelper helper) {
        Scene scene = new Scene(helper, DIAMOND.id, STAR, 2.0);
        scene.watchdog(225);
        scene.owner.setHealth(12);
        long[] castAt = { -1 };
        scene.observe(sample -> {
            if (castAt[0] < 0 && sample.diamondCast() > 0) {
                castAt[0] = sample.diamondCast() - 360;
                scene.check(sample.firstOut() && !sample.secondOut(), "Fixture did not start a calm Crazy Diamond barrage");
            }
            if (castAt[0] < 0) {
                scene.check(sample.time() < scene.started + 55, "Crazy Diamond did not start calm support");
                return;
            }

            long elapsed = sample.time() - castAt[0];
            if (elapsed == 100) {
                scene.check(!sample.firstOut() && !sample.secondOut() && sample.ownerHealth() == scene.owner.getMaxHealth(),
                        "Fixture calm treatment did not heal and retract before the new battle");
                scene.beginBattle();
            }
            if (elapsed == 180) {
                scene.check(scene.attacked(castAt[0] + 100, sample.time(), true),
                        "Expired Crazy Diamond support stole its own battle slot in the next fight");
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_replaced", timeoutTicks = 160)
    public static void replacedCalmSupportIdentityDoesNotOwnTheNextBattle(GameTestHelper helper) {
        Scene scene = new Scene(helper, CREAM.id, STAR, 2.0);
        scene.owner.setHealth(12);
        long[] castAt = { -1 };
        scene.observe(sample -> {
            if (castAt[0] < 0 && sample.creamCast() > 0) {
                castAt[0] = sample.creamCast() - 240;
                scene.check(sample.firstOut() && !sample.secondOut(), "Fixture did not manifest Cream Starter for calm support");
                scene.check(StandPowerTransitions.replace(scene.first, CREAM.id,
                        new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(DIAMOND.id))).applied(),
                        "Fixture could not replace the manifested support slot with Crazy Diamond");
                scene.keepFighterPunch(scene.first);
                scene.beginBattle();
            }
            if (castAt[0] < 0) {
                scene.check(sample.time() < scene.started + 45, "Cream Starter did not start calm support");
                return;
            }
            if (sample.time() == castAt[0] + 100) {
                scene.check(scene.attacked(castAt[0] + 1, sample.time(), true),
                        "The old support identity still owned its replacement Crazy Diamond slot in battle");
                scene.finish();
            }
        });
    }

    @GameTest(template = "empty", batch = BATCH + "_native_pool", timeoutTicks = 140)
    public static void manifestedCreamStarterDoesNotDrawNativeMovesWhileCooling(GameTestHelper helper) {
        Scene scene = new Scene(helper, CREAM.id, null, 2.0);
        scene.watchdog(130);
        // Cream Starter's bundled commands require a player. Add a real, mob-usable core punch
        // to this one power's moveset so a leaking native pool would have an observable action.
        Ability punch = ModStandAbilities.PUNCH.get().createInstance(new AbilityId(PowerClass.STAND, CREAM.id, "punch"));
        scene.first.getMoveset().abilities.put(punch.name(), punch);
        scene.beginBattle();
        scene.wound(5);
        long[] castAt = { -1 };
        boolean[] pickable = { false };
        scene.observe(sample -> {
            if (castAt[0] < 0 && sample.creamCast() > 0) {
                castAt[0] = sample.creamCast() - 200;
                scene.check(sample.firstOut() && sample.ownerHealth() == 9, "Cream Starter did not treat the fixture emergency");
                scene.owner.setHealth(scene.owner.getMaxHealth());
            }
            if (castAt[0] < 0) {
                scene.check(sample.time() < scene.started + 45, "Cream Starter did not cast during combat");
                return;
            }

            scene.check(sample.firstOut() && sample.firstMove() == null,
                    "Manifested Cream Starter drew a native attack from its pool during support cooldown");
            scene.check(TacticCooldowns.ready(scene.wolf, CreamStarterMobTactic.COOLDOWN)
                            && !scene.enemy.hasEffect(MobEffects.BLINDNESS),
                    "Manifested Cream Starter fell back to its native spray during support cooldown");
            if (sample.time() > castAt[0] + 20) {
                pickable[0] |= MobPowerUtil.availableMobAbilities(scene.first).contains(punch);
            }
            if (sample.time() == castAt[0] + 90) {
                scene.check(pickable[0] && !TacticCooldowns.ready(scene.wolf, CREAM.casterKey),
                        "Fixture did not present a pickable native action within the active support cooldown");
                scene.finish();
            }
        });
    }

    private record Sample(long time, boolean firstOut, boolean secondOut, Ability firstMove, Ability secondMove,
            float ownerHealth, long pearlCast, long creamCast, long diamondCast, long goldCast) {
        long cast(Kind kind) {
            return switch (kind) {
                case PEARL_JAM -> pearlCast;
                case CREAM_STARTER -> creamCast;
                case CRAZY_DIAMOND -> diamondCast;
                default -> throw new IllegalArgumentException("No clock recorded for " + kind);
            };
        }
    }

    private static final class Scene {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 center;
        final long started;
        final Cow owner;
        final StableWolf wolf;
        final StandPower first;
        final StandPower second;
        final Map<Long, Sample> samples = new HashMap<>();
        Husk enemy;
        Vec3 ownerPosition;
        Vec3 enemyPosition;
        long lastSample;
        boolean finished;

        Scene(GameTestHelper helper, ResourceLocation firstId, ResourceLocation secondId, double ownerDistance) {
            this.helper = helper;
            level = helper.getLevel();
            started = level.getGameTime();
            lastSample = started - 1;
            center = TemplateChunkLayout.absolute(helper, new Vec3(2.5, 4, 2.5), 0.5, 12, 0.5, 6);
            owner = new Cow(EntityType.COW, level);
            owner.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
            owner.setHealth(20);
            owner.setInvulnerable(true);
            ownerPosition = center.add(ownerDistance, 0, 0.5);
            add(owner, ownerPosition);
            wolf = new StableWolf(level);
            wolf.setOwnerUUID(owner.getUUID());
            wolf.setTame(true, false);
            wolf.setHealth(wolf.getMaxHealth());
            wolf.setInvulnerable(true);
            add(wolf, center);
            check(CreatureBonds.isBondedTo(wolf, owner.getUUID()), "Fixture wolf did not inherit its owner's bond");
            check(wolf.goalSelector.getAvailableGoals().stream().anyMatch(goal -> goal.getGoal() instanceof StandPowerMobGoal),
                    "Fixture wolf is missing its installed Stand goal");
            check(MobStandPoolGameTests.grantForTest(wolf, JojoRegistries.DEFAULT_STANDS_REG.get(firstId)),
                    "Fixture could not give the primary Stand " + firstId);
            first = StandPower.get(wolf);
            first.setStamina(first.getMaxStamina());
            keepFighterPunch(first);
            if (secondId != null) {
                check(StandSlots.enable(wolf, POLICY, 1), "Fixture could not enable its second Stand slot");
                second = StandSlots.power(wolf, 1);
                check(StandPowerTransitions.insert(second, new StandInstance(JojoRegistries.DEFAULT_STANDS_REG.get(secondId))).applied(),
                        "Fixture could not give the secondary Stand " + secondId);
                second.setStamina(second.getMaxStamina());
                keepFighterPunch(second);
            }
            else {
                second = null;
            }
            wolf.beforeTick = () -> {
                pin(wolf, center);
                pin(owner, ownerPosition);
                if (enemy != null) {
                    pin(enemy, enemyPosition);
                    if (enemy.getTarget() != owner) {
                        enemy.setTarget(owner);
                    }
                }
            };
            MobStandAI.setTargetOverride(wolf, POLICY, ignored -> null);
            wolf.afterTick = () -> {
                long now = level.getGameTime();
                samples.put(now, new Sample(now, isOut(first), isOut(second), nativeMove(first), nativeMove(second),
                        owner.getHealth(), cooldown(PEARL), cooldown(CREAM), cooldown(DIAMOND), cooldown(GOLD)));
                lastSample = now;
            };
        }

        void beginBattle() {
            enemy = new Husk(EntityType.HUSK, level);
            enemy.setInvulnerable(true);
            enemyPosition = center.add(2.5, 0, -0.5);
            add(enemy, enemyPosition);
            enemy.setTarget(owner);
            supplyBattleTarget();
        }

        void supplyBattleTarget() {
            MobStandAI.setTargetOverride(wolf, POLICY, ignored -> enemy);
        }

        void keepFighterPunch(StandPower power) {
            ResourceLocation type = power.getPowerType().getId();
            if (type.equals(STAR) || type.equals(DIAMOND.id) || type.equals(GOLD.id)) {
                // Preserve the actor's actual native click attack and remove held moves from this fixture only.
                var moves = power.getMoveset().abilities;
                check(moves.containsKey("punch"), "Fixture combat Stand has no native light punch: " + type);
                moves.keySet().removeIf(name -> !name.equals("punch"));
            }
        }

        private static void pin(Mob mob, Vec3 position) {
            mob.setDeltaMovement(Vec3.ZERO);
            mob.setPos(position);
        }

        private void add(Mob mob, Vec3 at) {
            mob.setNoGravity(true);
            mob.setPersistenceRequired();
            mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
            mob.setPos(at);
            helper.assertTrue(level.addFreshEntity(mob) && level.isPositionEntityTicking(mob.blockPosition()),
                    "Fixture actor is outside the ticking template chunk");
        }

        void moveOwner(double distance) {
            ownerPosition = center.add(distance, 0, 0.5);
            pin(owner, ownerPosition);
        }

        void wound(float remaining) {
            owner.removeEffect(MobEffects.ABSORPTION);
            owner.setHealth(remaining + 1);
            owner.setInvulnerable(false);
            boolean hit = owner.hurt(owner.damageSources().mobAttack(enemy), 1);
            owner.setInvulnerable(true);
            pin(owner, ownerPosition);
            check(hit && owner.getHealth() == remaining,
                    "Fixture's attack did not leave the intended wound: " + diagnose());
        }

        boolean readyAt(Mob mob, String key, long time) {
            return time >= mob.getPersistentData().getLong(key);
        }

        private long cooldown(Kind kind) {
            return wolf.getPersistentData().getLong(kind.casterKey);
        }

        boolean attacked(long from, long through, boolean primary) {
            return samples.values().stream().anyMatch(sample -> sample.time() >= from && sample.time() <= through
                    && (primary ? sample.firstMove() : sample.secondMove()) != null);
        }

        void observe(Consumer<Sample> observe) {
            long[] consumed = { started - 1 };
            helper.onEachTick(() -> {
                while (!finished && consumed[0] < lastSample) {
                    Sample sample = samples.get(++consumed[0]);
                    if (sample != null) {
                        observe.accept(sample);
                    }
                }
            });
        }

        void watchdog(int ticks) {
            helper.runAfterDelay(ticks, () -> check(finished, "The fixture stalled: " + diagnose()));
        }

        String diagnose() {
            return "elapsed=" + (level.getGameTime() - started) + ", wolf ticks=" + wolf.tickCount
                    + ", owner distance=" + wolf.distanceTo(owner) + ", owner hp=" + owner.getHealth()
                    + ", enemy targeting owner=" + (enemy != null && enemy.getTarget() == owner)
                    + ", last sample=" + samples.get(lastSample);
        }

        void check(boolean condition, String message) {
            if (!condition) {
                close();
                helper.fail(message);
            }
        }

        void finish() {
            close();
            helper.succeed();
        }

        private void close() {
            finished = true;
            MobCreatureAIGameTests.refuseSummons(wolf, false, false);
            MobStandAI.clear(wolf, POLICY);
            StandSlots.unsummonAll(wolf);
            wolf.discard();
            owner.discard();
            if (enemy != null) {
                enemy.discard();
            }
        }
    }

    private static boolean isOut(StandPower power) {
        StandEntity stand = power == null ? null : power.getSummonedStandEntity();
        return stand != null && stand.isAlive() && !stand.isBeingRetracted()
                && (stand.getCurStandAction() == null || stand.getCurStandAction().ability != ModSpecialActions.STAND_UNSUMMON.get());
    }

    private static Ability nativeMove(StandPower power) {
        StandEntity stand = power == null ? null : power.getSummonedStandEntity();
        var action = stand == null ? null : stand.getCurStandAction();
        return action != null && !action.isOver() && action.ability instanceof StandEntityAbility ability ? ability : null;
    }

    private static final class StableWolf extends Wolf {
        Runnable beforeTick = () -> {};
        Runnable afterTick = () -> {};

        StableWolf(ServerLevel level) {
            super(EntityType.WOLF, level);
        }

        @Override
        public void tick() {
            beforeTick.run();
            super.tick();
            afterTick.run();
        }
    }
}
