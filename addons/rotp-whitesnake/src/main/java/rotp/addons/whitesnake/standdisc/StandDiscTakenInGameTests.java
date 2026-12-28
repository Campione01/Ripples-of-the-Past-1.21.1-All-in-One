package rotp.addons.whitesnake.standdisc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.disc.StandDiscAuthorityData;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.MultiplayerMode;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter;

/** 1.16: a Stand Whitesnake took out is an ordinary Stand disc, and whoever right clicks with it has the Stand. */
@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandDiscTakenInGameTests {
    private static final String TEMPLATES = "rotp_ws_memory";
    private static final int GROWN_RESOLVE_LEVEL = 2;

    private StandDiscTakenInGameTests() {}

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "ws_disc_taken_in", timeoutTicks = 40)
    public static void anybodyTakesATakenStandIn(GameTestHelper helper) {
        List<ServerPlayer> players = new ArrayList<>();
        StandType star = ModStands.STAR_PLATINUM.get();
        StandType red = ModStands.MAGICIANS_RED.get();
        try {
            ServerPlayer owner = join(helper, players, "ws-disc-owner", null);
            ServerPlayer standless = join(helper, players, "ws-disc-standless", null);
            ServerPlayer user = join(helper, players, "ws-disc-user", null);
            power(owner).setStand(star);
            power(owner).getCurTypeData().setResolveLevel(power(owner), GROWN_RESOLVE_LEVEL);
            power(user).setStand(red);
            int starsOnDiscs = onDiscs(helper, star);
            int redsOnDiscs = onDiscs(helper, red);

            takeOut(helper, owner, standless);
            helper.assertTrue(!power(owner).hasPower() && onDiscs(helper, star) == starsOnDiscs + 1,
                    "The Stand taken out is not registered on its disc: " + onDiscs(helper, star));
            rightClick(helper, standless);
            helper.assertTrue(power(standless).getPowerType() == star && standless.getMainHandItem().isEmpty()
                            && onDiscs(helper, star) == starsOnDiscs,
                    "Another player without a Stand did not get the one on the disc: " + power(standless).getPowerType()
                            + ", hand " + standless.getMainHandItem() + ", on discs " + onDiscs(helper, star));
            helper.assertTrue(power(standless).getResolveLevel() == 0, "The taker got the owner's progress");

            takeOut(helper, standless, user);
            rightClick(helper, user);
            List<ItemEntity> dropped = discs(helper, user);
            helper.assertTrue(power(user).getPowerType() == star && user.getMainHandItem().isEmpty()
                            && dropped.size() == 1
                            && red.getId().equals(StandDiscItem.getStandInstance(dropped.getFirst().getItem()).getStandId())
                            && onDiscs(helper, star) == starsOnDiscs && onDiscs(helper, red) == redsOnDiscs + 1,
                    "A player with a Stand did not get the new one and their old one as a disc: "
                            + power(user).getPowerType() + ", dropped " + dropped.size());

            ItemStack oldStand = dropped.getFirst().getItem().copy();
            dropped.getFirst().discard();
            owner.setItemInHand(InteractionHand.MAIN_HAND, oldStand);
            rightClick(helper, owner);
            helper.assertTrue(power(owner).getPowerType() == red, "The first owner could not take another Stand in");
            takeOut(helper, owner, standless);
            StandDiscItem.takePutOut(standless, standless.getMainHandItem());

            takeOut(helper, user, owner);
            rightClick(helper, owner);
            helper.assertTrue(power(owner).getPowerType() == star
                            && power(owner).getResolveLevel() == GROWN_RESOLVE_LEVEL,
                    "The first owner did not find their own progress again: " + power(owner).getResolveLevel());
            helper.succeed();
        }
        finally {
            leave(helper, players);
        }
    }

    /** What versions before R775 left: the state on the owner, the binding on the disc and the reserve on the server. */
    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = "ws_disc_old_binding", timeoutTicks = 40)
    public static void anOldBindingEndsAtLoginAndAtTheClick(GameTestHelper helper) {
        List<ServerPlayer> players = new ArrayList<>();
        StandType star = ModStands.STAR_PLATINUM.get();
        MinecraftServer server = helper.getLevel().getServer();
        ModConfigSpec.ConfigValue<MultiplayerMode> mode = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "Stand uniqueness", "multiplayerMode"));
        MultiplayerMode before = mode.get();
        try {
            ServerPlayer grown = join(helper, players, "ws-disc-grown", null);
            power(grown).setStand(star);
            power(grown).getCurTypeData().setResolveLevel(power(grown), GROWN_RESOLVE_LEVEL);
            CompoundTag loss = new CompoundTag();
            loss.putUUID("ExtractionId", UUID.randomUUID());
            loss.putString("StandId", star.getId().toString());
            loss.put("Progression", power(grown).getCurTypeData().serializeNBT(grown.registryAccess()));
            loss.put("Awakening", power(grown).userStandAwakeningState.serializeNBT());
            power(grown).setStand(null);

            ServerPlayer owner = join(helper, players, "ws-disc-old-owner", loss);
            helper.assertTrue(!WhitesnakeAddon.standDiscState(owner).isExtracted(),
                    "A player with an old state is still held as robbed after the login");
            power(owner).setStand(star);
            helper.assertTrue(power(owner).getResolveLevel() == GROWN_RESOLVE_LEVEL,
                    "The progress kept in the old state is gone: " + power(owner).getResolveLevel());

            ServerPlayer stranger = join(helper, players, "ws-disc-stranger", null);
            takeOut(helper, owner, stranger);
            mode.set(MultiplayerMode.ALWAYS);
            helper.assertTrue(StandUniquenessApi.canPlayerGain(stranger, star.getId()),
                    "Fixture: somebody else holds the test Stand");
            StandDiscAuthorityData binding = new StandDiscAuthorityData(owner.getUUID(), UUID.randomUUID(),
                    star.getId(), owner.getName());
            stranger.getMainHandItem().set(WhitesnakeAddon.STAND_DISC_AUTHORITY.get(), binding);
            StandUniquenessApi.reserve(owner, star.getId(), "rotp_whitesnake:disc/" + binding.extractionId());
            helper.assertTrue(!StandUniquenessApi.canPlayerGain(stranger, star.getId()),
                    "Fixture: the old reserve holds nobody off");
            rightClick(helper, stranger);
            helper.assertTrue(power(stranger).getPowerType() == star && stranger.getMainHandItem().isEmpty(),
                    "The old reserve still refuses another player the disc");
            helper.succeed();
        }
        finally {
            mode.set(before);
            leave(helper, players);
        }
    }

    private static void takeOut(GameTestHelper helper, ServerPlayer from, ServerPlayer to) {
        helper.assertTrue(StandDiscService.extractTo(from, to).applied()
                        && StandDiscItem.getStandInstance(to.getMainHandItem()) != null,
                "Fixture: the Stand of " + from.getGameProfile().getName() + " was not taken out");
    }

    private static void rightClick(GameTestHelper helper, ServerPlayer player) {
        ItemStack held = player.getMainHandItem();
        helper.assertTrue(player.gameMode.useItem(player, helper.getLevel(), held, InteractionHand.MAIN_HAND)
                        .consumesAction(),
                "The right click of " + player.getGameProfile().getName() + " with the disc did nothing");
    }

    private static StandPower power(ServerPlayer player) {
        return PowerClass.STAND.attachGet(player);
    }

    private static int onDiscs(GameTestHelper helper, StandType stand) {
        return ServerDuplicateCounter.StandHolders.get(helper.getLevel().getServer()).getOnDisc(stand.getId());
    }

    private static List<ItemEntity> discs(GameTestHelper helper, ServerPlayer near) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(near.blockPosition()).inflate(3.0D),
                item -> StandDiscItem.getStandInstance(item.getItem()) != null);
    }

    // The real login, with an attachment as an old save had it when there is one.
    private static ServerPlayer join(GameTestHelper helper, List<ServerPlayer> players, String name, CompoundTag loss) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile,
                cookie.clientInformation());
        if (loss != null) {
            WhitesnakeAddon.standDiscState(player).deserializeNBT(player.registryAccess(), loss);
            helper.assertTrue(WhitesnakeAddon.standDiscState(player).isExtracted(), "Fixture: the old state was not read");
        }
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        players.add(player);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.setPos(helper.absoluteVec(new Vec3(0.5D, 2.0D, 0.5D)));
        return player;
    }

    // Nobody stays registered as a holder of the test Stands: the world is kept between runs.
    private static void leave(GameTestHelper helper, List<ServerPlayer> players) {
        for (ServerPlayer player : players) {
            discs(helper, player).forEach(ItemEntity::kill);
            StandDiscItem.takePutOut(player, player.getMainHandItem());
            player.getInventory().clearContent();
            power(player).setStand(null);
            player.connection.disconnect(Component.literal("Whitesnake disc test complete"));
        }
    }
}
