package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.fx.ErosionWispFxOptions;
import rotp.addons.twoh.net.AnnihilationPayload;
import rotp.addons.twoh.net.ArmamentPayload;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.sinner.SinnerVessels;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohExecutionGameTests {
    private TwohExecutionGameTests() {}

    @GameTest(template = "empty", batch = "twohExecution")
    public static void r4ProjectileImpactRequiresAnArmedShooter(GameTestHelper helper) {
        var level = helper.getLevel();
        try (var fight = new Fight(helper)) {
            var owner = fight.user;
            var victim = fight.enemy(15);
            var arrow = new Arrow(level, owner, new ItemStack(Items.ARROW), null) {
                void impact() {
                    setBaseDamage(1);
                    setDeltaMovement(1, 0, 0);
                    super.onHitEntity(new EntityHitResult(victim));
                }
            };
            fight.arm();
            var other = new TwohMockPlayer(helper);
            var unrelated = new Arrow(level, other, new ItemStack(Items.ARROW), null);
            victim.hurt(owner.damageSources().arrow(unrelated, other), 1);
            victim.hurt(TwohTrueDamage.erosion(level, owner.getUUID(), owner.getScoreboardName(), owner, 1), 1);
            helper.assertTrue(victim.isAlive(),
                    "Another shooter's arrow or an erosion pulse executed");
            var damage = assertExecution(helper, owner, victim, arrow::impact);
            helper.assertTrue(damage.getDirectEntity() == arrow, "Arrow impact lost the projectile");
        }
        try (var fight = new Fight(helper)) {
            var victim = fight.enemy(15);
            var trident = new ThrownTrident(level, fight.user, new ItemStack(Items.TRIDENT)) {
                void impact() {
                    setDeltaMovement(1, 0, 0);
                    super.onHitEntity(new EntityHitResult(victim));
                }
            };
            fight.arm();
            var damage = assertExecution(helper, fight.user, victim, trident::impact);
            helper.assertTrue(damage.getDirectEntity() == trident, "Trident impact lost the projectile");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohExecution")
    public static void r4WindAndWhirlwindExecuteAtContact(GameTestHelper helper) {
        var level = helper.getLevel();
        try (var fight = new Fight(helper)) {
            fight.arm();
            var stand = fight.summon();
            var victim = fight.enemy(15);
            victim.setPos(TwohCombat.windOrigin(stand).add(stand.getLookAngle().scale(1.5)).subtract(0, 0.8, 0));
            var damage = assertExecution(helper, fight.user, victim,
                    () -> TwohCombat.emitWind(level, stand, null, 5));
            helper.assertTrue(damage.getDirectEntity() == stand, "Wind impact lost the Stand");
        }
        try (var fight = new Fight(helper)) {
            fight.arm();
            var stand = fight.summon();
            var victim = fight.enemy(15);
            assertExecution(helper, fight.user, victim,
                    () -> TwohAttacks.applyWhirlwind(level, stand, victim.position(), 0.5, new HashSet<>()));
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohExecution")
    public static void r4LightningKeepsOneSourcePerVictim(GameTestHelper helper) {
        var level = helper.getLevel();
        try (var fight = new Fight(helper)) {
            fight.arm();
            var victim = fight.enemy(15);
            var second = fight.enemy(20);
            var bolt = TwohLightningBolt.create(level, victim.position(), false);
            var shared = TwohArmament.trueSource(level, bolt, fight.user);
            var damage = assertExecution(helper, fight.user, victim,
                    () -> helper.assertTrue(bolt.hurtAndCheckDamage(victim, shared, 1), "Cluster lost its landed hit"));
            helper.assertTrue(damage.getDirectEntity() == bolt, "Lightning impact lost the bolt");
            helper.assertTrue(bolt.hurtAndCheckDamage(second, shared, 1) && second.isAlive() && second.getHealth() < 20,
                    "The converted source leaked to a second victim of one bolt");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohExecution")
    public static void r4ThresholdUsesHealthBeforeHit(GameTestHelper helper) {
        var threshold = TwohConfig.EXECUTE_THRESHOLD_PERCENT.get();
        try (var fight = new Fight(helper)) {
            helper.assertValueEqual(TwohConfig.EXECUTE_THRESHOLD_PERCENT.getDefault(), 8.0, "Default execution percent");
            fight.arm();
            // 200 max HP distinguishes a percentage from a flat damage threshold.
            for (float hp : new float[] {16.2F, 16F}) {
                var enemy = fight.enemy(hp);
                fight.user.attack(enemy);
                helper.assertTrue(enemy.isAlive() && enemy.getHealth() < 16F,
                        "A hit from " + hp + " HP must cross the threshold without executing");
            }
            TwohConfig.EXECUTE_THRESHOLD_PERCENT.set(5.0);
            var outside = fight.enemy(15.8F);
            fight.user.attack(outside);
            helper.assertTrue(outside.isAlive() && outside.getHealth() < 15.8F, "Lower threshold was ignored");
            TwohConfig.EXECUTE_THRESHOLD_PERCENT.set(8.0);
            var inside = fight.enemy(15.8F);
            assertExecution(helper, fight.user, inside, () -> fight.user.attack(inside));
        } finally {
            TwohConfig.EXECUTE_THRESHOLD_PERCENT.set(threshold);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohExecution")
    public static void r4StandExecutesThroughDefences(GameTestHelper helper) {
        try (var fight = new Fight(helper)) {
            fight.arm();
            var victim = fight.enemy(15.8F);
            victim.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            victim.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 4));
            victim.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 4));
            victim.setAbsorptionAmount(20);
            victim.setInvulnerable(true);
            victim.invulnerableTime = 20;
            assertExecution(helper, fight.user, victim, () -> fight.standAttack(victim));
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohExecution")
    public static void executionTakesABossInTheMiddleOfItsChange(GameTestHelper helper) {
        var fight = new Fight(helper);
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { fight.close(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { fight.close(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
        fight.arm();
        var fallen = new ArrayList<WitherBoss>();
        long atRest = executeWither(helper, fight, 0, 15, fallen);
        helper.assertTrue(atRest > 0, "The execution of a Wither at rest brought no souls");
        // Down to its last health a creature keeps its own refusals against every other blow of the Armament.
        for (float health : new float[] {15, 1}) {
            helper.assertValueEqual(executeWither(helper, fight, 100, health, fallen), atRest,
                    "Souls for a Wither executed in its change at " + health + " health");
        }
        // A body falls for 20 ticks.
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(fallen.stream().allMatch(boss -> boss.getRemovalReason() == Entity.RemovalReason.KILLED),
                    "An executed Wither is still there: " + fallen);
            helper.succeed();
        });
    }

    /** While its ward runs, the Wither is changing and refuses an ordinary blow. Returns the souls the execution brought. */
    private static long executeWither(GameTestHelper helper, Fight fight, int wardTicks, float health, List<WitherBoss> fallen) {
        var level = helper.getLevel();
        var boss = new WitherBoss(EntityType.WITHER, level);
        fight.prepare(boss, health);
        boss.setInvulnerableTicks(wardTicks);
        helper.assertTrue(level.addFreshEntity(boss), "Could not add the Wither");
        fallen.add(boss);
        if (wardTicks > 0) {
            helper.assertTrue(!boss.hurt(level.damageSources().generic(), 1) && boss.getHealth() == health,
                    "The Wither is not in its change: it took an ordinary blow");
        }
        long souls = TwohSoulEnergy.get(fight.user);
        assertExecution(helper, fight.user, boss, () -> fight.user.attack(boss));
        helper.assertValueEqual(boss.getInvulnerableTicks(), wardTicks, "Ward of the Wither as it fell");
        var stars = level.getEntitiesOfClass(ItemEntity.class, boss.getBoundingBox().inflate(2),
                item -> item.getItem().is(Items.NETHER_STAR));
        helper.assertTrue(stars.size() == 1 && stars.getFirst().getItem().getCount() == 1,
                "The executed Wither left " + stars + " instead of one star");
        stars.getFirst().discard();
        return TwohSoulEnergy.get(fight.user) - souls;
    }

    @GameTest(template = "empty", batch = "twohExecution")
    public static void r4VoiceCooldownIsPerUser(GameTestHelper helper) {
        var seconds = TwohConfig.EXECUTION_VOICE_COOLDOWN_SECONDS.get();
        try (var fight = new Fight(helper); var other = new Fight(helper)) {
            helper.assertValueEqual(TwohConfig.EXECUTION_VOICE_COOLDOWN_SECONDS.getDefault(), 60, "Voice cooldown");
            fight.arm();
            other.arm();
            var first = fight.enemy(15);
            assertExecution(helper, fight.user, first, () -> fight.standAttack(first));
            var opening = lastLine(fight.user);
            assertCue(helper, fight.user, opening, "erase_release");
            var second = fight.enemy(15);
            assertExecution(helper, fight.user, second, () -> fight.user.attack(second));
            helper.assertTrue(lastLine(fight.user) == opening, "The user and Stand did not share a voice cooldown");

            TwohConfig.EXECUTION_VOICE_COOLDOWN_SECONDS.set(0);
            var third = other.enemy(15);
            assertExecution(helper, other.user, third, () -> other.user.attack(third));
            var otherOpening = lastLine(other.user);
            assertCue(helper, other.user, otherOpening, "erase_release");
            var fourth = other.enemy(15);
            assertExecution(helper, other.user, fourth, () -> other.user.attack(fourth));
            helper.assertTrue(lastLine(other.user) != otherOpening, "A zero cooldown suppressed the second opening");
            assertCue(helper, other.user, lastLine(other.user), "erase_release");
        } finally {
            TwohConfig.EXECUTION_VOICE_COOLDOWN_SECONDS.set(seconds);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohExecutionVoiceLifetime")
    public static void r4PendingVoiceFollowsSpeakerAndLevelLifetime(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var nether = server.getLevel(Level.NETHER);
        helper.assertTrue(nether != null && nether != level, "Voice test needs a second dimension");
        int seconds = TwohConfig.EXECUTION_VOICE_COOLDOWN_SECONDS.get();
        try (var first = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
             var second = new TwohD4CCorpseGameTests.OnlinePlayer(helper)) {
            var user = first.player;
            var other = second.player;
            // Both UUIDs remain resolvable at dispatch, as after a quick return or reconnect.
            long deadline = server.overworld().getGameTime() + 35;
            TwohConfig.EXECUTION_VOICE_COOLDOWN_SECONDS.set(0);
            TwohExecutionVoice.onExecution(user);
            TwohExecutionVoice.onExecution(user);
            TwohExecutionVoice.onExecution(other);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(user, level.dimension(), nether.dimension()));
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(other, nether.dimension(), level.dimension()));
            TwohExecutionVoice.tick(server, deadline);
            assertCue(helper, user, lastLine(user), "erase_release");
            assertCue(helper, other, lastLine(other), "execution_disappear");

            // Exercise only the voice handlers for unload and shutdown on this running test server.
            TwohExecutionVoice.onExecution(user);
            TwohExecutionVoice.onLevelUnload(new LevelEvent.Unload(nether));
            TwohExecutionVoice.tick(server, deadline);
            assertCue(helper, user, lastLine(user), "execution_disappear");
            TwohExecutionVoice.onExecution(user);
            TwohExecutionVoice.onExecution(other);
            TwohExecutionVoice.onLevelUnload(new LevelEvent.Unload(level));
            TwohExecutionVoice.tick(server, deadline);
            assertCue(helper, user, lastLine(user), "erase_release");
            assertCue(helper, other, lastLine(other), "erase_release");

            TwohExecutionVoice.onExecution(user);
            TwohExecutionVoice.onExecution(other);
            TwohExecutionVoice.onServerStopping(new ServerStoppingEvent(server));
            TwohExecutionVoice.tick(server, deadline);
            assertCue(helper, user, lastLine(user), "erase_release");
            assertCue(helper, other, lastLine(other), "erase_release");

            // the respawned body keeps the UUID; only the body that died had a line to close
            TwohExecutionVoice.onExecution(user);
            TwohExecutionVoice.onExecution(other);
            TwohExecutionVoice.onRespawn(new PlayerEvent.Clone(user, user, true));
            TwohExecutionVoice.onRespawn(new PlayerEvent.Clone(other, other, false));
            TwohExecutionVoice.tick(server, deadline);
            assertCue(helper, user, lastLine(user), "erase_release");
            assertCue(helper, other, lastLine(other), "execution_disappear");

            // with no cooldown a second opening 20 ticks later keeps the first's closing line from cutting it off
            var clock = server.getWorldData().overworldData();
            long start = clock.getGameTime();
            try {
                TwohExecutionVoice.onExecution(user);
                clock.setGameTime(start + 20);
                TwohExecutionVoice.onExecution(user);
                var laterOpening = lastLine(user);
                TwohExecutionVoice.tick(server, start + 35);
                helper.assertTrue(lastLine(user) == laterOpening, "An older execution's closing line cut off the new opening");
                TwohExecutionVoice.tick(server, start + 55);
                assertCue(helper, user, lastLine(user), "execution_disappear");
            } finally {
                clock.setGameTime(start);
            }

            TwohExecutionVoice.onExecution(user);
            TwohConfig.EXECUTION_VOICE_COOLDOWN_SECONDS.set(60);
            TwohExecutionVoice.onExecution(user);
            TwohExecutionVoice.onExecution(other);
            var opening = lastLine(user);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(user));
            TwohExecutionVoice.tick(server, deadline);
            helper.assertTrue(lastLine(user) == opening, "A queued closing line survived logout");
            assertCue(helper, other, lastLine(other), "execution_disappear");
            TwohExecutionVoice.onExecution(user);
            helper.assertTrue(lastLine(user) == opening, "Logout reset the speaker's cooldown");
        } finally {
            TwohConfig.EXECUTION_VOICE_COOLDOWN_SECONDS.set(seconds);
        }
        helper.succeed();
    }

    private static PlayVoiceLinePacket lastLine(ServerPlayer speaker) {
        return speaker.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get()).getLastSaid();
    }

    @GameTest(template = "empty", batch = "twohExecution")
    public static void r4ExecutionLeavesArmamentWireUnchanged(GameTestHelper helper) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        var local = new ArrayList<ArmamentPayload>();
        var remote = new ArrayList<ArmamentPayload>();
        var tracker = recorder(helper, remote);
        try (var fight = new Fight(helper, recorder(helper, local))) {
            fight.arm();
            var snapshot = TwohArmament.snapshot(fight.user);
            local.clear();
            fight.user.attack(fight.enemy(15));
            helper.assertTrue(local.isEmpty(), "Execution sent an extra armament update");
            NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(tracker, fight.user));
            helper.assertValueEqual(remote, List.of(snapshot), "Late tracker received a different cast");
            ArmamentPayload.STREAM_CODEC.encode(buffer, snapshot);
            helper.assertValueEqual(ArmamentPayload.STREAM_CODEC.decode(buffer), snapshot, "Armament wire");
            helper.assertValueEqual(buffer.readableBytes(), 0, "Unread armament bytes");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    private static TwohMockPlayer recorder(GameTestHelper helper, List<ArmamentPayload> received) {
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof ArmamentPayload cast) {
                received.add(cast);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        return player;
    }

    @GameTest(template = "empty", batch = "twohExecution")
    public static void r4RequiresArmamentAndEnemy(GameTestHelper helper) {
        var level = helper.getLevel();
        var scoreboard = level.getScoreboard();
        boolean pvp = level.getServer().isPvpAllowed();
        try (var fight = new Fight(helper)) {
            var unarmed = fight.enemy(15);
            fight.user.attack(unarmed);
            helper.assertTrue(unarmed.isAlive() && unarmed.getHealth() < 15, "Unarmed user executed the target");
            fight.arm();
            var ally = fight.enemy(15);
            var team = scoreboard.addPlayerTeam("r4" + fight.user.getId());
            try {
                scoreboard.addPlayerToTeam(fight.user.getScoreboardName(), team);
                scoreboard.addPlayerToTeam(ally.getScoreboardName(), team);
                fight.user.attack(ally);
                helper.assertTrue(ally.isAlive(), "Armament executed an ally");
            } finally {
                scoreboard.removePlayerTeam(team);
            }
            level.getServer().setPvpAllowed(false);
            var player = fight.opponent(GameType.SURVIVAL);
            fight.user.attack(player);
            helper.assertTrue(player.isAlive(), "Execution bypassed disabled PvP");
            level.getServer().setPvpAllowed(true);
            for (var mode : List.of(GameType.CREATIVE, GameType.SPECTATOR)) {
                var protectedPlayer = fight.opponent(mode);
                fight.user.attack(protectedPlayer);
                helper.assertTrue(protectedPlayer.isAlive(), "Execution bypassed " + mode);
            }
            assertExecution(helper, fight.user, ally, () -> fight.user.attack(ally));
        } finally {
            level.getServer().setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohExecution")
    public static void r4RespectsBossAndPlayerSettings(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        boolean pvp = server.isPvpAllowed();
        boolean bosses = TwohConfig.EXECUTE_BOSSES.get();
        boolean players = TwohConfig.EXECUTE_PLAYERS.get();
        try (var fight = new Fight(helper); var other = new Fight(helper)) {
            helper.assertTrue(TwohConfig.EXECUTE_BOSSES.getDefault() && TwohConfig.EXECUTE_PLAYERS.getDefault(),
                    "Execution must reach players and bosses unless a server turns it off");
            fight.arm();
            other.arm();
            server.setPvpAllowed(true);
            // Separate fixtures prevent the Wither's own bar from masking a missing tag check.
            var tagged = new Monster(EntityType.WITHER, level) {};
            var barred = new Zombie(EntityType.ZOMBIE, level) {
                private final ServerBossEvent bar = new ServerBossEvent(Component.literal("R4"),
                        BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
            };
            helper.assertTrue(tagged.getType().is(Tags.EntityTypes.BOSSES)
                    && !barred.getType().is(Tags.EntityTypes.BOSSES), "Boss fixtures must isolate c:bosses");
            TwohConfig.EXECUTE_BOSSES.set(false);
            for (var boss : List.of(tagged, barred)) {
                fight.prepare(boss, 15);
                fight.user.attack(boss);
                helper.assertTrue(boss.isAlive() && boss.getHealth() < 15, "Execution ignored the boss opt-out for " + boss.getType());
            }
            TwohConfig.EXECUTE_PLAYERS.set(false);
            var player = fight.opponent(GameType.SURVIVAL);
            fight.user.attack(player);
            helper.assertTrue(player.isAlive(), "Execution ignored the player opt-out");
            TwohConfig.EXECUTE_PLAYERS.set(true);
            assertExecution(helper, fight.user, player, () -> fight.user.attack(player));
            TwohConfig.EXECUTE_BOSSES.set(true);
            assertExecution(helper, other.user, barred, () -> other.user.attack(barred));
        } finally {
            TwohConfig.EXECUTE_BOSSES.set(bosses);
            TwohConfig.EXECUTE_PLAYERS.set(players);
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohExecutionVoice", timeoutTicks = 1300)
    public static void r4ExecutionPaysOneKillAndSendsEffects(GameTestHelper helper) {
        var level = helper.getLevel();
        var wisps = new ArrayList<ErosionWispFxOptions>();
        var effects = new ArrayList<AnnihilationPayload>();
        var viewer = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundLevelParticlesPacket fx && fx.getParticle() instanceof ErosionWispFxOptions wisp) {
                wisps.add(wisp);
            } else if (packet instanceof ClientboundCustomPayloadPacket fx && fx.payload() instanceof AnnihilationPayload kill) {
                effects.add(kill);
            }
        });
        NetworkRegistry.configureMockConnection(viewer.connection.getConnection());
        var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
        var user = online.player;
        var fight = new Fight(helper, user);
        var voice = user.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get());
        var cues = new ArrayList<Cue>();
        Consumer<ServerTickEvent.Post> witness = event -> {
            var line = voice.getLastSaid();
            if (line != null && line != cues.getLast().line()) {
                cues.add(new Cue(event.getServer().overworld().getGameTime(), line));
            }
        };
        helper.testInfo.addListener(new GameTestListener() {
            private void close() {
                NeoForge.EVENT_BUS.unregister(witness);
                fight.close();
                online.close();
            }

            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
        try {
            var normal = fight.enemy(0.1F);
            long initial = TwohSoulEnergy.get(user);
            user.attack(normal);
            long balance = TwohSoulEnergy.get(user);
            helper.assertTrue(normal.isDeadOrDying() && balance > initial, "Ordinary kill must award souls");
            // Keep one cast active across the 1,200-tick voice boundary.
            int castSeconds = TwohConfig.ARMAMENT_SECONDS.get();
            try {
                TwohConfig.ARMAMENT_SECONDS.set(65);
                fight.arm();
            } finally {
                TwohConfig.ARMAMENT_SECONDS.set(castSeconds);
            }
            var victim = fight.enemy(15);
            var feet = victim.position();
            viewer.setPos(user.position());
            level.players().add(viewer);
            long now = level.getServer().overworld().getGameTime();
            assertExecution(helper, user, victim, () -> user.attack(victim));
            var release = voice.getLastSaid();
            assertCue(helper, user, release, "erase_release");
            cues.add(new Cue(now, release));
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, witness);
            helper.assertValueEqual(TwohSoulEnergy.get(user) - balance, balance - initial, "Execution soul award");
            helper.assertTrue(wisps.isEmpty(), "Server duplicated the soul star drawn at the vanish");
            helper.assertValueEqual(effects.size(), 1, "Execution annihilation count");
            var fx = effects.getFirst();
            helper.assertTrue(fx.kind() == AnnihilationPayload.EXECUTION && fx.entityId() == victim.getId() && fx.victimId().equals(victim.getUUID())
                            && fx.killerId() == user.getId() && fx.feet().equals(feet)
                            && fx.dimension().equals(level.dimension().location()) && fx.holdTicks() == 0,
                    "Execution must identify the victim and killer without a corpse hold");
            var second = fight.enemy(15);
            assertExecution(helper, user, second, () -> user.attack(second));
            helper.assertTrue(voice.getLastSaid() == release, "A back-to-back execution spoke again");
            helper.assertTrue(effects.size() == 2 && effects.getLast().victimId().equals(second.getUUID())
                            && effects.getLast().execution() && effects.getLast().holdTicks() == 0 && wisps.isEmpty(),
                    "The silent execution lost its annihilation or soul");
            helper.assertValueEqual(TwohSoulEnergy.get(user) - balance, 2 * (balance - initial),
                    "The silent execution lost its soul award");

            // A stray mob from a neighbouring test strikes between the pairs. A defeat line would count as one more
            // cue, so the user's isolation must keep the blow from landing.
            helper.runAfterDelay(600, () -> {
                var stray = new Zombie(EntityType.ZOMBIE, level);
                stray.getPersistentData().putBoolean("rotp_mwp:processed", true);
                stray.setPos(user.position().add(0, 0, 2));
                helper.assertTrue(level.addFreshEntity(stray), "Could not add the stray mob");
                try {
                    user.hurt(level.damageSources().mobAttack(stray), 1000);
                } finally {
                    stray.discard();
                }
            });

            // An unvoiced execution one tick before expiry must not queue a closing line
            // between the next opening and its own closing line.
            helper.runAfterDelay(1199, () -> {
                helper.assertValueEqual(cues.size(), 2, "Only one pair should have played " + played(cues, now));
                helper.assertValueEqual(cues.getLast().tick(), now + 35, "First closing deadline");
                assertCue(helper, user, cues.getLast().line(), "execution_disappear");
                var lastSilent = fight.enemy(15);
                assertExecution(helper, user, lastSilent, () -> user.attack(lastSilent));
                helper.assertTrue(voice.getLastSaid() == cues.getLast().line(), "Voice returned one tick early");
            });
            helper.runAfterDelay(1200, () -> {
                var next = fight.enemy(15);
                assertExecution(helper, user, next, () -> user.attack(next));
                assertCue(helper, user, voice.getLastSaid(), "erase_release");
            });
            helper.runAfterDelay(1200 + 35 + 2, () -> {
                helper.assertValueEqual(cues.size(), 4, "A silent execution left an unmatched voice line " + played(cues, now));
                helper.assertValueEqual(cues.get(2).tick(), now + 1200, "Second opening deadline");
                assertCue(helper, user, cues.get(2).line(), "erase_release");
                helper.assertValueEqual(cues.get(3).tick(), now + 1200 + 35, "Second closing deadline");
                assertCue(helper, user, cues.get(3).line(), "execution_disappear");
                helper.succeed();
            });
        } finally {
            level.players().remove(viewer);
        }
    }

    @GameTest(template = "empty", batch = "twohExecutionCarriers")
    public static void r4CorpseCarrierMobResistsUntilDisarmed(GameTestHelper helper) throws ReflectiveOperationException {
        carrier(helper, false);
    }

    @GameTest(template = "empty", batch = "twohExecutionCarriers")
    public static void r4CorpseCarrierPlayerResistsUntilDisarmed(GameTestHelper helper) throws ReflectiveOperationException {
        carrier(helper, true);
    }

    private static void carrier(GameTestHelper helper, boolean player) throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        boolean pvp = level.getServer().isPvpAllowed();
        var effects = new ArrayList<AnnihilationPayload>();
        var attacker = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof AnnihilationPayload fx) {
                effects.add(fx);
            }
        });
        NetworkRegistry.configureMockConnection(attacker.connection.getConnection());
        try (var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
             var issued = new TwohCorpseInterventionGameTests.IssuedCorpse(online.player);
             var fight = new Fight(helper, attacker)) {
            level.getServer().setPvpAllowed(true);
            var part = TwohCorpseLimits.part("ears");
            LivingEntity victim;
            if (player) {
                for (int i = 0; i < 60; i++) online.player.tick();
                issued.carry(helper, List.of(part));
                victim = online.player;
            } else {
                victim = issued.carrier(helper, EntityType.ZOMBIE, part);
            }
            victim.setPos(attacker.position().add(2, 0, 0));
            victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            victim.setHealth(15);
            fight.arm();
            var before = lastLine(attacker);
            long souls = TwohSoulEnergy.get(attacker);
            attacker.attack(victim);
            helper.assertTrue(victim.isAlive() && victim.getHealth() < 15 && effects.isEmpty()
                            && lastLine(attacker) == before && TwohSoulEnergy.get(attacker) == souls,
                    "A Saint's Corpse carrier must take only the ordinary Armament hit");
            if (player) online.player.getInventory().clearContent();
            else victim.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            victim.invulnerableTime = 0;
            var loot = player ? Items.EMERALD : Items.DIAMOND;
            if (player) online.player.getInventory().setItem(9, new ItemStack(loot, 3));
            else {
                victim.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(loot, 3));
                ((Zombie) victim).setDropChance(EquipmentSlot.MAINHAND, 2);
            }
            assertExecution(helper, attacker, victim, () -> attacker.attack(victim));
            var drops = level.getEntitiesOfClass(ItemEntity.class, victim.getBoundingBox().inflate(2),
                    item -> item.getItem().is(loot));
            helper.assertTrue(drops.size() == 1 && drops.getFirst().getItem().getCount() == 3,
                    "Execution lost or duplicated the native drop");
            helper.assertTrue(effects.size() == 1 && effects.getFirst().kind() == AnnihilationPayload.EXECUTION
                            && effects.getFirst().holdTicks() == 0 && victim.getKillCredit() == attacker,
                    "Execution lost native credit or sent the wrong effect");
        } finally {
            level.getServer().setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    private record Cue(long tick, PlayVoiceLinePacket line) {}

    private static String played(List<Cue> cues, long start) {
        return cues.stream().map(cue -> (cue.line().sound() == null ? "?" : cue.line().sound().getRegisteredName())
                + " at +" + (cue.tick() - start)).toList().toString();
    }

    private static void assertCue(GameTestHelper helper, ServerPlayer user, PlayVoiceLinePacket line, String name) {
        var sound = TheWorldOverHeavenAddon.id("twoh.voice." + name);
        helper.assertTrue(line != null && line.sound() != null && line.sound().value().getLocation().equals(sound)
                        && line.entityId() == user.getId() && line.interrupt() && line.source() == SoundSource.VOICE,
                "Expected execution voice " + sound + " from the user, got " + line);
    }

    private static DamageSource assertExecution(GameTestHelper helper, ServerPlayer user, LivingEntity victim, Runnable strike) {
        var deaths = new ArrayList<DamageSource>();
        var messages = new ArrayList<String>();
        Consumer<LivingDeathEvent> listener = event -> {
            if (event.getEntity() == victim) {
                deaths.add(event.getSource());
                var message = victim.getCombatTracker().getDeathMessage().getContents();
                if (message instanceof TranslatableContents key) {
                    messages.add(key.getKey());
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            strike.run();
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        helper.assertTrue(victim.isDeadOrDying(), "Target survived the execution hit");
        helper.assertValueEqual(deaths.size(), 1, "Native execution death count");
        helper.assertValueEqual(messages, List.of("death.attack.rotp_twoh.execute"), "Native execution death message");
        var source = deaths.getFirst();
        helper.assertTrue(source.is(TwohExecution.DAMAGE) && SinnerVessels.responsiblePlayer(source) == user,
                "Execution lost its damage type or killer");
        return source;
    }

    private static final class Fight implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerPlayer user;
        private final List<LivingEntity> targets = new ArrayList<>();
        private final TwohTestIsolation isolation;

        Fight(GameTestHelper helper) {
            this(helper, new TwohMockPlayer(helper));
        }

        Fight(GameTestHelper helper, ServerPlayer user) {
            this.helper = helper;
            this.user = user;
            isolation = TwohTestIsolation.of(helper).guard(user);
            PowerClass.STAND.attachGet(user).setStand(TheWorldOverHeavenAddon.TWOH.get());
            user.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(2);
        }

        void arm() {
            helper.assertTrue(TwohArmament.activate(user), "Could not activate Heaven's Armament");
        }

        Zombie enemy(float health) {
            var zombie = new Zombie(EntityType.ZOMBIE, helper.getLevel());
            prepare(zombie, health);
            helper.assertTrue(helper.getLevel().addFreshEntity(zombie), "Could not add execution target");
            return zombie;
        }

        TwohMockPlayer opponent(GameType mode) {
            var player = new TwohMockPlayer(helper);
            player.setGameMode(mode);
            prepare(player, 15);
            return player;
        }

        void prepare(LivingEntity target, float health) {
            if (!(target instanceof TwohMockPlayer)) {
                target.getPersistentData().putBoolean("rotp_mwp:processed", true);
                targets.add(target);
                isolation.guard(target);
            }
            target.setPos(user.position().add(2, 0, 0));
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            target.setHealth(health);
        }

        StandEntity summon() {
            var power = StandPower.get(user);
            helper.assertTrue(TheWorldOverHeavenAddon.TWOH.get().summon(user, power), "Could not summon TWOH");
            return power.getSummonedStandEntity();
        }

        void standAttack(LivingEntity target) {
            var stand = summon();
            var source = new DamageSource(DamageUtil.type(helper.getLevel(), ModDamageTypes.STAND_ATTACK), stand);
            helper.assertTrue(stand.hurtWithStandAttack(target, source, 1), "Native Stand attack did not land");
        }

        @Override
        public void close() {
            targets.forEach(LivingEntity::discard);
        }
    }
}
