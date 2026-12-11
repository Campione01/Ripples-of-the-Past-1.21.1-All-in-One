package rotp.addons.stand_bearing_creatures.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.FixedStandMobPolicy;
import rotp.core.api.stand.StandUniquenessApi.MobRuleScope;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Entry;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Tier;

/**
 * The Stand a creature rolls. King Crimson, which the owner opened for creatures on 2026-11-12 ("開放，但機率偏低"), is
 * VERY RARE in the mob tier table, and its chance goes down as the pool grows (owner, 2026-11-25:
 * "然後之前的紅王概率隨我們擴充替身池調低"): it no longer has a weight of its own, nor a place in the pool whatever
 * useAddonStands says. King Crimson is in the test server for this test (build.gradle, localRuntime).
 */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandRollGameTests {
    private static final String KING_CRIMSON = "rotp_kingcrimson:kingcrimson";
    // 0.5 of 14.5: King Crimson's share of a creature's roll before the tier table
    private static final double KING_CRIMSON_SHARE_BEFORE = 0.5D / 14.5D;

    private MobStandRollGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aCreaturesRollDrawsKingCrimsonAsVeryRareAndLessOftenThanBefore(GameTestHelper helper) {
        List<String> broken = new ArrayList<>();
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            StandType kingCrimson = MobPowerUtil.findStand(KING_CRIMSON);
            helper.assertTrue(kingCrimson != null, "Setup: King Crimson is not in the test server (build.gradle, localRuntime).");
            List<StandType> pool = MobPowerUtil.randomStandPool();
            if (!pool.contains(kingCrimson)) {
                broken.add("King Crimson is not among the Stands a creature's roll draws from: " + ids(pool));
            }
            double rare = MobPowerUtil.randomStandWeight(ModStands.CRAZY_DIAMOND.get());
            double weight = MobPowerUtil.randomStandWeight(kingCrimson);
            if (MobStandTiers.tierOf(kingCrimson) != Tier.VERY_RARE || weight != 0.5D || rare != 2.0D) {
                broken.add("King Crimson is " + MobStandTiers.tierOf(kingCrimson) + " weighing " + weight
                        + " beside Crazy Diamond's " + rare + ": not VERY RARE at 0.5 beside RARE at 2.0");
            }
            // its share in the pool the shipped table makes, with the default blockedStandsForMobs
            List<? extends String> blockedByDefault = MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.getDefault();
            double tableTotal = 0.0D;
            for (Map.Entry<ResourceLocation, Entry> entry : MobStandTiers.table().entrySet()) {
                if (!blockedByDefault.contains(entry.getKey().toString())) {
                    tableTotal += MobStandTiers.tierWeight(entry.getValue().tier());
                }
            }
            double share = weight / tableTotal;
            if (!(share < KING_CRIMSON_SHARE_BEFORE) || !(weight / (tableTotal + 10.0D) < share)) {
                broken.add("King Crimson takes " + share + " of a roll in the table's pool (" + tableTotal
                        + "), not less than the " + KING_CRIMSON_SHARE_BEFORE + " before, or does not fall as it grows");
            }
            double total = 0.0D;
            double from = -1.0D;
            for (StandType stand : pool) {
                if (stand == kingCrimson) {
                    from = total;
                }
                total += MobPowerUtil.randomStandWeight(stand);
            }
            if (from >= 0.0D) {
                double to = from + weight;
                boolean drawn = MobPowerUtil.drawn(pool, from + 1.0E-9D) == kingCrimson
                        && MobPowerUtil.drawn(pool, (from + to) / 2.0D) == kingCrimson
                        && MobPowerUtil.drawn(pool, to - 1.0E-9D) == kingCrimson;
                boolean beside = from > 0.0D && MobPowerUtil.drawn(pool, from - 1.0E-6D) == kingCrimson
                        || to < total && MobPowerUtil.drawn(pool, to + 1.0E-6D) == kingCrimson;
                if (!drawn || beside) {
                    broken.add("King Crimson has " + weight + " of the " + total + " in the draw, from " + from
                            + ": a roll that falls there " + (drawn ? "draws it" : "does not draw it") + ", and one beside it "
                            + (beside ? "draws it too" : "does not"));
                }
            }
            MobPowerConfig.USE_ADDON_STANDS.set(false);
            if (MobPowerUtil.randomStandPool().contains(kingCrimson)) {
                broken.add("with useAddonStands off King Crimson is still in the draw");
            }
            MobPowerConfig.USE_ADDON_STANDS.set(true);
            MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.set(List.of(KING_CRIMSON));
            if (MobPowerUtil.randomStandPool().contains(kingCrimson)) {
                broken.add("listed in blockedStandsForMobs, King Crimson is still in the draw");
            }
            helper.assertTrue(broken.isEmpty(), "A creature's Stand roll and King Crimson: " + String.join("; ", broken));
        }
        helper.succeed();
    }

    /**
     * The core's uniqueness rule 1 (R773): a creature never rolls a Stand a player holds, whatever gave the roll in
     * mobRuleScope; a baby villager is not made the kid of a Boy II Man a player holds (SKIP), or is made one without it
     * (NO_STAND). The player is an offline one, whose saved file holds the Stand: the core reads it back with its resync,
     * as after a rewind, and an offline player keeps blocking.
     */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aCreaturesRollSkipsTheStandsPlayersHold(GameTestHelper helper) throws IOException {
        MinecraftServer server = helper.getLevel().getServer();
        List<? extends String> blocked = MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.get();
        boolean kids = MobPowerConfig.SPAWN_BOY_2_MAN.get();
        ModConfigSpec.ConfigValue<MobRuleScope> scope = uniqueness("mobRuleScope");
        ModConfigSpec.ConfigValue<FixedStandMobPolicy> policy = uniqueness("fixedStandMobsWhenBlocked");
        ModConfigSpec.ConfigValue<Boolean> offlineHold = uniqueness("offlinePlayersHold");
        MobRuleScope scopeBefore = scope.get();
        FixedStandMobPolicy policyBefore = policy.get();
        boolean offlineHoldBefore = offlineHold.get();
        ServerPlayer holder = new RollTestPlayer(helper);
        Path file = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(holder.getUUID() + ".dat");
        List<Entity> spawned = new ArrayList<>();
        try {
            MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.set(List.of());
            offlineHold.set(true);
            StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
            holdOffline(helper, server, holder, file, crazyDiamond);
            helper.assertTrue(MobPowerUtil.randomStandPool().contains(crazyDiamond),
                    "The unfiltered draw keeps every Stand: " + ids(MobPowerUtil.randomStandPool()));
            for (MobStandSource source : List.of(MobStandSource.SPAWN, MobStandSource.ARROW, MobStandSource.RANDOM_COMMAND)) {
                helper.assertFalse(MobPowerUtil.randomStandPool(server, source).contains(crazyDiamond),
                        "A creature's " + source + " roll drew the Stand a player holds");
            }
            helper.assertTrue(MobPowerUtil.randomStandPool(server, MobStandSource.STAND_ABILITY).contains(crazyDiamond),
                    "A Stand ability's random give is out of rule 1 by default");
            scope.set(MobRuleScope.ARROW_AND_SPAWN);
            helper.assertTrue(MobPowerUtil.randomStandPool(server, MobStandSource.RANDOM_COMMAND).contains(crazyDiamond)
                            && !MobPowerUtil.randomStandPool(server, MobStandSource.SPAWN).contains(crazyDiamond),
                    "ARROW_AND_SPAWN leaves random commands free and keeps spawns from it");
            scope.set(scopeBefore);

            MobPowerConfig.SPAWN_BOY_2_MAN.set(true);
            holdOffline(helper, server, holder, file, ModStands.BOY_II_MAN.get());
            Villager baby = helper.spawn(EntityType.VILLAGER, new BlockPos(1, 2, 1));
            spawned.add(baby);
            // a Stand the join may have rolled would go over to the kid
            MobPowerUtil.removeStand(baby);
            baby.setBaby(true);
            policy.set(FixedStandMobPolicy.SKIP);
            helper.assertTrue(MobPowerUtil.keptFromBoyIIMan(baby) && MobPowerUtil.convertBabyVillager(baby) == null && baby.isAlive(),
                    "SKIP: the baby villager must stay a villager while a player holds Boy II Man");
            policy.set(FixedStandMobPolicy.NO_STAND);
            Mob kid = MobPowerUtil.convertBabyVillager(baby);
            helper.assertTrue(kid != null && !MobPowerUtil.hasStand(kid),
                    "NO_STAND: the kid must come without Boy II Man");
            spawned.add(kid);
        }
        finally {
            MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.set(blocked);
            MobPowerConfig.SPAWN_BOY_2_MAN.set(kids);
            scope.set(scopeBefore);
            policy.set(policyBefore);
            if (Files.isRegularFile(file)) {
                // a file without a Stand frees the holder's entry; then the file goes
                NbtIo.writeCompressed(new CompoundTag(), file);
                StandUniquenessApi.resyncFromPlayerData(server);
                Files.delete(file);
            }
            offlineHold.set(offlineHoldBefore);
            StandPower power = StandPower.get(holder);
            if (power != null && power.hasPower()) {
                StandPowerTransitions.extract(power, power.getStandInstance().orElseThrow().getStandId());
            }
            holder.discard();
            spawned.forEach(Entity::discard);
        }
        helper.succeed();
    }

    /** The holder logged out with this Stand: his saved file holds it, and the core's resync reads the file. */
    private static void holdOffline(GameTestHelper helper, MinecraftServer server, ServerPlayer holder, Path file,
            StandType stand) throws IOException {
        helper.assertTrue(MobPowerUtil.grantStand(holder, stand, true), "Setup: the holder did not get " + stand.getId());
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(holder.saveWithoutId(new CompoundTag()), file);
        StandUniquenessApi.resyncFromPlayerData(server);
        helper.assertTrue(StandUniquenessApi.isHeldByAPlayer(server, stand.getId()),
                "Setup: after the resync no player holds " + stand.getId());
    }

    private static <T> ModConfigSpec.ConfigValue<T> uniqueness(String key) {
        // memory only, put back in finally
        return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "Stand uniqueness", key));
    }

    /** A real server player, on no list and not in the level; its packets are dropped. */
    private static final class RollTestPlayer extends ServerPlayer {
        RollTestPlayer(GameTestHelper helper) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), "MwpRollHolder"),
                    ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            this.connection = new ServerGamePacketListenerImpl(helper.getLevel().getServer(), connection, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
                }
            };
        }
    }

    private static List<String> ids(List<StandType> stands) {
        return stands.stream().map(stand -> stand.getId().toString()).toList();
    }
}
