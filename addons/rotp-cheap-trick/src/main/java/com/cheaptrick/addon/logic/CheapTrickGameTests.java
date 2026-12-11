package com.cheaptrick.addon.logic;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.config.CheapTrickConfig;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.util.CheapTrickDamage;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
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
import rotp.core.init.power.ModStands;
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
            helper.assertTrue(power.getPowerType() == type, "Could not prepare the registered Stand for summoning");
            helper.assertTrue(!type.summon(player, power) && !power.isSummoned(),
                    "The registered Cheap Trick Stand can be summoned");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_acquisition")
    public static void acquisitionClaimsCarrierAndClearRevokesAnOfflineMirror(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            GameProfile profile = profile("CTAcquisition");
            ServerPlayer player = scene.player(profile, 0);
            StandType type = CheapTrickAddon.CHEAP_TRICK.get();
            StandPower power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(),
                    "Could not grant Cheap Trick through the core Stand transition");
            helper.assertTrue(scene.data.isCarrier(player.getUUID()) && power.getPowerType() == type,
                    "Acquiring Cheap Trick did not immediately claim the world carrier");

            CheapTrickManager.assign(scene.server, null);
            helper.assertTrue(scene.data.getCarrier() == null && !power.hasPower(),
                    "Clearing the online carrier did not remove the Cheap Trick attachment");
            CheapTrickManager.assign(scene.server, player);
            helper.assertTrue(scene.data.isCarrier(player.getUUID()) && power.getPowerType() == type,
                    "Reassigning Cheap Trick did not restore the attachment");
            scene.disconnect(player);
            helper.assertTrue(scene.server.getPlayerList().getPlayer(profile.getId()) == null,
                    "The offline clear fixture did not log out");

            CheapTrickManager.assign(scene.server, null);
            CheapTrickData reloaded = CheapTrickData.load(
                    scene.data.save(new CompoundTag(), scene.level.registryAccess()), scene.level.registryAccess());
            helper.assertTrue(reloaded.getCarrier() == null && reloaded.isMirrorRevoked(profile.getId()),
                    "Clearing an offline carrier did not persist the mirror revocation");
            ServerPlayer returning = scene.player(profile, 0);
            helper.assertTrue(scene.data.getCarrier() == null && !PowerClass.STAND.attachGet(returning).hasPower(),
                    "The returning player's stale attachment resurrected the cleared curse");
            helper.assertTrue(!scene.data.isMirrorRevoked(profile.getId()),
                    "Login did not acknowledge the offline mirror revocation");
            helper.assertTrue(scene.data.getTransfers() == 0, "Acquisition or administrative clear counted as a transfer");
        }
        helper.succeed();
    }

    // The curse lives in the world record, not in the Stand slot (donor CheapTrickManager.reconcilePlayer gave a carrier
    // without a Stand the mirror again; the port's coexistence setting lets a carrier hold any other Stand). Losing the
    // Stand, as /stand remove does, therefore never ends the carrier state: only gaze, a dispel or /cheaptrick do.
    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_stand_loss")
    public static void losingTheStandNeverEndsTheCurseAndTheMirrorComesBack(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer player = scene.player(profile("CTStandLoss"), 0);
            StandType type = CheapTrickAddon.CHEAP_TRICK.get();
            StandPower power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                            && scene.data.isCarrier(player.getUUID()),
                    "Could not make the player the carrier through the core Stand transition");

            power.applyDestructiveTransition(true);
            helper.assertTrue(!power.hasPower() && scene.data.isCarrier(player.getUUID())
                            && CheapTrickManager.getOnlineCarrier(scene.server) == player,
                    "Removing the Stand by command ended the carrier state; the curse lives in the world record");
            CheapTrickManager.reconcilePlayer(scene.server, player);
            helper.assertTrue(power.getPowerType() == type && scene.data.isCarrier(player.getUUID()),
                    "The next reconcile did not give the carrier's mirror back");

            power.applyDestructiveTransition(true);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.THE_WORLD.get())).applied(),
                    "Could not give the carrier a different Stand after the mirror was removed");
            CheapTrickManager.reconcilePlayer(scene.server, player);
            helper.assertTrue(scene.data.isCarrier(player.getUUID()) && power.getPowerType() == ModStands.THE_WORLD.get(),
                    "A different Stand ended the carrier state or was replaced by the mirror");

            power.applyDestructiveTransition(true);
            CheapTrickManager.reconcilePlayer(scene.server, player);
            helper.assertTrue(scene.data.isCarrier(player.getUUID()) && power.getPowerType() == type
                            && scene.data.getTransfers() == 0,
                    "Losing the different Stand did not bring the carrier's mirror back, or counted as a transfer");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_mob_gaze")
    public static void wallBlocksMobGazeAndAnUnblockedGazeKillsWithoutTransfer(GameTestHelper helper) {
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
                helper.assertTrue(scene.data.isCarrier(carrier.getUUID()) && scene.data.getTransfers() == 0,
                        "A mob gaze changed the world carrier or counted as a transfer");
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
            helper.assertTrue(PowerClass.STAND.attachGet(player).getPowerType() == CheapTrickAddon.CHEAP_TRICK.get(),
                    "Could not restore the seeded carrier's Cheap Trick attachment");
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
