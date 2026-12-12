package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryInfections;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryMonstersStandEntity;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.kind.DinosaurSources;
import rotp.addons.scarymonsters.state.ScaryInfectionData;
import rotp.core.api.stand.StandEffectResistanceEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(ScaryMonstersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScaryInfectionGameTests {
    private static final int TIMEOUT = 1450 + GameTestChunkTickets.WAIT_TICKS;

    private ScaryInfectionGameTests() {}

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void noMeleeHitStillStartsCooldown(GameTestHelper helper) {
        start(helper, "ScaryNoHit", f -> {
            Cow nearby = f.mob(EntityType.COW, 2.0);
            f.arm();
            helper.assertTrue(nearby.isAlive(), "Arming infected or converted a nearby unhit mob");
            Arrow arrow = EntityType.ARROW.create(f.level);
            helper.assertTrue(nearby.hurt(f.level.damageSources().arrow(arrow, f.owner), 1.0F),
                    "Projectile control did not land");
            f.after(90, () -> helper.assertTrue(!f.power.isAbilityOnCooldown("dinosaurify"),
                    "Cooldown started before the armed window closed"));
            f.after(105, () -> helper.assertTrue(f.power.getAbilityCooldown("dinosaurify") >= 290,
                    "Unspent window did not start the configured cooldown: " + f.power.getAbilityCooldown("dinosaurify")));
            f.after(170, () -> {
                helper.assertTrue(nearby.isAlive() && f.dinosaurs().isEmpty(),
                        "A projectile or proximity substituted for a melee hit");
                f.melee(nearby);
            });
            f.after(335, () -> helper.assertTrue(nearby.isAlive() && f.dinosaurs().isEmpty(),
                    "A melee hit outside the armed window infected a target"));
            f.after(406, () -> {
                helper.assertTrue(!f.power.isAbilityOnCooldown("dinosaurify"), "Cooldown did not expire");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void resolveExtendsWindowAndEveryHitInfects(GameTestHelper helper) {
        start(helper, "ScaryResolve", f -> {
            f.power.setResolveLevel(2);
            f.arm();
            Cow first = f.mob(EntityType.COW, 2);
            Cow second = f.mob(EntityType.COW, 3);
            Cow late = f.mob(EntityType.COW, 4);
            f.standHit(first);
            f.melee(second);
            helper.assertTrue(infection(first) != null && infection(second) != null,
                    "One activation did not infect both melee targets");
            f.after(130, () -> {
                helper.assertTrue(!f.power.isAbilityOnCooldown("dinosaurify"), "Resolve window closed at its base duration");
                f.standHit(first);
                helper.assertTrue(infection(first).getDuration() == 128, "Repeat hit did not renew the virus");
                f.standHit(late);
                helper.assertTrue(infection(late) != null, "Resolve did not extend the armed window");
            });
            f.after(185, () -> {
                helper.assertTrue(f.power.getAbilityCooldown("dinosaurify") >= 290,
                        "Cooldown did not start after the Resolve-extended window");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void laterDamageShortensTheTimerButCannotBeatTheFloor(GameTestHelper helper) {
        start(helper, "ScaryDamage", f -> {
            f.arm();
            Cow target = f.mob(EntityType.COW, 2);
            Cow mount = f.mob(EntityType.COW, 3);
            helper.assertTrue(target.startRiding(mount, true), "Mounted target fixture failed");
            // Owner 2026-11-25: a virus hit deals its own damage (ScaryKindGameTests pins that); one point keeps the
            // cow at nine for the timer below.
            f.standHit(target, 1);
            helper.assertTrue(target.getHealth() == target.getMaxHealth() - 1,
                    "The virus hit did not deal its one damage");
            f.after(23, () -> helper.assertTrue(target.hurt(f.level.damageSources().generic(), 8.0F)
                            && target.getHealth() == 1.0F,
                    "Fixture damage did not reduce the mob to ten percent health"));
            f.after(38, () -> helper.assertTrue(target.isAlive(), "Mob converted before the 25 percent floor"));
            f.after(45, () -> {
                var dinosaurs = f.dinosaurs();
                helper.assertTrue(target.isRemoved() && mount.isAlive() && dinosaurs.size() == 1
                                && target.getUUID().equals(dinosaurs.getFirst().getSourceEntityNbt().getUUID("UUID")),
                        "Later damage did not shorten the rest of the conversion");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void normalPlayerDamageAndScaryKillBecomePossession(GameTestHelper helper) {
        start(helper, "ScaryFatal", f -> {
            OnlinePlayer target = f.victim(2);
            f.arm();
            maxHealth(target, 60);
            target.getInventory().setItem(0, Items.DIAMOND.getDefaultInstance());
            f.standHit(target, 4);
            helper.assertTrue(target.getHealth() == target.getMaxHealth() - 4 && infection(target) != null
                            && infection(target).getDuration() == 1200,
                    "Player damage or the sixty-second virus duration changed");
            f.after(110, () -> {
                var deathEvent = new java.util.concurrent.atomic.AtomicBoolean();
                java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDeathEvent> listener =
                        event -> { if (event.getEntity() == target) deathEvent.set(true); };
                var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
                bus.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, true,
                        net.neoforged.neoforge.event.entity.living.LivingDeathEvent.class, listener);
                try {
                    f.standHit(target, 100);
                } finally {
                    bus.unregister(listener);
                }
                helper.assertTrue(!deathEvent.get(), "Vanilla or core death side effects ran before possession");
                helper.assertTrue(target.isAlive() && target.isSpectator() && target.isInvisible()
                                && target.getVehicle() instanceof ScaryDinosaurEntity dinosaur
                                && "large".equals(dinosaur.saveWithoutId(new CompoundTag()).getString("DinosaurType"))
                                && dinosaur.hasPossessedPlayer()
                                && target.getInventory().getItem(0).is(Items.DIAMOND),
                        "Lethal infected hit lost possession or player data");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void goldenAppleAndEnchantedAppleCureButEffectClearsDoNot(GameTestHelper helper) {
        start(helper, "ScaryApple", f -> {
            f.arm();
            OnlinePlayer target = f.victim(2);
            f.standHit(target);
            Items.MILK_BUCKET.finishUsingItem(Items.MILK_BUCKET.getDefaultInstance(), f.level, target);
            helper.assertTrue(infection(target) != null, "Milk removed the virus");
            target.removeAllEffects();
            f.after(2, () -> {
                helper.assertTrue(infection(target) != null, "A general effect clear cured the virus");
                f.eat(target, Items.GOLDEN_APPLE);
                helper.assertTrue(infection(target) == null, "Golden apple did not cure the virus");
            });
            f.after(15, () -> {
                f.standHit(target);
                helper.assertTrue(infection(target) != null, "Expected a second infection");
                f.eat(target, Items.ENCHANTED_GOLDEN_APPLE);
                helper.assertTrue(infection(target) == null, "Enchanted golden apple did not cure the virus");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void weaknessAndAppleCureMobAndPossessedPlayer(GameTestHelper helper) {
        start(helper, "ScaryDinoCure", f -> {
            // Owner 2026-11-25: off by default (a dinosaur ends only by Scary Monsters' death or its user's revert).
            boolean previousCure = ScaryMonstersConfig.DINOSAUR_CURE.get();
            ScaryMonstersConfig.DINOSAUR_CURE.set(true);
            helper.testInfo.addListener(new GameTestListener() {
                @Override public void testStructureLoaded(GameTestInfo info) {}
                @Override public void testPassed(GameTestInfo info, GameTestRunner runner) {
                    ScaryMonstersConfig.DINOSAUR_CURE.set(previousCure);
                }
                @Override public void testFailed(GameTestInfo info, GameTestRunner runner) {
                    ScaryMonstersConfig.DINOSAUR_CURE.set(previousCure);
                }
                @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}
            });
            OnlinePlayer captive = f.victim(2);
            Cow cow = f.mob(EntityType.COW, 3);
            cow.setCustomName(net.minecraft.network.chat.Component.literal("Cure source"));
            ScaryMonstersService.convert(f.owner.getUUID(), cow);
            ScaryMonstersService.convert(f.owner.getUUID(), captive);
            OnlinePlayer healer = f.player("ScaryHealer", f.origin.add(4, 0, 0));
            var dinosaurs = f.dinosaurs();
            helper.assertTrue(dinosaurs.size() == 2, "Missing cure fixtures");
            for (ScaryDinosaurEntity dinosaur : dinosaurs) {
                dinosaur.setNoAi(true);
                dinosaur.setNoGravity(true);
                healer.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(Items.GOLDEN_APPLE, 2));
                dinosaur.interact(healer, net.minecraft.world.InteractionHand.MAIN_HAND);
                helper.assertTrue(healer.getMainHandItem().getCount() == 2, "Apple was consumed without Weakness");
                dinosaur.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 200));
                dinosaur.interact(healer, net.minecraft.world.InteractionHand.MAIN_HAND);
                int duration = dinosaur.getPersistentData().getInt("ScaryCureTicks");
                helper.assertTrue(healer.getMainHandItem().getCount() == 1 && duration >= 3600 && duration <= 6000
                                && !dinosaur.isRemoved() && captive.isSpectator(),
                        "Weakness and apple did not start the vanilla-length cure");
                dinosaur.getPersistentData().putInt("ScaryCureTicks", 3);
            }
            f.after(6, () -> {
                helper.assertTrue(f.level.getEntity(cow.getUUID()) instanceof Cow restored
                                && "Cure source".equals(restored.getName().getString())
                                && captive.isAlive() && !captive.isSpectator() && captive.getVehicle() == null
                                && dinosaurs.stream().allMatch(Entity::isRemoved),
                        "Dinosaur cure did not restore both original victims");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void halfRateInfectionKeepsFractionalProgressAcrossSaveAndSwitches(GameTestHelper helper) {
        start(helper, "ScaryHalfRate", f -> {
            OnlinePlayer target = f.victim(2);
            var resisted = new AtomicBoolean(true);
            Consumer<StandEffectResistanceEvent> listener = event -> {
                if (event.target() == target && resisted.get()) event.multiply(0.5D);
            };
            helper.testInfo.addListener(new GameTestListener() {
                @Override public void testStructureLoaded(GameTestInfo info) {}
                @Override public void testPassed(GameTestInfo info, GameTestRunner runner) {
                    NeoForge.EVENT_BUS.unregister(listener);
                }
                @Override public void testFailed(GameTestInfo info, GameTestRunner runner) {
                    NeoForge.EVENT_BUS.unregister(listener);
                }
                @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}
            });
            NeoForge.EVENT_BUS.addListener(StandEffectResistanceEvent.class, listener);

            var targetId = target.getUUID();
            var data = ScaryInfectionData.get(f.level);
            data.infect(targetId, f.owner.getUUID(), 6);
            f.after(3, () -> {
                var registries = f.level.registryAccess();
                var saved = ScaryInfectionData.load(data.save(new CompoundTag(), registries), registries).get(targetId);
                helper.assertTrue(saved != null && saved.elapsed() == 1.5D && saved.duration() == 6
                                && saved.owner().equals(f.owner.getUUID()),
                        "Three resisted ticks did not save one and a half ticks of infection with the same duration and owner: " + saved);
                var countdown = infection(target);
                helper.assertTrue(countdown != null && countdown.isVisible()
                                && countdown.getDuration() >= 8 && countdown.getDuration() <= 9,
                        "The countdown did not show the remaining time at half speed");
                data.updateElapsed(targetId, saved.owner(), saved.elapsed(), saved.duration());
                resisted.set(false);
            });
            f.after(4, () -> {
                var resumed = data.get(targetId);
                var countdown = infection(target);
                helper.assertTrue(resumed != null && resumed.elapsed() == 2.5D,
                        "Returning to full speed discarded fractional infection progress");
                helper.assertTrue(countdown != null && countdown.getDuration() >= 3 && countdown.getDuration() <= 4,
                        "The countdown did not return to full-speed timing");
                resisted.set(true);
            });
            f.after(10, () -> helper.assertTrue(!target.isSpectator() && data.get(targetId) != null,
                    "The player converted before six ticks of accumulated infection"));
            f.after(11, () -> {
                helper.assertTrue(target.isSpectator() && target.getVehicle() instanceof ScaryDinosaurEntity
                                && data.get(targetId) == null && infection(target) == null,
                        "The infected player did not convert after six ticks of accumulated infection");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void corpsePartsExtendPlayerTimerByTwoMinutesEach(GameTestHelper helper) {
        start(helper, "ScaryCorpse", f -> {
            OnlinePlayer target = f.victim(2);
            f.arm();
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_ears"));
            helper.assertTrue(ScaryInfections.isCorpsePart(
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_ears"))
                            && !ScaryInfections.isCorpsePart(net.minecraft.resources.ResourceLocation.withDefaultNamespace("saint_corpse_ears"))
                            && ScaryInfections.playerDuration(1) == 3600 && ScaryInfections.playerDuration(2) == 6000,
                    "Corpse IDs or the two-minute increment were not recognized");
            ResourceLocation leftEye = d4c("saint_corpse_left_eye");
            ResourceLocation rightEye = d4c("saint_corpse_right_eye");
            ResourceLocation bundle = d4c("saint_corpse_eye_bundle");
            ResourceLocation completeCorpse = d4c("complete_saint_corpse");
            ResourceLocation legacyEyes = d4c("saint_corpse_eyes");
            ResourceLocation replica = d4c("saint_corpse_replica");
            List<ResourceLocation> allParts = List.of("ears", "head", "heart", "left_arm", "right_arm",
                            "legs", "thorax", "spine", "left_eye", "right_eye").stream()
                    .map(part -> d4c("saint_corpse_" + part)).toList();

            helper.assertTrue("rotp_d4c:saint_corpse_parts".equals(ScaryInfections.SAINT_CORPSE_PARTS.location().toString())
                            && ScaryInfections.isCorpsePart(leftEye) && ScaryInfections.isCorpsePart(rightEye)
                            && ScaryInfections.isCorpsePart(bundle),
                    "The new eyes or the eye bundle do not receive corpse item protection");
            helper.assertTrue(ScaryInfections.distinctCorpseParts(List.of(completeCorpse), Set.of()) == 10
                            && ScaryInfections.distinctCorpseParts(List.of(), allParts) == 10
                            && ScaryInfections.distinctCorpseParts(List.of(), allParts.subList(0, 9)) == 9
                            && ScaryInfections.playerDuration(10) == 25200,
                    "The complete corpse and absorption do not agree on ten parts and 25200 ticks");
            helper.assertTrue(ScaryInfections.distinctCorpseParts(List.of(leftEye, leftEye), Set.of(leftEye)) == 1
                            && ScaryInfections.distinctCorpseParts(List.of(leftEye), Set.of(rightEye)) == 2
                            && ScaryInfections.distinctCorpseParts(List.of(rightEye), Set.of()) == 1,
                    "The eyes do not count separately with the same side deduplicated");
            helper.assertTrue(ScaryInfections.distinctCorpseParts(List.of(bundle), Set.of()) == 2
                            && ScaryInfections.distinctCorpseParts(List.of(bundle, leftEye, bundle), Set.of(rightEye)) == 2,
                    "The eye bundle does not contribute exactly the two eyes across all channels");
            helper.assertTrue(!ScaryInfections.isCorpsePart(legacyEyes) && !ScaryInfections.isCorpsePart(replica)
                            && ScaryInfections.distinctCorpseParts(List.of(legacyEyes, replica),
                                    Set.of(legacyEyes, replica, bundle, completeCorpse)) == 0,
                    "A legacy eye, replica, or non-part attachment entry contributed to infection time");
            if (Boolean.getBoolean("scary.testWithD4c")) {
                helper.assertTrue(item.isPresent(), "D4C was missing from the integration run");
                for (ResourceLocation id : List.of(leftEye, rightEye, bundle)) {
                    var protectedItem = BuiltInRegistries.ITEM.getOptional(id);
                    helper.assertTrue(protectedItem.isPresent()
                                    && protectedItem.get().getDefaultInstance().is(ScaryInfections.SAINT_CORPSE_PARTS),
                            "D4C did not register and tag " + id);
                }
                var legacyItem = BuiltInRegistries.ITEM.getOptional(legacyEyes);
                helper.assertTrue(legacyItem.isPresent()
                                && !ScaryInfections.isCorpsePart(legacyItem.get().getDefaultInstance()),
                        "D4C did not keep the legacy eyes as an inert item");
            }
            int duration = 1200;
            if (item.isPresent()) {
                var stack = new net.minecraft.world.item.ItemStack(item.get());
                target.getInventory().setItem(0, stack);
                var curios = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(target).orElseThrow();
                curios.setEquippedCurio("saint_corpse", 0, stack.copy());
                helper.assertTrue(curios.findFirstCurio(item.get()).isPresent(), "Fixture could not equip the Corpse part");
                // the same part carried and worn is one part
                duration = 3600;
            }
            var complete = BuiltInRegistries.ITEM.getOptional(completeCorpse);
            if (complete.isPresent()) {
                target.getInventory().setItem(1, complete.get().getDefaultInstance());
                duration = 25200;
            }
            BuiltInRegistries.ITEM.getOptional(replica).ifPresent(itemReplica ->
                    target.getInventory().setItem(2, itemReplica.getDefaultInstance()));
            f.standHit(target);
            var saved = ScaryInfectionData.get(f.level).get(target.getUUID());
            helper.assertTrue(saved != null && saved.duration() == duration,
                    "The infection's base duration did not reflect the player's Saint Corpse inventory");
            int countdown = complete.isPresent() ? duration * 2 : duration;
            helper.assertTrue(infection(target) != null && infection(target).getDuration() == countdown,
                    "The countdown did not reflect the base duration and the complete Corpse's left eye");
            helper.succeed();
        });
    }


    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void ownerRevertCancelsInfection(GameTestHelper helper) {
        start(helper, "ScaryCancel", f -> {
            f.arm();
            OnlinePlayer target = f.victim(2.0);
            f.standHit(target);
            helper.assertTrue(infection(target) != null, "Hit did not show the infection effect");
            f.owner.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
            ScaryMonstersService.revertLookedAtDinosaur(f.owner);
            helper.assertTrue(infection(target) == null, "Aimed revert did not clear its owner's infection");
            f.after(165, () -> f.assertFree(target));
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void ownerDeathCancelsInfection(GameTestHelper helper) {
        start(helper, "ScaryDeath", f -> {
            f.arm();
            OnlinePlayer target = f.victim(2.0);
            f.standHit(target);
            helper.assertTrue(infection(target) != null, "Hit did not show the infection effect");
            Cow cow = f.mob(EntityType.COW, 3);
            ScaryMonstersService.convert(f.owner.getUUID(), cow);
            helper.assertTrue(cow.isRemoved(), "Owner-death fixture failed to convert the cow");
            f.owner.kill();
            helper.assertTrue(f.level.getEntity(cow.getUUID()) instanceof Cow,
                    "Owner death did not restore the original cow");
            f.after(2, () -> helper.assertTrue(infection(target) == null, "Owner death left infection active"));
            f.after(165, () -> f.assertFree(target));
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void standLossCancelsInfection(GameTestHelper helper) {
        start(helper, "ScaryLost", f -> {
            f.arm();
            OnlinePlayer target = f.victim(2.0);
            f.standHit(target);
            helper.assertTrue(infection(target) != null, "Hit did not show the infection effect");
            helper.assertTrue(StandPowerTransitions.extract(f.power, ScaryMonstersAddon.SCARY_MONSTERS.getId())
                    .status() == StandPowerTransitions.Status.APPLIED, "Fixture could not extract the Stand");
            f.after(2, () -> helper.assertTrue(infection(target) == null, "Stand loss left infection active"));
            f.after(165, () -> f.assertFree(target));
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void bossHitLeavesWindowForAValidTarget(GameTestHelper helper) {
        start(helper, "ScaryBoss", f -> {
            f.arm();
            Mob boss = f.mob(EntityType.WITHER, 2.0);
            Cow target = f.mob(EntityType.COW, 3.5);
            f.standHit(boss);
            f.standHit(target);
            helper.assertTrue(target.isAlive() && f.dinosaurs().isEmpty(), "Hit immediately converted a target");
            f.after(10, () -> helper.assertTrue(boss.isAlive(), "The Wither was eligible for infection"));
            f.after(166, () -> {
                helper.assertTrue(boss.isAlive() && target.isRemoved() && f.dinosaurs().size() == 1,
                        "Boss was infected or its refused hit consumed the window");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void milkAndBothRelogsPreservePendingPlayerPossession(GameTestHelper helper) {
        start(helper, "ScaryRelog", f -> {
            f.arm();
            OnlinePlayer target = f.victim(2.0);
            f.standHit(target);
            helper.assertTrue(infection(target) != null && infection(target).isVisible()
                            && infection(target).getDuration() > 120 && !target.isSpectator(),
                    "Player did not receive a visible countdown before possession");
            f.after(10, () -> {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200));
                Items.MILK_BUCKET.finishUsingItem(Items.MILK_BUCKET.getDefaultInstance(), f.level, target);
                helper.assertTrue(!target.hasEffect(MobEffects.MOVEMENT_SPEED), "Milk control did not clear speed");
            });
            f.after(20, () -> {
                helper.assertTrue(infection(target) != null, "Milk cured infection");
                f.owner.close();
                target.close();
            });
            ScaryInfectionData data = ScaryInfectionData.get(f.level);
            f.after(190, () -> {
                var saved = ScaryInfectionData.load(data.save(new CompoundTag(), f.level.registryAccess()),
                        f.level.registryAccess()).get(target.getUUID());
                helper.assertTrue(saved != null && saved.owner().equals(f.owner.getUUID())
                                && saved.elapsed() >= 18 && saved.elapsed() <= 22,
                        "SavedData did not retain the offline victim and elapsed ticks: " + saved);
                f.owner = f.relog(f.owner);
                OnlinePlayer restored = f.relog(target);
                helper.assertTrue(ScaryMonstersAddon.isUser(f.owner) && !restored.isSpectator(),
                        "Owner Stand or unconverted victim did not survive logout");
                f.after(3, () -> helper.assertTrue(infection(restored) != null
                                && infection(restored).getDuration() > 1100,
                        "Saved infection countdown did not resume after login"));
                f.after(1190, () -> {
                    var dinosaurs = f.dinosaurs();
                    helper.assertTrue(dinosaurs.size() == 1 && restored.isSpectator() && restored.isInvisible()
                                    && restored.getVehicle() == dinosaurs.getFirst()
                                    && restored.getUUID().equals(dinosaurs.getFirst().getPossessedPlayerUuid())
                                    && infection(restored) == null,
                            "The resumed player infection did not produce normal possession");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void dyingTargetNeverConverts(GameTestHelper helper) {
        start(helper, "ScaryDeadTarget", f -> {
            f.arm();
            OnlinePlayer target = f.victim(2.0);
            f.standHit(target);
            helper.assertTrue(infection(target) != null, "Hit did not infect the target");
            f.after(5, target::kill);
            f.after(166, () -> {
                helper.assertTrue(!target.isAlive() && infection(target) == null && f.dinosaurs().isEmpty(),
                        "A dead target kept its infection or became a dinosaur");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void ownerLogoutKeepsInfectionOnLoadedTarget(GameTestHelper helper) {
        start(helper, "ScaryOffline", f -> {
            f.arm();
            Cow target = f.mob(EntityType.COW, 2.0);
            f.standHit(target);
            target.setHealth(target.getMaxHealth());
            f.after(20, f.owner::close);
            f.after(166, () -> {
                helper.assertTrue(target.isRemoved() && f.dinosaurs().size() == 1,
                        "Logout stopped the owner's infection on a loaded target");
                f.owner = f.relog(f.owner);
                f.after(2, () -> {
                    helper.assertTrue(StandPower.get(f.owner).getAbilityCooldown("dinosaurify") >= 220,
                            "The armed window and cooldown were lost across owner logout");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void ownerDeathSettingKeepsDinosaursAndInfectionsWhenDisabled(GameTestHelper helper) {
        start(helper, "ScaryDeathOpt", f -> {
            OnlinePlayer target = f.victim(2);
            Cow cow = f.mob(EntityType.COW, 3);
            ScaryMonstersService.convert(f.owner.getUUID(), cow);
            f.arm();
            f.standHit(target);
            boolean previous = ScaryMonstersConfig.REVERT_ON_OWNER_DEATH.get();
            try {
                ScaryMonstersConfig.REVERT_ON_OWNER_DEATH.set(false);
                f.owner.kill();
                helper.assertTrue(f.dinosaurs().size() == 1 && infection(target) != null,
                        "Disabling owner-death revert still cleared its dinosaur or infection");
            } finally {
                ScaryMonstersConfig.REVERT_ON_OWNER_DEATH.set(previous);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void ownerDeathInvalidatesAnUnloadedDinosaur(GameTestHelper helper) {
        start(helper, "ScaryDormant", f -> {
            OnlinePlayer captive = f.victim(2);
            ScaryMonstersService.convert(f.owner.getUUID(), captive);
            ScaryDinosaurEntity original = f.dinosaurs().getFirst();
            var snapshot = new CompoundTag();
            helper.assertTrue(original.saveAsPassenger(snapshot), "Could not save the possessed dinosaur");
            captive.close();
            original.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            f.owner.kill();
            OnlinePlayer restored = f.relog(captive);
            helper.assertTrue(!restored.isSpectator() && restored.getVehicle() == null,
                    "Owner death did not release an unloaded possession");
            Entity reloaded = EntityType.loadEntityRecursive(snapshot, f.level, entity -> entity);
            helper.assertTrue(reloaded instanceof ScaryDinosaurEntity && f.level.addFreshEntity(reloaded),
                    "Could not reload the invalidated dinosaur");
            f.after(3, () -> {
                helper.assertTrue(reloaded.isRemoved(), "A dinosaur survived the owner's death after reloading");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void maxHealthThresholdsSetTheDinosaurTypeAndBaseStats(GameTestHelper helper) {
        start(helper, "ScaryTypes", f -> {
            float[] maximumHealth = {8, 8.5F, 40, 40.5F};
            String[] types = {"small", "medium", "medium", "large"};
            double[][] stats = {{12, 3, 0.42}, {40, 8, 0.35}, {40, 8, 0.35}, {120, 16, 0.28}};
            for (int i = 0; i < types.length; i++) {
                Cow source = f.mob(EntityType.COW, 2);
                maxHealth(source, maximumHealth[i]);
                source.setHealth(1.0F);
                if (i == 1) useAlphaVirusRoll(source);
                ScaryMonstersService.convert(f.owner.getUUID(), source);
                ScaryDinosaurEntity dinosaur = f.dinosaurFrom(source);
                helper.assertTrue(i != 1 || alphaMorph(dinosaur), "The seeded medium conversion did not produce an alpha");
                var tag = new CompoundTag();
                dinosaur.saveWithoutId(tag);
                helper.assertTrue(types[i].equals(tag.getString("DinosaurType")),
                        "Wrong type at max health " + maximumHealth[i] + ": " + tag.getString("DinosaurType"));
                String expectedType = types[i];
                if (!expectedType.equals("medium")) {
                    helper.assertTrue(dinosaur.getEntityData().getNonDefaultValues().stream()
                                    .anyMatch(entry -> expectedType.equals(entry.value())),
                            "Spawn data did not include the dinosaur type " + expectedType);
                }
                float expectedScale = switch (expectedType) {
                    case "small" -> (float) (Math.sqrt((double) source.getBbWidth() * source.getBbHeight() / (1.2 * 1.8)) * 0.6);
                    case "medium" -> 0.6F;
                    default -> 0.8F;
                };
                helper.assertTrue(Math.abs(dinosaur.getSourceScale() - expectedScale * dinosaur.getSizeFactor()) < 0.000001F,
                        "Source size was not clamped for " + types[i]);
                if (expectedType.equals("small")) {
                    dinosaur.setSourceSize(0.01F, 0.01F);
                    helper.assertTrue(dinosaur.getSourceScale() == 0.3F * dinosaur.getSizeFactor(), "Small dinosaur ignored the lower scale clamp");
                    dinosaur.setSourceSize(4, 4);
                    helper.assertTrue(dinosaur.getSourceScale() == 0.6F * dinosaur.getSizeFactor(), "Small dinosaur ignored the upper scale clamp");
                }
                if (expectedType.equals("large")) {
                    dinosaur.setSourceSize(20, 20);
                    helper.assertTrue(dinosaur.getSourceScale() == 2.0F * dinosaur.getSizeFactor(), "Large dinosaur ignored the upper scale clamp");
                }
                // The size class's stats times the kind's multipliers (owner 2026-11-25: a random kind of that size),
                // and a virus dinosaur's health and attack times virusStatFactor.
                var kind = dinosaur.getKind();
                double weaker = ScaryMonstersConfig.VIRUS_STAT_FACTOR.get();
                helper.assertTrue(kind.fits(dinosaur.getDinosaurType()), "The kind does not fit the size class");
                double health = stats[i][0] * kind.health() * weaker;
                helper.assertTrue(dinosaur.getAttributeBaseValue(Attributes.MAX_HEALTH) == health
                                && dinosaur.getMaxHealth() == expectedMaxHealth(dinosaur, health)
                                && dinosaur.getHealth() == dinosaur.getMaxHealth()
                                && dinosaur.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) == stats[i][1] * kind.attack() * weaker
                                && Math.abs(dinosaur.getAttributeBaseValue(Attributes.MOVEMENT_SPEED)
                                        - stats[i][2] * kind.speed()) < 1.0E-6
                                && dinosaur.getAttributeBaseValue(Attributes.ARMOR) == kind.armor(),
                        "Wrong base attributes for " + types[i] + " as " + kind.id());
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void virusTimesUseEachTypesMaximumAndCurrentHealth(GameTestHelper helper) {
        start(helper, "ScaryTypeTime", f -> {
            f.arm();
            float[] maximumHealth = {8, 20, 60};
            int[] remainingAtHalfHealth = {40, 80, 150};
            for (int i = 0; i < maximumHealth.length; i++) {
                Cow target = f.mob(EntityType.COW, 2);
                maxHealth(target, maximumHealth[i]);
                target.setHealth(maximumHealth[i] * 0.5F + 1.0F);
                f.standHit(target);
                helper.assertTrue(infection(target) != null
                                && infection(target).getDuration() == remainingAtHalfHealth[i],
                        "Wrong half-health virus duration at max health " + maximumHealth[i]);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void dinosaurTypeAndHealthSurviveNativeSaveLoad(GameTestHelper helper) {
        start(helper, "ScaryTypeSave", f -> {
            Cow source = f.mob(EntityType.COW, 2);
            maxHealth(source, 60);
            ScaryMonstersService.convert(f.owner.getUUID(), source);
            ScaryDinosaurEntity dinosaur = f.dinosaurFrom(source);
            float current = dinosaur.getMaxHealth() - 1.0F;
            dinosaur.setHealth(current);
            var saved = new CompoundTag();
            helper.assertTrue(dinosaur.saveAsPassenger(saved), "Could not save the typed dinosaur");
            var loaded = EntityType.loadEntityRecursive(saved, f.level, entity -> entity);
            helper.assertTrue(loaded instanceof ScaryDinosaurEntity restored
                            && "large".equals(restored.saveWithoutId(new CompoundTag()).getString("DinosaurType"))
                            && restored.getKind() == dinosaur.getKind()
                            && restored.getHealth() == current && restored.getMaxHealth() == dinosaur.getMaxHealth()
                            && restored.getSourceScale() == dinosaur.getSourceScale()
                            && restored.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)
                                    == dinosaur.getAttributeBaseValue(Attributes.ATTACK_DAMAGE),
                    "Type, kind, base stats, or current health changed on reload");
            saved.remove("DinosaurType");
            saved.remove("Kind");
            saved.remove("SizeFactor");
            saved.remove("SourceScale");
            // nor did the virus mark its dinosaurs then
            saved.remove("VirusMade");
            var legacy = EntityType.loadEntityRecursive(saved, f.level, entity -> entity);
            helper.assertTrue(legacy instanceof ScaryDinosaurEntity restored
                            && "medium".equals(restored.saveWithoutId(new CompoundTag()).getString("DinosaurType"))
                            && restored.getMaxHealth() == 40 && restored.getHealth() == 40
                            && restored.getSizeFactor() == 1.0F,
                    "An old save without a dinosaur type did not load as medium");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void sizeVariationIsBoundedAndStableAcrossSaveAndSpawnSync(GameTestHelper helper) {
        start(helper, "ScaryVariation", f -> {
            for (float health : new float[]{8, 20, 60}) {
                var sampled = new java.util.HashSet<Float>();
                for (int i = 0; i < 4; i++) {
                    Cow source = f.mob(EntityType.COW, 2);
                    maxHealth(source, health);
                    ScaryMonstersService.convert(f.owner.getUUID(), source);
                    ScaryDinosaurEntity dinosaur = f.dinosaurFrom(source);
                    float factor = dinosaur.getSizeFactor();
                    sampled.add(factor);
                    helper.assertTrue(factor >= 0.85F && factor <= 1.15F,
                            "Size factor was outside the default variation: " + factor);
                    assertStandingHitbox(helper, dinosaur);

                    var saved = new CompoundTag();
                    helper.assertTrue(dinosaur.saveAsPassenger(saved) && saved.getFloat("SizeFactor") == factor,
                            "Size factor was not saved");
                    var loaded = EntityType.loadEntityRecursive(saved, f.level, entity -> entity);
                    helper.assertTrue(loaded instanceof ScaryDinosaurEntity restored
                                    && restored.getSizeFactor() == factor
                                    && restored.getSourceScale() == dinosaur.getSourceScale(),
                            "The dinosaur changed size on reload");
                    assertStandingHitbox(helper, (ScaryDinosaurEntity) loaded);

                    ScaryDinosaurEntity replica = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
                    helper.assertTrue(replica != null, "Missing spawn data replica");
                    replica.getEntityData().assignValues(dinosaur.getEntityData().getNonDefaultValues());
                    helper.assertTrue(replica.getSizeFactor() == factor
                                    && replica.getSourceScale() == dinosaur.getSourceScale()
                                    && replica.getDinosaurType() == dinosaur.getDinosaurType(),
                            "Spawn data did not reproduce type and size");
                    assertStandingHitbox(helper, replica);
                }
                helper.assertTrue(sampled.size() > 1, "Dinosaurs of the same type did not vary");
            }
            helper.succeed();
        });
    }

    /**
     * Owner 2026-11-25: a dinosaur the virus made has virusStatFactor (0.75) of the health and attack of one Make
     * Dinosaur made; a converted player's is never weakened; the saved flag takes a changed factor at the next load.
     */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void virusDinosaursAreWeakerButConvertedPlayersAreNot(GameTestHelper helper) {
        start(helper, "ScaryWeaker", f -> {
            helper.assertTrue(ScaryMonstersConfig.VIRUS_STAT_FACTOR.getDefault() == 0.75D,
                    "The virus's stat factor is not the owner's 0.75 by default");
            double factor = ScaryMonstersConfig.VIRUS_STAT_FACTOR.get();
            try {
                Cow byVirus = f.mob(EntityType.COW, 2);
                useAlphaVirusRoll(byVirus);
                ScaryMonstersService.convert(f.owner.getUUID(), byVirus);
                ScaryDinosaurEntity weak = f.dinosaurFrom(byVirus);
                Cow bySkill = f.mob(EntityType.COW, 3);
                bySkill.getRandom().setSeed(0L);
                ScaryMonstersService.convert(f.owner.getUUID(), bySkill, weak.getKind());
                ScaryDinosaurEntity full = f.dinosaurFrom(bySkill);
                helper.assertTrue(alphaMorph(weak) && full.getVariant().isEmpty(), "The seeded pair did not have two different palettes");
                double fullBase = full.getAttributeBaseValue(Attributes.MAX_HEALTH);
                double weakBase = weak.getAttributeBaseValue(Attributes.MAX_HEALTH);
                String stats = weakBase + "/" + weak.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + " against "
                        + fullBase + "/" + full.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
                helper.assertTrue(weak.getDinosaurType() == full.getDinosaurType()
                                && Math.abs(weakBase - fullBase * factor) < 1.0E-4
                                && weak.getMaxHealth() == expectedMaxHealth(weak, weakBase)
                                && full.getMaxHealth() == expectedMaxHealth(full, fullBase)
                                && weak.getHealth() == weak.getMaxHealth()
                                && Math.abs(weak.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)
                                        - full.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) * factor) < 1.0E-6
                                && weak.getAttributeBaseValue(Attributes.MOVEMENT_SPEED)
                                        == full.getAttributeBaseValue(Attributes.MOVEMENT_SPEED),
                        "A virus dinosaur is not the skill's times " + factor + ": " + stats);
                ScaryMonstersConfig.VIRUS_STAT_FACTOR.set(0.5D);
                var savedWeak = new CompoundTag();
                var savedFull = new CompoundTag();
                helper.assertTrue(weak.saveAsPassenger(savedWeak) && full.saveAsPassenger(savedFull),
                        "fixture: could not save the dinosaurs");
                var reloadedWeak = EntityType.loadEntityRecursive(savedWeak, f.level, entity -> entity);
                var reloadedFull = EntityType.loadEntityRecursive(savedFull, f.level, entity -> entity);
                helper.assertTrue(reloadedWeak instanceof ScaryDinosaurEntity w
                                && Math.abs(w.getAttributeBaseValue(Attributes.MAX_HEALTH) - fullBase * 0.5D) < 1.0E-4
                                && w.getMaxHealth() == expectedMaxHealth(w, fullBase * 0.5D)
                                && reloadedFull instanceof ScaryDinosaurEntity s
                                && s.getAttributeBaseValue(Attributes.MAX_HEALTH) == fullBase
                                && s.getMaxHealth() == full.getMaxHealth(),
                        "A changed factor did not apply to the virus's dinosaur alone at the next load");
                ScaryMonstersConfig.VIRUS_STAT_FACTOR.set(factor);
                OnlinePlayer captive = f.victim(4);
                ScaryMonstersService.convert(f.owner.getUUID(), captive);
                ScaryDinosaurEntity player = f.dinosaurs().stream()
                        .filter(dinosaur -> captive.getUUID().equals(dinosaur.getPossessedPlayerUuid())).findFirst().orElseThrow();
                var settings = player.getDinosaurType().settings();
                double playerBase = settings.health().get() * player.getKind().health();
                helper.assertTrue(player.getAttributeBaseValue(Attributes.MAX_HEALTH) == playerBase
                                && player.getMaxHealth() == expectedMaxHealth(player, playerBase)
                                && player.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)
                                        == settings.attackDamage().get() * player.getKind().attack(),
                        "A converted player's dinosaur was weakened: " + player.getMaxHealth());
            }
            finally {
                ScaryMonstersConfig.VIRUS_STAT_FACTOR.set(factor);
            }
            helper.succeed();
        });
    }

    /**
     * Owner 2026-11-25: the virus leaves other mods' large creatures alone by default (Make Dinosaur's channel reaches
     * them); vanilla large ones and other mods' smaller ones stay infectable, and the server may let the virus reach
     * them all (virusModdedLarge) or some (virusLargeAllow).
     */
    @GameTest(template = "empty", timeoutTicks = TIMEOUT)
    public static void theVirusLeavesOtherModsLargeCreaturesAlone(GameTestHelper helper) {
        start(helper, "ScaryModdedLarge", f -> {
            helper.assertTrue(!ScaryMonstersConfig.VIRUS_MODDED_LARGE.getDefault()
                            && ScaryMonstersConfig.VIRUS_LARGE_ALLOW.getDefault().isEmpty(),
                    "The virus reaches other mods' large creatures by default");
            boolean modded = ScaryMonstersConfig.VIRUS_MODDED_LARGE.get();
            List<? extends String> allow = ScaryMonstersConfig.VIRUS_LARGE_ALLOW.get();
            ResourceLocation turtleId = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "coco_jumbo_turtle");
            @SuppressWarnings("unchecked")
            EntityType<Mob> turtles = (EntityType<Mob>) BuiltInRegistries.ENTITY_TYPE.get(turtleId);
            try {
                ScaryMonstersConfig.VIRUS_MODDED_LARGE.set(false);
                ScaryMonstersConfig.VIRUS_LARGE_ALLOW.set(List.of());
                f.arm();
                Mob large = f.mob(turtles, 2);
                maxHealth(large, 60);
                Mob medium = f.mob(turtles, 3);
                maxHealth(medium, 20);
                Cow vanilla = f.mob(EntityType.COW, 4);
                maxHealth(vanilla, 60);
                f.standHit(large);
                f.standHit(medium);
                f.standHit(vanilla);
                helper.assertTrue(infection(large) == null, "The virus reached another mod's large creature");
                helper.assertTrue(infection(medium) != null && infection(vanilla) != null,
                        "The virus left a vanilla large creature or another mod's medium one alone");
                ScaryMonstersConfig.VIRUS_LARGE_ALLOW.set(List.of(turtleId.toString()));
                Mob allowed = f.mob(turtles, 5);
                maxHealth(allowed, 60);
                f.standHit(allowed);
                helper.assertTrue(infection(allowed) != null, "The allow list did not let the virus reach its creature");
                ScaryMonstersConfig.VIRUS_LARGE_ALLOW.set(List.of());
                ScaryMonstersConfig.VIRUS_MODDED_LARGE.set(true);
                Mob any = f.mob(turtles, 6);
                maxHealth(any, 60);
                f.standHit(any);
                helper.assertTrue(infection(any) != null, "virusModdedLarge did not let the virus reach them all");
            }
            finally {
                ScaryMonstersConfig.VIRUS_MODDED_LARGE.set(modded);
                ScaryMonstersConfig.VIRUS_LARGE_ALLOW.set(allow);
            }
            helper.succeed();
        });
    }

    private static void assertStandingHitbox(GameTestHelper helper, ScaryDinosaurEntity dinosaur) {
        // A kind with a model of its own stands in that model's box; the legacy kinds in their size class's.
        var own = dinosaur.getKind().dimensions();
        var standing = own != null ? own : dinosaur.getDinosaurType().standingDimensions();
        var box = dinosaur.getBoundingBox();
        float scale = dinosaur.getSourceScale();
        helper.assertTrue(Math.abs(box.getXsize() - standing.width() * scale) < 0.00001
                        && Math.abs(box.getZsize() - standing.width() * scale) < 0.00001
                        && Math.abs(box.getYsize() - standing.height() * scale) < 0.00001,
                "Standing collision did not use the final visual size: " + box);
    }


    private static ResourceLocation d4c(String path) {
        return ResourceLocation.fromNamespaceAndPath("rotp_d4c", path);
    }

    private static void useAlphaVirusRoll(LivingEntity source) {
        var size = DinosaurSources.size(source);
        var body = DinosaurSources.body(source);
        var random = source.getRandom();
        for (long seed = 0; seed < 16_384; seed++) {
            random.setSeed(seed);
            var kind = DinosaurKinds.pickRandom(KindList.LIVING, body, size, random);
            if (kind.id().equals(DinosaurKinds.id("deinonychus")) && random.nextInt(8) == 0) {
                random.setSeed(seed);
                return;
            }
        }
        throw new IllegalStateException("No fixture seed picked an alpha deinonychus");
    }

    private static boolean alphaMorph(ScaryDinosaurEntity dinosaur) {
        return "alpha".equals(dinosaur.getVariant()) && dinosaur.getKind().id().equals(DinosaurKinds.id("deinonychus"));
    }

    private static float expectedMaxHealth(ScaryDinosaurEntity dinosaur, double base) {
        return (float) (alphaMorph(dinosaur) ? base * 1.15D : base);
    }

    private static void maxHealth(LivingEntity entity, float maximumHealth) {
        entity.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maximumHealth);
        entity.setHealth(maximumHealth);
    }


    private static MobEffectInstance infection(LivingEntity player) {
        return player.getActiveEffects().stream().filter(effect -> effect.getEffect().unwrapKey()
                .map(key -> key.location().equals(ScaryMonstersAddon.id("dinosaur_infection"))).orElse(false))
                .findFirst().orElse(null);
    }

    private static void start(GameTestHelper helper, String name, Consumer<Fixture> test) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture fixture = new Fixture(h, name);
            fixture.after(8, () -> test.accept(fixture));
        });
    }

    private static final class Fixture implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final Vec3 origin;
        private final List<OnlinePlayer> players = new ArrayList<>();
        private final List<Mob> mobs = new ArrayList<>();
        private OnlinePlayer owner;
        private final StandPower power;
        private final ScaryMonstersStandEntity stand;

        Fixture(GameTestHelper helper, String name) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 4, 0)));
            helper.testInfo.addListener(this);
            owner = player(name, origin);
            power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power,
                    new StandInstance(ScaryMonstersAddon.SCARY_MONSTERS.get())).status()
                    == StandPowerTransitions.Status.APPLIED, "Could not grant Scary Monsters");
            helper.assertTrue(ScaryMonstersAddon.SCARY_MONSTERS.get().summon(owner, power),
                    "Could not summon Scary Monsters");
            stand = ScaryMonstersService.activeStand(owner);
            helper.assertTrue(stand != null, "Could not find the summoned Stand");
        }

        void arm() {
            stand.summonLockTicks = 0;
            EntityActionAbility ability = (EntityActionAbility) power.getAbility("dinosaurify");
            helper.assertTrue(ability.checkConditions(power).isPositive(), "Dinosaurify was unavailable before arming");
            LivingComponentAction component = LivingComponentAction.getComponent(stand);
            EntityActionInstance action = ability.initActionOnAbilityUse(level, owner, stand, null);
            component.setAction(action, owner, SyncType.NO_SYNC);
            action.setPhase(ActionPhase.PERFORM, 0);
            component.tick();
            helper.assertTrue(!ability.checkSpecificConditions(power).isPositive(), "Dinosaurify could re-arm while armed");
        }

        void melee(LivingEntity target) {
            float before = target.getHealth();
            owner.attack(target);
            helper.assertTrue(target.getHealth() < before, "Fixture owner melee did not land");
        }

        void eat(OnlinePlayer player, net.minecraft.world.item.Item item) {
            player.eatForTest(item.getDefaultInstance());
        }

        void standHit(LivingEntity target) {
            standHit(target, 1);
        }

        void standHit(LivingEntity target, float damage) {
            helper.assertTrue(target.hurt(DamageUtil.make(level, ModDamageTypes.STAND_ATTACK, stand), damage),
                    "Fixture Stand attack did not land");
        }

        <T extends Mob> T mob(EntityType<T> type, double distance) {
            T mob = type.create(level);
            helper.assertTrue(mob != null, "Could not create " + type);
            mobs.add(mob);
            mob.moveTo(origin.add(distance, 0, 0));
            mob.setNoAi(true);
            mob.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(mob), "Could not add " + type);
            return mob;
        }

        OnlinePlayer victim(double distance) {
            OnlinePlayer victim = player(owner.getScoreboardName() + "V", origin.add(distance, 0, 0));
            try {
                var protection = net.minecraft.server.level.ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
                protection.setAccessible(true);
                protection.setInt(victim, 0);
            } catch (ReflectiveOperationException error) {
                throw new AssertionError("Could not clear mock player spawn protection", error);
            }
            return victim;
        }

        private OnlinePlayer player(String name, Vec3 pos) {
            OnlinePlayer player = ScaryOwnerDeathGameTests.onlinePlayer(helper, name, pos, GameType.SURVIVAL);
            players.add(player);
            player.setNoGravity(true);
            return player;
        }

        OnlinePlayer relog(OnlinePlayer offline) {
            OnlinePlayer player = new OnlinePlayer(level, offline.getGameProfile());
            players.add(player);
            player.login();
            return player;
        }

        List<ScaryDinosaurEntity> dinosaurs() {
            return level.getEntitiesOfClass(ScaryDinosaurEntity.class, owner.getBoundingBox().inflate(32),
                    dinosaur -> owner.getUUID().equals(dinosaur.getOwnerUuid()));
        }

        ScaryDinosaurEntity dinosaurFrom(LivingEntity source) {
            return dinosaurs().stream()
                    .filter(dinosaur -> dinosaur.getSourceEntityNbt().hasUUID("UUID")
                            && source.getUUID().equals(dinosaur.getSourceEntityNbt().getUUID("UUID")))
                    .findFirst().orElseThrow();
        }

        void after(int ticks, Runnable action) {
            helper.runAfterDelay(ticks, action);
        }

        void assertFree(OnlinePlayer target) {
            helper.assertTrue(target.isAlive() && !target.isSpectator() && infection(target) == null
                    && dinosaurs().isEmpty(), "Cancelled infection converted the player");
            helper.succeed();
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { cleanup(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { cleanup(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}

        private void cleanup() {
            if (owner != null) {
                ScaryInfections.cancelOwner(owner);
                for (ScaryDinosaurEntity dinosaur : dinosaurs()) {
                    for (OnlinePlayer player : players) {
                        if (!player.isRemoved() && player.getUUID().equals(dinosaur.getPossessedPlayerUuid())) {
                            ScaryMonstersService.releasePossessedPlayer(player, dinosaur);
                        }
                    }
                    dinosaur.discard();
                }
            }
            for (OnlinePlayer player : players.reversed()) {
                if (!player.isRemoved()) {
                    StandPower playerPower = StandPower.get(player);
                    if (ScaryMonstersAddon.isUser(player)) {
                        ScaryMonstersAddon.SCARY_MONSTERS.get().forceUnsummon(player, playerPower);
                    }
                    player.close();
                }
            }
            mobs.forEach(Entity::discard);
        }
    }
}
