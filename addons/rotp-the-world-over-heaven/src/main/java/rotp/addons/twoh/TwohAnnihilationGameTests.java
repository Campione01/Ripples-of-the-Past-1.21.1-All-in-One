package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.blackhole.BlackHoleEntity;
import rotp.addons.twoh.net.AnnihilationPayload;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.ValueOverwrites;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohAnnihilationGameTests {
    private static final String BATCH = "twohR3Annihilation";
    private static final BlockPos TARGET = new BlockPos(2, 1, 2);

    private TwohAnnihilationGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void annihilationWireDistinguishesThreeKinds(GameTestHelper helper) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (byte kind = 0; kind <= 2; kind++) {
                var fx = new AnnihilationPayload(18, java.util.UUID.randomUUID(), helper.getLevel().dimension().location(),
                        Vec3.ZERO, kind == 0 ? 65 : 0, 17, kind);
                buf.clear();
                AnnihilationPayload.STREAM_CODEC.encode(buf, fx);
                helper.assertValueEqual(buf.getByte(buf.writerIndex() - 1), kind, "Annihilation kind byte");
                helper.assertValueEqual(AnnihilationPayload.STREAM_CODEC.decode(buf), fx, "Annihilation round trip");
                helper.assertFalse(buf.isReadable(), "Trailing effect data");
            }
            for (int invalid : new int[] {-1, 3}) {
                buf.setByte(buf.writerIndex() - 1, invalid);
                buf.readerIndex(0);
                try {
                    AnnihilationPayload.STREAM_CODEC.decode(buf);
                    helper.fail("Unknown annihilation kind accepted: " + invalid);
                } catch (DecoderException expected) {
                    // Only the three declared kinds have a client timeline.
                }
            }
        } finally {
            buf.release();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void r3StandAndUserKills(GameTestHelper helper) {
        var owner = owner(helper);
        var stand = summon(helper, owner);
        double original = TwohConfig.ANNIHILATION_SECONDS.get();
        try (var nearby = new Viewer(helper, true)) {
            helper.assertValueEqual(TwohConfig.ANNIHILATION_SECONDS.getDefault(), 2.5, "Default annihilation seconds");
            for (int hits : new int[] {0, 4}) {
                var victim = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
                var hit = standHit(stand, hits);
                helper.assertTrue(stand.hurtWithStandAttack(victim, hit, 100) && victim.isDeadOrDying(),
                        "Stand attack did not kill its target, barrage hits " + hits);
                nearby.one(victim, owner, AnnihilationPayload.KILL, 50, hits == 0 ? "Stand punch" : "Stand barrage");
            }

            owner.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(80);
            var punched = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
            owner.attack(punched);
            helper.assertTrue(punched.isDeadOrDying(), "User melee was not lethal");
            nearby.one(punched, owner, AnnihilationPayload.KILL, 50, "User melee");

            TwohConfig.ANNIHILATION_SECONDS.set(3.25);
            var shot = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
            var arrow = new Arrow(helper.getLevel(), owner, new ItemStack(Items.ARROW), null) {
                void impact() {
                    setBaseDamage(40);
                    setDeltaMovement(1, 0, 0);
                    super.onHitEntity(new EntityHitResult(shot));
                }
            };
            arrow.impact();
            helper.assertTrue(shot.isDeadOrDying(), "User arrow was not lethal");
            nearby.one(shot, owner, AnnihilationPayload.KILL, 65, "User arrow with a fractional duration");
        } finally {
            TwohConfig.ANNIHILATION_SECONDS.set(original);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void r3SkillKills(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = owner(helper);
        var stand = summon(helper, owner);
        try (var nearby = new Viewer(helper, true)) {
            var wind = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
            wind.setHealth(2);
            TwohAttacks.applyWhirlwind(level, stand, wind.position(), 0.5, new HashSet<>());
            helper.assertTrue(wind.isDeadOrDying(), "Whirlwind was not lethal");
            nearby.one(wind, owner, AnnihilationPayload.KILL, 50, "Whirlwind");

            var overwritten = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
            var health = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("set_health"));
            helper.assertTrue(ValueOverwrites.apply(owner, overwritten, health, "", 0) && overwritten.isDeadOrDying(),
                    "Writing zero health was not lethal");
            nearby.one(overwritten, owner, AnnihilationPayload.KILL, 50, "Health overwrite");

            var bolt = TwohLightningBolt.create(level, wind.position(), false);
            var lightning = ResourceKey.create(Registries.DAMAGE_TYPE, TheWorldOverHeavenAddon.id("lightning_strike"));
            var struck = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
            helper.assertTrue(bolt.hurtAndCheckDamage(struck, DamageUtil.make(level, lightning, bolt, owner), 100)
                    && struck.isDeadOrDying(), "Lightning bolt was not lethal");
            nearby.one(struck, owner, AnnihilationPayload.KILL, 50, "Lightning strike");
            var hole = BlackHoleEntity.create(level, owner, wind.position(), 0, 8, 2);
            for (var source : List.of(DamageUtil.make(level, TwohCombat.WIND_PRESSURE, stand, owner),
                    TwohArmament.trueSource(level, bolt, owner),
                    DamageUtil.make(level, ValueOverwrites.HARM_DAMAGE, owner),
                    DamageUtil.make(level, ResourceKey.create(Registries.DAMAGE_TYPE,
                            TheWorldOverHeavenAddon.id("black_hole")), hole, owner),
                    DamageUtil.make(level, ResourceKey.create(Registries.DAMAGE_TYPE,
                            TheWorldOverHeavenAddon.id("black_hole_burst")), hole, owner))) {
                var victim = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
                kill(helper, victim, source);
                nearby.one(victim, owner, AnnihilationPayload.KILL, 50, source.getMsgId());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohR3Erosion")
    public static void r3ErosionPulse(GameTestHelper helper) {
        var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
        var nearby = new Viewer(helper, true);
        var owner = online.player;
        var victim = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
        var deaths = new ArrayList<DamageSource>();
        var positions = new ArrayList<Vec3>();
        Consumer<LivingDeathEvent> record = event -> {
            if (event.getEntity() == victim) {
                deaths.add(event.getSource());
                // Knockback can move the body by the next tick. The visual stays at the lethal pulse.
                positions.add(victim.position());
            }
        };
        NeoForge.EVENT_BUS.addListener(record);
        helper.testInfo.addListener(new GameTestListener() {
            private void close() {
                NeoForge.EVENT_BUS.unregister(record);
                nearby.close();
                online.close();
            }

            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
        PowerClass.STAND.attachGet(owner).setStand(TheWorldOverHeavenAddon.TWOH.get());
        victim.setNoGravity(true);
        victim.setHealth(0.1F);
        TwohErosion.apply(owner, victim, null);
        nearby.none("Applying erosion before its first pulse");
        helper.runAfterDelay(TwohConfig.erosionSettings().erosionIntervalTicks() + 1, () -> {
            helper.assertTrue(victim.isDeadOrDying() && deaths.size() == 1
                            && TwohTrueDamage.isErosionPulse(deaths.getFirst()) && deaths.getFirst().getEntity() == null,
                    "The erosion pulse must kill through its native entity-less damage source");
            nearby.one(victim, owner, AnnihilationPayload.KILL, 50, "Erosion pulse", positions.getFirst());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void r3DeathAndAudience(GameTestHelper helper) {
        var owner = owner(helper);
        var level = helper.getLevel();
        var server = level.getServer();
        boolean pvp = server.isPvpAllowed();
        try (var near = new Viewer(helper, true); var tracking = new Viewer(helper, false);
                var both = new Viewer(helper, true); var far = new Viewer(helper, true);
                var player = new Viewer(helper, false)) {
            far.player.setPos(owner.position().add(512, 0, 0));
            var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, TARGET);
            tracking.track(zombie);
            both.track(zombie);
            zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.EMERALD, 3));
            zombie.setDropChance(EquipmentSlot.MAINHAND, 2);
            var melee = owner.damageSources().playerAttack(owner);
            kill(helper, zombie, melee);
            helper.assertTrue(!zombie.isRemoved() && zombie.getKillCredit() == owner,
                    "Annihilation bypassed vanilla death or changed kill credit");
            var drops = level.getEntitiesOfClass(ItemEntity.class, zombie.getBoundingBox().inflate(2),
                    item -> item.getItem().is(Items.EMERALD));
            helper.assertTrue(drops.size() == 1 && drops.getFirst().getItem().getCount() == 3,
                    "Annihilation lost or duplicated the guaranteed equipment drop");
            near.one(zombie, owner, AnnihilationPayload.KILL, 50, "Nearby observer");
            tracking.one(zombie, owner, AnnihilationPayload.KILL, 50, "Tracker outside the nearby list");
            both.one(zombie, owner, AnnihilationPayload.KILL, 50, "Tracker also in the nearby list");
            far.none("Distant non-tracker");

            server.setPvpAllowed(true);
            var victim = player.player;
            victim.setPos(helper.absoluteVec(new Vec3(1.25, 2.125, 2.75)));
            victim.setNoGravity(true);
            level.addNewPlayer(victim);
            TwohTestIsolation.of(helper).guard(victim);
            victim.setGameMode(GameType.SURVIVAL);
            // Let the joining player's vanilla spawn protection expire before the PvP hit.
            for (int tick = 0; tick < 60; tick++) victim.tick();
            kill(helper, victim, melee);
            player.one(victim, owner, AnnihilationPayload.KILL, 50, "PvP victim");
            near.one(victim, owner, AnnihilationPayload.KILL, 50, "PvP observer");
            far.none("Distant PvP non-tracker");
        } finally {
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void r3EraseMobAndPlayer(GameTestHelper helper) {
        var writer = owner(helper);
        TwohSoulEnergy.grantAscension(writer);
        var original = TwohConfig.ALLOW_PLAYER_ERASE.get();
        try (var nearby = new Viewer(helper, true); var tracker = new Viewer(helper, false);
                var player = new Viewer(helper, true)) {
            var mob = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
            tracker.track(mob);
            long balance = TwohSoulEnergy.get(writer);
            helper.assertTrue(DisplacedPlayers.erase(writer, mob, 600) && mob.isRemoved() && !mob.isDeadOrDying(),
                    "Mob erasure must discard without a death");
            helper.assertValueEqual(TwohSoulEnergy.get(writer), balance, "Erasure granted kill income");
            nearby.one(mob, writer, AnnihilationPayload.ERASE, 0, "Nearby mob erasure");
            tracker.one(mob, writer, AnnihilationPayload.ERASE, 0, "Mob tracker captured before discard");
            player.one(mob, writer, AnnihilationPayload.ERASE, 0, "Future player victim observing mob erasure");

            helper.assertTrue(DisplacedPlayers.restore(writer, DisplacedPlayers.rows(writer).getFirst().id()),
                    "Could not restore the erased mob after its visual ended");
            var victim = player.player;
            victim.setGameMode(GameType.SURVIVAL);
            TwohConfig.ALLOW_PLAYER_ERASE.set(false);
            helper.assertFalse(DisplacedPlayers.erase(writer, victim, 1600), "Disabled erasure succeeded");
            nearby.none("Disabled player erasure");
            player.none("Victim of disabled erasure");
            TwohConfig.ALLOW_PLAYER_ERASE.set(true);
            try {
                helper.assertTrue(DisplacedPlayers.erase(writer, victim, 1600) && victim.isAlive()
                                && victim.isSpectator() && DisplacedPlayers.hasActiveErasure(victim),
                        "Player erasure must preserve the living spectator");
                nearby.one(victim, writer, AnnihilationPayload.ERASE, 0, "Player erasure");
                player.one(victim, writer, AnnihilationPayload.ERASE, 0, "Displaced player");
                helper.assertFalse(DisplacedPlayers.erase(writer, victim, 1600), "Repeated erasure succeeded");
                nearby.none("Repeated erasure");
                player.none("Repeated erasure of the same player");
            } finally {
                TwohMockPlayer.holdParts(victim, 1);
                if (DisplacedPlayers.hasActiveErasure(victim)) DisplacedPlayers.restoreAfterZeroing(victim);
            }
            helper.assertTrue(!victim.isSpectator() && DisplacedPlayers.rows(writer).isEmpty(),
                    "Erasure fixture did not restore the player's original state");
            nearby.none("Restoring the erased player");
        } finally {
            TwohConfig.ALLOW_PLAYER_ERASE.set(original);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void r3RejectedDeaths(GameTestHelper helper) {
        var owner = owner(helper);
        var other = new TwohMockPlayer(helper);
        var source = owner.damageSources().playerAttack(owner);
        try (var nearby = new Viewer(helper, true)) {
            var linked = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
            TwohErosion.apply(owner, linked, null);
            helper.assertTrue(TwohErosion.erodedRemainingTicks(linked) > 0, "Missing prior erosion link");
            kill(helper, linked, other.damageSources().playerAttack(other));
            nearby.none("A different player's killing blow on an eroded target");
            PowerClass.STAND.attachGet(other).setStand(ModStands.THE_WORLD.get());
            var stand = summon(helper, other);
            var victim = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
            helper.assertTrue(stand.hurtWithStandAttack(victim, standHit(stand, 3), 100) && victim.isDeadOrDying(),
                    "The World's barrage was not lethal");
            nearby.none("The World's barrage");
            kill(helper, helper.spawnWithNoFreeWill(EntityType.COW, TARGET), other.damageSources().playerAttack(other));
            nearby.none("Another Stand user's punch");
            kill(helper, helper.spawnWithNoFreeWill(EntityType.COW, TARGET), owner.damageSources().generic());
            nearby.none("Unattributed death");

            var saved = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
            helper.assertTrue(saved.hurt(source, 1) && saved.isAlive(), "Nonlethal hit failed");
            nearby.none("Nonlethal TWOH hit");
            var cancelled = new ArrayList<LivingDeathEvent>();
            Consumer<LivingDeathEvent> rescue = event -> {
                if (event.getEntity() == saved) {
                    cancelled.add(event);
                    event.setCanceled(true);
                    saved.setHealth(2);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOW, rescue);
            try {
                saved.invulnerableTime = 0;
                saved.hurt(source, 100);
                helper.assertTrue(cancelled.size() == 1 && saved.isAlive(), "Death rescue was not exercised");
                nearby.none("Cancelled death");
            } finally {
                NeoForge.EVENT_BUS.unregister(rescue);
            }
            saved.invulnerableTime = 0;
            kill(helper, saved, source);
            nearby.one(saved, owner, AnnihilationPayload.KILL, 50, "Actual death after a cancelled attempt");
        }
        helper.succeed();
    }

    private static TwohMockPlayer owner(GameTestHelper helper) {
        var owner = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        PowerClass.STAND.attachGet(owner).setStand(TheWorldOverHeavenAddon.TWOH.get());
        return owner;
    }

    private static StandEntity summon(GameTestHelper helper, ServerPlayer owner) {
        var power = StandPower.get(owner);
        helper.assertTrue(power.getPowerType().summon(owner, power), "Stand summon failed");
        return power.getSummonedStandEntity();
    }

    private static DamageSource standHit(StandEntity stand, int hits) {
        var source = DamageUtil.make(stand.level(), ModDamageTypes.STAND_ATTACK, stand);
        var modified = (DamageSourceModified) source;
        modified.jojo_ripples$setStandPower(StandPower.get(stand.getUser()));
        if (hits > 0) modified.jojo_ripples$setBarrageHitsCount(hits);
        return source;
    }

    private static void kill(GameTestHelper helper, LivingEntity victim, DamageSource source) {
        helper.assertTrue(victim.hurt(source, 1000) && victim.isDeadOrDying(),
                "No lethal " + source.getMsgId() + " hit against " + victim.getType());
    }

    private static final class Viewer implements AutoCloseable {
        private final GameTestHelper helper;
        private final TwohMockPlayer player;
        private final List<AnnihilationPayload> received = new ArrayList<>();

        Viewer(GameTestHelper helper, boolean nearby) {
            this.helper = helper;
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof AnnihilationPayload effect) {
                    received.add(effect);
                }
            });
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            if (nearby) helper.getLevel().players().add(player);
        }

        void track(LivingEntity target) {
            var map = helper.getLevel().getChunkSource().chunkMap;
            var tracked = map.entityMap.get(target.getId());
            helper.assertTrue(tracked != null, "Missing native tracking entry for the victim");
            var chunk = target.chunkPosition();
            player.setChunkTrackingView(ChunkTrackingView.of(chunk, 2));
            player.connection.chunkSender.dropChunk(player, chunk);
            tracked.updatePlayer(player);
            helper.assertTrue(map.getPlayersWatching(target).contains(player), "Missing victim tracker");
        }

        void one(LivingEntity victim, ServerPlayer owner, byte kind, int ticks, String label) {
            one(victim, owner, kind, ticks, label, victim.position());
        }

        void one(LivingEntity victim, ServerPlayer owner, byte kind, int ticks, String label, Vec3 feet) {
            var expected = new AnnihilationPayload(victim.getId(), victim.getUUID(), victim.level().dimension().location(),
                    feet, ticks, owner.getId(), kind);
            helper.assertValueEqual(received, List.of(expected), label + " annihilation packets");
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                AnnihilationPayload.STREAM_CODEC.encode(buffer, received.getFirst());
                helper.assertValueEqual(AnnihilationPayload.STREAM_CODEC.decode(buffer), expected, label + " wire payload");
                helper.assertFalse(buffer.isReadable(), label + " left trailing payload bytes");
            } finally {
                buffer.release();
            }
            received.clear();
        }

        void none(String label) {
            helper.assertTrue(received.isEmpty(), label + " unexpectedly sent " + received);
        }

        @Override
        public void close() {
            helper.getLevel().players().remove(player);
        }
    }
}
