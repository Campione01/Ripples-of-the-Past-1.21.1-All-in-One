package rotp.addons.stand_bearing_creatures.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

import com.google.gson.JsonArray;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import io.netty.buffer.Unpooled;

import rotp.core.JojoModConfig;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.api.stand.StandWorldRecords;
import rotp.core.config.editor.ConfigEditResult.Status;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.client.ConfigChecklist;
import rotp.core.gametest.GameTestStandUsers;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.uniqueness.AppearedStandsData;
import rotp.core.subsystems.uniqueness.CreatureStands;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPoolPreviewPayloads.Reply;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Pool;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Reason;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Row;

/** Pigs that come into the world the way the game lets them, every one with a draw, from a pool of one Stand or two. */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NaturalStandsGameTests {
    private static final String BATCH = "mwp_natural_stands";
    private static final int TICKS_BETWEEN_LOOKS = 20;
    private static final int TICKS_FOR_A_CHUNK = 2000;
    private static final long NANOS_FOR_THE_CHUNK_WORKERS = 5_000_000L;

    private NaturalStandsGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void natureGivesNoStandTwice(GameTestHelper helper) {
        try (Wild wild = new Wild(helper, 2)) {
            Mob first = wild.born();
            Mob second = wild.born();
            helper.assertTrue(MobPowerUtil.hasStand(first) && MobPowerUtil.hasStand(second)
                            && !wild.standOf(first).equals(wild.standOf(second)),
                    "Two wild creatures with the same Stand: " + wild.standOf(first) + ", " + wild.standOf(second));
            Mob third = wild.born();
            helper.assertTrue(third.isAddedToLevel() && !MobPowerUtil.hasStand(third)
                            && third.getPersistentData().getBoolean(MobPowerUtil.PROCESSED_TAG),
                    "With nothing left to give the third one is no ordinary creature: " + wild.standOf(third));
            // nobody has met the two: whoever is made by hand is not kept from their Stands, and they give way
            Mob fromAnEgg = wild.born(MobSpawnType.SPAWN_EGG);
            ResourceLocation its = wild.standOf(fromAnEgg);
            helper.assertTrue(its != null && !its.equals(wild.standOf(first)) && !its.equals(wild.standOf(second))
                            && MobPowerUtil.hasStand(first) != MobPowerUtil.hasStand(second) && wild.listed().isEmpty(),
                    "From the egg " + its + ", in the wild " + wild.standOf(first) + ", " + wild.standOf(second) + ", listed " + wild.listed());
            helper.assertTrue(MobPowerUtil.randomStandPool(third, MobStandSource.ARROW).stream().noneMatch(stand -> stand.getId().equals(its)),
                    "An arrow gives a second creature the Stand of the one from the egg");
            fromAnEgg.discard();
            AppearedStands.add(wild.server, its);
            helper.assertTrue(MobPowerUtil.randomStandPool(third, MobStandSource.ARROW).stream().noneMatch(stand -> stand.getId().equals(its)),
                    "An arrow gives a creature a Stand that has appeared");
            wild.arrowsSkip(false);
            helper.assertTrue(MobPowerUtil.randomStandPool(third, MobStandSource.ARROW).stream().anyMatch(stand -> stand.getId().equals(its)),
                    "With the core's setting off the list still holds a Stand back from an arrow");
            AppearedStands.takeOff(wild.server, its);
            helper.assertTrue(its.equals(wild.standOf(wild.born())), "The one from the egg is gone, and its Stand does not come again");

            wild.rule(false);
            helper.assertTrue(!MobPowerUtil.hasStand(wild.born()), "With the rule off two creatures have the same Stand");
            wild.counting(false);
            helper.assertTrue(MobPowerUtil.hasStand(wild.born()), "With creatures not counted a Stand still comes only once");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aCreatureThatHasBeenMetKeepsItsStandFromAll(GameTestHelper helper) {
        for (boolean rule : new boolean[] {true, false}) {
            try (Wild wild = new Wild(helper, 1)) {
                wild.rule(rule);
                Mob met = wild.born();
                wild.playerAt(met, 15);
                wild.untilTheNextLook(met);
                Mob fromAnEgg = wild.born(MobSpawnType.SPAWN_EGG);
                ItemStack disc = StandDiscItem.withStand(new StandInstance(wild.diamond));
                helper.assertTrue(MobPowerUtil.hasStand(met) && wild.listed().isEmpty() != rule, "Setup: nobody has met it");
                helper.assertTrue(!MobPowerUtil.hasStand(fromAnEgg) && !StandDiscItem.giveStandFromDisc(fromAnEgg, disc)
                        && !MobPowerUtil.hasStand(wild.born()), "A second one has the Stand of a creature that has been met");
                met.discard();
                helper.assertTrue(StandDiscItem.giveStandFromDisc(fromAnEgg, disc), "It is gone, and its Stand is still kept");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aCreatureNobodyHasMetGivesItsStandBack(GameTestHelper helper) {
        try (Wild wild = new Wild(helper, 1)) {
            Mob vanished = wild.born();
            wild.untilTheNextLook(vanished);
            helper.assertTrue(MobPowerUtil.hasStand(vanished) && wild.listed().isEmpty() && !MobPowerUtil.hasStand(wild.born()),
                    "Its Stand is written down unseen, or a second creature has it: " + wild.listed());
            // as Mob.checkDespawn takes it out
            vanished.discard();

            Mob burnt = wild.born();
            helper.assertTrue(MobPowerUtil.hasStand(burnt), "The vanished one's Stand is gone for good");
            burnt.hurt(wild.level.damageSources().onFire(), Float.MAX_VALUE);
            helper.assertTrue(burnt.isDeadOrDying() && wild.listed().isEmpty(), "One that burnt unseen counts as met");

            Mob slain = wild.born();
            helper.assertTrue(MobPowerUtil.hasStand(slain), "The burnt one's Stand is gone for good");
            slain.hurt(wild.level.damageSources().mobAttack(wild.track(EntityType.IRON_GOLEM.create(wild.level))), Float.MAX_VALUE);
            helper.assertTrue(slain.isDeadOrDying() && wild.listed().isEmpty() && MobPowerUtil.hasStand(wild.born()),
                    "One that a golem slew unseen counts as met: " + wild.listed());
        }
        helper.succeed();
    }

    // The far chunk goes and comes the way the game does it: the creature leaves the world before it is said to be removed.
    @GameTest(template = "empty", timeoutTicks = 5 * TICKS_FOR_A_CHUNK, batch = "mwp_natural_stands_unloaded")
    public static void aCreatureNobodyHasMetGivesItsStandUpWithItsChunk(GameTestHelper helper) {
        Wild wild = new Wild(helper, 1);
        BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(1000, 2, 0);
        ChunkPos chunk = new ChunkPos(far);
        Runnable end = () -> {
            wild.level.setChunkForced(chunk.x, chunk.z, false);
            wild.close();
        };
        BooleanSupplier gone = () -> !wild.level.areEntitiesLoaded(chunk.toLong())
                && wild.level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null;
        wild.level.setChunkForced(chunk.x, chunk.z, true);
        when(helper, end, "the far chunk ticks", () -> wild.level.isPositionEntityTicking(far)
                && wild.level.areEntitiesLoaded(chunk.toLong()), () -> {
            Mob there = wild.born(far, MobSpawnType.NATURAL);
            UUID id = there.getUUID();
            BooleanSupplier back = () -> wild.level.getEntity(id) != null;
            helper.assertTrue(MobPowerUtil.hasStand(there) && !MobPowerUtil.hasStand(wild.born()), "Setup: nobody holds the Stand");
            wild.level.setChunkForced(chunk.x, chunk.z, false);
            when(helper, end, "the far chunk is unloaded", gone, () -> {
                wild.level.setChunkForced(chunk.x, chunk.z, true);
                when(helper, end, "the creature is back", back, () -> {
                    helper.assertTrue(MobPowerUtil.hasStand(wild.track((Mob) wild.level.getEntity(id)))
                            && !MobPowerUtil.hasStand(wild.born()), "Its Stand was still free, and it has lost it or shares it");
                    wild.level.setChunkForced(chunk.x, chunk.z, false);
                    when(helper, end, "the far chunk is unloaded again", gone, () -> {
                        Mob another = wild.born();
                        helper.assertTrue(MobPowerUtil.hasStand(another), "In a chunk that is not loaded it keeps its Stand from others");
                        wild.level.setChunkForced(chunk.x, chunk.z, true);
                        when(helper, end, "the creature is back again", back, () -> {
                            helper.assertTrue(!MobPowerUtil.hasStand(wild.track((Mob) wild.level.getEntity(id)))
                                    && MobPowerUtil.hasStand(another) && wild.listed().isEmpty(), "Two creatures with the same Stand");
                            end.run();
                            helper.succeed();
                        });
                    });
                });
            });
        });
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aCreatureThatHasReallyAppearedIsWrittenDown(GameTestHelper helper) {
        written(helper, "a player came near", (wild, mob) -> {
            wild.playerAt(mob, 30);
            wild.untilTheNextLook(mob);
            helper.assertTrue(wild.listed().isEmpty(), "A player thirty blocks away has met it");
            wild.playerAt(mob, 15);
            wild.untilTheNextLook(mob);
        });
        written(helper, "a player struck it from afar", (wild, mob) ->
                mob.hurt(wild.level.damageSources().playerAttack(wild.playerAt(mob, 60)), 0.5F));
        written(helper, "a player's wolf killed it", (wild, mob) -> {
            Wolf wolf = wild.track(EntityType.WOLF.create(wild.level));
            wolf.setOwnerUUID(wild.playerAt(mob, 60).getUUID());
            mob.hurt(wild.level.damageSources().mobAttack(wolf), Float.MAX_VALUE);
        });
        written(helper, "it turned into another kind", (wild, mob) -> {
            mob.thunderHit(wild.level, EntityType.LIGHTNING_BOLT.create(wild.level));
            helper.assertTrue(mob.isRemoved(), "Setup: the pig is still a pig");
            wild.level.getEntitiesOfClass(ZombifiedPiglin.class, mob.getBoundingBox().inflate(1.0D)).forEach(wild::track);
        });
        written(helper, "it has a name", (wild, mob) -> {
            mob.setCustomName(Component.literal("Piggy"));
            wild.untilTheNextLook(mob);
        });
        written(helper, "it stays for good", (wild, mob) -> {
            mob.setPersistenceRequired();
            wild.untilTheNextLook(mob);
        });
        helper.succeed();
    }

    private static void written(GameTestHelper helper, String how, BiConsumer<Wild, Mob> meeting) {
        try (Wild wild = new Wild(helper, 1)) {
            Mob mob = wild.born();
            ResourceLocation stand = wild.standOf(mob);
            helper.assertTrue(stand != null && wild.listed().isEmpty(), "Setup: no unmet creature with a Stand");
            meeting.accept(wild, mob);
            helper.assertTrue(wild.listed().equals(Set.of(stand)), "Not written down although " + how + ": " + wild.listed());
            mob.discard();
            helper.assertTrue(!MobPowerUtil.hasStand(wild.born()), "Its Stand came a second time although " + how);
        }
    }

    // A creature without our mark is one of a world from before the rule, or of a time when the rule was off.
    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aCreatureOfAnOldWorldCountsFromTheDayItLoads(GameTestHelper helper) {
        try (Wild wild = new Wild(helper, 1)) {
            wild.rule(false);
            wild.counting(false);
            CompoundTag saved = wild.asOfOld(wild.born());
            CompoundTag savedFromAnEgg = wild.asOfOld(wild.born(MobSpawnType.SPAWN_EGG));
            wild.rule(true);
            wild.counting(true);

            Mob fromAnEgg = wild.loaded(savedFromAnEgg);
            helper.assertTrue(MobPowerUtil.hasStand(fromAnEgg) && !MobPowerUtil.hasStand(wild.born()),
                    "The old one from an egg has lost its Stand, or a second one has it");
            fromAnEgg.discard();
            Mob back = wild.loaded(saved);
            helper.assertTrue(MobPowerUtil.hasStand(back) && !MobPowerUtil.hasStand(wild.born()) && wild.listed().isEmpty(),
                    "The old one has lost its Stand, or a second one has it");
            helper.assertTrue(MobPowerUtil.hasStand(wild.loaded(savedFromAnEgg)) && !MobPowerUtil.hasStand(back),
                    "Nobody has met the old one, and it does not give way");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void theKillsOfAnOldWorldCountOnce(GameTestHelper helper) {
        try (Wild wild = new Wild(helper, 1)) {
            Mob slain = wild.born(MobSpawnType.SPAWN_EGG);
            slain.hurt(wild.level.damageSources().playerAttack(wild.playerOutOfTheWorld()), Float.MAX_VALUE);
            var registries = wild.level.registryAccess();
            CompoundTag ours = MobStandHistory.get(wild.server).save(new CompoundTag(), registries);
            wild.worldLoads(ours);
            helper.assertTrue(slain.isDeadOrDying() && wild.listed().isEmpty(),
                    "A kill of today's went on the list as if of an old world: " + wild.listed());

            CompoundTag old = ours.copy();
            old.remove(MobStandHistory.COUNTED_KEY);
            wild.worldLoads(old);
            helper.assertTrue(wild.listed().equals(Set.of(wild.diamond.getId())) && !MobPowerUtil.hasStand(wild.born()),
                    "The Stand of a creature killed in an old world still comes by nature: " + wild.listed());
            AppearedStands.takeOff(wild.server, wild.diamond.getId());
            wild.worldLoads(MobStandHistory.get(wild.server).save(new CompoundTag(), registries));
            helper.assertTrue(wild.listed().isEmpty() && MobPowerUtil.hasStand(wild.born()),
                    "Taken off the list, it is on it again as the world loads the next time: " + wild.listed());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void theListIsThePlayersToChange(GameTestHelper helper) throws CommandSyntaxException {
        try (Wild wild = new Wild(helper, 1)) {
            ConfigEntry empty = wild.page();
            helper.assertTrue(StandWorldRecords.edit(wild.server, empty.key(),
                            wild.toggled(empty, wild.diamond.getId().toString())).status() == Status.OK
                            && wild.listed().equals(Set.of(wild.diamond.getId())) && !MobPowerUtil.hasStand(wild.born()),
                    "A Stand ticked on the settings page is still given: " + wild.listed());
            helper.assertTrue(wild.command("remove crazy_diamond", 2) == 1 && wild.command("remove crazy_diamond", 2) == 0
                    && wild.listed().isEmpty() && wild.command("list", 2) == 0, "The command does not take the Stand off once");
            helper.assertTrue(wild.command("add crazy_diamond", 2) == 1 && wild.command("add crazy_diamond", 2) == 0
                    && wild.command("list", 2) == 1, "The command does not add the Stand once");
            boolean refused = false;
            try {
                wild.command("remove crazy_diamond", 0);
            }
            catch (CommandSyntaxException noOperator) {
                refused = true;
            }
            helper.assertTrue(refused && wild.listed().size() == 1, "Somebody who is no operator changes the list");
            ConfigEntry now = wild.page();
            StandWorldRecords.edit(wild.server, now.key(), wild.toggled(now, now.value().getAsJsonArray().get(0).getAsString()));
            helper.assertTrue(wild.listed().isEmpty() && MobPowerUtil.hasStand(wild.born()),
                    "Taken off the list, the Stand does not come again: " + wild.listed());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void aStandThatIsNeverToComeAgainStaysAwayWithTheRuleOff(GameTestHelper helper) {
        try (Wild wild = new Wild(helper, 1)) {
            wild.rule(false);
            AppearedStands.add(wild.server, wild.diamond.getId());
            Mob listed = wild.born();
            helper.assertTrue(MobPowerUtil.hasStand(listed), "With the rule off the list still holds a Stand back");
            listed.discard();
            AppearedStands.neverAgain(wild.server, wild.diamond.getId());
            helper.assertTrue(!MobPowerUtil.hasStand(wild.born()), "Erased for good, it came by nature with the rule off");
            AppearedStands.takeOff(wild.server, wild.diamond.getId());
            helper.assertTrue(MobPowerUtil.hasStand(wild.born()), "Taken off by hand, it does not come again");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
    public static void theChancesShowNoughtForAStandThatHasAppeared(GameTestHelper helper) {
        try (Wild wild = new Wild(helper, 2)) {
            ResourceLocation given = wild.standOf(wild.born());
            Pool pool = MobStandPoolPreview.now();
            Row out = pool.rows().stream().filter(row -> row.id().equals(given)).findFirst().orElseThrow();
            Row left = pool.rows().stream().filter(row -> row.reason() == null).findFirst().orElseThrow();
            helper.assertTrue(out.reason() == Reason.APPEARED && out.weight() == 0.0D && pool.chance(left) == 1.0D,
                    "The table still gives the Stand of a creature that is out there: " + out);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            Reply.STREAM_CODEC.encode(buf, new Reply(7, pool));
            helper.assertTrue(Reply.STREAM_CODEC.decode(buf).pool().equals(pool), "A client far away sees another table");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "mwp_natural_stands_world")
    public static void theWorldGoesBackAndTheListWithIt(GameTestHelper helper) {
        goneBack(helper, WholeWorldRequest.of(MobsWithPowersAddon.id("gametest_world"), null), false);
    }

    @GameTest(template = "empty", timeoutTicks = 60, batch = "mwp_natural_stands_square")
    public static void aPlaceGoesBackAndTheListStays(GameTestHelper helper) {
        goneBack(helper, WholeWorldRequest.of(MobsWithPowersAddon.id("gametest_square"), null, new WholeWorldRequest.Square(
                helper.getLevel().dimension(), new ChunkPos(helper.absolutePos(BlockPos.ZERO)), 1)), true);
    }

    /** One creature is there at the mark and a player kills it after it, one comes after the mark and is met; then all goes back. */
    private static void goneBack(GameTestHelper helper, WholeWorldRequest request, boolean theListStays) {
        Wild wild = new Wild(helper, 2);
        List<WholeWorldSession> marks = new ArrayList<>();
        Runnable end = () -> {
            marks.forEach(WholeWorldSession::close);
            wild.close();
        };
        Mob there = wild.born();
        ResourceLocation its = wild.standOf(there);
        guarded(end, () -> {
            var mark = WorldHistory.openWholeWorld(wild.server, request);
            helper.assertTrue(mark.opened(), "Setup: the mark was refused: " + mark.refusal());
            marks.add(mark.session());
        });
        UUID[] later = new UUID[1];
        helper.runAfterDelay(3, () -> guarded(end, () -> {
            Mob after = wild.born();
            later[0] = after.getUUID();
            after.setPersistenceRequired();
            wild.untilTheNextLook(after);
            // out of the world, so that nobody is near when it is back
            there.hurt(wild.level.damageSources().playerAttack(wild.playerOutOfTheWorld()), Float.MAX_VALUE);
            helper.assertTrue(its != null && wild.listed().size() == 2, "Setup: not both have appeared: " + wild.listed());
        }));
        helper.runAfterDelay(6, () -> guarded(end, () -> helper.assertTrue(WorldHistory.runAtSafePoint(wild.server,
                () -> marks.getFirst().prepareRewind(RewindRequest.EVERYTHING).run()), "The rewind was not taken")));
        helper.runAfterDelay(9, () -> guarded(end, () -> {
            helper.assertTrue(wild.level.getEntity(there.getUUID()) instanceof Mob && wild.level.getEntity(later[0]) == null,
                    "Setup: the world has not gone back");
            Mob back = wild.track((Mob) wild.level.getEntity(there.getUUID()));
            wild.untilTheNextLook(back);
            helper.assertTrue(its.equals(wild.standOf(back)), "Back from before its death it has lost its own Stand");
            Mob next = wild.born();
            ResourceLocation nexts = wild.standOf(next);
            helper.assertTrue(theListStays ? wild.listed().size() == 2 && nexts == null
                            : wild.listed().isEmpty() && nexts != null && !nexts.equals(its),
                    "On the list " + wild.listed() + ", back with " + its + ", and the next one has " + nexts);
            end.run();
            helper.succeed();
        }));
    }

    private static void when(GameTestHelper helper, Runnable end, String what, BooleanSupplier happened, Runnable then) {
        when(helper, end, what, happened, then, TICKS_FOR_A_CHUNK);
    }

    private static void when(GameTestHelper helper, Runnable end, String what, BooleanSupplier happened, Runnable then, int ticks) {
        helper.runAfterDelay(1, () -> {
            if (happened.getAsBoolean()) {
                guarded(end, then);
            }
            else if (ticks > 0) {
                // this server's ticks take no time of their own, and a chunk is made and read beside them
                LockSupport.parkNanos(NANOS_FOR_THE_CHUNK_WORKERS);
                when(helper, end, what, happened, then, ticks - 1);
            }
            else {
                guarded(end, () -> helper.fail("It did not come to this: " + what));
            }
        });
    }

    private static void guarded(Runnable end, Runnable step) {
        try {
            step.run();
        }
        catch (RuntimeException | Error failure) {
            end.run();
            throw failure;
        }
    }

    /** Nature's draw as it is but certain, from the first one or two of two Stands; empty lists, put back afterwards. */
    private static final class Wild implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final MinecraftServer server;
        final StandType diamond = ModStands.CRAZY_DIAMOND.get();
        final StandType gold = ModStands.GOLD_EXPERIENCE.get();
        private final MobStandHistory killedBefore;
        private final AppearedStandsData listBefore;
        private final Map<ResourceLocation, AppearedStandsData.Place> placesBefore;
        private final GameTestStandUsers.AutoCloseableScope counted;
        private final List<Entity> entities = new ArrayList<>();
        private final List<Runnable> settings = new ArrayList<>();
        private FakePlayer player;

        Wild(GameTestHelper helper, int stands) {
            this.helper = helper;
            level = helper.getLevel();
            server = level.getServer();
            killedBefore = MobStandHistory.get(server);
            listBefore = AppearedStandsData.get(server);
            placesBefore = new HashMap<>(AppearedStandsData.places(server));
            server.overworld().getDataStorage().set(MobStandHistory.FILE, new MobStandHistory());
            server.overworld().getDataStorage().set(AppearedStandsData.FILE_NAME, new AppearedStandsData());
            AppearedStandsData.places(server).clear();
            counted = GameTestStandUsers.counted(server);
            List<String> pool =List.of(diamond.getId().toString(), gold.getId().toString()).subList(0, stands);
            set(MobPowerConfig.ALLOWED_STANDS_FOR_MOBS, pool);
            set(MobPowerConfig.STAND_TIER_OVERRIDES, pool.stream().map(id -> id + "=rare").toList());
            set(MobPowerConfig.RARE_STAND_WEIGHT, 2.0D);
            set(MobPowerConfig.PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB, 100.0D);
            set(MobPowerConfig.REQUIRE_STAND_ADVANCEMENT_TO_SPAWN_MOBS_WITH_POWERS, false);
            set(MobPowerConfig.NATURAL_STANDS_APPEAR_ONCE, true);
            // a disc of a dead one would hold its Stand back by a rule of its own
            set(core("Keep Powers After Death", "dropStandDisc"), false);
        }

        private static ModConfigSpec.ConfigValue<Boolean> core(String... path) {
            return JojoModConfig.COMMON_SPEC.getValues().get(List.of(path));
        }

        private <T> void set(ModConfigSpec.ConfigValue<T> setting, T value) {
            T before = setting.get();
            settings.add(() -> setting.set(before));
            setting.set(value);
        }

        void rule(boolean on) {
            MobPowerConfig.NATURAL_STANDS_APPEAR_ONCE.set(on);
        }

        /** Whether an arrow leaves out what has appeared, the core's own rule. */
        void arrowsSkip(boolean on) {
            set(core("Stand settings", "Stand uniqueness", "arrowsSkipAppearedStands"), on);
        }

        /** Whether a creature's Stand is kept from others, the core's own rule. */
        void counting(boolean on) {
            CreatureStands.setCountForTests(on);
        }

        /** Its data as a world from before the rule has them; the creature itself is gone. */
        CompoundTag asOfOld(Mob mob) {
            CompoundTag saved = new CompoundTag();
            helper.assertTrue(MobPowerUtil.hasStand(mob) && mob.saveAsPassenger(saved), "Setup: no old creature with a Stand");
            saved.getCompound("NeoForgeData").remove(NaturalStands.UNMET_TAG);
            mob.discard();
            return saved;
        }

        <T extends Entity> T track(T entity) {
            entities.add(entity);
            return entity;
        }

        Mob born() {
            return born(MobSpawnType.NATURAL);
        }

        Mob born(MobSpawnType how) {
            return born(helper.absolutePos(new BlockPos(1, 2, 1)), how);
        }

        Mob born(BlockPos at, MobSpawnType how) {
            Mob mob = EntityType.PIG.spawn(level, at, how);
            helper.assertTrue(mob != null && mob.isAddedToLevel(), "Setup: no pig came by " + how);
            mob.setNoAi(true);
            return track(mob);
        }

        Mob loaded(CompoundTag saved) {
            Mob mob = (Mob) EntityType.create(saved, level).orElseThrow();
            helper.assertTrue(level.addWithUUID(mob), "Setup: the saved creature is not let in again");
            return track(mob);
        }

        void untilTheNextLook(Mob mob) {
            for (int i = 0; i < TICKS_BETWEEN_LOOKS; i++) {
                level.tickNonPassenger(mob);
            }
        }

        FakePlayer playerAt(Mob mob, double blocksAway) {
            boolean comes = player == null;
            FakePlayer there = playerOutOfTheWorld();
            there.setPos(mob.getX() + blocksAway, mob.getY(), mob.getZ());
            if (comes) {
                level.addNewPlayer(there);
            }
            return there;
        }

        FakePlayer playerOutOfTheWorld() {
            if (player == null) {
                player = track(new FakePlayer(level, new GameProfile(UUID.randomUUID(), "StandWatcher")));
            }
            return player;
        }

        void worldLoads(CompoundTag kills) {
            server.overworld().getDataStorage().set(MobStandHistory.FILE, MobStandHistory.load(kills, level.registryAccess()));
            MobStandHistory.onLevelLoad(new LevelEvent.Load(server.overworld()));
        }

        ResourceLocation standOf(Mob mob) {
            return NaturalStands.standOf(mob);
        }

        Set<ResourceLocation> listed() {
            return AppearedStands.listed(server);
        }

        ConfigEntry page() {
            return StandWorldRecords.entries(server).stream().filter(entry -> entry.key().equals(StandWorldRecords.APPEARED))
                    .findFirst().orElseThrow();
        }

        /** What the settings page sends when this item of the page is ticked or unticked. */
        JsonArray toggled(ConfigEntry page, String item) {
            ConfigChecklist list = new ConfigChecklist(page);
            list.toggle(item);
            return StandWorldRecords.edits(page, list.value());
        }

        int command(String what, int permission) throws CommandSyntaxException {
            return server.getCommands().getDispatcher().execute("rotp_mwp natural_stands " + what,
                    server.createCommandSourceStack().withSuppressedOutput().withPermission(permission));
        }

        @Override
        public void close() {
            settings.forEach(Runnable::run);
            entities.forEach(Entity::discard);
            counted.close();
            server.overworld().getDataStorage().set(MobStandHistory.FILE, killedBefore);
            server.overworld().getDataStorage().set(AppearedStandsData.FILE_NAME, listBefore);
            AppearedStandsData.places(server).clear();
            AppearedStandsData.places(server).putAll(placesBefore);
        }
    }
}
