package com.cheaptrick.addon.logic;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.api.CheapTricks;
import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.data.CheapTrickData.Place;
import com.cheaptrick.addon.entity.CheapTrickEntity;
import com.cheaptrick.addon.net.CheapTrickNetwork.CarrierPacket;
import com.cheaptrick.addon.net.CheapTrickNetwork.LookPacket;
import com.cheaptrick.addon.text.CheapTrickPhrases;
import com.cheaptrick.addon.text.CheapTrickWhispers;
import com.cheaptrick.addon.util.CheapTrickDamage;
import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.core.JojoModConfig;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.command.configpack.PlayerStandAssignmentConfig;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandControlType;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.uniqueness.StandUniqueness;

@GameTestHolder(CheapTrickAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CheapTrickGameTests {
    private static final ResourceLocation DISPEL = CheapTrickAddon.id("gametest_dispel");
    private static final Optional<ResourceLocation> ORIGINAL_LOOK = Optional.of(CheapTrickAddon.id("cheap_trick_original"));

    private CheapTrickGameTests() {}

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_registration")
    public static void registersAPlayerArrowStandWithoutManualControl(GameTestHelper helper) {
        StandType type = CheapTrickAddon.CHEAP_TRICK.get();
        helper.assertTrue(type.getId().equals(CheapTrickAddon.id("cheap_trick")), "Wrong Cheap Trick Stand ID");
        helper.assertTrue(ModStands.PLAYER_CAN_GET_FROM_ARROW.contains(type)
                        && StandUtil.standsForPlayerArrow().noneMatch(stand -> stand == type),
                "Cheap Trick is no Stand of the player arrow's, or the core's blacklist does not hold it back by default");
        helper.assertTrue(Double.compare(type.getStandStats().getRandomWeight(), CheapTrickConfig.arrowWeight()) == 0,
                "Cheap Trick's arrow weight differs from its configured value");
        helper.assertTrue(type.getStandControlType() == StandControlType.AUTOMATIC
                        && !type.canBeManuallyControlled() && !type.usesDistanceStrengthDecay(),
                "Cheap Trick must use non-entity automatic controls");
        try (Scene scene = new Scene(helper)) {
            ServerPlayer player = scene.player(profile("CTRegistration"), 0);
            CheapTrickManager.assign(scene.server, player);
            StandPower power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(!power.hasPower() && CheapTrickManager.isCarrier(player), "The rider occupied a Stand slot");
            helper.assertTrue(!type.summon(player, power) && !power.isSummoned(),
                    "The registered Cheap Trick Stand can be summoned");
        }
        helper.succeed();
    }

    // The owner, room #860: while it is in the world, on a back or loose, it is nobody else's to get.
    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_one_user")
    public static void noArrowDrawsItWhileItIsInTheWorld(GameTestHelper helper) {
        ResourceLocation id = CheapTrickAddon.CHEAP_TRICK.getId();
        ModConfigSpec.ConfigValue<List<? extends String>> heldBack = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "playerArrowPoolBlacklist"));
        List<? extends String> heldBackBefore = heldBack.get();
        GameProfile profile = profile("CTDrawing");
        try (Scene scene = new Scene(helper)) {
            heldBack.set(List.of());
            PlayerStandAssignmentConfig.addAssignedStand(profile, id);
            ServerPlayer player = scene.player(profile, 0);
            ServerPlayer host = scene.player(profile("CTDrawingHost"), 4);
            helper.assertTrue(draws(player), "Setup: an arrow does not draw Cheap Trick while it is nowhere");

            CheapTrickManager.assign(scene.server, host);
            helper.assertTrue(!draws(player) && !StandUniquenessApi.canMobGain(scene.server, id, MobStandSource.ARROW),
                    "An arrow draws Cheap Trick while it is on somebody's back");
            scene.data.setLoose(CheapTrickHunt.tornFrom(Place.of(host), host, null, CheapTrickManager.now(scene.server)));
            helper.assertTrue(!draws(player) && !StandUniquenessApi.canMobGain(scene.server, id, MobStandSource.ARROW),
                    "An arrow draws Cheap Trick while it is loose");
            CheapTrickManager.assign(scene.server, null);
            helper.assertTrue(draws(player), "Cheap Trick is gone from the world, and no arrow draws it");
        }
        finally {
            PlayerStandAssignmentConfig.clearAssignedStands(profile);
            heldBack.set(heldBackBefore);
        }
        helper.succeed();
    }

    private static boolean draws(ServerPlayer player) {
        return StandUtil.rollAwakening(player, player.getRandom()).result().left().orElse(null) == CheapTrickAddon.CHEAP_TRICK.get();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_acquisition")
    public static void acquisitionAndOfflineClearSurviveLogin(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            GameProfile profile = profile("CTAcquisition");
            ServerPlayer player = scene.player(profile, 0);
            StandType type = CheapTrickAddon.CHEAP_TRICK.get();
            StandPower power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(),
                    "Could not grant Cheap Trick through the core Stand transition");
            helper.assertTrue(scene.data.isCarrier(player.getUUID()) && !power.hasPower() && CheapTrickManager.isCarrier(player),
                    "Acquiring Cheap Trick did not immediately claim the world carrier");

            CheapTrickManager.assign(scene.server, null);
            helper.assertTrue(scene.data.getCarrier() == null && !power.hasPower(),
                    "Clearing the online carrier did not remove the Cheap Trick attachment");
            CheapTrickManager.assign(scene.server, player);
            helper.assertTrue(scene.data.isCarrier(player.getUUID()) && !power.hasPower() && CheapTrickManager.isCarrier(player),
                    "Reassigning Cheap Trick did not restore the attachment");
            scene.disconnect(player);
            helper.assertTrue(scene.server.getPlayerList().getPlayer(profile.getId()) == null,
                    "The offline clear fixture did not log out");

            CheapTrickManager.assign(scene.server, null);
            CheapTrickData reloaded = CheapTrickData.load(
                    scene.data.save(new CompoundTag(), scene.level.registryAccess()), scene.level.registryAccess());
            helper.assertTrue(reloaded.getCarrier() == null,
                    "Offline clear did not persist");
            // A Cheap Trick Stand saved by an earlier build must not take the curse back at the next login.
            helper.assertTrue(reloaded.isMirrorRevoked(profile.getId()),
                    "Offline clear did not revoke a Cheap Trick Stand saved by an earlier build");
            ServerPlayer returning = scene.player(profile, 0);
            helper.assertTrue(scene.data.getCarrier() == null && !PowerClass.STAND.attachGet(returning).hasPower(),
                    "The returning player's stale attachment resurrected the cleared curse");
            helper.assertTrue(!scene.data.isMirrorRevoked(profile.getId()), "Login did not settle the revocation");
            helper.assertTrue(!CheapTrickManager.isCarrier(returning),
                    "Login brought back the rider");
            helper.assertTrue(scene.data.getTransfers() == 0, "Acquisition or administrative clear counted as a transfer");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_grace_relog")
    public static void aRelogKeepsTheNewCarriersProtection(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            GameProfile profile = profile("CTGraceRelog");
            ServerPlayer player = scene.player(profile, 0);
            CheapTrickManager.assign(scene.server, player);
            long deadline = player.getData(CheapTrickAddon.RIDER);
            helper.assertTrue(deadline > CheapTrickManager.now(scene.server), "setup: the new carrier has no protection");
            scene.disconnect(player);
            CheapTrickData reloaded = CheapTrickData.load(
                    scene.data.save(new CompoundTag(), scene.level.registryAccess()), scene.level.registryAccess());
            ServerPlayer returning = scene.player(profile, 0);
            helper.assertTrue(CheapTrickManager.isCarrier(returning) && returning.getData(CheapTrickAddon.RIDER) == deadline
                            && reloaded.getGraceUntil() == deadline,
                    "Logging back in right after a transfer lost the protection from the next one: "
                            + returning.getData(CheapTrickAddon.RIDER) + " instead of " + deadline);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_look")
    public static void theCarriersLookIsKeptSavedAndSentToEverybody(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            GameProfile profile = profile("CTLookCarrier");
            ServerPlayer carrier = scene.player(profile, 0);
            ServerPlayer watcher = scene.player(profile("CTLookWatcher"), 4);
            CheapTrickManager.assign(scene.server, carrier);
            scene.sentCarriers(carrier);
            scene.sentCarriers(watcher);

            CarrierPacket worn = new CarrierPacket(carrier.getUUID(), ORIGINAL_LOOK);
            scene.askLook(carrier, ORIGINAL_LOOK);
            helper.assertTrue(scene.data.getLook().equals(ORIGINAL_LOOK), "The carrier's look was not kept");
            helper.assertTrue(scene.sentCarriers(carrier).equals(List.of(worn)) && scene.sentCarriers(watcher).equals(List.of(worn)),
                    "The carrier's look was not sent once to everybody");
            scene.askLook(carrier, ORIGINAL_LOOK);
            helper.assertTrue(scene.sentCarriers(watcher).isEmpty(), "The look that is worn already was sent again");
            helper.assertTrue(CheapTrickData.load(scene.data.save(new CompoundTag(), scene.level.registryAccess()),
                    scene.level.registryAccess()).getLook().equals(ORIGINAL_LOOK), "The carrier's look was not saved");

            scene.disconnect(carrier);
            ServerPlayer returning = scene.player(profile, 0);
            helper.assertTrue(scene.sentCarriers(returning).contains(worn), "Whoever logs in is not told the carrier's look");
            scene.askLook(returning, Optional.empty());
            helper.assertTrue(scene.data.getLook().isEmpty()
                            && scene.sentCarriers(watcher).equals(List.of(new CarrierPacket(returning.getUUID(), Optional.empty()))),
                    "The carrier cannot go back to the default look");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_look_owner")
    public static void onlyTheCarrierPicksTheLookAndANewCarrierBeginsWithoutIt(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTLookOld"), 0);
            ServerPlayer observer = scene.player(profile("CTLookNew"), -4);
            scene.askLook(observer, ORIGINAL_LOOK);
            helper.assertTrue(scene.data.getLook().isEmpty(), "A look was kept while nobody carries Cheap Trick");
            scene.seedCarrier(carrier);
            scene.sentCarriers(carrier);
            scene.askLook(observer, ORIGINAL_LOOK);
            helper.assertTrue(scene.data.getLook().isEmpty() && scene.sentCarriers(carrier).isEmpty(),
                    "Somebody who does not carry Cheap Trick changed its look");

            scene.askLook(carrier, ORIGINAL_LOOK);
            helper.assertTrue(scene.data.getLook().equals(ORIGINAL_LOOK), "setup: the carrier's look was not kept");
            scene.sentCarriers(observer);
            observer.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
            ServerEvents.checkGaze(scene.server, carrier);
            scene.fly(40);
            helper.assertTrue(scene.data.isCarrier(observer.getUUID()) && scene.data.getLook().isEmpty()
                            && scene.sentCarriers(observer).equals(List.of(new CarrierPacket(null, ORIGINAL_LOOK),
                                    new CarrierPacket(observer.getUUID(), Optional.empty()))),
                    "It did not fly in the old carrier's look, or that look went over to the new one");
            scene.askLook(carrier, ORIGINAL_LOOK);
            helper.assertTrue(scene.data.getLook().isEmpty(), "A late request of the old carrier changed the new one's look");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_awaken")
    public static void riderLeavesTheArrowSlotFree(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer player = scene.player(profile("CTArrow"), 0);
            StandPower power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(StandArrowItem.giveStand(scene.level, player, CheapTrickAddon.CHEAP_TRICK.get())
                    && !power.hasPower() && CheapTrickManager.isCarrier(player), "Arrow did not attach a separate rider");
            helper.assertTrue(StandArrowItem.giveStand(scene.level, player, ModStands.THE_WORLD.get())
                    && power.getPowerType() == ModStands.THE_WORLD.get() && CheapTrickManager.isCarrier(player),
                    "Rider blocked awakening or left the host on awakening");
            helper.assertTrue(StandPowerTransitions.extract(power, ModStands.THE_WORLD.getId()).applied()
                    && !CheapTrickManager.isCarrier(player), "Legacy extraction left the rider behind");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_commands")
    public static void commandsRemoveTheRider(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer player = scene.player(profile("CTCommands"), 0);
            for (String command : List.of("cheaptrick clear", "jojo_ripples stand remove @s",
                    "jojo_ripples stand give @s jojo_ripples:star_platinum true",
                    "jojo_ripples stand random @s true")) {
                PowerClass.STAND.attachGet(player).setStand(null);
                scene.seedCarrier(player);
                scene.run(player, command);
                scene.assertCleared(player, command);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_given_by_command")
    public static void theStandCommandsCountWhoeverGetsIt(GameTestHelper helper) {
        String give = "jojo_ripples stand give %s cheaptrickaddon:cheap_trick";
        String given = "rotp.commands.stand.give.success.single";
        String held = "rotp.commands.stand.give.failed.held";
        ModConfigSpec.ConfigValue<List<? extends String>> heldBack = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "playerArrowPoolBlacklist"));
        List<? extends String> heldBackBefore = heldBack.get();
        GameProfile profile = profile("CTGiven");
        try (Scene scene = new Scene(helper)) {
            ServerPlayer player = scene.player(profile, 0);
            ServerPlayer other = scene.player(profile("CTGivenOther"), 2);
            helper.assertValueEqual(scene.answer(player, give.formatted("@s")), new Answer(1, List.of(given)), "the gift");
            helper.assertTrue(CheapTrickManager.isCarrier(player), "The gift did not arrive");
            helper.assertValueEqual(scene.answer(player, give.formatted("@s")),
                    new Answer(0, List.of("rotp.commands.stand.give.failed.single")), "a gift of what they have");
            helper.assertValueEqual(scene.answer(other, give.formatted("@s")), new Answer(0, List.of(held)), "a gift of what another has");
            helper.assertTrue(scene.data.isCarrier(player.getUUID()) && !CheapTrickManager.isCarrier(other), "A refused gift arrived");

            CheapTrickManager.assign(scene.server, null);
            helper.assertValueEqual(scene.answer(player, give.formatted("@a[distance=..20]")),
                    new Answer(1, List.of(held, "rotp.commands.stand.give.success.multiple")), "a gift for two");
            helper.assertTrue(CheapTrickManager.isCarrier(player) != CheapTrickManager.isCarrier(other), "Not one of the two has it");

            CheapTrickManager.assign(scene.server, null);
            Cow cow = scene.mob(EntityType.COW, 3);
            helper.assertValueEqual(scene.answer(player, give.formatted(cow.getStringUUID())).count(), 0, "a gift for a cow");
            helper.assertTrue(!scene.data.hasCarrier(), "A cow was given it");

            heldBack.set(List.of());
            PlayerStandAssignmentConfig.addAssignedStand(profile, CheapTrickAddon.CHEAP_TRICK.getId());
            for (String command : List.of("jojo_ripples stand random @s", "jojo_ripples stand random @s true")) {
                // while it is in the world nobody draws it, not even whoever has it
                CheapTrickManager.assign(scene.server, null);
                helper.assertValueEqual(scene.answer(player, command),
                        new Answer(1, List.of("rotp.commands.stand.give.random.success.single")), command);
                helper.assertTrue(CheapTrickManager.isCarrier(player), command + " did not arrive");
            }
            CheapTrickManager.assign(scene.server, other);
            helper.assertValueEqual(scene.answer(player, "jojo_ripples stand random @s").count(), 0, "a draw of what another has");
        }
        finally {
            PlayerStandAssignmentConfig.clearAssignedStands(profile);
            heldBack.set(heldBackBefore);
        }
        helper.succeed();
    }

    // A world that is played alone is loaded by its host under another name; a game test server has no host of its own.
    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_host_renamed")
    public static void itStaysWithTheHostUnderAnotherName(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer before = scene.player(profile("CTHostBefore"), 0);
            CheapTrickManager.assign(scene.server, before);
            scene.askLook(before, ORIGINAL_LOOK);
            CompoundTag world = before.saveWithoutId(new CompoundTag());
            scene.disconnect(before);

            ServerPlayer host = scene.player(profile("CTHostNow"), 0);
            StandUniqueness.hostGoesOn(host, world);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(host));
            helper.assertTrue(scene.data.isCarrier(host.getUUID()) && CheapTrickManager.isCarrier(host)
                            && CheapTrickManager.getOnlineCarrier(scene.server) == host,
                    "Cheap Trick is still with the name the host had before: " + scene.data.getCarrierName());
            helper.assertTrue(scene.data.getLook().equals(ORIGINAL_LOOK) && scene.data.getTransfers() == 0
                    && scene.data.getCarrierName().equals("CTHostNow"), "It is not as it was on them");

            scene.data.setLoose(CheapTrickHunt.tornFrom(Place.of(host), host, null, CheapTrickManager.now(scene.server)));
            world = host.saveWithoutId(new CompoundTag());
            scene.disconnect(host);
            ServerPlayer again = scene.player(profile("CTHostAgain"), 0);
            StandUniqueness.hostGoesOn(again, world);
            helper.assertTrue(scene.data.loose() != null && scene.data.loose().prey().equals(again.getUUID()),
                    "Loose, it is after the name the host had before");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_tools")
    public static void allRemovalItemsWorkWithOnlyARider(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer player = scene.player(profile("CTTools"), 0);
            for (var tool : List.of(ModItems.STAND_REMOVER, ModItems.STAND_REMOVER_ONE_TIME,
                    ModItems.STAND_FULL_CLEAR, ModItems.STAND_FULL_CLEAR_ONE_TIME,
                    ModItems.STAND_EJECT, ModItems.STAND_EJECT_ONE_TIME)) {
                scene.seedCarrier(player);
                player.getInventory().clearContent();
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool.get()));
                helper.assertTrue(tool.get().use(scene.level, player, InteractionHand.MAIN_HAND).getResult().consumesAction(),
                        "Item failed: " + tool.getId());
                scene.assertCleared(player, tool.getId().toString());
                if (tool == ModItems.STAND_EJECT || tool == ModItems.STAND_EJECT_ONE_TIME) {
                    helper.assertTrue(player.getInventory().items.stream().anyMatch(stack -> stack.is(ModItems.STAND_DISC.get())
                            && StandDiscItem.isPutOut(stack)
                            && StandDiscItem.getStandInstance(stack).getStandType() == CheapTrickAddon.CHEAP_TRICK.get()),
                            "Missing ejected Cheap Trick disc");
                    player.getInventory().items.stream().filter(StandDiscItem::isPutOut)
                            .forEach(stack -> StandDiscItem.takePutOut(player, stack));
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_disc")
    public static void commandDiscAndDispenserClearOnlyOnSuccess(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer player = scene.player(profile("CTDisc"), 0);
            scene.seedCarrier(player);
            StandPower power = StandPower.get(player);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.STAND_DISC.get()));
            ModItems.STAND_DISC.get().use(scene.level, player, InteractionHand.MAIN_HAND);
            helper.assertTrue(CheapTrickManager.isCarrier(player), "A refused disc cleared the rider");
            player.getInventory().clearContent();
            scene.run(player, "standdisc give @s jojo_ripples:star_platinum");
            ModItems.STAND_DISC.get().use(scene.level, player, InteractionHand.MAIN_HAND);
            scene.assertCleared(player, "command disc");
            helper.assertTrue(power.getPowerType() == ModStands.STAR_PLATINUM.get(), "Disc failed to grant the new Stand");
            player.setItemInHand(InteractionHand.MAIN_HAND, StandDiscItem.withStand(new StandInstance(CheapTrickAddon.CHEAP_TRICK.get())));
            ModItems.STAND_DISC.get().use(scene.level, player, InteractionHand.MAIN_HAND);
            helper.assertTrue(CheapTrickManager.isCarrier(player) && power.getPowerType() == ModStands.STAR_PLATINUM.get(),
                    "A rider disc displaced the host's own Stand");
            player.setItemInHand(InteractionHand.MAIN_HAND, StandDiscItem.withStand(new StandInstance(ModStands.THE_WORLD.get())));
            ModItems.STAND_DISC.get().use(scene.level, player, InteractionHand.MAIN_HAND);
            scene.assertCleared(player, "disc swap");
            power.setStand(null);
            scene.seedCarrier(player);
            helper.assertTrue(StandDiscItem.giveStandFromDisc(player, StandDiscItem.withStand(new StandInstance(ModStands.THE_WORLD.get()))),
                    "Dispenser insertion failed");
            scene.assertCleared(player, "dispenser");

            CheapTrickManager.assign(scene.server, player);
            var context = new StandPowerTransitions.TransitionContext(
                    ResourceLocation.fromNamespaceAndPath("rotp_tempdisc", "temporary_disc"), player);
            var loan = StandPowerTransitions.beginTemporaryLoan(power, new StandInstance(ModStands.STAR_PLATINUM.get()), context);
            helper.assertTrue(loan.applied() && !CheapTrickManager.isCarrier(player), "Temporary disc left the rider");
            helper.assertTrue(StandPowerTransitions.restoreTemporaryLoan(power, loan.token(), context).applied()
                    && power.getPowerType() == ModStands.THE_WORLD.get(), "The loan did not restore the host's Stand");
            scene.assertCleared(player, "loan return");

            player.setGameMode(GameType.CREATIVE);
            CheapTrickManager.assign(scene.server, player);
            player.setItemInHand(InteractionHand.MAIN_HAND, StandDiscItem.withStand(new StandInstance(ModStands.STAR_PLATINUM.get())));
            ModItems.STAND_DISC.get().use(scene.level, player, InteractionHand.MAIN_HAND);
            scene.assertCleared(player, "creative disc");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_talk")
    public static void itTalksToItsCarrierAndWhispersToSomebodyElse(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTTalkCarrier"), 0);
            ServerPlayer other = scene.player(profile("CTTalkOther"), 6);
            CheapTrickManager.assign(scene.server, carrier);
            CheapTrickChat.resetAll();
            scene.saidTo(carrier);
            scene.saidTo(other);

            long now = CheapTrickManager.now(scene.server);
            CheapTrickChat.tickPhrases(scene.server, carrier, now);
            helper.assertTrue(scene.saidTo(carrier).isEmpty(), "It spoke in the moment it got on the back");
            now += 20L * CheapTrickConfig.phraseMaxSeconds();
            CheapTrickChat.tickPhrases(scene.server, carrier, now);
            List<String> spoken = scene.saidTo(carrier);
            helper.assertTrue(spoken.size() == 1 && CheapTrickPhrases.all().contains(spoken.getFirst()),
                    "The carrier heard " + spoken + " instead of one of its lines");
            helper.assertTrue(scene.saidTo(other).isEmpty(), "Somebody else heard the line for the carrier");

            List<String> whispered = List.of();
            // The chance to whisper is 0.6 at each try.
            for (int tries = 0; tries < 60 && whispered.isEmpty(); tries++) {
                now += 1200L * CheapTrickConfig.whisperMaxMinutes();
                CheapTrickChat.tickWhispers(scene.server, carrier, now);
                whispered = scene.saidTo(other);
            }
            helper.assertTrue(whispered.size() == 1 && CheapTrickWhispers.all().contains(whispered.getFirst()),
                    "The other player heard " + whispered + " instead of one whisper");
            helper.assertTrue(scene.saidTo(carrier).isEmpty(), "The carrier heard the whisper about themselves");
        }
        finally {
            CheapTrickChat.resetAll();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_old_save")
    public static void aWorldSavedByAnEarlierVersionHasItOnTheSameBack(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            GameProfile profile = profile("CTOldSave");
            UUID revoked = UUID.randomUUID();
            long deadline = CheapTrickManager.now(scene.server) + 40;
            // As the versions up to R778 wrote it.
            CompoundTag saved = new CompoundTag();
            saved.putUUID("Carrier", profile.getId());
            saved.putString("CarrierName", profile.getName());
            saved.putString("Look", ORIGINAL_LOOK.orElseThrow().toString());
            saved.putLong("Transfers", 7);
            saved.putLong("GraceUntil", deadline);
            ListTag revocations = new ListTag();
            revocations.add(NbtUtils.createUUID(revoked));
            saved.put("RevokedMirrors", revocations);
            CheapTrickData loaded = CheapTrickData.load(saved, scene.level.registryAccess());
            scene.storage.set(CheapTrickData.NAME, loaded);

            ServerPlayer carrier = scene.player(profile, 0);
            helper.assertTrue(CheapTrickManager.getOnlineCarrier(scene.server) == carrier
                            && carrier.getData(CheapTrickAddon.RIDER) == deadline,
                    "Cheap Trick is not on the back of the player who carried it");
            helper.assertTrue(loaded.getLook().equals(ORIGINAL_LOOK) && loaded.getTransfers() == 7
                            && loaded.getCarrierName().equals(profile.getName()) && loaded.isMirrorRevoked(revoked),
                    "The old save lost the look, the name, the count or a revocation");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_away_and_dead")
    public static void aCreatureCarriesItThroughAnUnloadedChunkAndNotThroughItsDeath(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Mob husk = scene.mob(EntityType.HUSK, 0);
            CheapTrickManager.assign(scene.server, husk);
            scene.data.setLook(ORIGINAL_LOOK);
            CompoundTag saved = new CompoundTag();
            helper.assertTrue(husk.save(saved), "The fixture's creature cannot be saved");
            husk.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            CheapTrickManager.settle(scene.server);
            helper.assertTrue(scene.data.isCarrier(husk.getUUID()) && CheapTrickManager.getOnlineCarrier(scene.server) == null,
                    "A creature in an unloaded chunk lost Cheap Trick");

            Mob back = (Mob) EntityType.create(saved, scene.level).orElseThrow();
            scene.mobs.add(back);
            helper.assertTrue(scene.level.addFreshEntity(back), "The fixture's creature did not come back");
            helper.assertTrue(CheapTrickManager.getOnlineCarrier(scene.server) == back && scene.data.getLook().equals(ORIGINAL_LOOK),
                    "The creature came back without Cheap Trick or its look");

            back.remove(Entity.RemovalReason.KILLED);
            CheapTrickManager.settle(scene.server);
            helper.assertTrue(!scene.data.hasCarrier() && !CheapTrickManager.isCarrier(back), "Cheap Trick is still on a dead creature");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_respawn")
    public static void itDiesWithACarrierWhoseBackNobodySawAndComesAlongOutOfTheEnd(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTRespawn"), 0);
            CheapTrickManager.assign(scene.server, carrier);
            ServerPlayer again = scene.respawn(carrier, true);
            helper.assertTrue(CheapTrickManager.getOnlineCarrier(scene.server) == again
                            && again.getData(CheapTrickAddon.RIDER)
                                    == CheapTrickManager.now(scene.server) + CheapTrickConfig.respawnGraceTicks(),
                    "Whoever came out of the End does not carry it any more, or without protection");
            scene.tick();
            Entity body = scene.level.getServer().overworld().getEntity(scene.data.body());
            helper.assertTrue(body != null, "setup: no body on the back");

            again.hurt(again.damageSources().starve(), Float.MAX_VALUE);
            helper.assertTrue(!again.isAlive(), "setup: the carrier is not dead");
            scene.tick();
            helper.assertTrue(!scene.data.exists() && body.isRemoved(), "It outlived a carrier whose back nobody saw");
            ServerPlayer reborn = scene.respawn(again, false);
            helper.assertTrue(!CheapTrickManager.isCarrier(reborn) && !scene.data.exists(), "It came back with the respawned player");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_mob_gaze")
    public static void wallBlocksMobGazeAndAnUnblockedGazeTransfers(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTMobCarrier"), 0);
            scene.seedCarrier(carrier);
            Cow cow = EntityType.COW.create(scene.level);
            Villager observer = EntityType.VILLAGER.create(scene.level);
            helper.assertTrue(cow != null && observer != null, "Could not create the mob observers");
            Vec3 observerFeet = scene.origin.add(0, 0, -4);
            for (Mob mob : List.of(cow, observer)) {
                mob.setNoGravity(true);
                mob.moveTo(observerFeet.x, observerFeet.y, observerFeet.z, 0, 0);
                mob.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
            }
            try {
                helper.assertTrue(scene.level.addFreshEntity(cow), "Could not spawn the cow");
                ServerEvents.checkGaze(scene.server, carrier);
                helper.assertTrue(carrier.isAlive() && CheapTrickManager.isCarrier(carrier),
                        "A cow's look at the back killed the carrier");
            }
            finally {
                cow.discard();
            }

            BlockPos wall = BlockPos.containing(scene.origin.add(0, 1, -2));
            BlockState previousBlock = scene.level.getBlockState(wall);
            try {
                helper.assertTrue(scene.level.addFreshEntity(observer), "Could not spawn the mob observer");
                scene.level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                ServerEvents.checkGaze(scene.server, carrier);
                helper.assertTrue(carrier.isAlive(), "A solid wall did not block the mob's back gaze");

                scene.level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
                ServerEvents.checkGaze(scene.server, carrier);
                helper.assertTrue(!carrier.isAlive(), "The mob's unblocked back gaze did not kill the carrier");
                scene.fly(40);
                helper.assertTrue(scene.data.isCarrier(observer.getUUID()) && scene.data.getTransfers() == 1
                                && CheapTrickManager.getOnlineCarrier(scene.server) == observer
                                && !CheapTrickManager.isCarrier(carrier),
                        "A mob gaze did not move the rider to the living observer");
                var extraction = StandPowerTransitions.extract(StandPower.get(observer), CheapTrickAddon.CHEAP_TRICK.getId());
                helper.assertTrue(extraction.applied() && extraction.previous().orElseThrow().getStandType() == CheapTrickAddon.CHEAP_TRICK.get()
                        && !CheapTrickManager.isCarrier(observer), "Empty-slot extraction did not free the mob");
            }
            finally {
                observer.discard();
                scene.level.setBlockAndUpdate(wall, previousBlock);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_player_gaze")
    public static void playerGazeTransfersTheCurseAndPreservesTheRecipientsStand(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTPlayerCarrier"), 0);
            ServerPlayer observer = scene.player(profile("CTPlayerObserver"), -4);
            scene.seedCarrier(carrier);
            StandPower observerPower = PowerClass.STAND.attachGet(observer);
            helper.assertTrue(StandPowerTransitions.insert(observerPower, new StandInstance(ModStands.THE_WORLD.get())).applied(),
                    "Could not give the observer a different Stand before transfer");
            StandInstance otherStand = observerPower.getStandInstance().orElseThrow();
            observer.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());

            boolean[] curseDeath = {false};
            Consumer<LivingDeathEvent> witness = event -> {
                if (event.getEntity() == carrier && event.getSource().is(CheapTrickDamage.CURSE)) {
                    curseDeath[0] = true;
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, LivingDeathEvent.class, witness);
            try {
                ServerEvents.checkGaze(scene.server, carrier);
            }
            finally {
                NeoForge.EVENT_BUS.unregister(witness);
            }

            helper.assertTrue(!scene.data.hasCarrier(), "It was on the observer's back before it had flown there");
            scene.fly(40);
            helper.assertTrue(scene.data.isCarrier(observer.getUUID()) && scene.data.getTransfers() == 1,
                    "Player gaze did not transfer the world carrier exactly once");
            helper.assertTrue(curseDeath[0] && !carrier.isAlive(), "The former carrier did not die to curse damage");
            helper.assertTrue(!PowerClass.STAND.attachGet(carrier).hasPower(),
                    "The former carrier kept the Cheap Trick attachment after transfer");
            CheapTrickManager.reconcilePlayer(scene.server, observer);
            helper.assertTrue(observer.isAlive() && observerPower.getStandInstance().orElse(null) == otherStand,
                    "The recipient's original Stand was replaced while carrying Cheap Trick");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_turning")
    public static void aCarrierThatTurnsGoesOnWithCheapTrickOnItsBack(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            Mob husk = scene.mob(EntityType.HUSK, 0);
            CheapTrickManager.assign(scene.server, husk);
            scene.data.setLook(ORIGINAL_LOOK);
            long protectedUntil = scene.data.getGraceUntil();
            // A mod's own turn, without the game's event.
            Mob zombie = husk.convertTo(EntityType.ZOMBIE, true);
            scene.mobs.add(zombie);
            scene.assertCarriedOnlyBy(zombie, husk, protectedUntil);

            Mob pig = scene.mob(EntityType.PIG, 2);
            CheapTrickManager.assign(scene.server, pig);
            scene.data.setLook(ORIGINAL_LOOK);
            // The game tells of this turn before the new body is in the level.
            pig.thunderHit(scene.level, EntityType.LIGHTNING_BOLT.create(scene.level));
            List<ZombifiedPiglin> piglins = scene.level.getEntitiesOfClass(ZombifiedPiglin.class,
                    pig.getBoundingBox().inflate(1));
            helper.assertTrue(piglins.size() == 1, "The fixture's pig became " + piglins);
            scene.mobs.add(piglins.getFirst());
            scene.assertCarriedOnlyBy(piglins.getFirst(), pig, protectedUntil);
        }
        helper.succeed();
    }

    // Our record goes back with the whole world.
    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_turned_world", timeoutTicks = 40)
    public static void theWorldGoesBackBehindATurnAndCheapTrickIsOnTheOldBack(GameTestHelper helper) {
        turnTakenBack(helper, WholeWorldRequest.of(CheapTrickAddon.id("gametest_world"), null));
    }

    // Our record stays as it is, as with Mandom.
    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_turned_square", timeoutTicks = 40)
    public static void aPlaceGoesBackBehindATurnAndCheapTrickIsOnTheOldBack(GameTestHelper helper) {
        turnTakenBack(helper, WholeWorldRequest.of(CheapTrickAddon.id("gametest_square"), null, new WholeWorldRequest.Square(
                helper.getLevel().dimension(), new ChunkPos(helper.absolutePos(BlockPos.ZERO)), 1)));
    }

    private static void turnTakenBack(GameTestHelper helper, WholeWorldRequest request) {
        Scene scene = new Scene(helper);
        List<WholeWorldSession> marks = new ArrayList<>();
        Runnable end = () -> {
            marks.forEach(WholeWorldSession::close);
            scene.close();
        };
        Mob husk = scene.mob(EntityType.HUSK, 0);
        husk.setNoAi(true);
        CheapTrickManager.assign(scene.server, husk);
        scene.data.setLook(ORIGINAL_LOOK);
        guarded(end, () -> {
            var mark = WorldHistory.openWholeWorld(scene.server, request);
            helper.assertTrue(mark.opened(), "The fixture's mark was refused: " + mark.refusal());
            marks.add(mark.session());
        });
        Mob[] zombie = new Mob[1];
        helper.runAfterDelay(2, () -> guarded(end, () -> {
            zombie[0] = husk.convertTo(EntityType.ZOMBIE, true);
            scene.mobs.add(zombie[0]);
            helper.assertTrue(scene.data.isCarrier(zombie[0].getUUID()), "The turn left Cheap Trick behind");
        }));
        helper.runAfterDelay(4, () -> guarded(end, () -> helper.assertTrue(WorldHistory.runAtSafePoint(scene.server,
                () -> marks.getFirst().prepareRewind(RewindRequest.EVERYTHING).run()), "The rewind was not taken")));
        helper.runAfterDelay(7, () -> guarded(end, () -> {
            CheapTrickData now = CheapTrickData.get(scene.server);
            var back = scene.level.getEntity(husk.getUUID());
            helper.assertTrue(back instanceof Mob && scene.level.getEntity(zombie[0].getUUID()) == null, "The fixture's turn is not taken back");
            scene.mobs.add((Mob) back);
            helper.assertTrue(now.isCarrier(back.getUUID()) && CheapTrickManager.getOnlineCarrier(scene.server) == back
                    && now.getLook().equals(ORIGINAL_LOOK), "Cheap Trick is not on the old back as it was: " + now.getCarrierName());
            end.run();
            helper.succeed();
        }));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_players_world", timeoutTicks = 60)
    public static void theWorldGoesBackAndThePlayerWhoHadItThenHasItAgain(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer host = scene.player(profile("CTLoopHost"), 0);
        // The wound does nothing to them.
        host.setGameMode(GameType.CREATIVE);
        ServerPlayer witness = scene.player(profile("CTLoopWitness"), -4);
        CheapTrickManager.assign(scene.server, host);
        playersTakenBack(scene, witness, () -> {
            witness.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());
            CheapTrickManager.protect(scene.server, host, 0);
        }, () -> {
            CheapTrickData now = CheapTrickData.get(scene.server);
            ServerPlayer hostNow = scene.again(host);
            ServerPlayer witnessNow = scene.again(witness);
            helper.assertTrue(now.isCarrier(host.getUUID()), "setup: the record did not go back: " + now.getCarrierName());
            helper.assertTrue(CheapTricks.host(scene.server) == hostNow && scene.body().host() == hostNow,
                    "The record names the player who had it, and nobody finds it on them");
            helper.assertTrue(host.getUUID().equals(scene.lastSentCarrier(witnessNow)), "The clients draw it on somebody else");
            helper.assertTrue(!CheapTricks.isCarriedBy(witnessNow) && CheapTricks.takeDisc(witnessNow).isEmpty()
                    && now.isCarrier(host.getUUID()), "Whoever had it in the time that is gone still gives a disc of it");
            ItemStack disc = CheapTricks.takeDisc(hostNow);
            boolean once = !disc.isEmpty() && CheapTricks.takeDisc(hostNow).isEmpty() && !now.exists();
            StandDiscItem.takePutOut(hostNow, disc);
            helper.assertTrue(once, "Its disc is not to be had from its host, or more than once");
        });
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_given_in_vain", timeoutTicks = 60)
    public static void theWorldGoesBackBehindTheGiftAndThePlayerHasItNoMore(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer player = scene.player(profile("CTLoopGift"), 0);
        playersTakenBack(scene, player, () -> CheapTrickManager.assign(scene.server, player), () -> {
            ServerPlayer playerNow = scene.again(player);
            helper.assertTrue(!CheapTrickData.get(scene.server).exists(), "setup: the record did not go back");
            helper.assertTrue(!CheapTricks.isCarriedBy(playerNow) && CheapTricks.takeDisc(playerNow).isEmpty(),
                    "It is nowhere, and the player still carries it or gives a disc of it");
            helper.assertTrue(scene.lastSentCarrier(playerNow) == null, "The clients still draw it");
        });
    }

    /** As Bites the Dust does it: the players are put back first, and only after them the world's records. */
    private static void playersTakenBack(Scene scene, ServerPlayer hostAtTheEnd, Runnable inTheLoop, Runnable after) {
        GameTestHelper helper = scene.helper;
        List<WholeWorldSession> marks = new ArrayList<>();
        Runnable end = () -> {
            marks.forEach(WholeWorldSession::close);
            scene.close();
        };
        guarded(end, () -> {
            var mark = WorldHistory.openWholeWorld(scene.server, WholeWorldRequest.of(CheapTrickAddon.id("gametest_players"), null));
            helper.assertTrue(mark.opened(), "setup: the mark was refused: " + mark.refusal());
            marks.add(mark.session());
        });
        helper.runAfterDelay(2, () -> guarded(end, inTheLoop));
        helper.runAfterDelay(30, () -> guarded(end, () -> {
            helper.assertTrue(CheapTricks.host(scene.server) == hostAtTheEnd, "setup: it did not go over: "
                    + scene.data.getCarrierName() + ", " + scene.data.loose());
            helper.assertTrue(WorldHistory.runAtSafePoint(scene.server,
                    () -> marks.getFirst().prepareRewind(RewindRequest.EVERYTHING).run()), "setup: the rewind was not taken");
        }));
        helper.runAfterDelay(33, () -> guarded(end, () -> {
            after.run();
            end.run();
            helper.succeed();
        }));
    }

    static void guarded(Runnable end, Runnable step) {
        try {
            step.run();
        }
        catch (RuntimeException | Error failure) {
            end.run();
            throw failure;
        }
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_dispel_range")
    public static void rangeDispelClearsTheCurseAndRestoresOnlyForcedAggression(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTRangeCarrier"), 0);
            ServerPlayer actor = scene.player(profile("CTRangeDispel"), 8);
            ServerPlayer natural = scene.player(profile("CTNaturalTarget"), 4);
            scene.seedCarrier(carrier);

            Mob redirected = scene.mob(EntityType.ZOMBIE, 1);
            Mob alreadyHostile = scene.mob(EntityType.ZOMBIE, 2);
            Mob retargeted = scene.mob(EntityType.ZOMBIE, 3);
            Mob reaffirmed = scene.mob(EntityType.ZOMBIE, 5);
            var piglin = scene.mob(EntityType.PIGLIN, 4);
            var wolf = scene.mob(EntityType.WOLF, 6);
            wolf.setTarget(natural);
            wolf.setPersistentAngerTarget(natural.getUUID());
            wolf.setRemainingPersistentAngerTime(84);
            var brain = piglin.getBrain();
            redirected.setTarget(natural);
            alreadyHostile.setTarget(carrier);
            brain.setMemory(MemoryModuleType.ATTACK_TARGET, natural);
            brain.setMemory(MemoryModuleType.AVOID_TARGET, actor);
            brain.setMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE, 12L);
            brain.setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, natural.getUUID(), 120L);

            MobAggression.tick(scene.server, carrier);
            MobAggression.tick(scene.server, carrier);
            helper.assertTrue(redirected.getTarget() == carrier && retargeted.getTarget() == carrier
                            && reaffirmed.getTarget() == carrier && wolf.getTarget() == carrier
                            && carrier.getUUID().equals(wolf.getPersistentAngerTarget())
                            && piglin.getTarget() == carrier && brain.getMemory(MemoryModuleType.AVOID_TARGET).isEmpty()
                            && brain.getMemory(MemoryModuleType.ANGRY_AT).orElseThrow().equals(carrier.getUUID()),
                    "Fixture did not install Cheap Trick's forced hostility");
            retargeted.setTarget(actor);
            reaffirmed.setTarget(carrier);

            float health = carrier.getHealth();
            StandNullificationEvent.post(actor, carrier.position(), 2, DISPEL);
            helper.assertTrue(scene.data.getCarrier() == null && !StandPower.get(carrier).hasPower()
                            && carrier.isAlive() && carrier.getHealth() == health && scene.data.getTransfers() == 0,
                    "Range dispel did not safely clear the carrier and its Cheap Trick mirror");
            helper.assertTrue(redirected.getTarget() == natural && alreadyHostile.getTarget() == carrier
                            && retargeted.getTarget() == actor,
                    "Range dispel did not restore only Cheap Trick's still-owned mob targets");
            helper.assertTrue(reaffirmed.getTarget() == carrier,
                    "Range dispel cleared a target independently reaffirmed after the curse");
            helper.assertTrue(wolf.getTarget() == natural && natural.getUUID().equals(wolf.getPersistentAngerTarget())
                            && wolf.getRemainingPersistentAngerTime() == 84,
                    "Range dispel did not restore the wolf's independent anger and timer");
            helper.assertTrue(piglin.getTarget() == natural && brain.getMemory(MemoryModuleType.AVOID_TARGET).orElse(null) == actor
                            && brain.getMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE).orElse(-1L) == 12L
                            && brain.getMemory(MemoryModuleType.ANGRY_AT).orElseThrow().equals(natural.getUUID())
                            && brain.getTimeUntilExpiry(MemoryModuleType.ANGRY_AT) == 120L,
                    "Range dispel did not restore the piglin's own brain targets and timed anger");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_dispel_contact")
    public static void contactDispelClearsOnlyTheListedCarrier(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTContactCarrier"), 0);
            ServerPlayer bystander = scene.player(profile("CTContactOverlap"), 0);
            ServerPlayer actor = scene.player(profile("CTContactDispel"), 8);
            scene.seedCarrier(carrier);
            helper.assertTrue(carrier.getBoundingBox().intersects(bystander.getBoundingBox()),
                    "Contact fixture did not overlap both bodies");

            StandNullificationEvent.postContact(actor, List.of(bystander), DISPEL);
            helper.assertTrue(scene.data.isCarrier(carrier.getUUID()), "Contact dispel cleared an unlisted carrier");
            float health = carrier.getHealth();
            StandNullificationEvent.postContact(actor, List.of(carrier), DISPEL);
            helper.assertTrue(scene.data.getCarrier() == null && !StandPower.get(carrier).hasPower()
                            && carrier.getHealth() == health && carrier.isAlive(),
                    "Contact dispel did not safely clear the listed carrier");
        }
        helper.succeed();
    }

    @GameTestGenerator
    public static List<TestFunction> selectedTargetDispelTests() {
        Method postTarget;
        try {
            postTarget = StandNullificationEvent.class.getMethod("postStandTarget",
                    LivingEntity.class, LivingEntity.class, ResourceLocation.class);
        }
        catch (NoSuchMethodException oldCorePin) {
            return List.of();
        }
        return List.of(new TestFunction("cheaptrick_dispel_target", "targetdispelclearsexternalcursefromprotectedcarrier",
                CheapTrickAddon.MOD_ID + ":empty", 100, 0, true, helper -> targetDispel(helper, postTarget)));
    }

    private static void targetDispel(GameTestHelper helper, Method postTarget) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTTargetCarrier"), 0);
            ServerPlayer bystander = scene.player(profile("CTTargetOverlap"), 0);
            ServerPlayer actor = scene.player(profile("CTTargetDispel"), 8);
            StandPower carrierPower = PowerClass.STAND.attachGet(carrier);
            helper.assertTrue(StandPowerTransitions.insert(carrierPower, new StandInstance(ModStands.THE_WORLD.get())).applied(),
                    "Could not give the target an independent Stand");
            StandInstance ownStand = carrierPower.getStandInstance().orElseThrow();
            scene.data.setCarrier(carrier.getUUID(), carrier.getGameProfile().getName(), true);
            CheapTrickManager.restoreHost(scene.server, carrier);
            helper.assertTrue(carrier.getBoundingBox().intersects(bystander.getBoundingBox()),
                    "Target fixture did not overlap both bodies");

            invokeTargetDispel(postTarget, actor, bystander);
            helper.assertTrue(scene.data.isCarrier(carrier.getUUID()), "Target dispel cleared an unselected carrier");
            float health = carrier.getHealth();
            invokeTargetDispel(postTarget, actor, carrier);
            helper.assertTrue(scene.data.getCarrier() == null, "Target dispel did not clear the protected carrier's external curse");
            helper.assertTrue(carrier.isAlive() && carrier.getHealth() == health && scene.data.getTransfers() == 1
                            && carrierPower.getStandInstance().orElse(null) == ownStand,
                    "Target dispel changed the carrier's own Stand, health, or previous transfer");
        }
        helper.succeed();
    }

    private static void invokeTargetDispel(Method api, LivingEntity caster, LivingEntity target) {
        try {
            api.invoke(null, caster, target, DISPEL);
        }
        catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not exercise the core selected-target entry point", failure);
        }
    }

    static GameProfile profile(String name) {
        return new GameProfile(UUID.randomUUID(), name);
    }

    /** @param said the keys of the lines */
    record Answer(int count, List<String> said) {}

    // Each synchronous batch owns a fresh carrier record, including revocations and counters.
    static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final MinecraftServer server;
        final Vec3 origin;
        private final DimensionDataStorage storage;
        private final CheapTrickData previousData;
        final CheapTrickData data = new CheapTrickData();
        private final Map<ServerPlayer, EmbeddedChannel> channels = new LinkedHashMap<>();
        final List<Mob> mobs = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            server = level.getServer();
            BlockPos base = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(base);
            origin = new Vec3(chunk.getMiddleBlockX() + 0.5, base.getY() + 16, chunk.getMiddleBlockZ() + 0.5);
            storage = server.overworld().getDataStorage();
            previousData = CheapTrickData.get(server);
            storage.set(CheapTrickData.NAME, data);
        }

        ServerPlayer player(GameProfile profile, double zOffset) {
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            ServerPlayer player = new ServerPlayer(server, level, profile, cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            channels.put(player, new EmbeddedChannel(connection));
            NetworkRegistry.configureMockConnection(connection);
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            if (player.level() != level) {
                player.teleportTo(level, origin.x, origin.y, origin.z + zOffset, 0, 0);
            }
            // A player who has just joined takes no damage for 60 ticks.
            for (int tick = 0; tick <= 60; tick++) {
                player.tick();
            }
            player.moveTo(origin.x, origin.y, origin.z + zOffset, 0, 0);
            player.setYHeadRot(0);
            player.setYBodyRot(0);
            helper.assertTrue(CheapTrickManager.isOnline(player), "The mock player is not online");
            return player;
        }

        /** In the order in which they joined. */
        List<ServerPlayer> players() {
            return List.copyOf(channels.keySet());
        }

        <M extends Mob> M mob(EntityType<M> type, double xOffset) {
            M mob = type.create(level);
            helper.assertTrue(mob != null, "Could not create the hostility fixture mob");
            mob.setNoGravity(true);
            mob.moveTo(origin.x + xOffset, origin.y, origin.z, 0, 0);
            mobs.add(mob);
            helper.assertTrue(level.addFreshEntity(mob), "Could not spawn the hostility fixture mob");
            return mob;
        }

        /** The end of a server tick, which alone moves Cheap Trick and its body. */
        void tick() {
            ServerEvents.onServerTick(new ServerTickEvent.Post(() -> true, server));
        }

        /** On nobody's back, at this place, hanging there, with this one as its only prey. */
        void loose(Vec3 at, float health, LivingEntity prey) {
            data.setLoose(new CheapTrickData.Loose(new CheapTrickData.Place(level.dimension(), at), health, prey.getUUID(),
                    null, null, CheapTrickManager.now(server)));
        }

        /** So many ticks of the loose body and of the server, or until somebody carries it. */
        void fly(int ticks) {
            tick();
            for (int i = 0; i < ticks && data.loose() != null; i++) {
                body().tick();
                tick();
            }
        }

        /** The body, of which there may be only one. */
        CheapTrickEntity body() {
            List<CheapTrickEntity> bodies = level.getEntitiesOfClass(CheapTrickEntity.class, new AABB(origin, origin).inflate(64));
            helper.assertTrue(bodies.size() == 1, "Bodies of Cheap Trick: " + bodies);
            return bodies.getFirst();
        }

        Vec3 back() {
            return origin.add(0, 1.125, -0.125);
        }

        void seedCarrier(ServerPlayer player) {
            data.setCarrier(player.getUUID(), player.getGameProfile().getName(), false);
            CheapTrickManager.reconcilePlayer(server, player);
            helper.assertTrue(!PowerClass.STAND.attachGet(player).hasPower() && CheapTrickManager.isCarrier(player),
                    "Could not restore the seeded carrier's Cheap Trick attachment");
        }

        /** The request as the player's client sends it, through its codec and the registered handler. */
        void askLook(ServerPlayer player, Optional<ResourceLocation> look) {
            FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
            LookPacket.CODEC.encode(wire, new LookPacket(look));
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(LookPacket.CODEC.decode(wire)));
        }

        /** What the player's client was told of the carrier since the last call, read back through the codec. */
        List<CarrierPacket> sentCarriers(ServerPlayer player) {
            EmbeddedChannel channel = channels.get(player);
            channel.runPendingTasks();
            List<CarrierPacket> told = new ArrayList<>();
            for (Object sent = channel.readOutbound(); sent != null; sent = channel.readOutbound()) {
                if (sent instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof CarrierPacket packet) {
                    FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
                    CarrierPacket.CODEC.encode(wire, packet);
                    told.add(CarrierPacket.CODEC.decode(wire));
                }
            }
            return told;
        }

        /** On whose back the player's client draws it; null: on nobody's. */
        UUID lastSentCarrier(ServerPlayer player) {
            List<CarrierPacket> told = sentCarriers(player);
            helper.assertTrue(!told.isEmpty(), "setup: the client was told nothing");
            return told.getLast().carrier();
        }

        /** The keys of what Cheap Trick said to the player since the last call. */
        List<String> saidTo(ServerPlayer player) {
            EmbeddedChannel channel = channels.get(player);
            channel.runPendingTasks();
            List<String> keys = new ArrayList<>();
            for (Object sent = channel.readOutbound(); sent != null; sent = channel.readOutbound()) {
                if (sent instanceof ClientboundSystemChatPacket chat
                        && chat.content().getContents() instanceof TranslatableContents line
                        && line.getKey().equals("cheaptrickaddon.chat.line")
                        && line.getArgs()[0] instanceof Component said
                        && said.getContents() instanceof TranslatableContents words) {
                    keys.add(words.getKey());
                }
            }
            return keys;
        }

        ServerPlayer respawn(ServerPlayer former, boolean outOfTheEnd) {
            ServerPlayer again = server.getPlayerList().respawn(former, outOfTheEnd,
                    outOfTheEnd ? Entity.RemovalReason.CHANGED_DIMENSION : Entity.RemovalReason.KILLED);
            again.connection.player = again;
            channels.put(again, channels.remove(former));
            for (int tick = 0; tick <= 60; tick++) {
                again.tick();
            }
            return again;
        }

        /** The player as they are in the world now: a rewind puts a new object in the place of the former one. */
        ServerPlayer again(ServerPlayer former) {
            ServerPlayer now = server.getPlayerList().getPlayer(former.getUUID());
            helper.assertTrue(now != null, "The player is gone from the server");
            channels.put(now, channels.remove(former));
            return now;
        }

        void run(ServerPlayer player, String command) {
            try {
                var source = server.createCommandSourceStack().withEntity(player).withLevel(level)
                        .withPermission(4).withSuppressedOutput();
                helper.assertTrue(server.getCommands().getDispatcher().execute(command, source) > 0, command);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) {
                throw new AssertionError(command, error);
            }
        }

        /** What the command did and what it said to whoever gave it. */
        Answer answer(ServerPlayer player, String command) {
            List<String> said = new ArrayList<>();
            CommandSource reader = new CommandSource() {
                @Override
                public void sendSystemMessage(Component message) {
                    said.add(keyOf(message));
                }

                @Override
                public boolean acceptsSuccess() {
                    return true;
                }

                @Override
                public boolean acceptsFailure() {
                    return true;
                }

                @Override
                public boolean shouldInformAdmins() {
                    return false;
                }
            };
            int[] count = new int[1];
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(reader).withEntity(player)
                    .withPosition(player.position()).withLevel(level).withPermission(4)
                    .withCallback((success, result) -> count[0] = result), command);
            return new Answer(count[0], said);
        }

        // a failure comes wrapped in an empty red line
        private static String keyOf(Component message) {
            return message.getContents() instanceof TranslatableContents line ? line.getKey()
                    : message.getSiblings().isEmpty() ? message.getString() : keyOf(message.getSiblings().getFirst());
        }

        void assertCarriedOnlyBy(Mob body, Mob former, long protectedUntil) {
            helper.assertTrue(former.isRemoved() && !CheapTrickManager.isCarrier(former), "The old body kept the rider");
            helper.assertTrue(data.isCarrier(body.getUUID()) && CheapTrickManager.getOnlineCarrier(server) == body,
                    "Cheap Trick is not on the new body: " + data.getCarrierName());
            helper.assertTrue(data.getLook().equals(ORIGINAL_LOOK) && data.getTransfers() == 0
                            && data.getGraceUntil() == protectedUntil && body.getData(CheapTrickAddon.RIDER) == protectedUntil,
                    "The turn changed its look or protection, or counted as a transfer");
        }

        void assertCleared(ServerPlayer player, String route) {
            CheapTrickManager.reconcilePlayer(server, player);
            helper.assertTrue(!data.hasCarrier() && !CheapTrickManager.isCarrier(player), route + " left the rider behind");
        }

        void disconnect(ServerPlayer player) {
            EmbeddedChannel channel = channels.remove(player);
            try {
                ServerPlayer now = server.getPlayerList().getPlayer(player.getUUID());
                if (now != null) {
                    server.getPlayerList().remove(now);
                }
            }
            finally {
                channel.finishAndReleaseAll();
            }
        }

        @Override
        public void close() {
            try {
                CheapTrickManager.assign(server, null);
                level.getEntitiesOfClass(CheapTrickEntity.class, new AABB(origin, origin).inflate(64)).forEach(Entity::discard);
                for (ServerPlayer player : channels.keySet().toArray(ServerPlayer[]::new)) {
                    try {
                        StandPower power = StandPower.get(player);
                        if (power != null && power.hasPower()) {
                            power.setStand(null);
                        }
                    }
                    finally {
                        disconnect(player);
                    }
                }
            }
            finally {
                mobs.forEach(Mob::discard);
                storage.set(CheapTrickData.NAME, previousData);
            }
        }
    }
}
