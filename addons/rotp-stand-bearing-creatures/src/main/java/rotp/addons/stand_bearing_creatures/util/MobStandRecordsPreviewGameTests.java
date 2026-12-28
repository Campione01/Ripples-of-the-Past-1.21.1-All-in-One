package rotp.addons.stand_bearing_creatures.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPoolPreviewPayloads.Reply;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.config.MobStandChanceTable;
import rotp.addons.stand_bearing_creatures.config.MobStandChanceTable.Note;
import rotp.addons.stand_bearing_creatures.event.MobPowerEvents;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Pool;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Reason;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Row;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Entry;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Tier;

/**
 * The chance table's preview and this world's records (R775, after STAND-RECORDS): a Stand a disc holds is left out while
 * the core's excludeDiscStands is on, a Stand a player defeated weighs killedStandWeightMultiplier times as much (left out
 * at 0), and the reply carries that factor. Crazy Diamond and Gold Experience are the only Stands creatures may get here,
 * both rare at a weight of 2.
 */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandRecordsPreviewGameTests {
    private MobStandRecordsPreviewGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aStandWithNoRecordIsPreviewedAsUsual(GameTestHelper helper) {
        try (Records f = new Records(helper)) {
            Pool pool = MobStandPoolPreview.now();
            Row diamond = f.row(pool, f.diamond);
            Row gold = f.row(pool, f.gold);
            helper.assertTrue(diamond.reason() == null && gold.reason() == null && diamond.factor() == 1.0D
                            && gold.factor() == 1.0D && diamond.weight() == 2.0D && gold.weight() == 2.0D
                            && pool.chance(diamond) == 0.5D && MobStandChanceTable.note(diamond) == null
                            && MobStandChanceTable.note(gold) == null,
                    "with no disc and no defeat the preview does not weigh the Stands as usual: " + diamond + ", " + gold);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aStandOnADiscIsLeftOutAndSaysWhy(GameTestHelper helper) {
        try (Records f = new Records(helper)) {
            f.putOnDisc(f.diamond);
            Pool pool = MobStandPoolPreview.now();
            Row diamond = f.row(pool, f.diamond);
            Row gold = f.row(pool, f.gold);
            helper.assertTrue(diamond.reason() == Reason.ON_DISC && diamond.weight() == 0.0D
                            && MobPowerUtil.randomStandWeight(f.diamond) == 0.0D
                            && MobStandChanceTable.note(diamond) == Note.ON_DISC && gold.reason() == null
                            && pool.chance(gold) == 1.0D,
                    "a Stand a disc holds is not left out for it: " + diamond);
            f.exclude.set(false);
            Row kept = f.row(MobStandPoolPreview.now(), f.diamond);
            helper.assertTrue(kept.reason() == null && kept.weight() == 2.0D && kept.factor() == 1.0D
                            && MobStandChanceTable.note(kept) == null,
                    "with Stands on discs not skipped, one on a disc is still left out: " + kept);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aDefeatedStandWeighsLessAndSaysWhy(GameTestHelper helper) {
        try (Records f = new Records(helper)) {
            f.defeat(f.diamond);
            Pool pool = MobStandPoolPreview.now();
            Row diamond = f.row(pool, f.diamond);
            Row gold = f.row(pool, f.gold);
            helper.assertTrue(diamond.reason() == null && diamond.factor() == 0.25D && diamond.weight() == 0.5D
                            && diamond.weight() == MobPowerUtil.randomStandWeight(f.diamond) && pool.chance(diamond) == 0.2D
                            && MobStandChanceTable.note(diamond) == Note.DEFEATED && gold.factor() == 1.0D
                            && MobStandChanceTable.note(gold) == null,
                    "a defeated Stand does not weigh a quarter, or does not say why: " + diamond);

            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            Reply reply = new Reply(7, pool);
            Reply.STREAM_CODEC.encode(buf, reply);
            helper.assertTrue(Reply.STREAM_CODEC.decode(buf).equals(reply) && !buf.isReadable(),
                    "the reply does not carry the records' factor across the wire");
            Row forged = new Row(f.diamond.getId(), Entry.of(Tier.RARE), Entry.of(Tier.RARE), 2.0D, null, 2.0D);
            Reply.STREAM_CODEC.encode(buf, new Reply(8, new Pool(List.of(forged), 2.0D)));
            boolean refused = false;
            try {
                Reply.STREAM_CODEC.decode(buf);
            }
            catch (DecoderException outOfBounds) {
                refused = true;
            }
            helper.assertTrue(refused, "a reply with a records factor above 1 is read");

            MobPowerConfig.KILLED_STAND_WEIGHT_MULTIPLIER.set(0.0D);
            Row out = f.row(MobStandPoolPreview.now(), f.diamond);
            helper.assertTrue(out.reason() == Reason.DEFEATED && out.weight() == 0.0D && out.factor() == 0.0D
                            && MobStandChanceTable.note(out) == Note.DEFEATED,
                    "a defeated Stand at a factor of 0 is not left out for it: " + out);
        }
        helper.succeed();
    }

    // R775: a creature's spawn leaves out a Stand a player holds (the core's uniqueness rule 1), and so does the preview
    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aStandAPlayerHoldsIsLeftOutAndSaysWhy(GameTestHelper helper) {
        try (Records f = new Records(helper)) {
            PlayerStandRegistry registry = PlayerStandRegistry.get(f.server);
            CompoundTag before = registry.save(new CompoundTag(), f.level.registryAccess());
            ModConfigSpec.BooleanValue avoid = Records.core("Stand settings", "Stand uniqueness", "mobsAvoidPlayerStands");
            ModConfigSpec.BooleanValue offline = Records.core("Stand settings", "Stand uniqueness", "offlinePlayersHold");
            boolean avoided = avoid.get();
            boolean offlineHeld = offline.get();
            try {
                avoid.set(true);
                offline.set(true);
                registry.seedFrom(Map.of(UUID.randomUUID(), f.diamond.getId()), uuid -> true, System.currentTimeMillis());
                helper.assertTrue(!MobPowerUtil.randomStandPool(f.server, MobStandSource.SPAWN).contains(f.diamond),
                        "premise: a creature's spawn still offers a Stand a player holds");
                Pool pool = MobStandPoolPreview.now();
                Row diamond = f.row(pool, f.diamond);
                helper.assertTrue(diamond.reason() == Reason.PLAYER_HELD && diamond.weight() == 0.0D
                                && pool.chance(f.row(pool, f.gold)) == 1.0D,
                        "the preview offers a Stand a player holds, which no creature can spawn with: " + diamond);
            }
            finally {
                avoid.set(avoided);
                offline.set(offlineHeld);
                registry.readFrom(before);
            }
        }
        helper.succeed();
    }

    /** Only Crazy Diamond and Gold Experience, both rare at 2; no defeat or disc of this world, restored afterwards. */
    private static final class Records implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final MinecraftServer server;
        final MobStandHistory previous;
        final List<Entity> entities = new ArrayList<>();
        final List<ItemEntity> drops = new ArrayList<>();
        final FakePlayer player;
        final Mob mob;
        final StandType diamond = ModStands.CRAZY_DIAMOND.get();
        final StandType gold = ModStands.GOLD_EXPERIENCE.get();
        final ModConfigSpec.BooleanValue keep = core("Keep Powers After Death", "keepStandOnDeath");
        final ModConfigSpec.BooleanValue drop = core("Keep Powers After Death", "dropStandDisc");
        final ModConfigSpec.BooleanValue exclude = core("Stand settings", "Stand uniqueness", "excludeDiscStands");
        final boolean kept = keep.get();
        final boolean dropped = drop.get();
        final boolean excluded = exclude.get();
        final boolean mobDrop = MobPowerConfig.DROP_STAND_DISC_FROM_MOBS.get();
        final double factor = MobPowerConfig.KILLED_STAND_WEIGHT_MULTIPLIER.get();
        final double rare = MobPowerConfig.RARE_STAND_WEIGHT.get();
        final List<? extends String> allowed = MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.get();
        final List<? extends String> tiers = MobPowerConfig.STAND_TIER_OVERRIDES.get();

        Records(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            server = level.getServer();
            previous = MobStandHistory.get(server);
            player = track(new FakePlayer(level, new GameProfile(UUID.randomUUID(), "ChanceTableHunter")));
            mob = track(EntityType.ZOMBIE.create(level));
            server.overworld().getDataStorage().set(MobStandHistory.FILE, new MobStandHistory());
            drop.set(false);
            exclude.set(false);
            MobPowerConfig.KILLED_STAND_WEIGHT_MULTIPLIER.set(0.25D);
            MobPowerConfig.RARE_STAND_WEIGHT.set(2.0D);
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(List.of(diamond.getId().toString(), gold.getId().toString()));
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of(diamond.getId() + "=rare", gold.getId() + "=rare"));
        }

        private static ModConfigSpec.BooleanValue core(String... path) {
            return JojoModConfig.COMMON_SPEC.getValues().get(List.of(path));
        }

        <T extends Entity> T track(T entity) {
            entities.add(entity);
            return entity;
        }

        Row row(Pool pool, StandType stand) {
            return pool.rows().stream().filter(row -> row.id().equals(stand.getId())).findFirst().orElseThrow();
        }

        private Mob holder(StandType stand) {
            Mob victim = track(EntityType.ZOMBIE.create(level));
            helper.assertTrue(MobPowerUtil.grantStand(victim, stand, false), "Could not grant " + stand.getId());
            return victim;
        }

        /** A player kills a creature holding the Stand: the world remembers the Stand. */
        void defeat(StandType stand) {
            MobStandHistory.onLivingDeath(new LivingDeathEvent(holder(stand), level.damageSources().playerAttack(player)));
        }

        /** A creature holding the Stand drops its disc, and Stands on discs are skipped. */
        void putOnDisc(StandType stand) {
            keep.set(false);
            MobPowerConfig.DROP_STAND_DISC_FROM_MOBS.set(true);
            exclude.set(true);
            MobPowerEvents.onLivingDrops(new LivingDropsEvent(holder(stand), level.damageSources().generic(), drops, false));
            // the disc counts once it is in the world
            drops.forEach(disc -> {
                disc.setPos(helper.absoluteVec(new Vec3(0.5D, 1.0D, 0.5D)));
                level.addFreshEntity(disc);
            });
            helper.assertTrue(drops.size() == 1 && StandUniquenessApi.isOnExcludedDisc(server, stand.getId()),
                    "Expected one disc that holds " + stand.getId());
        }

        @Override
        public void close() {
            for (ItemEntity disc : drops) {
                StandDiscItem.takePutOut(mob, disc.getItem());
                disc.discard();
            }
            server.overworld().getDataStorage().set(MobStandHistory.FILE, previous);
            keep.set(kept);
            drop.set(dropped);
            exclude.set(excluded);
            MobPowerConfig.DROP_STAND_DISC_FROM_MOBS.set(mobDrop);
            MobPowerConfig.KILLED_STAND_WEIGHT_MULTIPLIER.set(factor);
            MobPowerConfig.RARE_STAND_WEIGHT.set(rare);
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(allowed);
            MobPowerConfig.STAND_TIER_OVERRIDES.set(tiers);
            entities.forEach(Entity::discard);
        }
    }
}
