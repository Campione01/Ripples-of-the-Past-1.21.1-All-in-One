package rotp.addons.yellowtemperance.network;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.core.UUIDUtil;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.yellowtemperance.YellowTemperanceAddon;
import rotp.addons.yellowtemperance.YellowTemperanceGameEvents;
import rotp.addons.yellowtemperance.disguise.DisguiseMode;
import rotp.addons.yellowtemperance.disguise.YellowTemperanceDisguiseState;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.connection.ConnectionType;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(YellowTemperanceAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class YellowTemperanceNameGameTests {
    private static FakePlayer start(GameTestHelper helper) {
        FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "YTWearer"));
        user.setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        user.setNoGravity(true);
        helper.getLevel().addNewPlayer(user);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(YellowTemperanceAddon.YELLOW_TEMPERANCE.get());
        power.getStandInstance().orElseThrow().addPart(StandPart.ARMS);
        power.skipProgression();
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(YellowTemperanceAddon.YELLOW_TEMPERANCE.get().summon(user, power), "YT summon failed");
        YellowTemperanceAddon.controller(user).beginSelection(DisguiseMode.PLAYER);
        return user;
    }

    private static void remove(FakePlayer user) {
        user.serverLevel().removePlayerImmediately(user, Entity.RemovalReason.DISCARDED);
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_names")
    public static void typedSkinAppliesOnServer(GameTestHelper helper) {
        FakePlayer user = start(helper);
        var lookup = new CompletableFuture<Optional<GameProfile>>();
        AtomicBoolean readOnServer = new AtomicBoolean();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "Other_Player") {
            @Override
            public PropertyMap getProperties() {
                readOnServer.set(user.server.isSameThread());
                return super.getProperties();
            }
        };
        profile.getProperties().put("textures", new Property("textures", "skin", "signed"));
        readOnServer.set(false);
        DisguiseSelectionPayload.playerName("other_player").select(user, id -> null, name -> {
            helper.assertTrue(name.equals("other_player"), "Typed name changed before lookup");
            return lookup;
        });
        helper.assertTrue(!YellowTemperanceDisguiseState.of(user).isDisguised(), "Applied before resolution");
        helper.runAfterDelay(1, () -> CompletableFuture.runAsync(() -> {
            boolean worker = !user.server.isSameThread();
            lookup.complete(Optional.of(profile));
            user.server.execute(() -> helper.runAfterDelay(1, () -> {
                YellowTemperanceDisguiseState worn = YellowTemperanceDisguiseState.of(user);
                remove(user);
                helper.assertTrue(worker && readOnServer.get(), "Skin was not copied on the server after worker lookup");
                helper.assertTrue(worn.playerId().equals(Optional.of(profile.getId()))
                        && worn.playerName().equals("Other_Player") && synced(user, worn).profile().orElseThrow()
                                .getProperties().get("textures").contains(new Property("textures", "skin", "signed")), "Resolved profile or signed skin lost");
                helper.succeed();
            }));
        }));
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_names")
    public static void missingNameUsesDefaultSkin(GameTestHelper helper) {
        String typed = "Unknown_Player12";
        FakePlayer missing = start(helper);
        FakePlayer failed = start(helper);
        DisguiseSelectionPayload request = DisguiseSelectionPayload.playerName(typed);
        request.select(missing, id -> null, name -> CompletableFuture.completedFuture(Optional.empty()));
        request.select(failed, id -> null, name -> CompletableFuture.failedFuture(new IllegalStateException("offline")));
        helper.runAfterDelay(2, () -> {
            YellowTemperanceDisguiseState first = YellowTemperanceDisguiseState.of(missing);
            YellowTemperanceDisguiseState second = YellowTemperanceDisguiseState.of(failed);
            remove(missing);
            remove(failed);
            helper.assertTrue(first.equals(second) && first.mode() == DisguiseMode.PLAYER && first.playerName().equals(typed)
                    && first.playerId().equals(Optional.of(UUIDUtil.createOfflinePlayerUUID(typed)))
                    && first.profile().orElseThrow().getProperties().isEmpty(), "Lost default disguise");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_names")
    public static void invalidNameRefused(GameTestHelper helper) {
        for (String invalid : new String[] {"", "Bad Name", "12345678901234567"}) {
            FakePlayer user = start(helper);
            DisguiseSelectionPayload.playerName(invalid).select(user, id -> null, name -> {
                throw new AssertionError("Invalid name reached resolver");
            });
            boolean disguised = YellowTemperanceDisguiseState.of(user).isDisguised();
            remove(user);
            helper.assertTrue(!disguised, "Invalid name accepted");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_names")
    public static void onlineUuidStillSelectsPlayer(GameTestHelper helper) {
        FakePlayer user = start(helper);
        FakePlayer target = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Online"));
        new DisguiseSelectionPayload(DisguiseMode.PLAYER.id(), target.getUUID().toString())
                .select(user, id -> target.getUUID().equals(id) ? target : null, name -> {
                    throw new AssertionError("UUID reached name resolver");
                });
        YellowTemperanceDisguiseState worn = YellowTemperanceDisguiseState.of(user);
        remove(user);
        helper.assertTrue(worn.playerId().equals(Optional.of(target.getUUID()))
                && worn.playerName().equals("Online"), "Online selection lost");
        helper.succeed();
    }

    private static YellowTemperanceDisguiseState synced(FakePlayer user, YellowTemperanceDisguiseState state) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(
                Unpooled.buffer(), user.registryAccess(), ConnectionType.NEOFORGE);
        try {
            YellowTemperanceDisguiseState.SYNC.write(buf, state, true);
            return YellowTemperanceDisguiseState.SYNC.read(user, buf, null);
        }
        finally {
            buf.release();
        }
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_names")
    public static void aLateProfileCannotUseAReopenedPicker(GameTestHelper helper) {
        FakePlayer user = start(helper);
        var lookup = new CompletableFuture<Optional<GameProfile>>();
        DisguiseSelectionPayload.playerName("OldLook").select(user, id -> null, name -> lookup);
        var controller = YellowTemperanceAddon.controller(user);
        controller.beginSelection(DisguiseMode.PLAYER);
        lookup.complete(Optional.of(new GameProfile(UUID.randomUUID(), "OldLook")));
        helper.runAfterDelay(2, () -> {
            try {
                helper.assertTrue(!YellowTemperanceDisguiseState.of(user).isDisguised()
                                && controller.canAcceptSelection(DisguiseMode.PLAYER, user.level().getGameTime()),
                        "The old lookup consumed the reopened selection");
                controller.applyPlayerProfile(new GameProfile(UUID.randomUUID(), "NewLook"), "NewLook");
                helper.assertTrue(YellowTemperanceDisguiseState.of(user).playerName().equals("NewLook"),
                        "The new selection was lost");
            }
            finally {
                remove(user);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_names")
    public static void typedOnlineNameUsesTheConnectedProfile(GameTestHelper helper) {
        FakePlayer user = start(helper);
        GameProfile profile = UUIDUtil.createOfflineProfile("YtOnline");
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer target = new ServerPlayer(user.server, helper.getLevel(), profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        user.server.getPlayerList().placeNewPlayer(connection, target, cookie);
        try {
            AtomicBoolean lookedUp = new AtomicBoolean();
            DisguiseSelectionPayload.playerName("ytonline").select(user, id -> null, name -> {
                lookedUp.set(true);
                return CompletableFuture.completedFuture(Optional.empty());
            });
            var worn = YellowTemperanceDisguiseState.of(user);
            helper.assertTrue(!lookedUp.get() && worn.playerId().equals(Optional.of(target.getUUID()))
                            && worn.playerName().equals("YtOnline") && worn.typedName().equals("ytonline"),
                    "The typed spelling replaced the connected player's identity");
        }
        finally {
            target.connection.disconnect(Component.literal("Yellow Temperance GameTest complete"));
            remove(user);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_names")
    public static void helperPacketsCoalesceTheProfileUpdate(GameTestHelper helper) {
        FakePlayer user = start(helper);
        try {
            toggle(user, true);
            helper.assertTrue(!user.hasData(YellowTemperanceAddon.SEARCH_HELPER),
                    "An unchanged default was sent back to the owner");
            YellowTemperanceAddon.controller(user).applyPlayerProfile(new GameProfile(UUID.randomUUID(), "RealName"),
                    "realNAME");
            var before = YellowTemperanceDisguiseState.of(user);
            toggle(user, true);
            helper.assertTrue(YellowTemperanceDisguiseState.of(user) == before,
                    "An unchanged preference republished the whole profile");
            toggle(user, false);
            toggle(user, true);
            toggle(user, false);
            helper.assertTrue(YellowTemperanceDisguiseState.of(user) == before,
                    "Each helper packet republished the profile in one tick");
            YellowTemperanceGameEvents.onEntityTick(new EntityTickEvent.Post(user));
            checkNames(helper, user, "realNAME");
        }
        finally {
            remove(user);
        }
        helper.succeed();
    }

    private static void toggle(FakePlayer user, boolean enabled) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(
                Unpooled.buffer(), user.registryAccess(), ConnectionType.NEOFORGE);
        try {
            DisguiseSelectionPayload.STREAM_CODEC.encode(buf, DisguiseSelectionPayload.searchHelper(enabled));
            var request = DisguiseSelectionPayload.STREAM_CODEC.decode(buf);
            DisguiseSelectionPayload.select(user, request.modeId(), request.selection());
        }
        finally {
            buf.release();
        }
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_names")
    public static void searchHelperSurvivesRelogAndDeath(GameTestHelper helper) {
        FakePlayer user = start(helper);
        try {
            var setting = YellowTemperanceAddon.SEARCH_HELPER;
            helper.assertTrue(user.getData(setting), "Search helper must default on");
            toggle(user, false);
            helper.assertTrue(!user.getData(setting), "Toggle was not received");
            FakePlayer rejoined = new FakePlayer(helper.getLevel(), user.getGameProfile());
            rejoined.load(user.saveWithoutId(new CompoundTag()));
            helper.assertTrue(!rejoined.getData(setting), "Lost preference on relog");
            FakePlayer respawned = new FakePlayer(helper.getLevel(), user.getGameProfile());
            respawned.copyAttachmentsFrom(rejoined, true);
            helper.assertTrue(!respawned.getData(setting), "Lost preference on death");
            toggle(user, true);
            helper.assertTrue(user.getData(setting) && !respawned.getData(setting), "Preference was not per player");
        }
        finally {
            remove(user);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = YellowTemperanceAddon.MOD_ID, batch = "yt_names")
    public static void searchHelperChangesChatAndTag(GameTestHelper helper) {
        FakePlayer user = start(helper);
        GameProfile target = new GameProfile(UUID.randomUUID(), "RealName");
        DisguiseSelectionPayload.playerName("realNAME").select(user, id -> null,
                name -> CompletableFuture.completedFuture(Optional.of(target)));
        helper.runAfterDelay(2, () -> {
            try {
                checkNames(helper, user, "RealName");
                toggle(user, false);
                YellowTemperanceGameEvents.onEntityTick(new EntityTickEvent.Post(user));
                checkNames(helper, user, "realNAME");
                toggle(user, true);
                YellowTemperanceGameEvents.onEntityTick(new EntityTickEvent.Post(user));
                checkNames(helper, user, "RealName");
            }
            finally {
                remove(user);
            }
            helper.succeed();
        });
    }

    private static void checkNames(GameTestHelper helper, FakePlayer user, String expected) {
        helper.assertTrue(user.getDisplayName().getString().equals(expected), "Chat did not show " + expected);
        var tag = synced(user, YellowTemperanceDisguiseState.of(user));
        helper.assertTrue(tag.playerName().equals(expected) && tag.profile().orElseThrow().getName().equals("RealName"),
                "Synced name tag or profile changed incorrectly");
    }
}
