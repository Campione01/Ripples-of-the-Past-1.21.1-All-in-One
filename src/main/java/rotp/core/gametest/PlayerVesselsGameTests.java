package rotp.core.gametest;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.entity.PlayerVessels.Anchor;
import rotp.core.api.entity.PlayerVessels.Location;
import rotp.core.api.entity.PlayerVessels.Options;
import rotp.core.api.entity.PlayerVessels.Release;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.s2c.TrGELifeformGenesPacket;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId.AbilityInputNetwork;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.client.stand.ClStandManualMovementPacket;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerVesselsGameTests {
    private static final String BATCH = "player_vessels";
    private static final ResourceLocation SOURCE = JojoMod.resLoc("vessel_test");

    private PlayerVesselsGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void vesselRejectsMovementTeleportAndContainersButKeepsLook(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 350);
        BlockPos block = scene.blockAt(0, 0);
        var player = mockConnection(scene, "VesselPackets", Vec3.atBottomCenterOf(block.above()));
        var destination = scene.mob(EntityType.PIG, scene.at(5, 0), false);
        UUID token = UUID.randomUUID();
        scene.onClose(() -> PlayerVessels.release(player, token, null));
        player.setGameMode(GameType.ADVENTURE);
        player.getInventory().setItem(0, new ItemStack(Items.EMERALD, 3));
        helper.assertTrue(PlayerVessels.bind(player, token, SOURCE, null, Anchor.block(scene.level, block), Options.PINNED),
                "Block vessel could not bind the player");
        Vec3 pin = player.position();
        helper.assertTrue(player.isSpectator(), "A bound player was not a spectator");
        player.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(pin.x + 2, pin.y + 1, pin.z, 71, -13, false));
        helper.assertTrue(player.position().equals(pin) && player.getYRot() == 71 && player.getXRot() == -13,
                "Movement escaped the pin or free look was lost");
        player.connection.handleTeleportToEntityPacket(new ServerboundTeleportToEntityPacket(destination.getUUID()));
        helper.assertTrue(player.position().equals(pin), "Spectator teleport escaped the vessel");
        player.setCamera(destination);
        helper.assertTrue(player.getCamera() == player, "Spectating an unrelated entity escaped the vessel");
        var menu = new SimpleMenuProvider((id, inventory, user) -> {
            throw new AssertionError("Bound spectator was allowed to build a container menu");
        }, Component.literal("Fixture Chest"));
        helper.assertTrue(player.openMenu(menu).isEmpty(), "Bound spectator opened a container");
        helper.assertFalse(player.setGameMode(GameType.CREATIVE), "A mode change escaped the vessel");
        helper.assertTrue(PlayerVessels.release(player, token, null) && player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE,
                "Release did not restore the saved game mode");
        helper.assertTrue(player.getInventory().getItem(0).is(Items.EMERALD)
                && player.getInventory().getItem(0).getCount() == 3, "Binding changed the player's inventory");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vesselPlayerMovementWaitsForNativeTeleportAcknowledgement(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 357);
        Vec3 pin = scene.at(0, 0);
        var player = mockConnection(scene, "VesselPlayerMove", pin);
        var connection = (VesselTestConnection) player.connection;
        UUID token = UUID.randomUUID();
        scene.onClose(() -> PlayerVessels.release(player, token, null));
        helper.assertTrue(PlayerVessels.bind(player, token, SOURCE, null, Anchor.item(scene.level, pin), Options.PINNED),
                "Could not bind the player to its position");
        connection.teleport(pin.x, pin.y, pin.z, 11, 12);
        Vec3 target = pin.add(0.25, 0, 0);
        var move = new ServerboundMovePlayerPacket.PosRot(target.x, target.y, target.z, 71, -13, false);

        connection.handleMovePlayer(move);
        helper.assertTrue(player.position().equals(pin) && player.getYRot() == 11 && player.getXRot() == 12,
                "Vessel movement used the packet look before native teleport acknowledgement");

        connection.acknowledgeTeleport();
        connection.handleMovePlayer(move);
        helper.assertTrue(player.position().equals(pin) && player.getYRot() == 71 && player.getXRot() == -13,
                "Admitted vessel movement must preserve the pin and accept the packet look");

        helper.assertTrue(PlayerVessels.release(player, token, null), "Could not release the player vessel");
        connection.acknowledgeTeleport();
        connection.handleMovePlayer(move);
        helper.assertTrue(player.position().equals(target), "Release did not restore native player movement");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vesselVehicleMovementKeepsNativePacketValidation(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 358);
        var boat = scene.entity(EntityType.BOAT, scene.at(0, 0));
        var rider = mockConnection(scene, "VesselBoatMove", scene.at(0, 0));
        var connection = (VesselTestConnection) rider.connection;
        UUID token = UUID.randomUUID();
        scene.onClose(() -> PlayerVessels.release(rider, token, null));
        helper.assertTrue(PlayerVessels.bind(rider, token, SOURCE, null, Anchor.entity(boat), new Options(false, true))
                && boat.getControllingPassenger() == rider, "Fixture must bind the direct controller of the boat");
        connection.acknowledgeTeleport();
        connection.tick();
        Vec3 boatPosition = boat.position();
        Vec3 riderPosition = rider.position();

        connection.handleMoveVehicle(vehicleMove(boatPosition.add(0.25, 0, 0)));
        helper.assertTrue(boat.position().equals(boatPosition) && rider.position().equals(riderPosition),
                "An admitted vehicle movement packet displaced a vessel or its rider");
        connection.handleMovePlayer(new ServerboundMovePlayerPacket.Rot(61, -17, false));
        helper.assertTrue(rider.position().equals(riderPosition) && rider.getYRot() == 61 && rider.getXRot() == -17,
                "The bound rider lost ordinary packet look");

        connection.handleMoveVehicle(vehicleMove(new Vec3(Double.NaN, boatPosition.y, boatPosition.z)));
        helper.assertTrue(connection.disconnectReason != null
                && connection.disconnectReason.getContents() instanceof TranslatableContents reason
                && reason.getKey().equals("multiplayer.disconnect.invalid_vehicle_movement"),
                "Bound rider bypassed native invalid vehicle movement rejection");
        helper.assertTrue(connection.vehicleCorrection != null
                && new Vec3(connection.vehicleCorrection.getX(), connection.vehicleCorrection.getY(),
                        connection.vehicleCorrection.getZ()).equals(boatPosition),
                "The valid but denied vehicle move did not correct to the server's boat position");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vesselFollowsAnEntityOrUpdatedItemAndHonorsItsToken(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 351);
        var player = scene.player("VesselFollowing", scene.at(0, 0));
        var carrier = scene.mob(EntityType.PIG, scene.at(2, 0), false);
        UUID token = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        scene.onClose(() -> PlayerVessels.release(player, token, null));
        helper.assertTrue(PlayerVessels.bind(player, token, SOURCE, owner, Anchor.entity(carrier), Options.PINNED),
                "Entity vessel could not bind the player");
        carrier.setPos(scene.at(4, 2));
        PlayerVessels.onTick(new PlayerTickEvent.Post(player));
        helper.assertTrue(player.position().equals(Anchor.entity(carrier).location().position()),
                "The pin did not follow its moving entity");
        helper.assertTrue(PlayerVessels.boundPlayers(player.server, SOURCE, owner).equals(List.of(player.getUUID())),
                "Owner lookup lost the bound player");
        Vec3 itemSpot = scene.at(-3, 1);
        helper.assertTrue(PlayerVessels.updateAnchor(player.server, player.getUUID(), token, Anchor.item(scene.level, itemSpot)),
                "Could not move the pin to the item's new location");
        PlayerVessels.onTick(new PlayerTickEvent.Post(player));
        helper.assertTrue(player.position().equals(itemSpot), "The player did not follow the item's updated position");
        helper.assertFalse(PlayerVessels.release(player, UUID.randomUUID(), null), "A stale token released the current vessel");
        helper.assertTrue(PlayerVessels.isBound(player), "The stale token removed the binding");
        helper.assertTrue(PlayerVessels.release(player, token, null), "Could not release the pin for the riding test");
        var rider = mockConnection(scene, "VesselMounted", scene.at(0, 1));
        UUID riding = UUID.randomUUID();
        scene.onClose(() -> PlayerVessels.release(rider, riding, null));
        helper.assertTrue(PlayerVessels.bind(rider, riding, SOURCE, owner, Anchor.entity(carrier), new Options(false, true))
                && rider.getVehicle() == carrier, "Riding compatibility did not mount the bound player");
        helper.assertTrue(PlayerVessels.release(rider, riding, null) && !rider.isPassenger(), "Release did not dismount the bound player");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vesselSavedDataRestoresAnOfflineReleaseOnLogin(GameTestHelper helper) throws ReflectiveOperationException {
        CreatureScene scene = CreatureScene.open(helper, 352);
        var player = scene.player("VesselOffline", scene.at(0, 0));
        player.setGameMode(GameType.ADVENTURE);
        Location before = Location.of(player);
        UUID token = UUID.randomUUID();
        scene.onClose(() -> PlayerVessels.release(player, token, null));
        helper.assertTrue(PlayerVessels.bind(player, token, SOURCE, null, Anchor.item(scene.level, scene.at(4, 0)), Options.PINNED),
                "Item vessel could not bind test player");
        PlayerVessels.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
        helper.assertTrue(player.isSpectator() && PlayerVessels.binding(player.server, player.getUUID()).orElseThrow().savedPlace().equals(before),
                "Recovering the active binding lost the original place");
        helper.assertTrue(PlayerVessels.release(player.server, player.getUUID(), token, new Release(before, false))
                && player.isSpectator(), "An offline release was not deferred");

        var storage = scene.level.getServer().overworld().getDataStorage();
        String file = "jojo_ripples_player_vessels";
        SavedData saved = storage.get(new SavedData.Factory<SavedData>(() -> null, (tag, registries) -> null, null), file);
        CompoundTag snapshot = saved.save(new CompoundTag(), scene.level.registryAccess());
        var load = saved.getClass().getDeclaredMethod("load", CompoundTag.class, HolderLookup.Provider.class);
        load.setAccessible(true);
        storage.set(file, (SavedData) load.invoke(null, snapshot, scene.level.registryAccess()));
        PlayerVessels.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
        helper.assertTrue(player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE && player.position().equals(before.position())
                && !PlayerVessels.isBound(player), "Login did not restore the saved mode and release position");
        helper.assertFalse(PlayerVessels.release(player, token, null), "The terminal binding was consumed twice");
        helper.succeed();
    }

    // A world that is played alone is loaded by its host under another name; a game test server has no host of its own.
    @GameTest(template = "empty", batch = BATCH)
    public static void vesselLetsGoOfAHostUnderAnotherName(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 365);
        Vec3 vessel = scene.at(4, 0);
        var before = scene.player("VesselHostBefore", scene.at(0, 0));
        var host = scene.player("VesselHostNow", scene.at(0, 1));
        UUID token = UUID.randomUUID();
        scene.onClose(() -> {
            for (var player : List.of(before, host)) PlayerVessels.release(player, token, null);
        });
        before.setGameMode(GameType.ADVENTURE);
        helper.assertTrue(PlayerVessels.bind(before, token, SOURCE, UUID.randomUUID(), Anchor.item(scene.level, vessel), Options.PINNED),
                "Item vessel could not bind test player");
        CompoundTag world = before.saveWithoutId(new CompoundTag());
        // the body the world was saved with
        host.setGameMode(GameType.SPECTATOR);
        StandUniqueness.hostGoesOn(host, world);
        PlayerVessels.onLogin(new PlayerEvent.PlayerLoggedInEvent(host));
        helper.assertTrue(host.gameMode.getGameModeForPlayer() == GameType.ADVENTURE && !PlayerVessels.isBound(host),
                "The host stays what the vessel made them: " + host.gameMode.getGameModeForPlayer());
        helper.assertTrue(host.position().equals(vessel), "The host was not let go at the vessel but at " + host.position());
        helper.assertTrue(PlayerVessels.binding(host.server, before.getUUID()).isEmpty(), "The former name is still bound");

        // back under the first name, whose own binding is that of a body nobody has any more
        helper.assertTrue(PlayerVessels.bind(before, token, SOURCE, null, Anchor.item(scene.level, vessel), Options.PINNED),
                "Setup: the first name could not be bound again");
        PlayerVessels.importBinding(host.server, host.getUUID(), PlayerVessels.binding(host.server, before.getUUID()).orElseThrow());
        PlayerVessels.release(before, token, null);
        host.setPos(scene.at(0, 1));
        StandUniqueness.hostGoesOn(host, before.saveWithoutId(new CompoundTag()));
        PlayerVessels.onLogin(new PlayerEvent.PlayerLoggedInEvent(host));
        helper.assertTrue(!host.isSpectator() && !PlayerVessels.isBound(host) && host.position().equals(scene.at(0, 1)),
                "A free host was bound by what was kept of an earlier body of that name");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vesselAllowsOnlyRegisteredZeroingUnlessPowerIsKept(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 353);
        var player = scene.player("VesselZeroing", scene.at(0, 0));
        var power = scene.stand(player, JojoMod.resLoc("star_platinum"), false);
        var zero = power.getAbility("punch");
        var other = power.getAbility("barrage");
        helper.assertTrue(zero != null && other != null, "Fixture Stand abilities missing");
        UUID token = UUID.randomUUID();
        UUID keeperToken = UUID.randomUUID();
        Anchor anchor = Anchor.item(scene.level, player.position());
        scene.onClose(() -> {
            PlayerVessels.release(player, token, null);
            PlayerVessels.release(player, keeperToken, null);
        });
        helper.assertTrue(PlayerVessels.bind(player, token, SOURCE, null, anchor, Options.PINNED), "Zeroing test binding failed");
        helper.assertFalse(power.canUsePower() || power.canUsePower(zero.getAbilityId()) || ZeroingSpectatorAccess.canShow(power),
                "An ability was allowed before registration");
        ResourceLocation standId = power.getPowerType().getId();
        ZeroingAbilities.register(standId, zero.name());
        try {
            helper.assertTrue(power.canUsePower(zero) && power.canUsePower(zero.getAbilityId())
                    && !power.canUsePower(other.getAbilityId()) && ZeroingSpectatorAccess.canShow(power)
                    && !power.canUsePower(), "Zeroing permission did not select exactly its ability");
            ZeroingSpectatorAccess.sync(power);
            helper.assertFalse(player.getExistingData(ModDataAttachmentTypes.ZEROING_SPECTATOR_ACCESS.get()).orElse(false),
                    "Vessel admission was synced as an erasure record");
            helper.assertFalse(power.getPowerType().summon(player, power), "A zeroing-only player manually summoned their Stand");
            AbilityInput.keyPress((short) 343, other, player, null, InputMethod.CLICK, 0,
                    BufferingState.clickOnly(), other.getAbilityId());
            helper.assertFalse(power.isSummoned(), "A forged ordinary ability press summoned from a vessel");
            AbilityInput.keyPress((short) 344, zero, player, null, InputMethod.CLICK, 0,
                    BufferingState.clickOnly(), zero.getAbilityId());
            helper.assertTrue(power.isSummoned(), "The registered ability could not auto-summon from a vessel");
            AbilityInput.keyRelease((short) 344, player);
        }
        finally {
            ZeroingAbilities.unregister(standId, zero.name());
        }
        helper.assertFalse(power.canUsePower(zero) || ZeroingSpectatorAccess.canShow(power),
                "The vessel kept zeroing admission after deregistration");
        helper.assertTrue(PlayerVessels.release(player, token, null), "Could not end the zeroing test binding");
        helper.assertTrue(PlayerVessels.bind(player, keeperToken, SOURCE, null, anchor, new Options(true, false))
                && !ZeroingSpectatorAccess.isRestricted(player) && power.canUsePower()
                && power.canUsePower(other.getAbilityId()), "Keep-powers option did not preserve normal use");
        power.getPowerType().forceUnsummon(player, power);
        helper.assertTrue(power.getPowerType().summon(player, power), "A bound keeper could not summon a full Stand");
        var stand = power.getSummonedStandEntity();
        var manual = power.getAbility("manual_control");
        helper.assertTrue(stand != null && manual != null && AbilityInput.withConditionCheck(manual, player),
                "A bound keeper could not use the manual control ability");
        AbilityInput.keyPress((short) 345, manual, player, null, InputMethod.CLICK, 0,
                BufferingState.clickOnly(), manual.getAbilityId());
        AbilityInput.keyRelease((short) 345, player);
        helper.assertTrue(stand.isManuallyControlled() && EntityComponentController.getControlTarget(player) == stand
                && player.position().equals(anchor.location().position()), "The keeper lost the Stand controller or moved off the pin");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void vesselLethalHookRunsBeforeVanillaDeath(GameTestHelper helper) {
        CreatureScene scene = CreatureScene.open(helper, 354);
        var player = mockConnection(scene, "VesselLethal", scene.at(0, 0));
        UUID token = UUID.randomUUID();
        scene.onClose(() -> PlayerVessels.release(player, token, null));
        player.getInventory().setItem(0, new ItemStack(Items.EMERALD));
        player.setHealth(0);
        try (var registration = PlayerVessels.registerLethalHitHandler(SOURCE, (victim, source) -> {
            if (victim != player) return false;
            victim.setHealth(1);
            return PlayerVessels.bind(victim, token, SOURCE, null, Anchor.item(scene.level, victim.position()), Options.PINNED);
        })) {
            player.die(player.damageSources().generic());
        }
        helper.assertTrue(player.isAlive() && player.isSpectator() && player.getInventory().getItem(0).is(Items.EMERALD),
                "The binding did not intercept the vanilla death and drops");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void selfBlockVesselAcceptsAbilityAndStandMovementPackets(GameTestHelper helper) throws ReflectiveOperationException {
        CreatureScene scene = CreatureScene.open(helper, 355);
        var player = scene.player("OwnBlockVessel", scene.at(0, 0));
        player.recordPackets();
        var power = scene.goldExperience(player, true);
        var stand = power.getSummonedStandEntity();
        stand.setPos(scene.at(1, 0).add(0, 2, 0));
        UUID ownBinding = bindBlockVessel(scene, player, player.getUUID(), scene.blockAt(0, 0), true);
        helper.assertTrue(player.isSpectator() && PlayerVessels.keepsPowers(player), "Fixture must keep powers in its own block vessel");
        Vec3 pin = player.position();

        // The core server has no TWOH. Its native lifeform page exercises the same ordinary ability packet.
        player.sent.clear();
        press(player, power.getAbility("choose_lifeform"), '8');
        helper.assertTrue(GoldExperienceLifeformState.get(player).rosterOpen() && !player.sent(TrGELifeformGenesPacket.class).isEmpty(),
                "The self-bound player did not receive the page from an ordinary ability packet");
        press(player, power.getAbility("manual_control"), 'O');
        helper.assertTrue(stand.isManuallyControlled() && EntityComponentController.getControlTarget(player) == stand,
                "The manual-control press did not give the self-bound player a Stand controller");
        Vec3 before = stand.position();
        sendStandMovement(player, before.add(0, 0, 0.6));
        helper.assertTrue(stand.getZ() > before.z + 0.4 && player.position().equals(pin),
                "The movement packet must move only the Stand and leave its user at the block");

        var target = scene.player("OtherBlockVessel", scene.at(3, 0));
        target.recordPackets();
        var targetPower = scene.goldExperience(target, true);
        bindBlockVessel(scene, target, player.getUUID(), scene.blockAt(3, 0), false);
        helper.assertTrue(target.isSpectator() && !PlayerVessels.keepsPowers(target) && targetPower.hasPower(),
                "Fixture must restrict the other player's block binding");
        assertOrdinaryControlsDenied(helper, target, targetPower.getAbility("choose_lifeform"), targetPower.getAbility("manual_control"));

        var spectator = scene.player("OrdinarySpectator", scene.at(6, 0));
        spectator.recordPackets();
        var spectatorPower = scene.goldExperience(spectator, false);
        spectator.setGameMode(GameType.SPECTATOR);
        assertOrdinaryControlsDenied(helper, spectator, spectatorPower.getAbility("choose_lifeform"),
                spectatorPower.getAbility("manual_control"));
        helper.assertTrue(PlayerVessels.release(player, ownBinding, null), "The self-bound fixture could not restore its body");
        helper.succeed();
    }

    private static UUID bindBlockVessel(CreatureScene scene, ServerPlayer player, UUID author, BlockPos block, boolean keepsPowers) {
        UUID token = UUID.randomUUID();
        var previous = scene.level.getBlockState(block);
        scene.level.setBlockAndUpdate(block, Blocks.OAK_PLANKS.defaultBlockState());
        scene.onClose(() -> {
            PlayerVessels.release(player, token, null);
            scene.level.setBlockAndUpdate(block, previous);
        });
        if (!PlayerVessels.bind(player, token, SOURCE, author, Anchor.block(scene.level, block), new Options(keepsPowers, false))) {
            throw new IllegalStateException("Could not bind the fixture to its block");
        }
        return token;
    }

    private static void assertOrdinaryControlsDenied(GameTestHelper helper, CreatureScene.TestPlayer player, Ability page,
            Ability manual) throws ReflectiveOperationException {
        Vec3 pin = player.position();
        player.sent.clear();
        press(player, page, '8');
        press(player, manual, 'O');
        sendStandMovement(player, pin.add(0, 0, 0.6));
        helper.assertTrue(!GoldExperienceLifeformState.get(player).rosterOpen() && player.sent(TrGELifeformGenesPacket.class).isEmpty()
                && EntityComponentController.getControlTarget(player) == null && player.position().equals(pin),
                "A restricted spectator opened an ordinary page or controlled movement");
    }

    private static void press(ServerPlayer player, Ability ability, int key) throws ReflectiveOperationException {
        var type = ClAbilityInputPacket.class.getDeclaredField("type");
        type.setAccessible(true);
        Object registered = type.get(null);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            var handler = new ClAbilityInputPacket.Handler(((CustomPacketPayload.Type<?>) registered).id());
            if ("manual_control".equals(ability.name())) {
                // The manual-control press samples the physical modifier on the client. Supply that byte here.
                buffer.writeShort(InputKeyId.keyboardMouse(0, key));
                buffer.writeVarLong(1);
                buffer.writeEnum(InputEventType.PRESS_CLICK);
                buffer.writeBoolean(false);
                AbilityInputNetwork.encodeInput(buffer, player, ability);
                AbilityInputNetwork.encodeInput(buffer, player, ability);
                buffer.writeFloat(0);
                ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.encode(buffer, ActionTarget.EMPTY);
                ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID.encode(buffer, ActionTarget.EMPTY);
                buffer.writeBoolean(false);
            }
            else {
                handler.encode(ClAbilityInputPacket.keyPress(InputKeyId.keyboardMouse(0, key), 1, player, ability,
                        InputEventType.PRESS_CLICK, 0), buffer);
            }
            handler.handle(handler.decode(buffer), payloadFrom(player));
        }
        finally {
            type.set(null, registered);
            buffer.release();
        }
    }

    private static void sendStandMovement(ServerPlayer player, Vec3 destination) throws ReflectiveOperationException {
        var packet = new ClStandManualMovementPacket(destination.x, destination.y, destination.z, 0, 0, false);
        var type = ClStandManualMovementPacket.class.getDeclaredField("type");
        type.setAccessible(true);
        Object registered = type.get(null);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.registryAccess());
        try {
            var handler = new ClStandManualMovementPacket.Handler(packet.type().id());
            ClStandManualMovementPacket.Handler.STREAM_CODEC.encode(buffer, packet);
            handler.handle(ClStandManualMovementPacket.Handler.STREAM_CODEC.decode(buffer), payloadFrom(player));
        }
        finally {
            type.set(null, registered);
            buffer.release();
        }
    }

    private static IPayloadContext payloadFrom(ServerPlayer player) {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(), new Class<?>[] { IPayloadContext.class },
                (proxy, method, args) -> {
                    if (method.getName().equals("player")) return player;
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static ServerPlayer mockConnection(CreatureScene scene, String name, Vec3 position) {
        var profile = new GameProfile(UUID.randomUUID(), name);
        var player = new ServerPlayer(scene.level.getServer(), scene.level, profile, ClientInformation.createDefault());
        player.setPos(position);
        new VesselTestConnection(player);
        if (!scene.level.addFreshEntity(player)) throw new IllegalStateException("Could not place the mock player");
        scene.onClose(() -> {
            player.discard();
            player.getAdvancements().stopListening();
        });
        return player;
    }

    private static ServerboundMoveVehiclePacket vehicleMove(Vec3 position) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeDouble(position.x);
            buf.writeDouble(position.y);
            buf.writeDouble(position.z);
            buf.writeFloat(0);
            buf.writeFloat(0);
            return ServerboundMoveVehiclePacket.STREAM_CODEC.decode(buf);
        }
        finally {
            buf.release();
        }
    }

    private static final class VesselTestConnection extends ServerGamePacketListenerImpl {
        private ClientboundPlayerPositionPacket positionCorrection;
        private ClientboundMoveVehiclePacket vehicleCorrection;
        private Component disconnectReason;

        VesselTestConnection(ServerPlayer player) {
            super(player.server, new Connection(PacketFlow.SERVERBOUND),
                    player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener listener) {
            if (packet instanceof ClientboundPlayerPositionPacket correction) positionCorrection = correction;
            if (packet instanceof ClientboundMoveVehiclePacket correction) vehicleCorrection = correction;
        }

        @Override
        public void disconnect(Component reason) {
            disconnectReason = reason;
        }

        void acknowledgeTeleport() {
            if (positionCorrection == null) throw new IllegalStateException("Fixture has no position correction to acknowledge");
            handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(positionCorrection.getId()));
            positionCorrection = null;
        }
    }
}
