package rotp.addons.tusk.gametest;

import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandNullificationEvent;

@GameTestHolder(TuskAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TuskInfiniteSpinGameTests {
    private static final ResourceKey<DamageType> SPIN_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, TuskAddon.id("infinite_spin"));

    private TuskInfiniteSpinGameTests() {}

    @GameTest(template = "empty", batch = "tusk_b3_i1", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void infiniteSpinEscalatesToTheCap(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSpinCap");
            var victim = fixture.spawnStillZombie(fixture.feet.add(0, 0, 3));
            victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
            victim.setHealth(1024);
            helper.assertTrue(victim.getHealth() == 1024, "Setup: the zombie must have 1024 health");
            var hits = new ArrayList<Pulse>();
            Consumer<LivingIncomingDamageEvent> listener = event -> {
                if (event.getEntity() == victim && event.getSource().is(SPIN_DAMAGE)) {
                    hits.add(new Pulse(fixture.level.getGameTime(), event.getAmount(),
                            event.getSource().getEntity() == fixture.owner));
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingIncomingDamageEvent.class, listener);
            TuskAct4NailGameTests.onFinish(helper, () -> NeoForge.EVENT_BUS.unregister(listener));
            apply(helper, victim, fixture.owner);

            helper.succeedWhen(() -> {
                helper.assertTrue(hits.size() >= 18, "Only " + hits.size() + " Infinite Spin damage pulses were observed");
                for (int step = 0; step <= 17; step++) {
                    Pulse hit = hits.get(step);
                    double expected = Math.min(200.0, Math.pow(2.0, 1.0 + 0.4 * step));
                    helper.assertTrue(Math.abs(expected - hit.amount()) < 0.01 && hit.owned(),
                            "Infinite Spin pulse " + step + " had damage " + hit.amount()
                                    + ", expected " + expected + " from the applying player");
                    if (step > 0) {
                        long gap = hit.gameTime() - hits.get(step - 1).gameTime();
                        helper.assertTrue(gap == 10, "Infinite Spin pulse " + step + " arrived after " + gap + " ticks");
                    }
                }
                helper.assertTrue(hits.get(17).amount() == 200.0F, "Pulse 17 must be the capped 200-damage pulse");
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_i2", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void infiniteSpinKills(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSpinDeath");
            var victim = fixture.spawnStillZombie(fixture.feet.add(0, 0, 3));
            victim.setHealth(20.0F);
            apply(helper, victim, fixture.owner);
            var uuid = victim.getUUID();
            var server = fixture.level.getServer();
            helper.assertTrue(InfiniteSpinEffect.hasSavedState(server, uuid), "Setup: the UUID has no saved spin");
            long deadline = helper.getTick() + 200;
            helper.succeedWhen(() -> {
                helper.assertTrue(helper.getTick() <= deadline, "Infinite Spin did not kill and clean up in 200 ticks");
                helper.assertTrue(victim.isDeadOrDying(), "Infinite Spin has yet to kill the 20-health zombie");
                helper.assertTrue(!InfiniteSpinEffect.active(victim) && !InfiniteSpinEffect.hasSavedState(server, uuid),
                        "The dead zombie's UUID retained an Infinite Spin record");
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_i3", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void infiniteSpinCannotBeRemoved(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSpinMilk");
            apply(helper, fixture.owner, null);
            helper.assertTrue(!fixture.owner.removeEffect(TuskAddon.INFINITE_SPIN),
                    "Direct removeEffect removed a live Infinite Spin");
            assertSpinning(helper, fixture.owner);
            fixture.owner.removeAllEffects();
            assertSpinning(helper, fixture.owner);
            new ItemStack(Items.MILK_BUCKET).finishUsingItem(fixture.level, fixture.owner);
            assertSpinning(helper, fixture.owner);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_i4", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void infiniteSpinAppliedAgainIsReversed(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSpinReverse");
            var victim = fixture.spawnStillZombie(fixture.feet.add(0, 0, 3));
            apply(helper, victim, fixture.owner);
            var slowness = victim.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            helper.assertTrue(slowness != null && slowness.getAmplifier() == 9,
                    "Setup: Infinite Spin did not apply Slowness X");
            InfiniteSpinEffect.apply(victim, fixture.owner);
            helper.assertTrue(!InfiniteSpinEffect.active(victim) && !victim.hasEffect(TuskAddon.INFINITE_SPIN),
                    "A second application did not reverse Infinite Spin");
            helper.assertTrue(!victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                    "Reversing Infinite Spin left its Slowness X on the zombie");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_i5", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void infiniteSpinFollowsAPlayerThroughTheNether(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSpinNether");
            var user = fixture.owner;
            var nether = fixture.level.getServer().getLevel(Level.NETHER);
            helper.assertTrue(nether != null, "Setup: no Nether level");
            // A fresh survival player has 60 ticks of vanilla spawn immunity.
            helper.runAfterDelay(65, () -> {
                apply(helper, user, null);
                int before = InfiniteSpinEffect.step(user);
                helper.assertTrue(user.teleportTo(nether, user.getX(), 160.0D, user.getZ(), Set.of(), 0, 0)
                                && user.level() == nether,
                        "Setup: the player could not cross into the Nether");
                // The mock connection will not acknowledge the transition as a real client would.
                user.hasChangedDimension();
                assertSpinning(helper, user);
                helper.assertTrue(InfiniteSpinEffect.step(user) == before, "The Nether transfer reset the spin step");
                float health = user.getHealth();
                helper.succeedWhen(() -> {
                    fixture.tickPlayer();
                    assertSpinning(helper, user);
                    helper.assertTrue(user.level() == nether && InfiniteSpinEffect.step(user) > before
                                    && user.getHealth() < health,
                            "The spinning player has not taken an Infinite Spin pulse in the Nether");
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_i6", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void infiniteSpinSurvivesARelog(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSpinRelog");
            var original = fixture.owner;
            apply(helper, original, null);
            helper.startSequence().thenWaitUntil(() -> {
                fixture.tickPlayer();
                helper.assertTrue(InfiniteSpinEffect.step(original) >= 2,
                        "Setup: the player must accrue two Infinite Spin pulses before saving");
            }).thenExecute(() -> {
                int step = InfiniteSpinEffect.step(original);
                long startedAt = InfiniteSpinEffect.startedAt(original);
                CompoundTag save = original.saveWithoutId(new CompoundTag());
                // Drop the live record so the new entity has to recover its spin from the player tag.
                InfiniteSpinEffect.clear(original);
                helper.assertTrue(!InfiniteSpinEffect.hasSavedState(fixture.level.getServer(), original.getUUID()),
                        "Setup: a live state could mask failed recovery from the saved player tag");
                var loaded = new ServerPlayer(fixture.level.getServer(), fixture.level, original.getGameProfile(),
                        original.clientInformation());
                loaded.load(save);
                helper.assertTrue(loaded != original && loaded.getUUID().equals(original.getUUID()),
                        "Setup: the saved player was not loaded into a new instance of the same UUID");
                assertSpinning(helper, loaded);
                helper.assertTrue(InfiniteSpinEffect.step(loaded) == step
                                && InfiniteSpinEffect.startedAt(loaded) == startedAt,
                        "The new player instance did not preserve the saved spin step " + step + " and start time");
            }).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_i7", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void disablerClearsInfiniteSpinOfOthers(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var other = new TuskFixture(helper, "TuskSpinOther");
            var caster = new TuskFixture(helper, "TuskSpinDisabler");
            var otherVictim = other.spawnStillZombie(caster.feet.add(-2, 0, 2));
            var casterVictim = caster.spawnStillZombie(caster.feet.add(2, 0, 2));
            var outside = other.spawnStillZombie(caster.feet.add(0, 0, 7));
            apply(helper, otherVictim, other.owner);
            apply(helper, casterVictim, caster.owner);
            apply(helper, outside, other.owner);

            NeoForge.EVENT_BUS.post(new StandNullificationEvent.Others(
                    caster.owner, caster.level, caster.feet, 5, TuskAddon.id("gametest_disabler")));

            helper.assertTrue(!InfiniteSpinEffect.active(otherVictim) && !otherVictim.hasEffect(TuskAddon.INFINITE_SPIN),
                    "The Disabler did not clear another caster's Infinite Spin in range");
            assertSpinning(helper, casterVictim);
            assertSpinning(helper, outside);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "tusk_b3_i8", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void perfectGoldenSpinNailAppliesInfiniteSpin(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = TuskAct4NailGameTests.act4(helper, "TuskSpinNail");
            var victim = fixture.spawnStillZombie(fixture.feet.add(0, 0, 6));
            float health = victim.getHealth();
            TuskAct4NailGameTests.fire(helper, fixture, 35, true, nail -> {
                TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(victim));
                helper.assertTrue(nail.isInfiniteNail() && fixture.stand().carriesNail(nail),
                        "Setup: the ACT4 shot did not produce a ridden infinite nail");
                helper.succeedWhen(() -> {
                    helper.assertTrue(!TuskAddon.state(fixture.owner).isInfiniteSpinning(),
                            "The nail test needs an already spent gauge at impact");
                    helper.assertTrue(victim.getHealth() < health, "The infinite nail did not hurt the zombie");
                    assertSpinning(helper, victim);
                    helper.assertTrue(TuskSpinApi.infiniteSpinAppliedWithPerfectGoldenSpin(victim),
                            "The infinite nail's damage did not establish the Golden Spin flag");
                });
            });
        });
    }

    // An Epitaph copy (EntitySimulations) carries its body's spin in its own data under a UUID of its own: it spins as
    // its body does, and the saved record (rotp_t_infinite_spin) gets no entry for a UUID nothing in the world has.
    @GameTest(template = "empty", batch = "tusk_b3_i9", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void aSimulatedCopyKeepsItsSpinOutOfTheSavedRecord(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var fixture = new TuskFixture(helper, "TuskSpinCopy");
            var victim = fixture.spawnStillZombie(fixture.feet.add(0, 0, 3));
            apply(helper, victim, fixture.owner);
            var server = fixture.level.getServer();
            Zombie copy = EntityType.ZOMBIE.create(fixture.level);
            Zombie fresh = EntityType.ZOMBIE.create(fixture.level);
            helper.assertTrue(copy != null && fresh != null, "Setup: no zombie to copy into");
            copy.load(victim.saveWithoutId(new CompoundTag()));
            copy.setUUID(UUID.randomUUID());
            var rule = TuskAddon.id("gametest_spin_copy");
            EntitySimulations.register(rule, entity -> entity == copy || entity == fresh);
            try {
                int step = InfiniteSpinEffect.step(copy);
                helper.assertTrue(InfiniteSpinEffect.active(copy) && step >= 0,
                        "The copy did not carry its body's Infinite Spin");
                copy.tickCount = 10;
                TuskAddon.INFINITE_SPIN.value().applyEffectTick(copy, 0);
                helper.assertTrue(InfiniteSpinEffect.step(copy) == step + 1,
                        "The copy's spin did not pulse on: step " + InfiniteSpinEffect.step(copy) + ", was " + step);
                InfiniteSpinEffect.apply(fresh, null);
                helper.assertTrue(InfiniteSpinEffect.active(fresh) && fresh.hasEffect(TuskAddon.INFINITE_SPIN),
                        "A spin started on a copy did not take");
                helper.assertTrue(!InfiniteSpinEffect.hasSavedState(server, copy.getUUID())
                                && !InfiniteSpinEffect.hasSavedState(server, fresh.getUUID()),
                        "A copy's spin wrote a saved record: carried " + InfiniteSpinEffect.hasSavedState(server, copy.getUUID())
                                + ", started " + InfiniteSpinEffect.hasSavedState(server, fresh.getUUID()));
                helper.assertTrue(InfiniteSpinEffect.hasSavedState(server, victim.getUUID()),
                        "The body lost its own record");
            }
            finally {
                EntitySimulations.unregister(rule);
            }
            helper.succeed();
        });
    }

    // Pass 4g: the rotation a Perfect Golden Spin nail puts on a player runs on without its shooter and in another world.
    @GameTest(template = "empty", batch = "tusk_b3_i10", timeoutTicks = TuskFixture.TIMEOUT_TICKS)
    public static void goldenNailSpinOutlivesItsShooterAndCrossesToTheNether(GameTestHelper helper) {
        TuskFixture.whenTicking(helper, () -> {
            var shooter = TuskAct4NailGameTests.act4(helper, "TuskSpinShooter");
            var target = new TuskFixture(helper, "TuskSpinTarget");
            var victim = target.owner;
            var server = shooter.level.getServer();
            boolean pvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            TuskAct4NailGameTests.onFinish(helper, () -> server.setPvpAllowed(pvp));
            TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(victim));
            target.clearSpawnProtection();
            victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
            victim.setHealth(1024);
            victim.moveTo(shooter.feet.x, shooter.feet.y, shooter.feet.z + 6, 180.0F, 0.0F);
            var nether = server.getLevel(Level.NETHER);
            helper.assertTrue(nether != null, "Setup: no Nether level");
            double coldX = victim.getX() + (victim.getX() < 0.0D ? 1024.0D : -1024.0D);
            Vec3 landing = new Vec3(coldX, 160.0D, victim.getZ());
            fireGoldenNailAcrossDimensions(helper, shooter, target, nether, landing);
        });
    }

    private static void fireGoldenNailAcrossDimensions(GameTestHelper helper, TuskFixture shooter, TuskFixture target,
                                                        ServerLevel nether, Vec3 landing) {
        var victim = target.owner;
        BlockPos landingPos = BlockPos.containing(landing);
        ChunkPos landingChunk = new ChunkPos(landingPos);
        long[] startedAt = new long[1];
        int[] teleportId = new int[1];
        var pulses = new ArrayList<ColdPulse>(2);
        // Players can take damage before the destination chunk passes the fixture's readiness check.
        Consumer<LivingIncomingDamageEvent> observe = event -> {
            if (pulses.size() < 2 && event.getEntity() == victim && victim.level() == nether
                    && event.getSource().is(SPIN_DAMAGE) && event.getAmount() > 0.0F) {
                pulses.add(new ColdPulse(nether.getGameTime(), victim.tickCount, InfiniteSpinEffect.step(victim),
                        InfiniteSpinEffect.startedAt(victim), victim.getHealth(), event.getAmount(),
                        nether.isPositionEntityTicking(victim.blockPosition())));
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingIncomingDamageEvent.class, observe);
        TuskAct4NailGameTests.onFinish(helper, () -> NeoForge.EVENT_BUS.unregister(observe));
        TuskAct4NailGameTests.fire(helper, shooter, 35, true, nail -> {
            helper.assertTrue(nail.isInfiniteNail(), "Setup: the golden shot is not an infinite nail");
            helper.startSequence().thenWaitUntil(() -> {
                helper.assertTrue(InfiniteSpinEffect.appliedBy(victim, shooter.owner.getUUID()),
                        "Waiting for the golden nail's rotation on the target player");
            }).thenExecute(() -> {
                startedAt[0] = InfiniteSpinEffect.startedAt(victim);
                var power = shooter.power();
                power.getPowerType().forceUnsummon(shooter.owner, power);
                shooter.owner.kill();
                helper.assertTrue(!shooter.owner.isAlive() && !power.isSummoned(),
                        "Setup: the shooter or his Stand is still there");
                helper.assertTrue(nether.getChunkSource().getChunkNow(landingChunk.x, landingChunk.z) == null
                                && !nether.isPositionEntityTicking(landingPos),
                        "Setup: the Nether destination was already loaded or entity-ticking: " + landingChunk);
                helper.assertTrue(victim.teleportTo(nether, landing.x, landing.y, landing.z, Set.of(), 0, 0)
                                && victim.level() == nether,
                        "Setup: the target could not cross into the Nether");
                teleportId[0] = acknowledgeTeleport(helper, target);
                assertSpinning(helper, victim);
            }).thenWaitUntil(() ->
                    helper.assertTrue(pulses.size() == 2, "Expected two native Infinite Spin pulses in the Nether: " + pulses)
            ).thenExecute(() -> {
                ColdPulse first = pulses.get(0);
                ColdPulse second = pulses.get(1);
                helper.assertTrue(first.startedAt() == startedAt[0] && second.startedAt() == startedAt[0],
                        "The rotation restarted after its shooter left and the target changed worlds");
                helper.assertTrue(second.entityTick() - first.entityTick() == 10 && second.step() == first.step() + 1
                                && second.health() < first.health(),
                        "The Nether pulses did not preserve cadence, escalation and damage: " + pulses);
                LogUtils.getLogger().info("Golden Nail continued after an initially unloaded Nether arrival at {}: "
                        + "accepted teleport {}, native pulses {}", landingChunk, teleportId[0], pulses);
            }).thenSucceed();
        });
    }

    private static int acknowledgeTeleport(GameTestHelper helper, TuskFixture target) {
        target.channel.flushOutbound();
        ClientboundPlayerPositionPacket position = null;
        for (Object message = target.channel.readOutbound(); message != null; message = target.channel.readOutbound()) {
            if (message instanceof ClientboundPlayerPositionPacket packet) {
                position = packet;
            }
        }
        helper.assertTrue(position != null, "The Nether transition did not send a teleport packet");
        var player = target.owner;
        player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(position.getId()));
        player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(
                player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(), false));
        helper.assertTrue(!player.isChangingDimension(), "The client teleport confirmation did not complete the transition");
        return position.getId();
    }

    private static void apply(GameTestHelper helper, LivingEntity victim, LivingEntity owner) {
        InfiniteSpinEffect.apply(victim, owner);
        TuskAct4NailGameTests.onFinish(helper, () -> InfiniteSpinEffect.clear(victim));
        assertSpinning(helper, victim);
    }

    private static void assertSpinning(GameTestHelper helper, LivingEntity victim) {
        helper.assertTrue(InfiniteSpinEffect.active(victim) && victim.hasEffect(TuskAddon.INFINITE_SPIN),
                "Infinite Spin state or effect is missing on " + victim.getName().getString());
    }

    private record Pulse(long gameTime, float amount, boolean owned) {}
    private record ColdPulse(long worldTick, int entityTick, int step, long startedAt,
                             float health, float amount, boolean entityTicking) {}
}
