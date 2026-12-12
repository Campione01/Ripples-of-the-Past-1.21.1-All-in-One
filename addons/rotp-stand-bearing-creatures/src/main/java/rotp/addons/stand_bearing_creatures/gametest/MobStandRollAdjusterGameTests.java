package rotp.addons.stand_bearing_creatures.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.api.MobStandRollAdjusters;
import rotp.addons.stand_bearing_creatures.api.MobStandRollQuery;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;

/**
 * MobStandRollAdjusters (R773 STANDPOOL, for Maid in Heaven): an add-on may replace the Stand a creature rolled, once at
 * the end of the roll. Its answer still meets the bans and the player-held rule, else the normal roll stands; adjusters
 * are asked in the order of their owner ids; none registered leaves the roll as it was.
 */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandRollAdjusterGameTests {
    private static final ResourceLocation A = ResourceLocation.fromNamespaceAndPath("rotp_mwp_test", "a");
    private static final ResourceLocation B = ResourceLocation.fromNamespaceAndPath("rotp_mwp_test", "b");
    private static final ResourceLocation C = ResourceLocation.fromNamespaceAndPath("rotp_mwp_test", "c");
    private static final ResourceLocation D = ResourceLocation.fromNamespaceAndPath("rotp_mwp_test", "d");

    private MobStandRollAdjusterGameTests() {}

    private static Mob creature(GameTestHelper helper) {
        Mob zombie = EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(zombie != null, "Setup: no zombie");
        return zombie;
    }

    private static void unregisterAll() {
        for (ResourceLocation owner : List.of(A, B, C, D)) {
            MobStandRollAdjusters.unregister(owner);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void withNoAdjusterTheRollIsLeftAlone(GameTestHelper helper) {
        unregisterAll();
        Mob mob = creature(helper);
        StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            helper.assertTrue(MobStandRollAdjusters.adjust(mob, crazyDiamond, MobStandSource.SPAWN) == crazyDiamond
                            && MobStandRollAdjusters.adjust(mob, null, MobStandSource.SPAWN) == null,
                    "With no adjuster the rolled Stand changed");
            StandType rolled = MobPowerUtil.randomStand(mob, MobStandSource.SPAWN);
            helper.assertTrue(rolled != null
                            && MobPowerUtil.randomStandPool(mob.getServer(), MobStandSource.SPAWN).contains(rolled),
                    "With no adjuster a roll gave a Stand outside its pool: " + rolled);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void anAdjustersAnswerReplacesTheRoll(GameTestHelper helper) {
        unregisterAll();
        Mob mob = creature(helper);
        StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
        StandType goldExperience = ModStands.GOLD_EXPERIENCE.get();
        List<MobStandRollQuery> asked = new ArrayList<>();
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            MobStandRollAdjusters.register(A, query -> {
                asked.add(query);
                return goldExperience;
            });
            helper.assertTrue(MobStandRollAdjusters.adjust(mob, crazyDiamond, MobStandSource.ARROW) == goldExperience,
                    "The adjuster's Gold Experience did not replace the rolled Crazy Diamond");
            helper.assertTrue(asked.size() == 1 && asked.get(0).mob() == mob && asked.get(0).rolled() == crazyDiamond
                            && asked.get(0).source() == MobStandSource.ARROW,
                    "The adjuster was not asked once with the creature, its roll and the source");
            helper.assertTrue(MobPowerUtil.randomStand(mob, MobStandSource.RANDOM_COMMAND) == goldExperience,
                    "A creature's roll does not end with the adjusters");
        }
        finally {
            unregisterAll();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aBannedAnswerFallsBackToTheRoll(GameTestHelper helper) {
        unregisterAll();
        Mob mob = creature(helper);
        StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
        StandType goldExperience = ModStands.GOLD_EXPERIENCE.get();
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            MobStandRollAdjusters.register(A, query -> goldExperience);
            MobStandPoolGameTests.coreBannedStands().set(List.of(goldExperience.getId().toString()));
            helper.assertTrue(MobStandRollAdjusters.adjust(mob, crazyDiamond, MobStandSource.ARROW) == crazyDiamond,
                    "An answer the core bans replaced the roll");
            MobStandPoolGameTests.coreBannedStands().set(List.of());
            MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.set(List.of(goldExperience.getId().toString()));
            helper.assertTrue(MobStandRollAdjusters.adjust(mob, crazyDiamond, MobStandSource.ARROW) == crazyDiamond,
                    "An answer in blockedStandsForMobs replaced the roll");
            MobStandRollAdjusters.register(A, query -> ModStands.STAR_PLATINUM.get());
            helper.assertTrue(MobStandRollAdjusters.adjust(mob, crazyDiamond, MobStandSource.ARROW) == crazyDiamond,
                    "A disruptive Stand replaced an ordinary Arrow roll");
        }
        finally {
            unregisterAll();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void anAnswerAPlayerHoldsFallsBackToTheRoll(GameTestHelper helper) throws IOException {
        unregisterAll();
        MinecraftServer server = helper.getLevel().getServer();
        Mob mob = creature(helper);
        StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
        StandType goldExperience = ModStands.GOLD_EXPERIENCE.get();
        ModConfigSpec.ConfigValue<Boolean> offlineHold = uniqueness("offlinePlayersHold");
        boolean offlineHoldBefore = offlineHold.get();
        ServerPlayer holder = new HolderPlayer(helper);
        Path file = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(holder.getUUID() + ".dat");
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            offlineHold.set(true);
            helper.assertTrue(MobPowerUtil.grantStand(holder, goldExperience, true), "Setup: the holder did not get it");
            Files.createDirectories(file.getParent());
            NbtIo.writeCompressed(holder.saveWithoutId(new CompoundTag()), file);
            StandUniquenessApi.resyncFromPlayerData(server);
            helper.assertTrue(StandUniquenessApi.isHeldByAPlayer(server, goldExperience.getId()),
                    "Setup: after the resync no player holds Gold Experience");
            MobStandRollAdjusters.register(A, query -> goldExperience);
            helper.assertTrue(MobStandRollAdjusters.adjust(mob, crazyDiamond, MobStandSource.ARROW) == crazyDiamond,
                    "An answer a player holds replaced an Arrow roll");
        }
        finally {
            unregisterAll();
            if (Files.isRegularFile(file)) {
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
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void adjustersAreAskedInOwnerOrderAndAThrowingOneIsSkipped(GameTestHelper helper) {
        unregisterAll();
        Mob mob = creature(helper);
        StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            MobStandRollAdjusters.register(D, query -> ModStands.HIEROPHANT_GREEN.get());
            MobStandRollAdjusters.register(C, query -> ModStands.MAGICIANS_RED.get());
            MobStandRollAdjusters.register(B, query -> null);
            MobStandRollAdjusters.register(A, query -> {
                throw new IllegalStateException("a test adjuster that fails");
            });
            StandType answer = MobStandRollAdjusters.adjust(mob, crazyDiamond, MobStandSource.SPAWN);
            helper.assertTrue(answer == ModStands.MAGICIANS_RED.get(),
                    "Owners a (throws), b (null), c (Magician's Red), d (Hierophant Green), registered d first: got "
                            + (answer != null ? answer.getId() : null));
        }
        finally {
            unregisterAll();
        }
        helper.succeed();
    }

    private static <T> ModConfigSpec.ConfigValue<T> uniqueness(String key) {
        // memory only, put back in finally
        return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "Stand uniqueness", key));
    }

    /** A real server player, on no list and not in the level; its packets are dropped. */
    private static final class HolderPlayer extends ServerPlayer {
        HolderPlayer(GameTestHelper helper) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), "MwpAdjustHolder"),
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
}
