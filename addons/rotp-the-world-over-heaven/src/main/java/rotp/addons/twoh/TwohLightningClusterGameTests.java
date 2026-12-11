package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.BlinkLanding;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohLightningClusterGameTests {
    private static final int READY = 24;
    private static final String LIGHTNING = "lightning_strike";
    private static final ResourceLocation WHOLE_CORPSE =
            ResourceLocation.fromNamespaceAndPath("rotp_d4c", "complete_saint_corpse");

    private TwohLightningClusterGameTests() {}

    @GameTest(template = "empty", batch = "twohA50LightningCap", timeoutTicks = 100)
    public static void a50LightningKeepsLivingAimAndCapsPositiveHits(GameTestHelper helper) {
        var s = new Scene(helper);
        var target = s.mob(EntityType.COW, s.origin.add(7, 0, 0));
        Vec3 center = target.position();
        Vec3 aim = center.add(0, target.getBbHeight() - 0.1, 0);
        s.watchBolts(center, 5);
        s.keepAimDuringWindup(aim, target);
        List<Integer> nativeCooldown = new ArrayList<>();
        List<Boolean> bypassTag = new ArrayList<>();
        s.observe(event -> {
            if (event.getEntity() == target) {
                nativeCooldown.add(target.invulnerableTime);
                bypassTag.add(event.getSource().is(DamageTypeTags.BYPASSES_COOLDOWN));
                if (nativeCooldown.size() == 1) {
                    event.setCanceled(true);
                }
            }
        });
        helper.runAtTickTime(READY, () -> {
            s.aimAt(aim, target);
            Vec3 landing = BlinkLanding.entityPos(s.owner, target, false);
            s.block(BlockPos.containing(landing), Blocks.STONE.defaultBlockState());
            var landingBox = s.owner.getBoundingBox().move(landing.subtract(s.owner.position()));
            helper.assertTrue(!s.level.noCollision(s.owner, landingBox), "A50 unsafe blink fixture had no obstruction");
            s.pressLightning();
        });
        helper.runAtTickTime(READY + 8, () -> {
            helper.assertTrue(target.hurt(s.level.damageSources().generic(), 16.0F) && target.invulnerableTime > 10,
                    "A50 witness did not acquire native damage cooldown");
            target.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(16);
            target.setAbsorptionAmount(16.0F);
        });
        helper.runAtTickTime(READY + 60, () -> {
            s.assertCluster(center, 3.0, 8, false);
            helper.assertTrue(s.owner.position().distanceToSqr(s.origin) < 0.001,
                    "A50 Lightning blink moved into the obstructed landing");
            helper.assertTrue(!nativeCooldown.isEmpty() && nativeCooldown.stream().allMatch(ticks -> ticks > 10),
                    "A50 Lightning reset native invulnerability before damage");
            helper.assertTrue(bypassTag.stream().allMatch(Boolean::booleanValue),
                    "A50 ordinary Lightning lacked the native cooldown-bypass tag");
            helper.assertValueEqual(nativeCooldown.size(), 5, "A50 one canceled attempt and four landed bolts");
            helper.assertValueEqual(target.getAbsorptionAmount(), 0.0F, "A50 absorption-only bolts consumed yellow hearts");
            helper.assertValueEqual(target.getHealth(), 68.0F, "A50 cap counted actual absorption and health loss");
            helper.assertValueEqual(s.power.getAbilityCooldownTotal(LIGHTNING), TwohTuning.LIGHTNING_COOLDOWN,
                    "A50 blocked blink preserved the successful Lightning cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA50LightningTotem", timeoutTicks = 100)
    public static void a50LightningCountsDamageRescuedByTotems(GameTestHelper helper) {
        var s = new Scene(helper);
        var target = s.mob(EntityType.COW, s.origin.add(7, 0, 0));
        Vec3 center = target.position();
        Vec3 aim = target.getBoundingBox().getCenter();
        s.watchBolts(center, 5);
        s.keepAimDuringWindup(aim, target);
        List<TwohLightningBolt> rescues = new ArrayList<>();
        Consumer<LivingUseTotemEvent> witness = event -> {
            if (event.getEntity() == target && event.getSource().getEntity() == s.owner
                    && event.getSource().getDirectEntity() instanceof TwohLightningBolt bolt) {
                rescues.add(bolt);
            }
        };
        NeoForge.EVENT_BUS.addListener(witness);
        s.cleanup.add(() -> NeoForge.EVENT_BUS.unregister(witness));
        helper.onEachTick(() -> {
            if (target.isAlive()) {
                target.removeEffect(MobEffects.REGENERATION);
                target.removeEffect(MobEffects.ABSORPTION);
                target.setAbsorptionAmount(0.0F);
                target.setHealth(0.5F);
                if (target.getOffhandItem().isEmpty()) {
                    target.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
                }
            }
        });
        helper.runAtTickTime(READY, () -> {
            s.aimAt(aim, target);
            s.pressLightning();
        });
        helper.runAtTickTime(READY + 60, () -> {
            s.assertCluster(center, 3.0, 8, false);
            helper.assertTrue(target.isAlive(), "A50 native totems kept the sub-one-health witness alive");
            helper.assertValueEqual(rescues.size(), 4, "A50 totem rescues spent a positive-hit slot");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA50ScaledLightning", timeoutTicks = 100)
    public static void a50MaximumClusterSnapshotsArmamentAndCorpseTable(GameTestHelper helper) {
        if (!BuiltInRegistries.ITEM.containsKey(WHOLE_CORPSE)) {
            helper.succeed();
            return;
        }
        var s = new Scene(helper);
        s.giveWholeCorpse();
        var target = s.mob(EntityType.COW, s.origin.add(6, 0, 0));
        Vec3 center = target.position();
        Vec3 aim = target.getBoundingBox().getCenter();
        var lateWitness = s.mob(EntityType.COW, center.add(0, 0, 6.5));
        s.watchBolts(center, 14);
        s.keepAimDuringWindup(aim, target);
        double previousScale = TwohConfig.value(TwohConfig.CORPSE_POWER_SCALE);
        s.cleanup.add(() -> TwohConfig.CORPSE_POWER_SCALE.set(previousScale));
        List<Boolean> trueAfterExpiry = new ArrayList<>();
        s.observe(event -> {
            if (event.getEntity() == lateWitness) {
                trueAfterExpiry.add(event.getSource().is(TwohArmament.HEAVEN_TRUE) && !TwohArmament.active(s.owner));
                event.setAmount(1.0F);
                event.setCanceled(true);
            }
        });
        boolean[] expired = {false};
        helper.onEachTick(() -> {
            if (!expired[0] && !s.bolts.isEmpty()) {
                long now = s.level.getGameTime();
                TwohArmament.tick(s.owner, now + TwohArmament.snapshot(s.owner).remainingTicks(), false);
                expired[0] = !TwohArmament.active(s.owner);
                TwohConfig.CORPSE_POWER_SCALE.set(previousScale);
            }
        });
        helper.runAtTickTime(READY, () -> {
            TwohConfig.CORPSE_POWER_SCALE.set(4.0);
            helper.assertTrue(TwohArmament.activate(s.owner), "A50 native corpse holder failed to activate Armament");
            s.aimAt(aim, target);
            s.pressLightning();
        });
        helper.runAtTickTime(READY + 60, () -> {
            s.assertCluster(center, 13.0, 48, true);
            helper.assertTrue(expired[0] && !trueAfterExpiry.isEmpty() && trueAfterExpiry.stream().allMatch(Boolean::booleanValue),
                    "A50 a late cluster bolt lost the cast-time Armament state");
            helper.assertValueEqual(lateWitness.getHealth(), 100.0F - 35.0F * trueAfterExpiry.size(),
                    "A50 true cluster restored corpse damage after cancellation and clamping");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA50ClusterIdentity", timeoutTicks = 100)
    public static void a50LightningCastsKeepDistinctIds(GameTestHelper helper) {
        var first = new Scene(helper);
        var concurrent = new Scene(helper, 16);
        var target = first.mob(EntityType.COW, first.origin.add(7, 0, 0));
        var concurrentTarget = concurrent.mob(EntityType.COW, concurrent.origin.add(7, 0, 0));
        Vec3 center = target.position();
        Vec3 concurrentCenter = concurrentTarget.position();
        Vec3 aim = target.getBoundingBox().getCenter();
        Vec3 concurrentAim = concurrentTarget.getBoundingBox().getCenter();
        first.watchBolts(center, 5);
        concurrent.watchBolts(concurrentCenter, 5);
        first.keepAimDuringWindup(aim, target);
        concurrent.keepAimDuringWindup(concurrentAim, concurrentTarget);
        first.block(BlockPos.containing(BlinkLanding.entityPos(first.owner, target, false)),
                Blocks.STONE.defaultBlockState());
        var castIds = new HashSet<Integer>();

        helper.runAtTickTime(READY, () -> {
            first.aimAt(aim, target);
            first.pressLightning();
            concurrent.aimAt(concurrentAim, concurrentTarget);
            concurrent.pressLightning();
        });
        helper.runAtTickTime(READY + 30, () -> {
            castIds.add(first.assertCluster(center, 3.0, 8, false));
            int concurrentId = concurrent.assertCluster(concurrentCenter, 3.0, 8, false);
            helper.assertValueEqual(concurrent.firstBoltTick(), first.firstBoltTick(),
                    "A50 distinct cast ID fixture started both casts on the same server tick");
            helper.assertTrue(castIds.add(concurrentId), "A50 simultaneous Lightning casts received distinct cast IDs");

            first.bolts.clear();
            first.power.restoreAbilityCooldown(LIGHTNING, 0);
            first.aimAt(aim, target);
            first.pressLightning();
        });
        helper.runAtTickTime(READY + 60, () -> {
            helper.assertTrue(castIds.add(first.assertCluster(center, 3.0, 8, false)),
                    "A50 repeated Lightning casts received distinct cast IDs");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA50LethalBolt")
    public static void a50ArmamentBoltAtDeadTargetKeepsVerticalImpactAndProtectsPet(GameTestHelper helper) {
        var s = new Scene(helper);
        if (BuiltInRegistries.ITEM.containsKey(WHOLE_CORPSE)) {
            s.giveWholeCorpse();
        }
        Vec3 impact = s.origin.add(7, 0, 0);
        var dead = s.mob(EntityType.VILLAGER, impact);
        var enemy = s.mob(EntityType.COW, impact.add(0, 0, 1));
        var pet = s.mob(EntityType.WOLF, impact.add(0, 0, -1));
        pet.tame(s.owner);
        float petHealth = pet.getHealth();
        List<LivingEntity> recipients = new ArrayList<>();
        List<Boolean> trueDamage = new ArrayList<>();
        s.observe(event -> {
            recipients.add(event.getEntity());
            trueDamage.add(event.getSource().is(TwohArmament.HEAVEN_TRUE));
        });
        helper.runAtTickTime(READY, () -> {
            dead.setHealth(1.0F);
            helper.assertTrue(dead.hurt(s.level.damageSources().generic(), 2.0F) && dead.isDeadOrDying(),
                    "A50 lethal proc fixture left the fourth-hit target alive");
            var expected = TwohCorpsePower.of(s.owner);
            TwohAttacks.armamentBolt(s.level, s.owner, dead);
            var created = s.level.getEntitiesOfClass(TwohLightningBolt.class, new AABB(impact, impact).inflate(1));
            s.tracked.addAll(created);
            helper.assertValueEqual(created.size(), 1, "A50 a killing fourth hit still produced one armament bolt");
            var bolt = created.getFirst();
            helper.assertTrue(bolt.position().equals(impact) && bolt.skyOffsetX() == 0.0F && bolt.skyOffsetZ() == 0.0F,
                    "A50 armament bolt kept a vertical path to the fourth-hit position");
            TwohLightningBoltGameTests.assertStandaloneMetadata(helper, bolt);
            helper.assertValueEqual(bolt.twohRed(), expected.fullPower(), "A50 armament bolt used the corpse colour");
            helper.assertValueEqual(recipients, List.of(enemy), "A50 armament bolt excluded its owner's pet");
            helper.assertTrue(trueDamage.getFirst(), "A50 armament bolt used the heaven_true damage source");
            helper.assertValueEqual(pet.getHealth(), petHealth, "A50 pet remained unharmed after a lethal proc");
            helper.assertValueEqual(enemy.getHealth(), 100.0F - expected.lightningDamage(),
                    "A50 armament bolt used the corpse damage table");
            helper.succeed();
        });
    }

    private record BoltSpawn(long gameTick, float performTick) {}

    private static final class Scene implements GameTestListener {
        private static final short USE_KEY = 62;
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final Vec3 origin;
        private final TwohMockPlayer owner;
        private final StandPower power;
        private final StandEntity stand;
        private final List<Runnable> cleanup = new ArrayList<>();
        private final List<Entity> tracked = new ArrayList<>();
        private final Map<TwohLightningBolt, BoltSpawn> bolts = new LinkedHashMap<>();

        private Scene(GameTestHelper helper) {
            this(helper, 0);
        }

        private Scene(GameTestHelper helper, int elevation) {
            this.helper = helper;
            this.level = helper.getLevel();
            var anchor = helper.absolutePos(BlockPos.ZERO);
            var chunk = new ChunkPos(anchor);
            this.origin = new Vec3(chunk.getMinBlockX() + 3.5, anchor.getY() + 9 + elevation, chunk.getMinBlockZ() + 8.5);
            this.owner = new TwohMockPlayer(helper);
            helper.testInfo.addListener(this);
            owner.setPos(origin);
            owner.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(owner), "A50 could not place the mock lightning caster");
            this.power = PowerClass.STAND.attachGet(owner);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                    && type.summon(owner, power), "A50 could not summon the mock caster's TWOH");
            this.stand = power.getSummonedStandEntity();
            power.setStamina(power.getMaxStamina());
        }

        private <T extends Mob> T mob(EntityType<T> type, Vec3 position) {
            T mob = type.create(level);
            helper.assertTrue(mob != null, "A50 could not create " + type);
            mob.setPos(position);
            mob.setNoGravity(true);
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            mob.setHealth(100);
            helper.assertTrue(level.addFreshEntity(mob), "A50 could not place " + type);
            mob.removeFreeWill();
            tracked.add(mob);
            return mob;
        }

        private void block(BlockPos pos, BlockState state) {
            BlockState previous = level.getBlockState(pos);
            cleanup.add(() -> level.setBlockAndUpdate(pos, previous));
            level.setBlockAndUpdate(pos, state);
        }

        private void giveWholeCorpse() {
            owner.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(WHOLE_CORPSE)));
            int previousTick = owner.tickCount;
            owner.tickCount = 20;
            try {
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
            } finally {
                owner.tickCount = previousTick;
            }
            helper.assertValueEqual(CorpsePower.parts(owner), 10, "A50 complete D4C corpse supplied ten parts");
        }

        private void aimAt(Vec3 point, LivingEntity target) {
            owner.lookAt(Anchor.EYES, point);
            stand.lookAt(Anchor.EYES, point);
            var actionTarget = new ActionTarget(target);
            LivingComponentAction.getComponent(owner).entityAim.setTarget(actionTarget);
            LivingComponentAction.getComponent(stand).entityAim.setTarget(actionTarget);
        }

        private void keepAimDuringWindup(Vec3 point, LivingEntity target) {
            helper.onEachTick(() -> {
                if (TwohAttacks.isChargingLightning(owner)) {
                    aimAt(point, target);
                }
            });
        }

        private void pressLightning() {
            var ability = power.getAbility(LIGHTNING);
            var press = BufferingState.clickOnly();
            AbilityInput.keyPress(USE_KEY, ability, owner, null, InputMethod.CLICK, 0, press, ability.getAbilityId());
            AbilityInput.keyRelease(USE_KEY, owner);
            helper.assertTrue(press.isActionSuccess && TwohAttacks.isChargingLightning(owner),
                    "A50 Lightning did not accept a click and immediate release");
        }

        private void watchBolts(Vec3 center, double extent) {
            AABB area = new AABB(center, center).inflate(extent);
            Consumer<EntityJoinLevelEvent> listener = event -> {
                if (event.getLevel() == level && event.getEntity() instanceof TwohLightningBolt bolt
                        && area.contains(bolt.position())) {
                    var action = LivingComponentAction.getCurEntityAction(stand);
                    float performTick = action != null && action.getPhase() == ActionPhase.PERFORM
                            ? action.getPhaseTick() : -1.0F;
                    bolts.put(bolt, new BoltSpawn(level.getGameTime(), performTick));
                    tracked.add(bolt);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, listener);
            cleanup.add(() -> NeoForge.EVENT_BUS.unregister(listener));
        }

        private long firstBoltTick() {
            return bolts.values().iterator().next().gameTick();
        }

        private void observe(Consumer<LivingIncomingDamageEvent> witness) {
            Consumer<LivingIncomingDamageEvent> listener = event -> {
                if (event.getSource().getEntity() == owner && event.getSource().getDirectEntity() instanceof TwohLightningBolt) {
                    witness.accept(event);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, listener);
            cleanup.add(() -> NeoForge.EVENT_BUS.unregister(listener));
        }

        private int assertCluster(Vec3 center, double radius, int expectedCount, boolean red) {
            helper.assertValueEqual(bolts.size(), expectedCount, "A50 click emitted its complete corpse-table cluster");
            long firstTick = firstBoltTick();
            int castId = bolts.keySet().iterator().next().twohCastId();
            helper.assertTrue(castId >= 0, "A50 cluster has a nonnegative cast ID");
            int index = 0;
            int exact = 0;
            int inner = 0;
            double farthest = 0;
            var skyQuadrants = new HashSet<Integer>();
            for (var entry : bolts.entrySet()) {
                var bolt = entry.getKey();
                var spawn = entry.getValue();
                helper.assertValueEqual(bolt.twohCastId(), castId, "A50 all clustered bolts shared one cast ID");
                helper.assertValueEqual(bolt.twohCastIndex(), index, "A50 clustered bolt index followed spawn order");
                helper.assertValueEqual(bolt.twohCastCount(), expectedCount, "A50 clustered bolt sent the cast count");
                int expectedTick = (int) Math.round(9.0 * index++ / (expectedCount - 1));
                helper.assertValueEqual(spawn.performTick(), (float) expectedTick, "A50 clustered bolt used its rounded perform tick");
                helper.assertValueEqual(spawn.gameTick() - firstTick, (long) expectedTick,
                        "A50 clustered bolt used its rounded server tick");
                Vec3 receivedCenter = bolt.position().add(bolt.twohCastCentreX(), bolt.twohCastCentreY(), bolt.twohCastCentreZ());
                helper.assertTrue(receivedCenter.distanceToSqr(center) < 1.0E-10,
                        "A50 clustered bolt reconstructed the cast centre from its impact");
                helper.assertValueEqual(bolt.twohCastRadius(), (float) radius, "A50 clustered bolt sent its scaled cast radius");
                Vec3 radial = bolt.position().subtract(center);
                Vec3 skyOffset = new Vec3(bolt.twohSkyOffsetX(), 0, bolt.twohSkyOffsetZ());
                double distance = radial.length();
                farthest = Math.max(farthest, distance);
                if (distance < 0.001 && spawn.gameTick() == firstTick) {
                    exact++;
                }
                if (distance <= radius / 2) {
                    inner++;
                }
                helper.assertTrue(skyOffset.lengthSqr() > 0 && (distance < 0.001 || radial.dot(skyOffset) > 0),
                        "A50 clustered bolts slanted inward from the sky");
                skyQuadrants.add((skyOffset.x > 0 ? 1 : 0) | (skyOffset.z > 0 ? 2 : 0));
                helper.assertValueEqual(bolt.twohRed(), red, "A50 clustered bolt used the corpse colour");
            }
            helper.assertValueEqual(exact, 1, "A50 first cluster step hit the exact aimed living position");
            helper.assertTrue(inner > expectedCount / 2 && farthest > radius - 0.01 && farthest <= radius + 0.01,
                    "A50 cluster used its scaled radius with a center-biased distribution");
            helper.assertValueEqual(skyQuadrants.size(), 4, "A50 incoming sky origins surrounded the aim");
            return castId;
        }

        private void close() {
            cleanup.forEach(Runnable::run);
            tracked.forEach(Entity::discard);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
