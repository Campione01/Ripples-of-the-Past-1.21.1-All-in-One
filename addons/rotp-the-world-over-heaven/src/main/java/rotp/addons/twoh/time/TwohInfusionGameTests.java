package rotp.addons.twoh.time;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.LongStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.powersystem.PowerClass;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohInfusionGameTests {
    private static final String BATCH = "twoh_b44";

    private TwohInfusionGameTests() {}

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 420)
    public static void b44PulsesEndInAttributedDeathWithOrdinaryDrops(GameTestHelper helper) {
        var level = helper.getLevel();
        var players = level.getServer().getPlayerList();
        UUID uuid = UUID.randomUUID();
        var profile = new GameProfile(uuid, "b44" + uuid.toString().substring(0, 8));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var author = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        players.placeNewPlayer(connection, author, cookie);
        TwohTestIsolation.of(helper).guard(author);
        author.setGameMode(GameType.SURVIVAL);
        author.setPos(helper.absoluteVec(new Vec3(0.5, 1, 0.5)));
        author.setNoGravity(true);
        PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());

        var pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos.below(), Blocks.STONE);
        helper.setBlock(pos.above(2), Blocks.STONE);
        var target = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, pos);
        target.setNoGravity(true);
        Objects.requireNonNull(target.getAttribute(Attributes.KNOCKBACK_RESISTANCE)).setBaseValue(1);
        target.setCanPickUpLoot(false);
        target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        target.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BLAZE_ROD));
        target.setDropChance(EquipmentSlot.MAINHAND, 2);
        target.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 500, 3));
        Objects.requireNonNull(target.getAttribute(Attributes.MAX_ABSORPTION)).setBaseValue(4);
        target.setAbsorptionAmount(4);

        long createdTick = level.getServer().overworld().getGameTime();
        var pulseTicks = new ArrayList<Long>();
        var otherHits = new ArrayList<String>();
        Consumer<LivingDamageEvent.Post> damage = event -> {
            if (event.getEntity() == target) {
                long elapsed = level.getServer().overworld().getGameTime() - createdTick;
                if (event.getSource().is(TwohSoulEnergy.OVERWRITE_DAMAGE)) {
                    pulseTicks.add(elapsed);
                }
                else {
                    otherHits.add(event.getSource().getMsgId() + " at " + elapsed + " for " + event.getNewDamage());
                }
            }
        };
        var deaths = new ArrayList<DeathWitness>();
        Consumer<LivingDeathEvent> death = event -> {
            if (event.getEntity() == target) {
                deaths.add(new DeathWitness(event.getSource(), TwohSoulEnergy.get(author),
                        target.getAttributeValue(Attributes.ARMOR)));
            }
        };
        var awards = new ArrayList<Long>();
        Consumer<LivingDeathEvent> award = event -> {
            if (event.getEntity() == target) {
                awards.add(TwohSoulEnergy.get(author) - deaths.getLast().soulsBefore());
            }
        };
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, damage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, LivingDeathEvent.class, death);
        // This listener follows the soul handler at LOWEST, before another player tick can add passive income.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDeathEvent.class, award);
        onTestEnd(helper, () -> {
            NeoForge.EVENT_BUS.unregister(damage);
            NeoForge.EVENT_BUS.unregister(death);
            NeoForge.EVENT_BUS.unregister(award);
            try {
                players.remove(author);
            } finally {
                channel.finishAndReleaseAll();
            }
        });

        grantParts(author, 20, "heart");
        write(helper, author, target);
        helper.runAfterDelay(19, () -> {
            helper.assertValueEqual(target.getHealth(), 20F, "no infusion damage before the first full second");
            target.invulnerableTime = 20;
        });
        helper.runAfterDelay(21, () -> {
            helper.assertValueEqual(target.getHealth(), 19F, "B44: first pulse takes five percent of maximum health");
            helper.assertValueEqual(target.getAbsorptionAmount(), 4F, "infusion bypasses and preserves absorption");
        });
        helper.runAfterDelay(381, () -> {
            var expected = LongStream.rangeClosed(1, 19).map(second -> 20 * second).boxed().toList();
            helper.assertTrue(target.isAlive() && target.getHealth() == 1F && pulseTicks.equals(expected),
                    "target survives the nineteenth pulse at 5%, health=" + target.getHealth()
                            + ", pulseTicks=" + pulseTicks + ", otherHits=" + otherHits + ", position=" + target.position());
            target.heal(12F);
            helper.assertValueEqual(target.getHealth(), 1F, "MB55: an active infusion cancels native healing");
        });
        helper.runAfterDelay(401, () -> {
            helper.assertTrue(target.isDeadOrDying() && target.getKillCredit() == author && pulseTicks.size() == 20
                            && pulseTicks.getLast() == 400L,
                    "twentieth pulse must kill, health=" + target.getHealth() + ", pulseTicks=" + pulseTicks
                            + ", otherHits=" + otherHits + ", position=" + target.position());
            helper.assertValueEqual(deaths.size(), 1, "one ordinary death event");
            var source = deaths.getFirst().source();
            helper.assertTrue(source.is(TwohSoulEnergy.OVERWRITE_DAMAGE) && source.getEntity() == author,
                    "MB55: infusion death did not use the writer's overwrite damage source");
            helper.assertTrue(OverwriteStates.records(target).isEmpty(), "death ends the infusion state");
            // 12-soul monster floor x 1.125 (diamond helmet, armor 5) x 1.075 (attack 3) = 14.5 -> 15; x 1.5 -> 23
            helper.assertValueEqual(awards, List.of(23L), "MB55: overwrite award is 1.5x");
            helper.assertItemEntityPresent(Items.BLAZE_ROD, pos, 2);
            helper.assertTrue(!level.getEntitiesOfClass(ExperienceOrb.class, target.getBoundingBox().inflate(2)).isEmpty(),
                    "ordinary death produces experience orbs");
            var ordinary = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, pos);
            // Equipment attributes are refreshed on tick, but the comparison dies on its spawn tick.
            Objects.requireNonNull(ordinary.getAttribute(Attributes.ARMOR))
                    .setBaseValue(deaths.getFirst().armor());
            long beforeOrdinary = TwohSoulEnergy.get(author);
            helper.assertTrue(ordinary.hurt(level.damageSources().playerAttack(author), 100F),
                    "could not kill the comparison zombie");
            helper.assertValueEqual(TwohSoulEnergy.get(author) - beforeOrdinary, 15L, "ordinary armored zombie kill award");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 830)
    public static void infusionTakesFortySecondsWithoutTheHeart(GameTestHelper helper) {
        if (!TwohCorpseLimits.restrictionsEnabled()) {
            helper.succeed();
            return;
        }
        var author = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var target = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 1, 3));
        target.setNoGravity(true);
        Objects.requireNonNull(target.getAttribute(Attributes.MAX_HEALTH)).setBaseValue(20);
        target.setHealth(20);
        var past = watched(helper, target);
        var place = target.position();
        write(helper, author, target);
        // The time was written with the infusion: a part gained later does not hurry it.
        grantParts(author, 20, "heart");
        helper.runAfterDelay(21, () -> helper.assertValueEqual(target.getHealth(), 19.5F,
                "A fortieth of the maximum health in the first second" + past.get()));
        helper.runAfterDelay(401, () -> helper.assertValueEqual(target.getHealth(), 10F,
                "Half of it after twenty seconds" + past.get()));
        helper.runAfterDelay(781, () -> {
            helper.assertValueEqual(target.getHealth(), 0.5F, "Alive before the last second" + past.get());
            helper.assertValueEqual(target.position(), place, "Where it stands: dissolving pushes nobody away");
        });
        helper.runAfterDelay(802, () -> {
            helper.assertTrue(target.isDeadOrDying(), "Forty seconds did not dissolve the target: " + target.getHealth());
            helper.succeed();
        });
    }

    /** What this creature has gone through, for the message of a red test: its hits, and the ticks it had of those that passed. */
    private static Supplier<String> watched(GameTestHelper helper, LivingEntity target) {
        long began = helper.getLevel().getGameTime();
        var hits = new ArrayList<String>();
        int[] ticks = {0, 0};
        Consumer<LivingDamageEvent.Post> hit = event -> {
            if (event.getEntity() == target) {
                hits.add(helper.getLevel().getGameTime() - began + ": " + event.getNewDamage() + " " + event.getSource().getMsgId());
            }
        };
        Consumer<EntityTickEvent.Pre> tick = event -> {
            if (event.getEntity() == target) ticks[event.isCanceled() ? 1 : 0]++;
        };
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, hit);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, EntityTickEvent.Pre.class, tick);
        onTestEnd(helper, () -> {
            NeoForge.EVENT_BUS.unregister(hit);
            NeoForge.EVENT_BUS.unregister(tick);
        });
        return () -> " (it ticked " + ticks[0] + " times and was kept from it " + ticks[1] + " times in "
                + (helper.getLevel().getGameTime() - began) + " ticks, its Stand is " + PowerClass.STAND.attachGet(target).getPowerType()
                + ", hits " + hits + ")";
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void b44RestoreAndManualSelfZeroingPermitHealing(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        var other = new TwohMockPlayer(helper);
        var restored = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 1, 2));
        var zeroer = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 2));
        var bystander = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 1, 2));
        for (var target : List.of(restored, zeroer, bystander)) {
            target.setHealth(5F);
            write(helper, author, target);
            target.heal(3F);
            helper.assertValueEqual(target.getHealth(), 5F, "MB55: an active infusion cancels native healing");
        }

        var restore = definition("restore_truth");
        var record = OverwriteStates.records(restored).getFirst().id();
        helper.assertFalse(LivingOverwriteHandlers.apply(other, restored, restore, "", 0, record, 10),
                "only the writer can use restore_truth");
        helper.assertTrue(LivingOverwriteHandlers.apply(author, restored, restore, "", 0, record, 10),
                "restore_truth should remove the writer's infusion");
        restored.heal(3F);
        helper.assertValueEqual(restored.getHealth(), 8F, "native healing after restore_truth");

        // The production listener requires a Stand user as well as the exemption provider.
        PowerClass.STAND.attachGet(zeroer).setStand(TheWorldOverHeavenAddon.TWOH.get());
        ZeroingFixture.ZEROERS.add(zeroer.getUUID());
        TwohMockPlayer.holdParts(zeroer, 1);
        try {
            var region = bystander.getBoundingBox().inflate(4);
            ZeroingEvent.post(zeroer, helper.getLevel(), region, true);
            helper.assertFalse(OverwriteStates.records(zeroer).isEmpty(), "automatic zeroing leaves infusion in place");
            ZeroingEvent.post(zeroer, helper.getLevel(), region, false);
            helper.assertTrue(OverwriteStates.records(zeroer).isEmpty() && !OverwriteStates.records(bystander).isEmpty(),
                    "manual zeroing ends only the user's infusion");
            zeroer.heal(3F);
            helper.assertValueEqual(zeroer.getHealth(), 8F, "native healing after manual self-zeroing");
        } finally {
            ZeroingFixture.ZEROERS.remove(zeroer.getUUID());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void b44UsesPlayerAndBossErasureGates(GameTestHelper helper) {
        var author = new TwohMockPlayer(helper);
        var player = new TwohMockPlayer(helper);
        var boss = Objects.requireNonNull(EntityType.WITHER.create(helper.getLevel()));
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 2));
        var server = helper.getLevel().getServer();
        boolean oldPvp = server.isPvpAllowed();
        boolean oldPlayer = TwohConfig.allowPlayerErase();
        boolean oldBoss = TwohConfig.allowBossErase();
        boolean oldHostile = TwohConfig.overwriteHostileOnPlayers();
        PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
        try {
            server.setPvpAllowed(true);
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
            TwohConfig.ALLOW_PLAYER_ERASE.set(true);
            TwohConfig.ALLOW_BOSS_ERASE.set(true);
            var infuse = definition("infuse");
            helper.assertTrue(valid(author, cow, infuse), "no corpse gate applies to an ordinary mob");
            if (TwohCorpseLimits.restrictionsEnabled()) {
                helper.assertFalse(valid(author, player, infuse), "player infusion requires every part");
                helper.assertFalse(valid(author, boss, infuse), "boss infusion requires spine and three parts");
                grantParts(author, 20, "spine", "ears", "left_eye");
                helper.assertTrue(valid(author, boss, infuse), "spine and three parts open the boss gate");
                helper.assertFalse(valid(author, player, infuse), "the boss tier does not open the player gate");
                grantParts(author, 40, "head", "heart", "left_arm", "right_arm", "left_leg", "right_leg", "thorax");
                helper.assertFalse(valid(author, player, infuse), "ten parts without the right eye leave the player gate locked");
                grantParts(author, 60, "right_eye");
            }
            helper.assertTrue(valid(author, player, infuse) && valid(author, boss, infuse),
                    "both gates open at the peak tier or with corpse restrictions disabled");
            TwohConfig.ALLOW_PLAYER_ERASE.set(false);
            TwohConfig.ALLOW_BOSS_ERASE.set(false);
            helper.assertFalse(valid(author, player, infuse), "allowPlayerErase disables infusion even at peak");
            helper.assertFalse(valid(author, boss, infuse), "allowBossErase disables infusion even at peak");
        } finally {
            server.setPvpAllowed(oldPvp);
            TwohConfig.ALLOW_PLAYER_ERASE.set(oldPlayer);
            TwohConfig.ALLOW_BOSS_ERASE.set(oldBoss);
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(oldHostile);
        }
        helper.succeed();
    }

    /** The core's rule for every type of harm an add-on has; the type here is in no list of its own. */
    @GameTest(template = "empty", batch = BATCH)
    public static void harmWithoutAnAttackerPushesNobody(GameTestHelper helper) {
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(3, 1, 3));
        var harm = helper.getLevel().damageSources().source(TwohSoulEnergy.OVERWRITE_DAMAGE);
        helper.assertTrue(cow.hurt(harm, 1) && cow.getHealth() < cow.getMaxHealth(), "Fixture: the cow is hurt");
        var push = cow.getDeltaMovement();
        helper.assertTrue(push.x == 0 && push.z == 0, "The cow is pushed by " + push);
        helper.succeed();
    }

    private static boolean valid(ServerPlayer author, LivingEntity target, OverwriteOperationDefinition definition) {
        return LivingOverwriteHandlers.valid(author, target, definition, "", 0, null);
    }

    private static void write(GameTestHelper helper, ServerPlayer author, LivingEntity target) {
        helper.assertTrue(LivingOverwriteHandlers.apply(author, target, definition("infuse"), "", 0, null, 30),
                "could not write infusion");
    }

    private static OverwriteOperationDefinition definition(String operation) {
        return Objects.requireNonNull(OverwriteDefinitions.current().operation(id(operation)), operation);
    }

    private static void grantParts(ServerPlayer author, int tick, String... parts) {
        for (String part : parts) {
            author.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(TwohCorpseLimits.part(part))));
        }
        author.tickCount = tick;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(author));
    }

    private static void onTestEnd(GameTestHelper helper, Runnable cleanup) {
        helper.testInfo.addListener(new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        });
    }

    private record DeathWitness(DamageSource source, long soulsBefore, double armor) {}

    private static final class ZeroingFixture {
        private static final Set<UUID> ZEROERS = new HashSet<>();

        static {
            WorldStateExemptions.register(id("gametest_b44_zeroing"), entity -> ZEROERS.contains(entity.getUUID()));
        }
    }
}
