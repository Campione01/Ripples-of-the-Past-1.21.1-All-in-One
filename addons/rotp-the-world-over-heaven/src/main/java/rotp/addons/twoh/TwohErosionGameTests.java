package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohErosionGameTests {
    private static final String DEATH_KEY = "death.attack.rotp_twoh.erosion";
    private static final String CLAIM_KEY = "rotp_d4c:corpse_claim";
    private static final String CORPSE_NAME = "A54 erosion corpse";
    private static final List<ResourceLocation> PARTS = List.of(
            "ears", "left_eye", "head", "heart", "left_arm", "right_arm", "legs", "thorax", "spine", "right_eye"
    ).stream().map(name -> d4c("saint_corpse_" + name)).toList();

    private TwohErosionGameTests() {}

    @GameTest(template = "empty", batch = "twohA54ErosionCadence")
    public static void a54ErosionKeepsCadenceAcrossRefreshAndUsesCurrentMaxHealth(GameTestHelper helper) {
        var caster = caster(helper);
        var victim = witness(helper, EntityType.COW, 2);
        var level = helper.getLevel();
        long start = level.getGameTime();
        var times = new ArrayList<Long>();
        Consumer<LivingDamageEvent.Post> damage = event -> {
            if (event.getEntity() == victim && event.getSource().is(TwohErosion.EROSION_DAMAGE)) {
                times.add(level.getGameTime() - start);
            }
        };
        NeoForge.EVENT_BUS.addListener(damage);
        cleanup(helper, () -> NeoForge.EVENT_BUS.unregister(damage));
        TwohErosion.apply(caster, victim, null);
        helper.assertTrue(TwohErosion.erodedRemainingTicks(victim) > 0, "A54 application did not start erosion");

        helper.runAfterDelay(10, () -> {
            int remaining = TwohErosion.erodedRemainingTicks(victim);
            TwohErosion.apply(caster, victim, null);
            helper.assertTrue(TwohErosion.erodedRemainingTicks(victim) > remaining, "A54 contact did not renew erosion");
        });
        helper.runAfterDelay(14, () -> {
            helper.assertTrue(times.isEmpty(), "A54 erosion damaged earlier than tick 15");
            assertAmount(helper, victim.getHealth(), 100, "health before first pulse");
        });
        helper.runAfterDelay(15, () -> {
            helper.assertValueEqual(List.copyOf(times), List.of(15L), "A54 first pulse survived refresh");
            assertAmount(helper, victim.getHealth(), 99, "health after first pulse");
        });
        helper.runAfterDelay(20, () -> victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200));
        helper.runAfterDelay(30, () -> {
            helper.assertValueEqual(List.copyOf(times), List.of(15L, 30L), "A54 subsequent 15-tick pulse");
            assertAmount(helper, victim.getHealth(), 97, "second pulse used the changed maximum health");
            helper.assertTrue(victim.removeEffect(TwohErosion.ERODED), "A54 witness could not remove erosion");
        });
        helper.runAfterDelay(46, () -> {
            helper.assertValueEqual(List.copyOf(times), List.of(15L, 30L), "A54 removals stop pulses");
            helper.assertValueEqual(TwohErosion.erodedRemainingTicks(victim), 0, "A54 removed erosion visibility");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA54ErosionStill")
    public static void a54ErosionPulseLeavesItsVictimInPlace(GameTestHelper helper) {
        var caster = caster(helper);
        var victim = witness(helper, EntityType.COW, 2);
        var start = victim.position();
        TwohErosion.apply(caster, victim, null);
        helper.runAfterDelay(16, () -> {
            assertAmount(helper, victim.getHealth(), 99, "health after first pulse");
            helper.assertTrue(victim.position().equals(start) && victim.getDeltaMovement().horizontalDistanceSqr() == 0,
                    "A54 erosion pulse pushed its victim from " + start + " to " + victim.position());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA54ErosionTiers")
    public static void a54ErosionUsesAllFourTiersAndSnapshotsTheLatestTouch(GameTestHelper helper) {
        var defaults = TwohErosion.Settings.DEFAULTS;
        int[] tiers = {1, 2, 2, 2, 3, 3, 3, 3, 3, 3, 5};
        for (int parts = 0; parts < tiers.length; parts++) {
            helper.assertValueEqual(defaults.damagePercent(parts), (double) tiers[parts],
                    "A54 configured percentage points at " + parts + " parts");
        }

        var caster = caster(helper);
        int[] counts = CorpsePower.hasD4cPublication() ? new int[] {0, 1, 4, 8, 9, 10} : new int[] {0};
        var victims = new ArrayList<Mob>(counts.length);
        for (int index = 0; index < counts.length; index++) {
            publishParts(helper, caster, counts[index]);
            var victim = witness(helper, EntityType.COW, 2 + index * 2);
            TwohErosion.apply(caster, victim, null);
            victims.add(victim);
        }
        publishParts(helper, caster, 0);
        helper.runAfterDelay(15, () -> {
            for (int index = 0; index < counts.length; index++) {
                int parts = counts[index];
                assertAmount(helper, victims.get(index).getHealth(), 100 - tiers[parts],
                        "snapshotted " + parts + "-part first pulse");
            }
        });
        helper.runAfterDelay(20, () -> {
            if (counts.length > 1) {
                publishParts(helper, caster, 10);
                TwohErosion.apply(caster, victims.getFirst(), null);
                publishParts(helper, caster, 0);
            }
        });
        helper.runAfterDelay(30, () -> {
            assertAmount(helper, victims.getFirst().getHealth(), counts.length > 1 ? 94 : 98,
                    "second pulse kept its clock and took the refreshed tier");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA54ErosionDefences")
    public static void a54ErosionBypassesMitigationButConsumesAbsorptionFirst(GameTestHelper helper) {
        var caster = caster(helper);
        var victim = witness(helper, EntityType.COW, 2);
        victim.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        victim.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 3));
        victim.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100));
        victim.setAbsorptionAmount(1.5F);
        var tamper = new Mitigation(victim);
        NeoForge.EVENT_BUS.register(tamper);
        cleanup(helper, () -> NeoForge.EVENT_BUS.unregister(tamper));

        TwohErosion.apply(caster, victim, null);
        helper.runAfterDelay(14, () -> victim.invulnerableTime = 100);
        helper.runAfterDelay(15, () -> {
            assertAmount(helper, victim.getAbsorptionAmount(), 0.5F, "first pulse consumed only yellow hearts");
            assertAmount(helper, victim.getHealth(), 100, "first pulse preserved health");
        });
        helper.runAfterDelay(29, () -> victim.invulnerableTime = 100);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(tamper.invulnerability >= 2, "A54 external invulnerability witness did not run");
            helper.assertValueEqual(tamper.incoming, 2, "A54 incoming clamps witnessed");
            helper.assertValueEqual(tamper.pre, 2, "A54 pre-damage clamps witnessed");
            helper.assertTrue(tamper.last != null
                            && tamper.last.is(DamageTypeTags.BYPASSES_ARMOR)
                            && tamper.last.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)
                            && tamper.last.is(DamageTypeTags.BYPASSES_RESISTANCE)
                            && tamper.last.is(DamageTypeTags.BYPASSES_EFFECTS)
                            && tamper.last.is(DamageTypeTags.BYPASSES_SHIELD)
                            && tamper.last.is(DamageTypeTags.BYPASSES_COOLDOWN)
                            && DefencePiercing.piercesGuard(tamper.last)
                            && DefencePiercing.piercesInvulnerability(tamper.last)
                            && DefencePiercing.piercesDamageCaps(tamper.last)
                            && DefencePiercing.piercesMitigation(tamper.last),
                    "A54 damage lacked a Heaven True bypass tag");
            assertAmount(helper, victim.getAbsorptionAmount(), 0, "second pulse consumed the final yellow heart");
            assertAmount(helper, victim.getHealth(), 99.5F, "second pulse restored raw damage before absorption");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA54ErosionDeathOnline")
    public static void a54ErosionDeathAwardsNativeKillSoulAndCorpseOnce(GameTestHelper helper) {
        var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
        var caster = online.player;
        cleanup(helper, () -> {
            try {
                caster.getInventory().items.stream()
                        .filter(stack -> CORPSE_NAME.equals(stack.getHoverName().getString()))
                        .forEach(stack -> TwohD4CCorpseGameTests.releaseIssuedCorpse(caster, stack));
            } finally {
                online.close();
            }
        });
        grantTwoh(caster);
        var victim = lethalZombie(helper);
        var d4c = CorpsePower.hasD4cPublication();
        if (d4c) {
            var id = d4c("saint_corpse_thorax");
            helper.assertTrue(BuiltInRegistries.ITEM.containsKey(id), "A54 D4C fixture part missing");
            var stack = new ItemStack(BuiltInRegistries.ITEM.get(id));
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(CORPSE_NAME));
            victim.setItemSlot(EquipmentSlot.MAINHAND, stack);
            victim.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
            TwohD4CCorpseGameTests.justSaved(victim);
        }
        long startSouls = TwohSoulEnergy.get(caster);
        long killValue = TwohSoulEnergy.killValue(victim, false);
        int startKills = caster.getStats().getValue(Stats.CUSTOM.get(Stats.MOB_KILLS));
        helper.assertTrue(killValue > 0, "A54 zombie fixture must award souls");
        helper.assertTrue(helper.getLevel().getServer().getPlayerList().getPlayer(caster.getUUID()) == caster,
                "A54 caster was not registered in the actual player list");
        var deaths = deaths(helper, victim);
        TwohErosion.apply(caster, victim, null);
        if (d4c) {
            var claim = victim.getPersistentData().getCompound(CLAIM_KEY);
            helper.assertTrue(claim.hasUUID("claimant") && caster.getUUID().equals(claim.getUUID("claimant")),
                    "A54 erosion did not preserve the D4C UUID claim");
        }

        helper.runAfterDelay(15, () -> {
            assertErosionDeath(helper, victim, deaths, caster);
            helper.assertValueEqual(caster.getStats().getValue(Stats.CUSTOM.get(Stats.MOB_KILLS)), startKills + 1,
                    "A54 vanilla kill statistic");
            helper.assertValueEqual(TwohSoulEnergy.get(caster), startSouls + killValue, "A54 single soul award");
            assertTransferred(helper, caster, victim, d4c);
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(victim, deaths.getFirst().source()));
            helper.assertValueEqual(TwohSoulEnergy.get(caster), startSouls + killValue, "A54 soul replay did not pay twice");
            assertTransferred(helper, caster, victim, d4c);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA54ErosionDeathOffline")
    public static void a54ErosionKillsWithNoSourceEntityWhenCasterIsOffline(GameTestHelper helper) {
        var caster = caster(helper);
        var victim = lethalZombie(helper);
        helper.assertTrue(helper.getLevel().getServer().getPlayerList().getPlayer(caster.getUUID()) == null,
                "A54 offline caster unexpectedly had an online recipient");
        var deaths = deaths(helper, victim);
        TwohErosion.apply(caster, victim, null);
        // Simulate the last-hurt references left by the same caster before disconnecting.
        victim.setLastHurtByPlayer(caster);
        victim.lastHurtByPlayerTime = 100;
        victim.setLastHurtByMob(caster);

        helper.runAfterDelay(15, () -> {
            assertErosionDeath(helper, victim, deaths, null);
            helper.assertTrue(victim.getLastHurtByMob() == null && victim.lastHurtByPlayerTime == 0,
                    "A54 offline pulse left stale last-hurt references to the caster");
            helper.assertValueEqual(TwohSoulEnergy.get(caster), 0L, "A54 no offline soul recipient");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA54ErosionFog", timeoutTicks = 85)
    public static void a54FogRenewsDarknessAndSlownessAndExcludesCasterAndFollower(GameTestHelper helper) {
        var caster = caster(helper);
        var victim = witness(helper, EntityType.COW, 2);
        var follower = witness(helper, EntityType.WOLF, 4);
        follower.setOwnerUUID(caster.getUUID());
        follower.setTame(true, false);
        TwohErosion.touchFog(caster, caster, null);
        TwohErosion.touchFog(caster, follower, null);
        for (LivingEntity exempt : List.of(caster, follower)) {
            helper.assertTrue(TwohErosion.erodedRemainingTicks(exempt) == 0 && TwohErosion.fogAmplifier(exempt) == -1
                            && !exempt.hasEffect(MobEffects.DARKNESS) && !exempt.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "A54 the caster or a tamed follower entered the fog target set");
        }

        publishParts(helper, caster, CorpsePower.hasD4cPublication() ? 2 : 0);
        TwohErosion.touchFog(caster, victim, null);
        assertFog(helper, victim, 0, 60);
        int renewedAmplifier = CorpsePower.hasD4cPublication() ? 1 : 0;
        helper.runAfterDelay(4, () -> {
            publishParts(helper, caster, renewedAmplifier == 1 ? 3 : 0);
            var old = victim.getEffect(MobEffects.DARKNESS);
            helper.assertTrue(old != null && old.getDuration() < 60, "A54 fog time did not tick naturally");
            TwohErosion.touchFog(caster, victim, null);
            assertFog(helper, victim, renewedAmplifier, 60);
        });
        helper.runAfterDelay(13, () -> {
            helper.assertValueEqual(TwohErosion.fogAmplifier(victim), -1, "A54 fog marker lingered after leaving");
            helper.assertTrue(TwohErosion.erodedRemainingTicks(victim) > 0, "A54 erosion did not linger outside fog");
            assertFogEffects(helper, victim, renewedAmplifier, 51);
        });
        helper.runAfterDelay(64, () -> {
            helper.assertTrue(!victim.hasEffect(MobEffects.DARKNESS) && !victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "A54 fog effects did not expire naturally after contact stopped");
            helper.assertTrue(TwohErosion.erodedRemainingTicks(victim) > 0, "A54 erosion ended with the shorter fog effects");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA54ErosionProtection")
    public static void a54ErosionRetainsProtectionAfterTheVictimWasMarked(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        boolean previousPvp = server.isPvpAllowed();
        var caster = caster(helper);
        var team = level.getScoreboard().addPlayerTeam("a54" + caster.getId());
        cleanup(helper, () -> {
            server.setPvpAllowed(previousPvp);
            level.getScoreboard().removePlayerTeam(team);
        });
        var invulnerable = witness(helper, EntityType.COW, 2);
        var ally = witness(helper, EntityType.COW, 4);
        TwohErosion.apply(caster, invulnerable, null);
        TwohErosion.apply(caster, ally, null);
        invulnerable.setInvulnerable(true);
        level.getScoreboard().addPlayerToTeam(caster.getScoreboardName(), team);
        level.getScoreboard().addPlayerToTeam(ally.getScoreboardName(), team);
        var pvpVictim = new TwohMockPlayer(helper);
        var creative = new TwohMockPlayer(helper);
        var spectator = new TwohMockPlayer(helper);
        pvpVictim.setGameMode(GameType.SURVIVAL);
        creative.setGameMode(GameType.CREATIVE);
        spectator.setGameMode(GameType.SPECTATOR);
        server.setPvpAllowed(true);
        // These players are intentionally not connected. Age their spawn shield before exercising native hurt.
        for (int ticks = 0; ticks < 60; ticks++) {
            pvpVictim.tick();
        }
        TwohErosion.apply(caster, pvpVictim, null);
        TwohErosion.touchFog(caster, creative, null);
        TwohErosion.touchFog(caster, spectator, null);
        helper.assertTrue(!creative.hasEffect(TwohErosion.ERODED) && !spectator.hasEffect(TwohErosion.ERODED),
                "A54 creative/spectator players were marked");
        server.setPvpAllowed(false);

        helper.runAfterDelay(15, () -> {
            assertAmount(helper, invulnerable.getHealth(), 100, "intrinsic Invulnerable bit");
            assertAmount(helper, ally.getHealth(), 100, "current scoreboard ally");
            tickMockErosion(helper, pvpVictim);
            assertAmount(helper, pvpVictim.getHealth(), 20, "explicit PvP-off rejection without a source entity");
            server.setPvpAllowed(true);
        });
        helper.runAfterDelay(30, () -> {
            tickMockErosion(helper, pvpVictim);
            assertAmount(helper, pvpVictim.getHealth(), 19.8F, "positive PvP control with the same marked victim");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA54ErosionDragon")
    public static void a54ErosionDoesNotReduceTheDragonPulse(GameTestHelper helper) {
        var caster = caster(helper);
        var dragon = witness(helper, EntityType.ENDER_DRAGON, 2);
        dragon.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
        dragon.setHealth(400);

        TwohErosion.touchFog(caster, dragon, null);
        helper.assertTrue(TwohErosion.erodedRemainingTicks(dragon) > 0, "A54 dragon never acquired erosion");
        assertFog(helper, dragon, 0, 60);
        helper.runAfterDelay(5, () -> {
            int remaining = TwohErosion.erodedRemainingTicks(dragon);
            TwohErosion.touchFog(caster, dragon, null);
            helper.assertTrue(TwohErosion.erodedRemainingTicks(dragon) > remaining, "A54 dragon contact did not renew erosion");
            assertFog(helper, dragon, 0, 60);
        });
        helper.runAfterDelay(15, () -> {
            assertAmount(helper, dragon.getHealth(), 396, "dragon took its full erosion pulse");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohA54ErosionWither")
    public static void a54ErosionPiercesWitherSpawnWard(GameTestHelper helper) {
        var caster = caster(helper);
        var wither = witness(helper, EntityType.WITHER, 2);
        wither.setInvulnerableTicks(100);
        helper.assertTrue(!wither.hurt(helper.getLevel().damageSources().generic(), 1),
                "A54 Wither spawn ward admitted ordinary damage");

        TwohErosion.apply(caster, wither, null);
        helper.assertTrue(TwohErosion.erodedRemainingTicks(wither) > 0, "A54 Wither never acquired erosion");
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(wither.getInvulnerableTicks() > 0, "A54 Wither spawn ward ended before its pulse");
            assertAmount(helper, wither.getHealth(), 99, "the spawning Wither took its erosion pulse");
            helper.succeed();
        });
    }

    private static void tickMockErosion(GameTestHelper helper, LivingEntity victim) {
        var instance = victim.getEffect(TwohErosion.ERODED);
        helper.assertTrue(instance != null, "A54 PvP witness lost the existing effect");
        instance.tick(victim, () -> {});
    }

    private static <T extends Mob> T witness(GameTestHelper helper, EntityType<T> type, int x) {
        var entity = helper.spawnWithNoFreeWill(type, x, 2, 2);
        entity.setNoGravity(true);
        entity.removeFreeWill();
        entity.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        entity.setHealth(100);
        cleanup(helper, entity::discard);
        return entity;
    }

    private static Mob lethalZombie(GameTestHelper helper) {
        var victim = witness(helper, EntityType.ZOMBIE, 2);
        victim.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        // the helmet's armor counts toward the kill value from now, not from the zombie's next tick
        victim.detectEquipmentUpdates();
        victim.setHealth(0.5F);
        return victim;
    }

    private static TwohMockPlayer caster(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        grantTwoh(player);
        return player;
    }

    private static void grantTwoh(ServerPlayer player) {
        PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
    }

    private static ResourceLocation d4c(String path) {
        return ResourceLocation.fromNamespaceAndPath("rotp_d4c", path);
    }

    @SuppressWarnings("unchecked")
    private static void publishParts(GameTestHelper helper, ServerPlayer caster, int count) {
        var publication = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(
                d4c("held_saint_corpse"));
        if (publication != null) {
            // Feed the D4C publication exactly as produced by its own tested inventory scan.
            caster.setData(publication, Set.copyOf(PARTS.subList(0, count)));
        }
        CorpsePower.refresh(caster);
        helper.assertValueEqual(CorpsePower.parts(caster), count, "A54 D4C fixture part snapshot");
    }

    private static List<Death> deaths(GameTestHelper helper, LivingEntity victim) {
        var found = new ArrayList<Death>();
        Consumer<LivingDeathEvent> observer = event -> {
            if (event.getEntity() == victim) {
                var message = victim.getCombatTracker().getDeathMessage().getContents();
                found.add(new Death(event.getSource(), victim.getKillCredit(),
                        message instanceof TranslatableContents translated ? translated : null));
            }
        };
        NeoForge.EVENT_BUS.addListener(observer);
        cleanup(helper, () -> NeoForge.EVENT_BUS.unregister(observer));
        return found;
    }

    private static void assertErosionDeath(GameTestHelper helper, LivingEntity victim, List<Death> deaths,
            ServerPlayer expectedKiller) {
        helper.assertTrue(victim.isDeadOrDying(), "A54 a native erosion pulse did not kill");
        helper.assertValueEqual(deaths.size(), 1, "A54 native death count");
        var death = deaths.getFirst();
        helper.assertTrue(death.source().is(TwohErosion.EROSION_DAMAGE)
                        && death.source().getEntity() == null && death.source().getDirectEntity() == null,
                "A54 erosion death source was missing its new type or carried an entity");
        helper.assertTrue(death.credit() == expectedKiller, "A54 incorrect native killer");
        helper.assertTrue(death.message() != null, "A54 death had no translatable message");
        helper.assertValueEqual(death.message().getKey(), expectedKiller == null ? DEATH_KEY : DEATH_KEY + ".player",
                "A54 native death message route");
        if (expectedKiller != null) {
            helper.assertTrue(death.message().getArgs().length == 2
                            && death.message().getArgs()[1] instanceof Component name
                            && name.getString().equals(expectedKiller.getDisplayName().getString()),
                    "A54 .player death message did not carry the caster name");
        }
    }

    private static void assertTransferred(GameTestHelper helper, ServerPlayer caster, LivingEntity victim, boolean d4c) {
        var delivered = caster.getInventory().items.stream()
                .filter(stack -> CORPSE_NAME.equals(stack.getHoverName().getString())).toList();
        helper.assertValueEqual(delivered.size(), d4c ? 1 : 0, "A54 corpse transfer count");
        if (d4c) {
            var tokenType = BuiltInRegistries.DATA_COMPONENT_TYPE.get(d4c("corpse_token"));
            helper.assertTrue(tokenType != null && delivered.getFirst().get(tokenType) instanceof java.util.UUID
                            && victim.getMainHandItem().isEmpty()
                            && helper.getLevel().getEntitiesOfClass(ItemEntity.class, victim.getBoundingBox().inflate(2),
                                    drop -> CORPSE_NAME.equals(drop.getItem().getHoverName().getString())).isEmpty(),
                    "A54 corpse transfer lost its D4C token or duplicated the part");
        }
    }

    private static void assertFog(GameTestHelper helper, LivingEntity victim, int amplifier, int duration) {
        helper.assertValueEqual(TwohErosion.fogAmplifier(victim), amplifier, "A54 synced fog amplifier");
        assertFogEffects(helper, victim, amplifier, duration);
    }

    private static void assertFogEffects(GameTestHelper helper, LivingEntity victim, int amplifier, int duration) {
        for (var type : List.of(MobEffects.DARKNESS, MobEffects.MOVEMENT_SLOWDOWN)) {
            var effect = victim.getEffect(type);
            helper.assertTrue(effect != null && effect.getAmplifier() == amplifier
                            && Math.abs(effect.getDuration() - duration) <= 1,
                    "A54 incorrect fog effect level or duration for " + type.getRegisteredName());
        }
    }

    private static void assertAmount(GameTestHelper helper, float observed, float expected, String name) {
        helper.assertTrue(Math.abs(observed - expected) < 0.001F,
                "A54 " + name + " expected " + expected + ", got " + observed);
    }

    private static void cleanup(GameTestHelper helper, Runnable action) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { action.run(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { action.run(); }
            @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) {}
        });
    }

    private record Death(DamageSource source, LivingEntity credit,
            TranslatableContents message) {}

    public static final class Mitigation {
        private final LivingEntity victim;
        private int invulnerability;
        private int incoming;
        private int pre;
        private DamageSource last;

        Mitigation(LivingEntity victim) {
            this.victim = victim;
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void imposeInvulnerability(EntityInvulnerabilityCheckEvent event) {
            if (event.getEntity() == victim && event.getSource().is(TwohErosion.EROSION_DAMAGE)) {
                invulnerability++;
                event.setInvulnerable(true);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void cancelIncoming(LivingIncomingDamageEvent event) {
            if (event.getEntity() == victim && event.getSource().is(TwohErosion.EROSION_DAMAGE)) {
                incoming++;
                event.setAmount(0);
                event.setCanceled(true);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void capPreAbsorption(LivingDamageEvent.Pre event) {
            if (event.getEntity() == victim && event.getSource().is(TwohErosion.EROSION_DAMAGE)) {
                pre++;
                last = event.getSource();
                event.setNewDamage(0.25F);
            }
        }
    }
}
