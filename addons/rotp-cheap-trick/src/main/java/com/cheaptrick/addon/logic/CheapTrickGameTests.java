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
import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.net.CheapTrickNetwork.CarrierPacket;
import com.cheaptrick.addon.net.CheapTrickNetwork.LookPacket;
import com.cheaptrick.addon.util.CheapTrickDamage;
import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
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
                        && StandUtil.standsForPlayerArrow().anyMatch(stand -> stand == type),
                "Cheap Trick is missing from the player arrow pool");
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
            helper.assertTrue(scene.data.isCarrier(observer.getUUID()) && scene.data.getLook().isEmpty()
                            && scene.sentCarriers(observer).equals(List.of(new CarrierPacket(observer.getUUID(), Optional.empty()))),
                    "The old carrier's look went over to the new one");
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

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_mob_gaze")
    public static void wallBlocksMobGazeAndAnUnblockedGazeTransfers(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTMobCarrier"), 0);
            scene.seedCarrier(carrier);
            Cow observer = EntityType.COW.create(scene.level);
            helper.assertTrue(observer != null, "Could not create the mob observer");
            Vec3 observerFeet = scene.origin.add(0, 0, -4);
            observer.setNoGravity(true);
            observer.moveTo(observerFeet.x, observerFeet.y, observerFeet.z, 0, 0);
            observer.lookAt(EntityAnchorArgument.Anchor.EYES, scene.back());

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
            StandNullificationEvent.post(carrier, carrier.position(), 2, DISPEL);
            helper.assertTrue(scene.data.isCarrier(carrier.getUUID()), "Range dispel cleared the caster's own curse");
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

    private static GameProfile profile(String name) {
        return new GameProfile(UUID.randomUUID(), name);
    }

    // Each synchronous batch owns a fresh carrier record, including revocations and counters.
    private static final class Scene implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final MinecraftServer server;
        private final Vec3 origin;
        private final DimensionDataStorage storage;
        private final CheapTrickData previousData;
        private final CheapTrickData data = new CheapTrickData();
        private final Map<ServerPlayer, EmbeddedChannel> channels = new LinkedHashMap<>();
        private final List<Mob> mobs = new ArrayList<>();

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
            player.moveTo(origin.x, origin.y, origin.z + zOffset, 0, 0);
            player.setYHeadRot(0);
            player.setYBodyRot(0);
            helper.assertTrue(CheapTrickManager.isOnline(player), "The mock player is not online");
            return player;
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

        void run(ServerPlayer player, String command) {
            try {
                var source = server.createCommandSourceStack().withEntity(player).withLevel(level)
                        .withPermission(4).withSuppressedOutput();
                helper.assertTrue(server.getCommands().getDispatcher().execute(command, source) > 0, command);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) {
                throw new AssertionError(command, error);
            }
        }

        void assertCleared(ServerPlayer player, String route) {
            CheapTrickManager.reconcilePlayer(server, player);
            helper.assertTrue(!data.hasCarrier() && !CheapTrickManager.isCarrier(player), route + " left the rider behind");
        }

        void disconnect(ServerPlayer player) {
            EmbeddedChannel channel = channels.remove(player);
            try {
                if (server.getPlayerList().getPlayer(player.getUUID()) == player) {
                    server.getPlayerList().remove(player);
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
