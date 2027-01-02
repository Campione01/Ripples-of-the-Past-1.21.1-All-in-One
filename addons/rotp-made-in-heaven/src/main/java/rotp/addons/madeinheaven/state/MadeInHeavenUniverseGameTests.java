package rotp.addons.madeinheaven.state;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.addons.madeinheaven.api.UniverseEvent;
import rotp.addons.madeinheaven.fate.MihFateService;
import rotp.addons.madeinheaven.gametest.LightSpeedDashGameTests;
import rotp.addons.madeinheaven.network.CriticalPointPayload;
import rotp.addons.madeinheaven.network.TimeAccelerationStatePayload;
import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerRecording;
import rotp.core.api.fate.LedgerRequest;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.history.HistoryCloseReason;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.HistorySession;
import rotp.core.api.history.OpenResult;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.event.UniverseResetExemptionEvent;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.uniqueness.StandUniqueness;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * The universe reset's server side (DESIGN H.2, rows of L4 and L5): the cut transaction, restart recovery in the
 * cinematic and in the catch-up, the dead across a logout and reborn as new persons at completion and at a second
 * reset, the arrival with a full inventory, the date stopping and the Stand lost when the user dies, the reset limit
 * with no cooldown, and the five seconds offline. Each test drives UniverseResetService.tick itself inside one
 * callback, so the real server ticks never interleave, and leaves the universe as it found it: none.
 */
@EventBusSubscriber(modid = MadeInHeavenAddon.MOD_ID)
@GameTestHolder(LightSpeedDashGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class MadeInHeavenUniverseGameTests {
    private static final String NS = LightSpeedDashGameTests.NAMESPACE;
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private static final TagKey<Item> STAND_PROOF = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
    private static final ResourceLocation STAND_PROOF_TEST_ITEM = MadeInHeavenAddon.id("stand_proof_test_item");

    static final String C5_ACCELERATION = "rotp_mih.c5.share_acceleration";
    private static final String C5_CUT_POINT = "rotp_mih.c5.cut_point";
    private static final List<EntityTimeRates.Channel> C5_LIVING_CHANNELS = List.of(
            EntityTimeRates.Channel.BEING, EntityTimeRates.Channel.STAND_ACTIONS, EntityTimeRates.Channel.MOTION);
    private static boolean c5RuleRegistered;

    private MadeInHeavenUniverseGameTests() {}

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihClimbSound", timeoutTicks = 40)
    public static void accelerationStartsAtBothSpeakersAndStopsBoth(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihSoundOwner");
            Listener near = scene.listener(scene.player("MihSoundNear", new Vec3(4.5, 2, 1.5), true));
            Listener far = scene.listener(scene.player("MihSoundFar", new Vec3(24.5, 2, 1.5), true));
            StandPower power = StandPower.get(owner);
            helper.assertTrue(MadeInHeavenAddon.MADE_IN_HEAVEN.get().summon(owner, power), "Need both speakers");
            try {
                Entity stand = power.getSummonedStandEntity();
                helper.assertTrue(TimeAccelerationService.startByFate(owner, TimeAccelerationMode.OTHERS_FALL_BEHIND),
                        "The climb did not start");
                TimeAccelerationService.clear(scene.level, TimeAccelerationService.ClearReason.MANUAL);
                for (Listener listener : List.of(scene.listener(owner), near, far)) {
                    listener.checkCue(helper, stand, MadeInHeavenAddon.MIH_TIME_ACCELERATION.getId(),
                            SoundSource.PLAYERS, listener != far);
                    listener.checkCue(helper, owner, MadeInHeavenAddon.MIH_TIME_ACCELERATION_USER.getId(),
                            SoundSource.VOICE, listener != far);
                }
            }
            finally {
                power.getPowerType().forceUnsummon(owner, power);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihInventoryResetOnline", timeoutTicks = 40)
    public static void cosmicEntryClearsOnlyAffectedInventories(GameTestHelper helper) {
        registerC5Rule();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("reset-owner");
            ServerPlayer exempt = scene.player("reset-exempt", new Vec3(3.5, 2, 1.5), true);
            ServerPlayer target = scene.madeInHeaven("reset-target");
            long point = scene.server.overworld().getGameTime();
            protectFromCut(exempt, point);
            giveResetItems(owner);
            giveResetItems(exempt);
            giveResetItems(target);
            for (int slot = 1; slot <= 4; slot++) {
                target.inventoryMenu.getSlot(slot).set(new ItemStack(Items.OAK_PLANKS));
            }
            target.inventoryMenu.getSlot(0).set(new ItemStack(Items.CRAFTING_TABLE));
            target.getEnderChestInventory().setItem(0, new ItemStack(Items.EMERALD));
            target.giveExperiencePoints(30);
            target.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600));
            StandPower power = StandPower.get(target);
            ChestMenu chest = ChestMenu.oneRow(1, target.getInventory());
            chest.getSlot(0).set(new ItemStack(Items.DIAMOND));
            chest.setCarried(new ItemStack(Items.GOLD_INGOT));
            target.containerMenu = chest;
            AABB dropArea = target.getBoundingBox().inflate(4);
            List<ItemEntity> existingDrops = scene.level.getEntitiesOfClass(ItemEntity.class, dropArea);
            boolean curios = ModList.get().isLoaded("curios");
            if (curios) {
                putTestCurios(target);
            }
            List<UniverseResetExemptionEvent> notices = new ArrayList<>();
            Consumer<UniverseResetExemptionEvent> witness = notices::add;
            NeoForge.EVENT_BUS.addListener(UniverseResetExemptionEvent.class, witness);
            try {
                TimeAccelerationState climb = startInventoryCrossing(scene, owner);
                CriticalPointPayload cosmic = scene.listener(target).criticalSnapshots.getLast();
                helper.assertTrue(cosmic.phase() == CriticalPointPayload.Phase.COSMIC && cosmic.elapsedTicks() == 0
                                && scene.data.resetCount() == 0 && target.getInventory().isEmpty(),
                        "Online backpack and equipment clear at COSMIC tick 0");
                helper.assertTrue(target.inventoryMenu.getCarried().isEmpty() && chest.getCarried().isEmpty(),
                        "Both cursor stacks are deleted");
                helper.assertTrue(target.inventoryMenu.slots.subList(0, 5).stream().allMatch(slot -> !slot.hasItem()),
                        "The 2x2 inputs and result are empty");
                helper.assertTrue(hasResetItems(owner), "Owner keeps the items and equipment");
                helper.assertTrue(hasResetItems(exempt), "Exempt player keeps the items and equipment");
                helper.assertTrue(notices.size() == 1 && notices.getFirst().getPlayer() == exempt
                                && owner.getUUID().equals(notices.getFirst().getOwnerId())
                                && notices.getFirst().getEpoch() == 1 && notices.getFirst().getRewindPoint() == point,
                        "COSMIC publishes one exemption notice with the actual generation, owner and point");
                helper.assertTrue(target.getEnderChestInventory().getItem(0).is(Items.EMERALD)
                                && chest.getSlot(0).getItem().is(Items.DIAMOND) && target.totalExperience == 30
                                && StandPower.get(target) == power && power.hasPower()
                                && target.hasEffect(MobEffects.NIGHT_VISION),
                        "Ender chest, external container, XP, Stand and effects survive");
                helper.assertTrue(existingDrops.containsAll(scene.level.getEntitiesOfClass(ItemEntity.class, dropArea)),
                        "Reset items do not drop into the world");
                if (curios) {
                    helper.assertTrue(testCuriosEmpty(target), "Functional and cosmetic Curios slots are empty");
                }

                target.getInventory().setItem(0, new ItemStack(Items.APPLE));
                CriticalPointService.begin(owner, scene.data, climb.occurrenceId());
                helper.assertTrue(target.getInventory().getItem(0).is(Items.APPLE) && notices.size() == 1,
                        "Repeating the same COSMIC entry neither clears again nor publishes another notice");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(witness);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihInventoryResetOffline", timeoutTicks = 40)
    public static void offlineInventoryResetSurvivesRestartAndClearsOnce(GameTestHelper helper) throws IOException {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("reset-off-owner");
            ServerPlayer offline = scene.player("reset-offline", new Vec3(3.5, 2, 1.5), false);
            ServerPlayer exempt = scene.player("reset-off-exempt", new Vec3(5.5, 2, 1.5), false);
            // a rule that needs the player themselves cannot answer before they are back
            ServerPlayer known = scene.player("reset-off-known", new Vec3(5.5, 2, 3.5), false);
            giveResetItems(offline);
            giveResetItems(exempt);
            giveResetItems(known);
            protectFromCut(known, scene.server.overworld().getGameTime());
            Path file = writeOfflineFixture(scene, offline);
            Path exemptionFile = writeOfflineFixture(scene, exempt);
            Path knownFile = writeOfflineFixture(scene, known);
            registerC5Rule();
            OFFLINE_CUT_POINTS.put(exempt.getUUID(), scene.server.overworld().getGameTime());
            exempt.discard();
            known.discard();
            try {
                startInventoryCrossing(scene, owner);
                helper.assertTrue(hasResetItems(offline), "Offline inventory waits until login");
                UniverseSavedData stalePending = scene.restart();
                CompoundTag queued = stalePending.save(new CompoundTag(), scene.server.registryAccess());
                ServerPlayer back = scene.relogin(offline);
                helper.assertTrue(back.getInventory().isEmpty(), "The offline player's first login clears inventory");
                helper.assertTrue(scene.relogin(exempt).getInventory().getItem(0).is(Items.COBBLESTONE),
                        "An offline player protected by the UUID immunity rule keeps inventory");
                List<UniverseResetExemptionEvent> notices = new ArrayList<>();
                Consumer<UniverseResetExemptionEvent> witness = notices::add;
                NeoForge.EVENT_BUS.addListener(UniverseResetExemptionEvent.class, witness);
                try {
                    ServerPlayer knownBack = scene.relogin(known);
                    helper.assertTrue(knownBack.getInventory().getItem(0).is(Items.COBBLESTONE)
                                    && notices.size() == 1 && notices.getFirst().getPlayer() == knownBack
                                    && notices.getFirst().getEpoch() == 1
                                    && owner.getUUID().equals(notices.getFirst().getOwnerId())
                                    && notices.getFirst().getRewindPoint() == scene.data.criticalPoint(),
                            "A player whom a rule knows only when they are back lost the inventory at the login");
                }
                finally {
                    NeoForge.EVENT_BUS.unregister(witness);
                }
                back.getInventory().setItem(0, new ItemStack(Items.APPLE));
                back = scene.relogin(back);
                helper.assertTrue(back.getInventory().getItem(0).is(Items.APPLE),
                        "A second login keeps inventory obtained after this reset");
                UniverseSavedData stale = UniverseSavedData.load(queued, scene.server.registryAccess());
                CriticalPointService.onPlayerLogin(back, stale);
                helper.assertTrue(back.getInventory().getItem(0).is(Items.APPLE),
                        "Player NBT prevents replay even if the world still has the old pending generation");

                scene.data.finishCritical();
                scene.offline(back);
                startInventoryCrossing(scene, owner);
                back = scene.relogin(back);
                helper.assertTrue(back.getInventory().isEmpty(), "A later generation clears again on login");

                back.getInventory().setItem(0, new ItemStack(Items.APPLE));
                scene.data.wipe();
                scene.offline(back);
                scene.restart();
                startInventoryCrossing(scene, owner);
                back = scene.relogin(back);
                helper.assertTrue(back.getInventory().isEmpty(), "A universe-state wipe must not reuse a generation");
            }
            finally {
                OFFLINE_CUT_POINTS.remove(exempt.getUUID());
                Files.delete(exemptionFile);
                Files.delete(knownFile);
                Files.delete(file);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihInventoryResetDisabled", timeoutTicks = 40)
    public static void disabledInventoryResetSkipsOnlineAndOffline(GameTestHelper helper) throws IOException {
        var setting = MadeInHeavenServerConfig.RESET_OTHER_PLAYERS_INVENTORY;
        boolean original = setting.get();
        helper.assertTrue(setting.getDefault(), "Inventory reset defaults to enabled");
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("reset-disabled-a");
            ServerPlayer online = scene.player("reset-disabled-b", new Vec3(3.5, 2, 1.5), true);
            ServerPlayer offline = scene.player("reset-disabled-c", new Vec3(5.5, 2, 1.5), false);
            giveResetItems(online);
            giveResetItems(offline);
            Path file = writeOfflineFixture(scene, offline);
            try {
                setting.set(false);
                startInventoryCrossing(scene, owner);
                helper.assertTrue(hasResetItems(online), "Disabled config keeps online inventory");
                setting.set(true);
                ServerPlayer back = scene.relogin(offline);
                helper.assertTrue(back.getInventory().getItem(0).is(Items.COBBLESTONE),
                        "A disabled crossing creates no pending reset, even after re-enabling");

                scene.data.finishCritical();
                scene.offline(back);
                startInventoryCrossing(scene, owner);
                setting.set(false);
                back = scene.relogin(back);
                helper.assertTrue(back.getInventory().getItem(0).is(Items.COBBLESTONE),
                        "Disabling before login keeps inventory that was already pending");
            }
            finally {
                Files.delete(file);
            }
        }
        finally {
            setting.set(original);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihInventoryResetFailure", timeoutTicks = 40)
    public static void inventoryResetContinuesAfterAnExemptionListenerThrows(GameTestHelper helper) {
        registerC5Rule();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("reset-error-owner");
            ServerPlayer exempt = scene.player("reset-error-first", new Vec3(3.5, 2, 1.5), true);
            ServerPlayer next = scene.player("reset-error-next", new Vec3(5.5, 2, 1.5), true);
            giveResetItems(exempt);
            giveResetItems(next);
            protectFromCut(exempt, scene.server.overworld().getGameTime());
            Consumer<UniverseResetExemptionEvent> broken = event -> {
                if (event.getPlayer() == exempt) {
                    throw new IllegalStateException("MIH inventory reset fixture listener failure");
                }
            };
            NeoForge.EVENT_BUS.addListener(UniverseResetExemptionEvent.class, broken);
            try {
                startInventoryCrossing(scene, owner);
                helper.assertTrue(next.getInventory().isEmpty() && hasResetItems(exempt) && scene.data.criticalInProgress(),
                        "An exemption listener failure leaves its player intact and the next player is processed");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(broken);
            }
        }
        helper.succeed();
    }

    private static TimeAccelerationState startInventoryCrossing(Scene scene, ServerPlayer owner) {
        TimeAccelerationState climb = new TimeAccelerationState();
        climb.beginMergedClimb(owner.getUUID());
        UniverseResetService.onClimbEnd(owner, climb);
        return climb;
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihInventoryResetProtection", timeoutTicks = 40)
    public static void cosmicEntryProtectsStandProofItemsAndGameModes(GameTestHelper helper) {
        try (Scene scene = new Scene(helper); StandProofFixture proof = new StandProofFixture(helper, true)) {
            ServerPlayer owner = scene.madeInHeaven("reset-protect-owner");
            ServerPlayer target = scene.player("reset-survival", new Vec3(3.5, 2, 1.5), true);
            ServerPlayer creative = scene.player("reset-creative", new Vec3(4.5, 2, 1.5), true);
            ServerPlayer spectator = scene.player("reset-spectator", new Vec3(5.5, 2, 1.5), true);
            creative.setGameMode(GameType.CREATIVE);
            spectator.setGameMode(GameType.SPECTATOR);
            giveResetItems(creative);
            giveResetItems(spectator);
            giveResetItems(target);
            ItemStack keepsake = proof.stack(3, "Keepsake");
            target.getInventory().setItem(0, keepsake.copy());
            target.setItemSlot(EquipmentSlot.OFFHAND, keepsake.copy());
            target.inventoryMenu.getSlot(1).set(keepsake.copy());
            ChestMenu chest = ChestMenu.oneRow(1, target.getInventory());
            chest.setCarried(keepsake.copy());
            target.containerMenu = chest;

            TimeAccelerationState climb = startInventoryCrossing(scene, owner);
            helper.assertTrue(ItemStack.matches(keepsake, target.getInventory().getItem(0))
                            && ItemStack.matches(keepsake, target.getOffhandItem())
                            && ItemStack.matches(keepsake, target.inventoryMenu.getSlot(1).getItem())
                            && ItemStack.matches(keepsake, chest.getCarried()),
                    "The merged crossing removed a Stand-proof item");
            helper.assertTrue(target.getInventory().getItem(9).isEmpty()
                            && target.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                            && target.inventoryMenu.getCarried().isEmpty(),
                    "keepInventory spared ordinary carried items at the crossing");
            helper.assertTrue(hasResetItems(creative) && hasResetItems(spectator),
                    "The merged crossing cleared a Creative or Spectator player's inventory");
            CriticalPointService.begin(owner, scene.data, climb.occurrenceId());
            for (ServerPlayer player : List.of(owner, target, creative, spectator)) {
                helper.assertTrue(scene.listener(player).messages.stream()
                                .filter("rotp_mih.inventory_reset.notice"::equals).count() == 1,
                        "Each online player must receive one inventory reset announcement");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihCriticalWhiteDamage", timeoutTicks = 40)
    public static void criticalWhiteKeepsPlayersAlive(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("white-owner");
            ServerPlayer cosmic = scene.player("cosmic-target", new Vec3(3.5, 2, 1.5), true);
            ServerPlayer white = scene.player("white-target", new Vec3(4.5, 2, 1.5), true);
            startInventoryCrossing(scene, owner);
            cosmic.hurt(cosmic.damageSources().genericKill(), Float.MAX_VALUE);
            helper.assertTrue(!cosmic.isAlive(), "COSMIC must allow lethal damage outside its environmental shield");

            scene.data.criticalElapsed = CriticalPointService.COSMIC_TICKS - 1;
            scene.data.criticalLastTick = scene.server.getTickCount() - 1;
            CriticalPointService.tick(scene.server, scene.data);
            float health = white.getHealth();
            white.hurt(white.damageSources().genericKill(), 2.0F);
            helper.assertTrue(white.getHealth() == health - 2.0F, "WHITE must still apply a nonlethal hit");
            white.invulnerableTime = 0;
            white.hurt(white.damageSources().genericKill(), Float.MAX_VALUE);
            helper.assertTrue(white.isAlive() && white.getHealth() == 1.0F,
                    "A lethal hit killed the player during WHITE");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihCriticalWorldReset", timeoutTicks = 40)
    public static void criticalWhiteCompletionResetsDayAndWeather(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("dawn-owner");
            ServerPlayer spared = scene.player("dawn-spared", new Vec3(3.5, 2, 1.5), true);
            ServerPlayer moved = scene.player("dawn-moved", new Vec3(5.5, 2, 1.5), true);
            Vec3 place = spared.position();
            BlockPos bed = helper.absolutePos(new BlockPos(6, 2, 6));
            for (ServerPlayer player : List.of(spared, moved)) {
                player.setRespawnPosition(Level.OVERWORLD, bed, 0.0F, true, false);
            }
            registerC5Rule();
            protectFromCut(spared, scene.server.overworld().getGameTime());
            startInventoryCrossing(scene, owner);
            long oldDay = 88_000L;
            scene.level.setDayTime(oldDay);
            scene.level.setWeatherParameters(0, 6000, true, true);
            ServerLevelData weather = scene.server.getWorldData().overworldData();
            scene.data.criticalElapsed = CriticalPointService.END_TICK - 2;
            scene.data.criticalLastTick = scene.server.getTickCount() - 1;
            CriticalPointService.tick(scene.server, scene.data);
            helper.assertTrue(scene.level.getDayTime() == oldDay && weather.isRaining() && weather.isThundering(),
                    "The world reset began before WHITE ended");
            scene.data.criticalLastTick = scene.server.getTickCount() - 1;
            CriticalPointService.tick(scene.server, scene.data);
            helper.assertTrue(!scene.data.criticalInProgress() && scene.data.resetCount() == 1
                            && scene.level.getDayTime() == 0 && !weather.isRaining() && !weather.isThundering()
                            && weather.getClearWeatherTime() > 0,
                    "The merged reset did not set Overworld time to dawn and clear the storm");
            helper.assertTrue(moved.blockPosition().equals(bed) && spared.position().equals(place)
                            && !scene.data.awaitsCriticalArrival(spared.getUUID()),
                    "The new universe moved one a rule leaves out, or left the others where they were");
        }
        helper.succeed();
    }

    private static void giveResetItems(ServerPlayer player) {
        player.getInventory().setItem(0, new ItemStack(Items.COBBLESTONE));
        player.getInventory().setItem(9, new ItemStack(Items.DIRT));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        player.inventoryMenu.setCarried(new ItemStack(Items.IRON_INGOT));
        player.inventoryMenu.getSlot(1).set(new ItemStack(Items.OAK_LOG));
    }

    private static boolean hasResetItems(ServerPlayer player) {
        return player.getInventory().getItem(0).is(Items.COBBLESTONE) && player.getInventory().getItem(9).is(Items.DIRT)
                && player.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                && player.getItemBySlot(EquipmentSlot.OFFHAND).is(Items.SHIELD)
                && player.inventoryMenu.getCarried().is(Items.IRON_INGOT)
                && player.inventoryMenu.getSlot(1).getItem().is(Items.OAK_LOG);
    }

    static Path writeOfflineFixture(Scene scene, ServerPlayer player) throws IOException {
        Path directory = scene.server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        Files.createDirectories(directory);
        Path file = directory.resolve(player.getUUID() + ".dat");
        Files.createFile(file);
        NbtIo.writeCompressed(player.saveWithoutId(new CompoundTag()), file);
        return file;
    }

    private static void putTestCurios(ServerPlayer player) {
        var slots = CuriosApi.getCuriosInventory(player).orElseThrow().getStacksHandler("belt").orElseThrow();
        slots.getStacks().setStackInSlot(0, new ItemStack(Items.GOLD_INGOT));
        slots.getCosmeticStacks().setStackInSlot(0, new ItemStack(Items.AMETHYST_SHARD));
    }

    private static boolean testCuriosEmpty(ServerPlayer player) {
        var slots = CuriosApi.getCuriosInventory(player).orElseThrow().getStacksHandler("belt").orElseThrow();
        return slots.getStacks().getStackInSlot(0).isEmpty() && slots.getCosmeticStacks().getStackInSlot(0).isEmpty();
    }

    // King Crimson is optional: its fate tests are a class of their own, registered only with it loaded, so that this
    // subscriber, loaded at mod construction, never names it.
    @SubscribeEvent
    public static void registerFateTests(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded("rotp_kingcrimson")) {
            event.register(MadeInHeavenFateGameTests.class);
        }
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC5ModeA", timeoutTicks = 40)
    public static void c5SharedModeARatesAndLag(GameTestHelper helper) {
        registerC5Rule();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihAOwner");
            ServerPlayer holder = scene.madeInHeaven("MihAHolder");
            ServerPlayer control = scene.player("MihAControl", new Vec3(4.5D, 2.0D, 1.5D), true);
            holder.addTag(C5_ACCELERATION);
            double holderWalk = holder.getAttributeValue(Attributes.MOVEMENT_SPEED);
            double controlWalk = control.getAttributeValue(Attributes.MOVEMENT_SPEED);
            TimeAccelerationState acceleration = MadeInHeavenAddon.accelerationState(scene.level);
            acceleration.begin(owner.getUUID(), TimeAccelerationMode.OTHERS_FALL_BEHIND);
            acceleration.advance(26);
            for (EntityTimeRates.Channel channel : C5_LIVING_CHANNELS) {
                helper.assertTrue(EntityTimeRates.rate(channel, control) == 0.125F,
                        "C5 mode A control should lag on " + channel);
                helper.assertTrue(EntityTimeRates.rate(channel, holder) == EntityTimeRates.rate(channel, owner),
                        "C5 mode A holder should share the owner's rate on " + channel);
            }
            TimeLagService.reconcileAttributes(List.of(owner, holder, control));
            helper.assertTrue(holder.getAttributeValue(Attributes.MOVEMENT_SPEED) == holderWalk
                            && control.getAttributeValue(Attributes.MOVEMENT_SPEED) == controlWalk / 8.0D,
                    "C5 mode A holder should lose lag attributes, while the control keeps them");
            helper.assertTrue(Float.compare(TimeLagService.clockRate(holder), TimeLagService.clockRate(owner)) == 0
                            && TimeLagService.clockRate(control) == 0.125F,
                    "C5 mode A holder should share the owner's animation clock");
            helper.assertTrue(!TimeAccelerationService.togglePause(holder)
                            && !TimeAccelerationService.isSessionOwner(holder),
                    "C5 sharing should confer no Time System control");
            TimeAccelerationService.clearIfOwner(holder, TimeAccelerationService.ClearReason.MANUAL);
            helper.assertTrue(acceleration.isOwner(owner.getUUID()), "C5 sharing should preserve the session owner");

            holder.removeTag(C5_ACCELERATION);
            TimeLagService.reconcileAttributes(List.of(owner, holder, control));
            helper.assertTrue(holder.getAttributeValue(Attributes.MOVEMENT_SPEED) == holderWalk / 8.0D,
                    "C5 mode A lag should apply when protection is removed");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC5ModeB", timeoutTicks = 40)
    public static void c5SharedModeBBuffs(GameTestHelper helper) {
        registerC5Rule();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihBOwner");
            ServerPlayer holder = scene.player("MihBHolder", new Vec3(2.5D, 2.0D, 1.5D), true);
            ServerPlayer control = scene.player("MihBControl", new Vec3(4.5D, 2.0D, 1.5D), true);
            holder.addTag(C5_ACCELERATION);
            owner.setSprinting(true);
            holder.setSprinting(true);
            control.setSprinting(true);
            double move = holder.getAttributeValue(Attributes.MOVEMENT_SPEED);
            double attack = holder.getAttributeValue(Attributes.ATTACK_SPEED);
            double mine = holder.getAttributeValue(Attributes.BLOCK_BREAK_SPEED);
            TimeAccelerationState acceleration = MadeInHeavenAddon.accelerationState(scene.level);
            acceleration.begin(owner.getUUID(), TimeAccelerationMode.WORLD_ACCELERATES);
            acceleration.advance(26);
            for (EntityTimeRates.Channel channel : C5_LIVING_CHANNELS) {
                helper.assertTrue(EntityTimeRates.rate(channel, control) == 1.0F,
                        "C5 mode B control should keep its own rate on " + channel);
                helper.assertTrue(EntityTimeRates.rate(channel, holder) == EntityTimeRates.rate(channel, owner),
                        "C5 mode B holder should share the owner's rate on " + channel);
            }
            TimeLagService.reconcileAttributes(List.of(owner, holder, control));
            helper.assertTrue(holder.getAttributeValue(Attributes.ATTACK_SPEED) == attack * 8.0D
                            && holder.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) == mine * 8.0D
                            && Math.abs(holder.getAttributeValue(Attributes.MOVEMENT_SPEED)
                                    - move * TimeLagRates.ownerSprintFactor(26)) < 1.0E-5D
                            && Math.abs(holder.getAttributeValue(Attributes.STEP_HEIGHT) - TimeLagRates.ownerStepHeight(26)) < 1.0E-5D,
                    "C5 mode B holder should get the owner's attack, mining, sprint and step buffs");
            helper.assertTrue(control.getAttributeValue(Attributes.ATTACK_SPEED) == attack
                            && control.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) == mine
                            && control.getAttributeValue(Attributes.MOVEMENT_SPEED) == move,
                    "C5 mode B control should keep normal attributes");
            var holderUse = new LivingEntityUseItemEvent.Tick(holder, new ItemStack(Items.BOW), 32);
            var controlUse = new LivingEntityUseItemEvent.Tick(control, new ItemStack(Items.BOW), 32);
            TimeLagService.onUseItemTick(holderUse);
            TimeLagService.onUseItemTick(controlUse);
            helper.assertTrue(holderUse.getDuration() == 25 && controlUse.getDuration() == 32
                            && TimeLagService.clockRate(holder) == 8.0F && Float.isNaN(TimeLagService.clockRate(control)),
                    "C5 mode B holder should share the item-use and animation rates");

            holder.removeTag(C5_ACCELERATION);
            TimeLagService.reconcileAttributes(List.of(owner, holder, control));
            helper.assertTrue(holder.getAttributeValue(Attributes.ATTACK_SPEED) == attack
                            && holder.getAttributeValue(Attributes.MOVEMENT_SPEED) == move,
                    "C5 mode B adaptations should clear when protection is removed");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC5Cut", timeoutTicks = 40)
    public static void c5CutLeavesProtectedStateInPlace(GameTestHelper helper) {
        registerC5Rule();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihCutOwner");
            ServerPlayer holder = scene.player("MihCutHolder", new Vec3(2.5D, 2.0D, 1.5D), true);
            ServerPlayer control = scene.player("MihCutControl", new Vec3(4.5D, 2.0D, 1.5D), true);
            Vec3 original = holder.position();
            BlockPos spawn = helper.absolutePos(new BlockPos(6, 2, 6));
            for (ServerPlayer player : List.of(holder, control)) {
                player.setRespawnPosition(Level.OVERWORLD, spawn, 0.0F, true, false);
                player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            }
            long cutPoint = scene.level.getGameTime();
            protectFromCut(holder, cutPoint);
            Arrow guardedArrow = arrow(helper, new Vec3(2.5D, 4.0D, 4.5D), new Vec3(0.0D, 0.0D, 1.0D));
            Arrow ordinaryArrow = arrow(helper, new Vec3(3.5D, 4.0D, 4.5D), new Vec3(0.0D, 0.0D, 1.0D));
            protectFromCut(guardedArrow, cutPoint);
            List<Entity> herd = new ArrayList<>();
            Sheep guardedSheep = (Sheep) MadeInHeavenTellsGameTests.summoned(helper, EntityType.SHEEP,
                    new Vec3(1.5D, 2.0D, 5.5D), herd);
            Sheep ordinarySheep = (Sheep) MadeInHeavenTellsGameTests.summoned(helper, EntityType.SHEEP,
                    new Vec3(3.5D, 2.0D, 5.5D), herd);
            DyeColor fleece = guardedSheep.getColor();
            DyeColor ordinaryFleece = ordinarySheep.getColor();
            protectFromCut(guardedSheep, cutPoint);
            MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withRerollShare(1.0D));
            try {
                scene.runToCut(owner, 30_000L, Set.of());
                helper.assertTrue(scene.data.lastResetGameTime() == cutPoint, "Setup: the cut should keep its game time");
                helper.assertTrue(control.blockPosition().equals(spawn) && control.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                                && scene.data.isSurvivor(control.getUUID()),
                        "C5 cut control should arrive and stow its armour");
                helper.assertTrue(holder.position().equals(original) && holder.getRespawnPosition().equals(spawn)
                                && holder.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                                && !scene.data.isSurvivor(holder.getUUID()),
                        "C5 cut holder should stay at its position with its spawn point and armour");
                helper.assertTrue(!guardedArrow.isRemoved() && ordinaryArrow.isRemoved(),
                        "C5 cut should preserve only the protected projectile");
                helper.assertTrue(guardedSheep.getColor() == fleece && ordinarySheep.getColor() != ordinaryFleece,
                        "C5 cut should preserve only the protected sheep's appearance");
            }
            finally {
                guardedArrow.discard();
                ordinaryArrow.discard();
                herd.forEach(Entity::discard);
                UniverseArchive.delete(scene.server, 1);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC5Offline", timeoutTicks = 40)
    public static void c5OfflineArrivalUsesSavedCutPoint(GameTestHelper helper) {
        registerC5Rule();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihOffOwner");
            ServerPlayer holder = scene.player("MihOffHolder", new Vec3(2.5D, 2.0D, 1.5D), false);
            ServerPlayer control = scene.player("MihOffControl", new Vec3(4.5D, 2.0D, 1.5D), false);
            Vec3 original = holder.position();
            BlockPos spawn = helper.absolutePos(new BlockPos(6, 2, 6));
            for (ServerPlayer player : List.of(holder, control)) {
                player.setRespawnPosition(Level.OVERWORLD, spawn, 0.0F, true, false);
                player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            }
            preparePastCut(scene, owner, Set.of());
            // beginReset initializes the pending lists before the cut records offline survivors.
            scene.data.addPendingArrival(holder.getUUID());
            scene.data.addPendingArrival(control.getUUID());
            protectFromCut(holder, scene.data.lastResetGameTime());
            scene.restart();
            ServerPlayer holderBack;
            ServerPlayer controlBack;
            List<UniverseResetExemptionEvent> notices = new ArrayList<>();
            Consumer<UniverseResetExemptionEvent> witness = notices::add;
            NeoForge.EVENT_BUS.addListener(UniverseResetExemptionEvent.class, witness);
            try {
                holderBack = scene.relogin(holder);
                controlBack = scene.relogin(control);
            } finally {
                NeoForge.EVENT_BUS.unregister(witness);
            }
            helper.assertTrue(notices.size() == 1 && notices.getFirst().getPlayer() == holderBack
                            && notices.getFirst().getSource().equals(MadeInHeavenAddon.id(MadeInHeavenAddon.UNIVERSE_RESET_NAME))
                            && notices.getFirst().getEpoch() == scene.data.epoch()
                            && owner.getUUID().equals(notices.getFirst().getOwnerId())
                            && notices.getFirst().getRewindPoint() == scene.data.lastResetGameTime(),
                    "A late login must report only the protected player's real cut point and epoch");
            helper.assertTrue(controlBack.blockPosition().equals(spawn)
                            && controlBack.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                    "C5 offline control should arrive at login");
            helper.assertTrue(holderBack.position().equals(original) && holderBack.getRespawnPosition().equals(spawn)
                            && holderBack.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                            && !scene.data.pendingArrival().contains(holderBack.getUUID())
                            && !scene.data.isSurvivor(holderBack.getUUID()),
                    "C5 offline holder should skip arrival at the saved cut point");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC5Respawn", timeoutTicks = 40)
    public static void c5RespawnKeepsModeAndSpawn(GameTestHelper helper) {
        registerC5Rule();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihRespOwner");
            ServerPlayer holder = scene.player("MihRespHolder", new Vec3(2.5D, 2.0D, 1.5D), true);
            ServerPlayer control = scene.player("MihRespControl", new Vec3(4.5D, 2.0D, 1.5D), true);
            preparePastCut(scene, owner, Set.of(holder.getUUID(), control.getUUID()));
            protectFromCut(holder, scene.data.lastResetGameTime());
            BlockPos spawn = helper.absolutePos(new BlockPos(6, 2, 6));
            holder.setRespawnPosition(Level.OVERWORLD, spawn, 0.0F, true, false);
            UniverseResetService.onPlayerRespawn(holder);
            UniverseResetService.onPlayerRespawn(control);
            helper.assertTrue(control.isSpectator(), "C5 respawn control should spectate until rebirth");
            helper.assertTrue(!holder.isSpectator() && !UniversePlayerData.of(holder).spectating()
                            && holder.getRespawnPosition().equals(spawn),
                    "C5 respawn holder should keep its mode and spawn point");

            // A login during catch-up can reach the same spectating transition without respawning.
            ServerPlayer offline = scene.player("MihDeadOffline", new Vec3(6.5D, 2.0D, 1.5D), false);
            scene.data.addDead(offline.getUUID());
            protectFromCut(offline, scene.data.lastResetGameTime());
            ServerPlayer back = scene.relogin(offline);
            helper.assertTrue(!back.isSpectator() && !UniversePlayerData.of(back).spectating(),
                    "C5 dead offline holder should keep its mode on login");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC5Rebirth", timeoutTicks = 40)
    public static void c5RebirthKeepsProfileAndInventory(GameTestHelper helper) {
        registerC5Rule();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihReOwner");
            ServerPlayer holder = scene.player("MihReHolder", new Vec3(2.5D, 2.0D, 1.5D), true);
            ServerPlayer control = scene.player("MihReControl", new Vec3(4.5D, 2.0D, 1.5D), true);
            preparePastCut(scene, owner, Set.of(holder.getUUID(), control.getUUID()));
            protectFromCut(holder, scene.data.lastResetGameTime());
            BlockPos spawn = helper.absolutePos(new BlockPos(6, 2, 6));
            holder.setRespawnPosition(Level.OVERWORLD, spawn, 0.0F, true, false);
            holder.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            holder.setExperienceLevels(7);

            RebirthService.rebirthDue(scene.server, scene.data);
            ServerPlayer controlAfter = scene.server.getPlayerList().getPlayer(control.getUUID());
            ServerPlayer holderAfter = scene.server.getPlayerList().getPlayer(holder.getUUID());
            helper.assertTrue(controlAfter != null && holderAfter != null, "Setup: both players should be online");
            scene.track(controlAfter);
            scene.track(holderAfter);
            helper.assertTrue(controlAfter != control && scene.data.isReborn(control.getUUID()),
                    "C5 rebirth control should receive a new profile instance");
            helper.assertTrue(holderAfter == holder && holder.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                            && holder.experienceLevel == 7 && spawn.equals(holder.getRespawnPosition())
                            && !scene.data.rebirthPending().contains(holder.getUUID())
                            && !scene.data.isReborn(holder.getUUID()),
                    "C5 rebirth holder should keep its profile, armour, experience and spawn point");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC5Death", timeoutTicks = 40)
    public static void c5PendingResetLeavesDeathAndDropsAlone(GameTestHelper helper) {
        registerC5Rule();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihDeathOwner");
            ServerPlayer holder = scene.player("MihDeathHolder", new Vec3(2.5D, 2.0D, 1.5D), true);
            ServerPlayer control = scene.player("MihDeathControl", new Vec3(4.5D, 2.0D, 1.5D), true);
            long start = scene.level.getGameTime();
            scene.data.beginReset(owner.getUUID(), 30_000L, scene.level.getDayTime(),
                    TimeAccelerationMode.WORLD_ACCELERATES, Set.of(), start);
            protectFromCut(holder, start + UniverseTimeline.CUT_TICK);
            UniverseResetService.onPlayerDeath(holder);
            UniverseResetService.onPlayerDeath(control);
            helper.assertTrue(scene.data.deadPending().contains(control.getUUID()),
                    "C5 pending-reset control should be tracked at death");
            helper.assertTrue(!scene.data.deadPending().contains(holder.getUUID()),
                    "C5 pending-reset holder should escape the new universe's death bookkeeping");

            // Entries collected earlier in the climb can already be queued when a drop arrives.
            scene.data.addDead(holder.getUUID());
            MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withDead(true, false));
            ItemEntity drop = new ItemEntity(scene.level, holder.getX(), holder.getY(), holder.getZ(),
                    new ItemStack(Items.STICK));
            helper.assertTrue(UniverseResetService.holdDrops(control, List.of(drop))
                            && !UniverseResetService.holdDrops(holder, List.of(drop))
                            && !scene.data.holdsItems(holder.getUUID()),
                    "C5 pending-reset holder should leave vanilla death drops in the world");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC5SecondReset", timeoutTicks = 40)
    public static void c5SecondResetKeepsProtectedOwnersStand(GameTestHelper helper) {
        registerC5Rule();
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihSecondOwner");
            preparePastCut(scene, owner, Set.of());
            protectFromCut(owner, scene.data.lastResetGameTime());
            UniverseResetService.onPlayerDeath(owner);
            helper.assertTrue(scene.data.stage() == UniverseStage.SECOND_RESET,
                    "C5 should leave the session's second-reset transition in force");
            helper.assertTrue(StandPower.get(owner).hasPower() && !UniversePlayerData.of(owner).standStripPending(),
                    "C5 second reset should preserve the protected owner's Stand");
        }
        helper.succeed();
    }

    @SubscribeEvent
    public static void registerStandProofFixture(RegisterEvent event) {
        if (Boolean.getBoolean("neoforge.gameTestServer")) {
            event.register(Registries.ITEM, items ->
                    items.register(STAND_PROOF_TEST_ITEM, new Item(new Item.Properties())));
        }
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihStandProofRebirth", timeoutTicks = 40)
    public static void standProofRebirthKeepsInventoryAndEnderChestSlots(GameTestHelper helper) {
        try (Scene scene = new Scene(helper); StandProofFixture proof = new StandProofFixture(helper, false)) {
            ServerPlayer owner = scene.madeInHeaven("MihProofOwner");
            ServerPlayer player = scene.player("MihProofRebirth", new Vec3(3.5D, 2.0D, 1.5D), true);
            preparePastCut(scene, owner, Set.of(player.getUUID()));
            MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withDead(false, false));
            ItemStack hotbar = proof.stack(2, "Hotbar");
            ItemStack main = proof.stack(3, "Main inventory");
            ItemStack offhand = proof.stack(4, "Offhand");
            ItemStack chest = proof.stack(5, "Ender Chest");
            player.getInventory().setItem(7, hotbar.copy());
            player.getInventory().setItem(19, main.copy());
            player.setItemSlot(EquipmentSlot.OFFHAND, offhand.copy());
            player.getEnderChestInventory().setItem(17, chest.copy());
            player.getInventory().setItem(18, new ItemStack(Items.STICK, 6));
            player.getEnderChestInventory().setItem(16, new ItemStack(Items.STICK, 7));

            RebirthService.rebirthDue(scene.server, scene.data);
            ServerPlayer reborn = scene.server.getPlayerList().getPlayer(player.getUUID());
            helper.assertTrue(reborn != null && reborn != player && scene.data.isReborn(player.getUUID()),
                    "Setup: the reset must replace this player's profile");
            scene.track(reborn);
            helper.assertTrue(reborn.getInventory().countItem(Items.STICK) == 0
                            && reborn.getEnderChestInventory().countItem(Items.STICK) == 0,
                    "Ordinary items should clear with the new profile");
            helper.assertTrue(ItemStack.matches(hotbar, reborn.getInventory().getItem(7))
                            && ItemStack.matches(main, reborn.getInventory().getItem(19))
                            && ItemStack.matches(offhand, reborn.getOffhandItem())
                            && ItemStack.matches(chest, reborn.getEnderChestInventory().getItem(17))
                            && reborn.getInventory().countItem(proof.item) == 9
                            && reborn.getEnderChestInventory().countItem(proof.item) == 5,
                    "Stand-proof rebirth lost or duplicated protected inventory or Ender Chest slots");
        }
        helper.succeed();
    }

    // A world that is played alone is loaded by its host under another name; a game test server has no host of its own.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihHostRenamed", timeoutTicks = 40)
    public static void aDeadHostUnderAnotherNameGetsTheirHeldDropsAtTheRebirth(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihHostOwner");
            ServerPlayer before = scene.player("MihHostBefore", new Vec3(3.5D, 2.0D, 1.5D), true);
            preparePastCut(scene, owner, Set.of(before.getUUID()));
            MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withDead(true, false));
            ListTag drops = new ListTag();
            drops.add(new ItemStack(Items.STICK, 6).save(before.registryAccess()));
            scene.data.holdItems(before.getUUID(), drops);
            CompoundTag world = before.saveWithoutId(new CompoundTag());
            scene.offline(before);
            before.discard();

            ServerPlayer host = scene.player("MihHostNow", new Vec3(3.5D, 2.0D, 1.5D), true);
            StandUniqueness.hostGoesOn(host, world);
            UniverseResetService.onPlayerLogin(host);
            RebirthService.rebirthDue(scene.server, scene.data);
            ServerPlayer reborn = scene.server.getPlayerList().getPlayer(host.getUUID());
            scene.track(reborn);
            helper.assertTrue(reborn.getInventory().countItem(Items.STICK) == 6 && !scene.data.holdsItems(before.getUUID()),
                    "The held drops are still kept for the name the host had before: they have "
                            + reborn.getInventory().countItem(Items.STICK));
            helper.assertTrue(reborn != host && scene.data.isReborn(host.getUUID()), "The dead host was not reborn");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihHostRenamedBack", timeoutTicks = 40)
    public static void aHostBackUnderAnEarlierNameKeepsWhatTheyCarriedOverTheCrossing(GameTestHelper helper)
            throws IOException {
        Path file = null;
        try (Scene scene = new Scene(helper)) {
            ServerPlayer earlier = scene.player("MihHostFirst", new Vec3(5.5D, 2.0D, 1.5D), true);
            file = writeOfflineFixture(scene, earlier);
            scene.offline(earlier);
            earlier.discard();
            ServerPlayer crossed = scene.madeInHeaven("MihHostSecond");
            startInventoryCrossing(scene, crossed);
            scene.data.criticalElapsed = CriticalPointService.END_TICK - 1;
            scene.data.criticalLastTick = scene.server.getTickCount() - 1;
            CriticalPointService.tick(scene.server, scene.data);
            helper.assertTrue(scene.data.awaitsCriticalArrival(earlier.getUUID()), "Setup: the earlier name's own file is awaited");
            crossed.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 6));
            CompoundTag world = crossed.saveWithoutId(new CompoundTag());
            scene.offline(crossed);
            crossed.discard();

            ServerPlayer host = scene.add(earlier.getGameProfile(), new Vec3(5.5D, 2.0D, 1.5D), true);
            host.setRespawnPosition(Level.OVERWORLD, helper.absolutePos(new BlockPos(6, 2, 6)), 0.0F, true, false);
            host.getInventory().load(world.getList("Inventory", Tag.TAG_COMPOUND));
            Vec3 place = host.position();
            StandUniqueness.hostGoesOn(host, world);
            UniverseResetService.onPlayerLogin(host);
            helper.assertTrue(host.getInventory().countItem(Items.DIAMOND) == 6,
                    "The emptying that waited for the earlier name's file took what the host carries");
            helper.assertTrue(host.position().equals(place) && !scene.data.awaitsCriticalArrival(host.getUUID()),
                    "A host who has crossed already was moved to the new universe again, to " + host.position());
        }
        finally {
            if (file != null) {
                Files.deleteIfExists(file);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihStandProofRetained", timeoutTicks = 40)
    public static void standProofRebirthDoesNotDuplicateRetainedStacks(GameTestHelper helper) {
        try (Scene scene = new Scene(helper); StandProofFixture proof = new StandProofFixture(helper, true)) {
            ServerPlayer owner = scene.madeInHeaven("MihProofOwner");
            ServerPlayer player = scene.player("MihProofKept", new Vec3(3.5D, 2.0D, 1.5D), true);
            preparePastCut(scene, owner, Set.of(player.getUUID()));
            MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withDead(true, false));
            ItemStack kept = proof.stack(3, "Retained");
            player.getInventory().setItem(21, kept.copy());
            player.getInventory().setItem(20, new ItemStack(Items.STICK, 6));

            RebirthService.rebirthDue(scene.server, scene.data);
            ServerPlayer reborn = scene.server.getPlayerList().getPlayer(player.getUUID());
            helper.assertTrue(reborn != null && reborn != player && scene.data.isReborn(player.getUUID()),
                    "Setup: the reset must replace this player's profile");
            scene.track(reborn);
            helper.assertTrue(reborn.getInventory().getItem(20).is(Items.STICK),
                    "Ordinary retained inventory should survive");
            helper.assertTrue(ItemStack.matches(kept, reborn.getInventory().getItem(21))
                            && reborn.getInventory().countItem(proof.item) == kept.getCount(),
                    "Stand-proof rebirth gave a second copy of an already retained stack");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihStandProofDeath", timeoutTicks = 40)
    public static void standProofDeathDropsStayAtTheDeathSite(GameTestHelper helper) {
        try (Scene scene = new Scene(helper); StandProofFixture proof = new StandProofFixture(helper, false)) {
            ServerPlayer owner = scene.madeInHeaven("MihProofOwner");
            ServerPlayer player = scene.player("MihProofDeath", new Vec3(3.5D, 2.0D, 1.5D), true);
            MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withDead(true, false));
            scene.data.beginReset(owner.getUUID(), 30_000L, scene.level.getDayTime(),
                    TimeAccelerationMode.WORLD_ACCELERATES, Set.of(), scene.level.getGameTime());
            ItemStack protectedStack = proof.stack(5, "Original death site");
            ItemStack ordinary = new ItemStack(Items.STICK, 6);
            player.getInventory().setItem(19, protectedStack.copy());
            player.getInventory().setItem(20, ordinary.copy());
            Vec3 dropPoint = new Vec3(player.getX(), player.getEyeY() - 0.3F, player.getZ());

            player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE);

            List<ItemEntity> drops = scene.level.getEntitiesOfClass(ItemEntity.class,
                    new AABB(dropPoint, dropPoint).inflate(2.0D),
                    entity -> entity.getItem().is(proof.item) || entity.getItem().is(Items.STICK));
            try {
                helper.assertTrue(!player.isAlive() && scene.data.deadPending().contains(player.getUUID()),
                        "Setup: the real death during the cinematic must be tracked");
                ListTag held = scene.data.takeHeldItems(player.getUUID());
                helper.assertTrue(held != null && held.stream().anyMatch(tag -> tag instanceof CompoundTag stack
                                && ItemStack.parse(scene.level.registryAccess(), stack)
                                        .filter(item -> ItemStack.matches(ordinary, item)).isPresent()),
                        "Ordinary death drops should still be held for rebirth");
                helper.assertTrue(drops.stream().noneMatch(drop -> drop.getItem().is(Items.STICK)),
                        "Ordinary held items should not appear at the death site");
                helper.assertTrue(drops.size() == 1
                                && ItemStack.matches(protectedStack, drops.getFirst().getItem())
                                && drops.getFirst().position().distanceToSqr(dropPoint) < 1.0E-6D
                                && held.size() == 1 && player.getInventory().countItem(proof.item) == 0,
                        "Stand-proof death must leave the original stack at the death site exactly once");
            }
            finally {
                drops.forEach(Entity::discard);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihStandProofArrival", timeoutTicks = 40)
    public static void standProofSurvivorArrivalKeepsProtectedArmourInItsSlot(GameTestHelper helper) {
        try (Scene scene = new Scene(helper); StandProofFixture proof = new StandProofFixture(helper, false)) {
            ServerPlayer player = scene.player("MihProofArrival", new Vec3(3.5D, 2.0D, 1.5D), true);
            BlockPos destination = helper.absolutePos(new BlockPos(6, 2, 6));
            player.setRespawnPosition(Level.OVERWORLD, destination, 0.0F, true, false);
            ItemStack armour = proof.stack(1, "Worn");
            player.setItemSlot(EquipmentSlot.FEET, armour.copy());
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            helper.assertTrue(!player.getItemBySlot(EquipmentSlot.HEAD).is(STAND_PROOF),
                    "Setup: ordinary armour must be untagged");
            scene.data.advanceEpoch(1L, scene.level.getGameTime(), System.currentTimeMillis());

            helper.assertTrue(ArrivalService.arrive(player, scene.data) && player.blockPosition().equals(destination),
                    "Setup: the survivor must arrive at the selected spawn point");
            helper.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                            && player.getInventory().countItem(Items.IRON_HELMET) == 1,
                    "The reset should stow ordinary armour from the equipped slot");
            helper.assertTrue(ItemStack.matches(armour, player.getItemBySlot(EquipmentSlot.FEET))
                            && player.getInventory().countItem(proof.item) == 1,
                    "Stand-proof survivor arrival moved or duplicated protected armour");
        }
        helper.succeed();
    }

    private static final class StandProofFixture implements AutoCloseable {
        private final GameTestHelper helper;
        private final Item item;
        private final boolean originalKeepInventory;
        private final Map<TagKey<Item>, List<Holder<Item>>> originalTags = new IdentityHashMap<>();

        StandProofFixture(GameTestHelper helper, boolean keepInventory) {
            this.helper = helper;
            item = BuiltInRegistries.ITEM.get(STAND_PROOF_TEST_ITEM);
            helper.assertTrue(item != Items.AIR, "Setup: the stand-proof GameTest item must be registered");
            BuiltInRegistries.ITEM.getTags().forEach(pair ->
                    originalTags.put(pair.getFirst(), pair.getSecond().stream().toList()));
            originalTags.putIfAbsent(STAND_PROOF, List.of());
            Map<TagKey<Item>, List<Holder<Item>>> modified = new IdentityHashMap<>(originalTags);
            List<Holder<Item>> protectedItems = new ArrayList<>(originalTags.get(STAND_PROOF));
            protectedItems.add(item.builtInRegistryHolder());
            modified.put(STAND_PROOF, protectedItems);
            BuiltInRegistries.ITEM.bindTags(modified);
            originalKeepInventory = helper.getLevel().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
            helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY)
                    .set(keepInventory, helper.getLevel().getServer());
        }

        ItemStack stack(int count, String name) {
            ItemStack stack = new ItemStack(item, count);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
            helper.assertTrue(stack.is(STAND_PROOF) && !new ItemStack(Items.STICK).is(STAND_PROOF),
                    "Setup: fixture item should be stand-proof, and ordinary sticks should be untagged");
            return stack;
        }

        @Override
        public void close() {
            helper.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY)
                    .set(originalKeepInventory, helper.getLevel().getServer());
            BuiltInRegistries.ITEM.bindTags(originalTags);
        }
    }

    private static void preparePastCut(Scene scene, ServerPlayer owner, Set<UUID> dead) {
        long cut = scene.level.getGameTime() - 10L;
        scene.data.beginReset(owner.getUUID(), 30_000L, scene.level.getDayTime(),
                TimeAccelerationMode.WORLD_ACCELERATES, dead, cut - UniverseTimeline.CUT_TICK);
        scene.data.advanceEpoch(1L, cut, 0L);
        scene.data.finishCut();
    }

    private static void protectFromCut(Entity entity, long cutPoint) {
        entity.getPersistentData().putLong(C5_CUT_POINT, cutPoint);
    }

    private static final Map<UUID, Long> OFFLINE_CUT_POINTS = new HashMap<>();

    private static boolean isReset(TimeImmunities.Rewinder rewinder) {
        return rewinder.source().equals(MadeInHeavenAddon.id(MadeInHeavenAddon.UNIVERSE_RESET_NAME))
                && rewinder.user() != null;
    }

    static void registerC5Rule() {
        if (!c5RuleRegistered) {
            TimeImmunities.register(MadeInHeavenAddon.id("c5_game_test"),
                    (entity, question, point, rewinder) -> switch (question) {
                        case SHARES_ACCELERATION -> entity.getTags().contains(C5_ACCELERATION);
                        case EXEMPT_FROM_REWIND -> isReset(rewinder)
                                && entity.getPersistentData().contains(C5_CUT_POINT)
                                && entity.getPersistentData().getLong(C5_CUT_POINT) == point;
                        case EXEMPT_FROM_SLOW -> false;
                    });
            TimeImmunities.registerRewindEntities(MadeInHeavenAddon.id("c5_game_test_offline"),
                    (level, id, point, rewinder) -> isReset(rewinder)
                            && OFFLINE_CUT_POINTS.getOrDefault(id, Long.MIN_VALUE) == point);
            c5RuleRegistered = true;
        }
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihUniverseCut", timeoutTicks = 40)
    public static void theCutRunsItsStepsInOneTickAndOnlyOnce(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerLevel level = scene.level;
            ServerPlayer owner = scene.player("mih-cut-owner", new Vec3(1.5D, 2.0D, 1.5D), true);
            ServerPlayer survivor = scene.player("mih-cut-survivor", new Vec3(3.5D, 2.0D, 1.5D), true);
            ServerPlayer dead = scene.player("mih-cut-dead", new Vec3(5.5D, 2.0D, 1.5D), true);
            BlockPos bed = helper.absolutePos(new BlockPos(6, 2, 6));
            survivor.setRespawnPosition(Level.OVERWORLD, bed, 0.0F, true, false);
            owner.setRespawnPosition(Level.OVERWORLD, bed, 0.0F, true, false);
            List<ItemStack> armour = List.of(new ItemStack(Items.IRON_HELMET), new ItemStack(Items.IRON_CHESTPLATE),
                    new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.IRON_BOOTS));
            survivor.setItemSlot(EquipmentSlot.HEAD, armour.get(0).copy());
            survivor.setItemSlot(EquipmentSlot.CHEST, armour.get(1).copy());
            survivor.setItemSlot(EquipmentSlot.LEGS, armour.get(2).copy());
            survivor.setItemSlot(EquipmentSlot.FEET, armour.get(3).copy());
            Arrow flying = arrow(helper, new Vec3(2.5D, 4.0D, 4.5D), new Vec3(0.0D, 0.0D, 1.0D));
            Arrow resting = arrow(helper, new Vec3(3.5D, 2.0D, 4.5D), Vec3.ZERO);
            List<Entity> herd = new ArrayList<>();
            MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withRerollShare(1.0D));
            Sheep sheep = (Sheep) MadeInHeavenTellsGameTests.summoned(helper, EntityType.SHEEP,
                    new Vec3(1.5D, 2.0D, 5.5D), herd);
            DyeColor fleece = sheep.getColor();
            long t0 = 30_000L;
            long end = t0 + 744_000L;
            level.setDayTime(end);
            level.setWeatherParameters(0, 6000, true, false);
            AtomicInteger cuts = new AtomicInteger();
            Consumer<UniverseEvent.Cut> counter = event -> cuts.incrementAndGet();
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, UniverseEvent.Cut.class, counter);
            WholeWorldSession history = null;
            try {
                scene.data.beginReset(owner.getUUID(), t0, end, TimeAccelerationMode.WORLD_ACCELERATES,
                        Set.of(dead.getUUID()), level.getGameTime() - UniverseTimeline.CUT_TICK);
                helper.assertTrue(scene.data.stage() == UniverseStage.CINEMATIC && !scene.data.cutDone(),
                        "Setup: the reset's cinematic is under way");
                history = history(helper, scene.server, "cut");
                UniverseResetService.tick(scene.server);
                assertBarrier(helper, history, "The cut");

                UniverseSavedData data = scene.data;
                helper.assertTrue(data.cutDone() && data.stage() == UniverseStage.CATCH_UP && data.catchUpPending()
                                && !data.catchUpRunning(),
                        "(g) the cut is done and the catch-up waits for the cinematic's end");
                CompoundTag archive = data.archive();
                helper.assertTrue(archive != null && archive.getInt("Epoch") == 1
                                && archive.getLong("PreResetDayTime") == end && archive.getLong("T0") == t0
                                && archive.getBoolean("Raining"),
                        "(a) the record keeps the old universe's day time and weather: " + archive);
                helper.assertTrue(Files.isRegularFile(UniverseArchive.directory(scene.server, 1).resolve("record.dat"))
                                && Files.isRegularFile(UniverseArchive.directory(scene.server, 1).resolve("players")
                                        .resolve(dead.getStringUUID() + ".dat")),
                        "(a) the record and the dead's player data are archived");
                helper.assertTrue(level.getDayTime() == 0L && !level.isRaining(),
                        "(b) the new universe starts at day time 0 under a clear sky, got " + level.getDayTime());
                helper.assertTrue(data.epoch() == 1 && data.resetCount() == 1
                                && data.skySeed() == UniverseCut.skySeed(level.getSeed(), 1) && data.skySeed() != 0L,
                        "(c) epoch 1 with its own sky seed");
                for (ServerPlayer arrived : List.of(owner, survivor)) {
                    helper.assertTrue(arrived.blockPosition().equals(bed) && data.isSurvivor(arrived.getUUID())
                                    && UniversePlayerData.of(arrived).epochSeen() == 1,
                            "(d) " + arrived.getGameProfile().getName() + " wakes at his respawn point "
                                    + bed + ", is at " + arrived.blockPosition());
                }
                for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                        EquipmentSlot.FEET)) {
                    helper.assertTrue(survivor.getItemBySlot(slot).isEmpty(), "(d) armour off: " + slot);
                }
                for (ItemStack piece : armour) {
                    helper.assertTrue(survivor.getInventory().contains(piece), "(d) armour in the inventory: " + piece);
                }
                helper.assertTrue(dead.isSpectator() && UniversePlayerData.of(dead).spectating()
                                && UniversePlayerData.of(dead).previousGameMode() == GameType.SURVIVAL
                                && !data.isSurvivor(dead.getUUID()),
                        "(e) the dead spectate, their game mode kept");
                helper.assertTrue(flying.isRemoved() && !resting.isRemoved(),
                        "(f) projectiles in flight are gone, the rest stays");
                helper.assertTrue(cuts.get() == 1, "(f) UniverseEvent.Cut once, got " + cuts.get());
                helper.assertTrue(sheep.getPersistentData().getInt(NatureRerollService.STAMP) == 1
                                && sheep.getColor() != fleece,
                        "(f) at share 1 the cut gives a summoned NoAI sheep another fleece than its " + fleece
                                + ", got " + sheep.getColor() + " stamp "
                                + sheep.getPersistentData().getInt(NatureRerollService.STAMP));

                UniverseResetService.tick(scene.server);
                UniverseCut.apply(scene.server, data);
                helper.assertTrue(cuts.get() == 1 && data.epoch() == 1 && data.resetCount() == 1,
                        "cutDone keeps the cut from being applied twice");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(counter);
                if (history != null) {
                    history.close();
                }
                resting.discard();
                flying.discard();
                herd.forEach(Entity::discard);
                UniverseArchive.delete(scene.server, 1);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihUniverseRestartCinematic", timeoutTicks = 40)
    public static void aStopBeforeTheCutAppliesItAtTheNextStartWithoutTheCinematic(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            long t0 = 48_000L;
            scene.level.setDayTime(t0 + 744_000L);
            scene.data.beginReset(UUID.randomUUID(), t0, scene.level.getDayTime(),
                    TimeAccelerationMode.WORLD_ACCELERATES, Set.of(), scene.level.getGameTime());
            UniverseSavedData before = scene.data;
            UniverseSavedData restarted = scene.restart();
            helper.assertTrue(restarted != before && UniverseSavedData.get(scene.server) == restarted
                            && restarted.stage() == UniverseStage.CINEMATIC
                            && !restarted.cutDone() && restarted.cinematicKind() == CinematicKind.RESET
                            && restarted.t0() == t0,
                    "Setup: the saved record comes back in the cinematic, before the cut");
            UniverseResetService.onServerStarted(scene.server);
            helper.assertTrue(restarted.cutDone() && restarted.stage() == UniverseStage.CATCH_UP
                            && restarted.cinematicKind() == CinematicKind.NONE && restarted.epoch() == 1
                            && scene.level.getDayTime() == 0L,
                    "A restart in the cinematic applies the cut at once, without the cinematic");
            UniverseResetService.tick(scene.server);
            helper.assertTrue(restarted.catchUpRunning() && restarted.curveStart() == 0L
                            && restarted.curve().distance() == t0,
                    "and goes on to the catch-up, from day time 0 to T0");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihUniverseRestartCatchUp", timeoutTicks = 40)
    public static void aStopInTheCatchUpContinuesItTickForTick(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-restart-owner");
            long t0 = 240_000L;
            scene.runToCatchUp(owner, t0, Set.of());
            long first = scene.data.curveTick();
            for (int tick = 0; tick < 500; tick++) {
                UniverseResetService.tick(scene.server);
            }
            UniverseSavedData before = scene.data;
            long curveTick = before.curveTick();
            CatchUpCurve curve = before.curve();
            helper.assertTrue(before.catchUpRunning() && curveTick == first + 500L
                            && scene.level.getDayTime() == curve.position(curveTick),
                    "Setup: 500 ticks into the catch-up, got tick " + curveTick + " from " + first);
            TimeAccelerationService.clear(scene.level, TimeAccelerationService.ClearReason.SERVER_STOP);
            UniverseSavedData restarted = scene.restart();
            UniverseResetService.onServerStarted(scene.server);
            // a single-player host joins his own server only after it has started ticking
            List<ServerPlayer> away = scene.emptyServer();
            try {
                for (int tick = 0; tick <= 3 * CatchUpService.OFFLINE_STOP_TICKS; tick++) {
                    UniverseResetService.tick(scene.server);
                }
            }
            finally {
                scene.refill(away);
            }
            helper.assertTrue(restarted.catchUpRunning() && restarted.curveTick() == curveTick,
                    "With nobody on the server since its start the catch-up waits for its owner, got tick "
                            + restarted.curveTick() + ", running " + restarted.catchUpRunning());
            UniverseResetService.tick(scene.server);
            CatchUpCurve again = restarted.curve();
            helper.assertTrue(restarted.catchUpRunning() && restarted.curveTick() == curveTick + 1L
                            && again.distance() == curve.distance() && again.growth() == curve.growth()
                            && again.phaseTicks() == curve.phaseTicks()
                            && scene.level.getDayTime() == again.position(curveTick + 1L),
                    "The saved curve goes on with its next tick, got tick " + restarted.curveTick() + " at "
                            + scene.level.getDayTime());
            helper.assertTrue(MadeInHeavenAddon.accelerationState(scene.level).isCatchUp(),
                    "The owner's session is back after the restart");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihUniverseRebirth", timeoutTicks = 40)
    public static void theDeadSpectateAcrossALogoutAndAreRebornAsNewPersonsAtCompletion(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-rebirth-owner");
            ServerPlayer dead = scene.player("mih-rebirth-dead", new Vec3(4.5D, 2.0D, 1.5D), true);
            UUID awayUuid = UUID.randomUUID();
            give(scene.server, dead);
            long t0 = 2_000L;
            scene.runToCut(owner, t0, Set.of(dead.getUUID(), awayUuid));
            helper.assertTrue(dead.isSpectator(), "Setup: the dead spectate after the cut");

            ServerPlayer back = scene.relogin(dead);
            helper.assertTrue(back != dead && back.isSpectator() && UniversePlayerData.of(back).spectating()
                            && UniversePlayerData.of(back).previousGameMode() == GameType.SURVIVAL,
                    "A dead player who logs out and back in still spectates");
            ServerPlayer away = scene.join(new GameProfile(awayUuid, "mih-rebirth-away"));
            helper.assertTrue(away.isSpectator(), "A dead player offline at the cut spectates from his login");

            scene.endCinematic();
            WholeWorldSession history = history(helper, scene.server, "completion");
            try {
                for (int tick = 0; tick < 1000 && scene.data.stage() != UniverseStage.COMPLETE; tick++) {
                    UniverseResetService.tick(scene.server);
                }
                helper.assertTrue(scene.data.stage() == UniverseStage.COMPLETE && scene.level.getDayTime() == t0,
                        "The catch-up lands exactly on T0 and completes, at " + scene.level.getDayTime());
                assertBarrier(helper, history, "The completion");
            }
            finally {
                history.close();
            }
            for (UUID uuid : List.of(dead.getUUID(), awayUuid)) {
                ServerPlayer reborn = scene.server.getPlayerList().getPlayer(uuid);
                helper.assertTrue(reborn != null && reborn != back && reborn != away, "Reborn through a respawn");
                scene.track(reborn);
                helper.assertTrue(!reborn.isSpectator() && reborn.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                                && UniversePlayerData.of(reborn).reborn()
                                && UniversePlayerData.of(reborn).rebornEpoch() == 1
                                && scene.data.isReborn(uuid) && !scene.data.deadPending().contains(uuid),
                        "Reborn in his own game mode, with the dopamine mark");
            }
            ServerPlayer reborn = scene.server.getPlayerList().getPlayer(dead.getUUID());
            assertNewPerson(helper, scene.server, reborn);
            helper.assertTrue(!Files.exists(UniverseArchive.directory(scene.server, 1)) && scene.data.archive() == null,
                    "The archive goes when the catch-up completes");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihUniverseSecondReset", timeoutTicks = 40)
    public static void theUsersDeathFreezesTheDateStripsHisStandAndRebornsTheDead(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-second-owner");
            ServerPlayer dead = scene.player("mih-second-dead", new Vec3(4.5D, 2.0D, 1.5D), true);
            give(scene.server, dead);
            long t0 = 240_000L;
            scene.runToCatchUp(owner, t0, Set.of(dead.getUUID()));
            for (int tick = 0; tick < 300; tick++) {
                UniverseResetService.tick(scene.server);
            }
            long reached = scene.level.getDayTime();
            helper.assertTrue(reached > 0L && reached < t0 && dead.isSpectator(),
                    "Setup: the catch-up runs, at " + reached);
            AtomicInteger resets = new AtomicInteger();
            Consumer<UniverseEvent.SecondReset> counter = event -> resets.incrementAndGet();
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, UniverseEvent.SecondReset.class, counter);
            WholeWorldSession history = history(helper, scene.server, "second_reset");
            try {
                owner.kill();
                assertBarrier(helper, history, "The second reset");
            }
            finally {
                NeoForge.EVENT_BUS.unregister(counter);
                history.close();
            }
            UniverseSavedData data = scene.data;
            helper.assertTrue(!owner.isAlive() && data.stage() == UniverseStage.SECOND_RESET && data.epoch() == 1
                            && !data.catchUpRunning() && resets.get() == 1
                            && !MadeInHeavenAddon.accelerationState(scene.level).hasSession()
                            && data.cinematicKind() == CinematicKind.SECOND_RESET,
                    "The user's death before T0 is the second reset, with no new universe");
            StandPower power = StandPower.get(owner);
            helper.assertTrue(power == null || !power.hasPower(), "The user loses his Stand entirely");
            long frozen = scene.level.getDayTime();
            for (int tick = 0; tick < 200; tick++) {
                UniverseResetService.tick(scene.server);
            }
            helper.assertTrue(frozen == reached && scene.level.getDayTime() == frozen,
                    "The date stops where it is: " + reached + " -> " + frozen + " -> " + scene.level.getDayTime());
            ServerPlayer reborn = scene.server.getPlayerList().getPlayer(dead.getUUID());
            helper.assertTrue(reborn != null && reborn != dead && !reborn.isSpectator() && data.isReborn(dead.getUUID()),
                    "The dead are reborn at the second reset");
            scene.track(reborn);
            assertNewPerson(helper, scene.server, reborn);
            helper.assertTrue(data.keptArchives().contains(1) && Files.exists(UniverseArchive.directory(scene.server, 1)),
                    "The archive is kept for administrators");
            UniverseArchive.delete(scene.server, 1);
        }
        helper.succeed();
    }

    // KC-6: the merged climb's critical crossing is the end of the timeline it crosses once its arrivals are done and the
    // reset is counted, not before: what King Crimson foresaw in it and the fate it decided are void then (R3-09).
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihCriticalBarrier", timeoutTicks = 40)
    public static void theCriticalCrossingEndsTheOldTimelineInTheWorldsHistoryAtItsFinishNotAtItsEntry(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            UniverseGate.forceMultiplayerForTests(false);
            ServerPlayer owner = scene.madeInHeaven("mih-critical-owner");
            WholeWorldSession history = history(helper, scene.server, "critical");
            try {
                int epoch = FateLedger.barrierEpoch(scene.server);
                startInventoryCrossing(scene, owner);
                helper.assertTrue(scene.data.criticalInProgress() && history.state() != HistorySession.State.CLOSED
                                && FateLedger.barrierEpoch(scene.server) == epoch,
                        "The entry into the crossing ended the timeline: the history is " + history.state()
                                + " and the barrier epoch " + FateLedger.barrierEpoch(scene.server) + ", it was " + epoch);
                // the last step of the crossing, as the server's next tick takes it
                scene.data.criticalElapsed = CriticalPointService.END_TICK - 1;
                scene.data.criticalLastTick = scene.server.getTickCount() - 1;
                CriticalPointService.tick(scene.server, scene.data);
                helper.assertTrue(!scene.data.criticalInProgress() && scene.data.resetCount() == 1,
                        "Setup: the crossing did not finish, its elapsed time is " + scene.data.criticalElapsed);
                assertBarrier(helper, history, "The finish of the critical crossing");
                helper.assertTrue(FateLedger.barrierEpoch(scene.server) == epoch + 1,
                        "The finish of the crossing did not tell the fate runtime of the end of the timeline once: the epoch is "
                                + FateLedger.barrierEpoch(scene.server) + ", it was " + epoch);
            }
            finally {
                history.close();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihUniverseArrival", timeoutTicks = 40)
    public static void arrivalStowsTheArmourAndDropsWhatAFullInventoryCannotTake(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer full = scene.player("mih-arrival-full", new Vec3(1.5D, 2.0D, 1.5D), true);
            ServerPlayer room = scene.player("mih-arrival-room", new Vec3(3.5D, 2.0D, 1.5D), true);
            BlockPos fullBed = helper.absolutePos(new BlockPos(1, 2, 6));
            BlockPos roomBed = helper.absolutePos(new BlockPos(6, 2, 6));
            full.setRespawnPosition(Level.OVERWORLD, fullBed, 0.0F, true, false);
            room.setRespawnPosition(Level.OVERWORLD, roomBed, 0.0F, true, false);
            for (ServerPlayer player : List.of(full, room)) {
                for (int slot = 0; slot < 36; slot++) {
                    player.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
                }
                player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
                player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
                player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
            }
            room.getInventory().setItem(9, ItemStack.EMPTY);
            scene.data.advanceEpoch(1L, scene.level.getGameTime(), System.currentTimeMillis());
            helper.assertTrue(ArrivalService.arrive(full, scene.data) && ArrivalService.arrive(room, scene.data),
                    "Both survivors arrive");
            List<ItemEntity> fullDrops = scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(fullBed).inflate(1.5D));
            List<ItemEntity> roomDrops = scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(roomBed).inflate(1.5D));
            try {
                helper.assertTrue(full.blockPosition().equals(fullBed) && room.blockPosition().equals(roomBed),
                        "Each wakes at his respawn point");
                helper.assertTrue(fullDrops.size() == 4 && fullDrops.stream().allMatch(item -> item.getDeltaMovement()
                                        .lengthSqr() < 1.0E-6D && isDiamondArmour(item.getItem())),
                        "A full inventory: all four pieces lie at his feet, got " + fullDrops.size());
                helper.assertTrue(roomDrops.size() == 3 && isDiamondArmour(room.getInventory().getItem(9)),
                        "One free slot takes the first piece, three lie at his feet, got " + roomDrops.size());
                for (ServerPlayer player : List.of(full, room)) {
                    helper.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                                    && player.getItemBySlot(EquipmentSlot.FEET).isEmpty(),
                            "No armour is worn after the arrival");
                }
                helper.assertTrue(!ArrivalService.arrive(full, scene.data), "A survivor arrives once per universe");
            }
            finally {
                fullDrops.forEach(Entity::discard);
                roomDrops.forEach(Entity::discard);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihUniverseLimit", timeoutTicks = 40)
    public static void theResetLimitHasNoCooldown(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-limit-owner");
            helper.assertTrue(StandPower.get(owner).isAbilityUnlocked(MadeInHeavenAddon.UNIVERSE_RESET_NAME),
                    "Setup: the owner has the universe reset skill");
            StandPower.get(owner).setStamina(0.0F);
            TimeAccelerationState climb = new TimeAccelerationState();
            climb.begin(owner.getUUID(), TimeAccelerationMode.WORLD_ACCELERATES);
            climb.recordStart(5_000L);

            UniverseGate.forceMultiplayerForTests(false);
            for (int done = 0; done < 3; done++) {
                scene.data.wipe();
                for (int reset = 0; reset < done * 4; reset++) {
                    scene.data.advanceEpoch(1L, 0L, System.currentTimeMillis());
                }
                UniverseResetService.onClimbEnd(owner, climb);
                helper.assertTrue(scene.data.stage() == UniverseStage.CINEMATIC
                                && scene.data.cinematicKind() == CinematicKind.RESET && scene.data.t0() == 5_000L,
                        "Single player has no limit and no cooldown (after " + (done * 4)
                                + " resets, the last one this instant), even at 0 stamina");
            }

            UniverseGate.forceMultiplayerForTests(true);
            scene.data.wipe();
            UniverseResetService.onClimbEnd(owner, climb);
            helper.assertTrue(scene.data.stage() == UniverseStage.CINEMATIC,
                    "Multiplayer allows its first reset");
            scene.data.wipe();
            scene.data.advanceEpoch(1L, 0L, System.currentTimeMillis());
            scene.data.complete(0L, System.currentTimeMillis());
            scene.listener(owner).messages.clear();
            UniverseResetService.onClimbEnd(owner, climb);
            helper.assertTrue(scene.data.stage() == UniverseStage.COMPLETE && scene.data.epoch() == 1
                            && scene.data.resetCount() == 1 && scene.data.ownerUuid() == null
                            && scene.data.cinematicKind() == CinematicKind.EFFECT_ONLY,
                    "After the limit only the cinematic plays and nothing changes");
            helper.assertTrue(scene.listener(owner).messages.contains("rotp_mih.universe.limit_reached"),
                    "with the message, got " + scene.listener(owner).messages);

            MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS.withLimits(3, -1));
            scene.data.wipe();
            scene.data.advanceEpoch(1L, 0L, System.currentTimeMillis());
            scene.data.advanceEpoch(1L, 0L, System.currentTimeMillis());
            UniverseResetService.onClimbEnd(owner, climb);
            helper.assertTrue(scene.data.stage() == UniverseStage.CINEMATIC, "A limit of 3 allows the third");
            scene.data.wipe();
            for (int reset = 0; reset < 3; reset++) {
                scene.data.advanceEpoch(1L, 0L, System.currentTimeMillis());
            }
            UniverseResetService.onClimbEnd(owner, climb);
            helper.assertTrue(scene.data.stage() == UniverseStage.NONE
                            && scene.data.cinematicKind() == CinematicKind.EFFECT_ONLY,
                    "and refuses the fourth");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihUniverseOffline", timeoutTicks = 40)
    public static void fiveSecondsOfflineStopTheCatchUpAndItsNextGrowsFromSlow(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-offline-owner");
            ServerPlayer dead = scene.player("mih-offline-dead", new Vec3(4.5D, 2.0D, 1.5D), true);
            long t0 = 240_000L;
            scene.runToCatchUp(owner, t0, Set.of(dead.getUUID()));
            for (int tick = 0; tick < 200; tick++) {
                UniverseResetService.tick(scene.server);
            }
            helper.assertTrue(LevelTimeRates.rate(LevelTimeRates.Channel.RANDOM_TICKS, scene.level) > 1.0F,
                    "Setup: the world accelerates in the catch-up");
            scene.offline(owner);
            // the owner was on since the start, so his five seconds run even with nobody else on
            List<ServerPlayer> away = scene.emptyServer();
            try {
                for (int tick = 0; tick < CatchUpService.OFFLINE_STOP_TICKS; tick++) {
                    UniverseResetService.tick(scene.server);
                }
            }
            finally {
                scene.refill(away);
            }
            helper.assertTrue(scene.data.catchUpRunning()
                            && LevelTimeRates.rate(LevelTimeRates.Channel.RANDOM_TICKS, scene.level) == 1.0F,
                    "Five seconds offline: the catch-up waits, the world's rates back to 1");
            long held = scene.level.getDayTime();
            UniverseResetService.tick(scene.server);
            helper.assertTrue(!scene.data.catchUpRunning() && scene.data.stage() == UniverseStage.CATCH_UP
                            && scene.data.epoch() == 1 && scene.level.getDayTime() == held,
                    "More than five seconds: a manual stop, not a death; the universe stays incomplete");
            ServerPlayer reborn = scene.server.getPlayerList().getPlayer(dead.getUUID());
            helper.assertTrue(reborn != null && reborn != dead && scene.data.isReborn(dead.getUUID()),
                    "The dead are reborn when the catch-up stops");
            scene.track(reborn);

            scene.online(owner);
            helper.assertTrue(scene.data.awaitsCatchUpBy(owner.getUUID()) && CatchUpService.resume(owner),
                    "The owner's next acceleration takes up the catch-up");
            CatchUpCurve curve = scene.data.curve();
            helper.assertTrue(scene.data.catchUpRunning() && scene.data.curveTick() == 0L
                            && curve.distance() == t0 - held && curve.phase(0L) == 1
                            && curve.step(0L) <= CatchUpCurve.DAY_TIME_PER_PHASE + 1L,
                    "growing from slow again, still to T0: distance " + curve.distance() + ", first step "
                            + curve.step(0L));
        }
        helper.succeed();
    }

    // Disabler table MH1: the session acts on the whole of each level it covers, so the press's place in it does not matter.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihUniverseDisablerClimb", timeoutTicks = 40)
    public static void aDisablerAnywhereInTheOverworldEndsAnotherUsersClimb(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-disabler-climb-owner");
            TimeAccelerationState state = MadeInHeavenAddon.accelerationState(scene.level);
            state.begin(owner.getUUID(), TimeAccelerationMode.WORLD_ACCELERATES);
            state.recordStart(scene.level.getDayTime());
            StandNullificationEvent.post(owner, owner.position(), 8.0D, DISABLER);
            helper.assertTrue(state.hasSession(), "The owner's own nullification leaves his climb alone");
            ServerLevel nether = scene.server.getLevel(Level.NETHER);
            helper.assertTrue(nether != null, "Setup: the Nether exists");
            StandNullificationEvent.post(caster(nether, new Vec3(0.5D, 70.0D, 0.5D)), new Vec3(0.5D, 70.0D, 0.5D), 8.0D,
                    DISABLER);
            helper.assertTrue(state.hasSession(), "A climb's time runs in the Overworld only: a press in the Nether is no answer");
            Vec3 far = owner.position().add(300.0D, 0.0D, 300.0D);
            StandNullificationEvent.post(caster(scene.level, far), far, 8.0D, DISABLER);
            helper.assertTrue(!state.hasSession() && !state.active(),
                    "A press 300 blocks away in the Overworld ends another user's climb");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihUniverseDisablerCatchUp", timeoutTicks = 40)
    public static void aDisablerStopsAnotherUsersCatchUpAsAManualStop(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("mih-disabler-catchup-owner");
            ServerPlayer dead = scene.player("mih-disabler-catchup-dead", new Vec3(4.5D, 2.0D, 1.5D), true);
            long t0 = 240_000L;
            scene.runToCatchUp(owner, t0, Set.of(dead.getUUID()));
            for (int tick = 0; tick < 100; tick++) {
                UniverseResetService.tick(scene.server);
            }
            long held = scene.level.getDayTime();
            List<UniverseEvent.StopReason> reasons = new ArrayList<>();
            Consumer<UniverseEvent.CatchUpStopped> listener = event -> reasons.add(event.reason());
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, UniverseEvent.CatchUpStopped.class, listener);
            try {
                ServerLevel nether = scene.server.getLevel(Level.NETHER);
                helper.assertTrue(nether != null, "Setup: the Nether exists");
                StandNullificationEvent.post(caster(nether, new Vec3(0.5D, 70.0D, 0.5D)), new Vec3(0.5D, 70.0D, 0.5D),
                        8.0D, DISABLER);
            }
            finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
            UniverseResetService.tick(scene.server);
            helper.assertTrue(reasons.equals(List.of(UniverseEvent.StopReason.NULLIFIED)) && !scene.data.catchUpRunning()
                            && scene.data.stage() == UniverseStage.CATCH_UP && scene.data.epoch() == 1
                            && !MadeInHeavenAddon.accelerationState(scene.level).hasSession()
                            && scene.level.getDayTime() == held && scene.data.awaitsCatchUpBy(owner.getUUID()),
                    "A catch-up running in every dimension stops at a press in the Nether as a manual stop: "
                            + reasons + ", day time " + held + " -> " + scene.level.getDayTime());
            ServerPlayer reborn = scene.server.getPlayerList().getPlayer(dead.getUUID());
            helper.assertTrue(reborn != null && reborn != dead && scene.data.isReborn(dead.getUUID()),
                    "The dead are reborn when the catch-up stops");
            scene.track(reborn);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC8Climb", timeoutTicks = 40)
    public static void worldEffectsAlterAndCancelMadeInHeavenClimb(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihC8ClimbOwner");
            ServerPlayer editor = scene.player("MihC8ClimbEdit", new Vec3(4.5D, 2.0D, 1.5D), true);
            TimeAccelerationState state = MadeInHeavenAddon.accelerationState(scene.level);
            helper.assertTrue(madeInHeavenEffects(scene.level).isEmpty(), "No session must mean no MIH effects");
            helper.assertTrue(TimeAccelerationService.startByFate(owner, TimeAccelerationMode.OTHERS_FALL_BEHIND),
                    "Setup: the native Mode A climb could not start");
            state.advance(11);
            TimeAccelerationService.tick(scene.server);
            List<WorldEffects.Entry> rows = madeInHeavenEffects(scene.level);
            helper.assertTrue(rows.size() == 1, "Mode A registered a weather row alongside its acceleration");
            WorldEffects.Entry row = rows.getFirst();
            ServerLevel nether = scene.server.getLevel(Level.NETHER);
            helper.assertTrue(nether != null && madeInHeavenEffects(nether).isEmpty(),
                    "The overworld climb escaped to the Nether");
            helper.assertTrue(row.type() == WorldEffects.Type.TIME_ACCELERATION && row.owner() == owner
                            && row.magnitude().equals(new WorldEffects.Magnitude(4, "multiplier"))
                            && row.bounds().equals(new WorldEffects.Bounds(1, 4)) && row.canAlter() && row.canCancel(),
                    "The acceleration row did not describe its running native session");
            helper.assertTrue(!row.alter(caster(nether, new Vec3(0.5D, 70.0D, 0.5D)), 2)
                            && !row.alter(editor, 0) && !row.alter(editor, 2.5) && !row.alter(editor, 5),
                    "An out-of-scope or unsupported alteration changed the climb");
            helper.assertTrue(row.alter(editor, 2), "The live acceleration refused a supported lower multiplier");
            WorldEffects.Entry altered = WorldEffects.find(scene.level, row.key()).orElseThrow();
            helper.assertTrue(altered.magnitude().equals(new WorldEffects.Magnitude(2, "multiplier"))
                            && altered.bounds().equals(new WorldEffects.Bounds(1, 2)) && !row.alter(editor, 3),
                    "The row kept its key but did not enforce its new live bound");
            helper.assertTrue(TimeLagService.multiplier(scene.level) == 2
                            && LevelTimeRates.rate(LevelTimeRates.Channel.TIME, scene.level) == 2.0F
                            && EntityTimeRates.rate(EntityTimeRates.Channel.BEING, owner) == 2.0F
                            && EntityTimeRates.rate(EntityTimeRates.Channel.BEING, editor) == 0.5F
                            && EntityTimeRates.rate(EntityTimeRates.Channel.STAND_ACTIONS, editor) == 0.5F,
                    "The real world and living-entity time consumers missed the rate alteration");

            TimeAccelerationStatePayload snapshot = scene.listener(editor).accelerationSnapshots.getLast();
            RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess());
            try {
                TimeAccelerationStatePayload.STREAM_CODEC.encode(wire, snapshot);
                TimeAccelerationStatePayload decoded = TimeAccelerationStatePayload.STREAM_CODEC.decode(wire);
                TimeAccelerationState client = new TimeAccelerationState();
                client.applyClientSnapshot(decoded.ownerUuid(), decoded.active(), decoded.phase(), decoded.mode(),
                        decoded.kind(), decoded.allLevels(), decoded.multiplierLimit());
                helper.assertTrue(decoded.equals(snapshot) && client.multiplier() == 2 && client.isOwner(owner.getUUID()),
                        "The actual outgoing acceleration snapshot lost the lower rate on the wire");
            }
            finally {
                wire.release();
            }

            state.advance(26);
            TimeAccelerationService.tick(scene.server);
            helper.assertTrue(WorldEffects.find(scene.level, row.key()).orElseThrow().magnitude().value() == 2.0D,
                    "A native phase change escaped the lower multiplier");
            helper.assertTrue(TimeAccelerationService.togglePause(owner) && WorldEffects.find(scene.level, row.key()).isEmpty()
                            && !row.cancel(editor) && TimeAccelerationService.togglePause(owner)
                            && WorldEffects.find(scene.level, row.key()).isPresent(),
                    "Pause must hide the row while preserving its occurrence on resume");
            helper.assertTrue(row.alter(editor, 1) && !WorldEffects.find(scene.level, row.key()).orElseThrow().canAlter()
                            && LevelTimeRates.rate(LevelTimeRates.Channel.TIME, scene.level) == 1.0F
                            && TimeLagService.mode(editor) == TimeLagService.Mode.NONE,
                    "Multiplier one did not bring world time and held-back players to their ordinary rates");

            StandPower power = StandPower.get(owner);
            power.setAbilityCooldown(MadeInHeavenAddon.TIME_SYSTEM_NAME, 10);
            float stamina = power.getStamina();
            helper.assertTrue(row.cancel(editor) && !state.hasSession()
                            && WorldEffects.find(scene.level, row.key()).isEmpty()
                            && power.getAbilityCooldown(MadeInHeavenAddon.TIME_SYSTEM_NAME) == 10
                            && power.getStamina() == stamina && TimeLagService.multiplier(scene.level) == 1,
                    "Interruption failed to release the climb or changed its owner's cooldown or stamina");
            helper.assertTrue(TimeAccelerationService.startByFate(owner, TimeAccelerationMode.OTHERS_FALL_BEHIND)
                            && madeInHeavenEffects(scene.level).size() == 1
                            && !madeInHeavenEffects(scene.level).getFirst().key().equals(row.key())
                            && madeInHeavenEffects(scene.level).getFirst().magnitude().value() == 2.0D
                            && !row.cancel(editor) && !row.alter(editor, 1),
                    "An ended row affected a new cast by the same owner");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC8Weather", timeoutTicks = 40)
    public static void worldEffectsAlterAndReleaseOnlyMadeInHeavenWeather(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        guardedStep(scene::close, () -> {
            ServerPlayer owner = scene.madeInHeaven("MihC8Weather");
            ServerPlayer editor = scene.player("MihC8WeatherEdit", new Vec3(4.5D, 2.0D, 1.5D), true);
            double attackSpeed = owner.getAttributeValue(Attributes.ATTACK_SPEED);
            TimeAccelerationState state = MadeInHeavenAddon.accelerationState(scene.level);
            ServerLevelData weather = scene.server.getWorldData().overworldData();
            scene.level.setWeatherParameters(0, 6000, true, false);
            helper.assertTrue(madeInHeavenEffects(scene.level).isEmpty(), "Vanilla rain had no MIH owner");
            helper.assertTrue(TimeAccelerationService.startByFate(owner, TimeAccelerationMode.WORLD_ACCELERATES),
                    "Setup: the native Mode B climb could not start");
            state.advance(11);
            scene.level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, scene.server);
            helper.assertTrue(madeInHeavenEffects(scene.level).size() == 1,
                    "The weather type was listed while the vanilla cycle was disabled");
            scene.level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(true, scene.server);

            List<WorldEffects.Entry> rows = madeInHeavenEffects(scene.level);
            helper.assertTrue(rows.size() == 2 && rows.getFirst().type() == WorldEffects.Type.TIME_ACCELERATION
                            && rows.getLast().type() == WorldEffects.Type.WEATHER
                            && !rows.getFirst().key().equals(rows.getLast().key()),
                    "One MIH provider did not expose separately keyed acceleration and weather rows");
            WorldEffects.Entry acceleration = rows.getFirst();
            WorldEffects.Entry row = rows.getLast();
            helper.assertTrue(row.owner() == owner && row.magnitude().equals(new WorldEffects.Magnitude(1, "weather"))
                            && row.bounds().equals(new WorldEffects.Bounds(0, 2)) && row.canAlter() && row.canCancel(),
                    "The weather row did not describe its owner and current rain type");

            helper.assertTrue(acceleration.alter(editor, 3), "Mode B refused a supported lower multiplier");
            for (LevelTimeRates.Channel channel : LevelTimeRates.Channel.values()) {
                helper.assertTrue(LevelTimeRates.rate(channel, scene.level) == 3.0F,
                        "Mode B missed the new multiplier on level channel " + channel);
            }
            ItemEntity item = new ItemEntity(scene.level, owner.getX(), owner.getY(), owner.getZ(),
                    new ItemStack(Items.STICK));
            helper.assertTrue(EntityTimeRates.rate(EntityTimeRates.Channel.ENTITY_TICK, item) == 3.0F
                            && Math.abs(owner.getAttributeValue(Attributes.ATTACK_SPEED) - attackSpeed * 3.0D) < 1.0E-6D,
                    "Non-living world ticks or the owner's attack rate missed the Mode B multiplier");
            TimeAccelerationService.tick(scene.server);
            helper.assertTrue(weather.getRainTime() == 5998,
                    "The live weather countdown did not receive exactly two extra ticks at multiplier three");

            helper.assertTrue(!row.alter(editor, 1) && !row.alter(editor, 1.5) && !row.alter(editor, 3)
                            && row.alter(editor, 2) && weather.isRaining() && weather.isThundering()
                            && WorldEffects.find(scene.level, row.key()).orElseThrow().magnitude().value() == 2.0D,
                    "Weather alteration must accept a different integral weather type and refresh the live row");
            helper.assertTrue(row.alter(editor, 0) && !weather.isRaining() && !weather.isThundering()
                            && weather.getClearWeatherTime() > 0 && row.alter(editor, 1)
                            && weather.isRaining() && !weather.isThundering(),
                    "The weather row did not apply the native clear, rain and thunder states");
            helper.assertTrue(row.cancel(editor) && WorldEffects.find(scene.level, row.key()).isEmpty()
                            && !row.alter(editor, 2) && !row.cancel(editor)
                            && WorldEffects.find(scene.level, acceleration.key()).isPresent() && state.active(),
                    "Cancelling weather must release only weather ownership");

            int rainTime = weather.getRainTime();
            int ticks = state.tickCounter();
            TimeAccelerationService.tick(scene.server);
            helper.assertTrue(weather.getRainTime() == rainTime,
                    "Released weather still received extra Made in Heaven ticks");
            helper.assertTrue(state.tickCounter() == ticks + 1
                            && LevelTimeRates.rate(LevelTimeRates.Channel.TIME, scene.level) == 3.0F,
                    "Releasing the weather stopped or changed the acceleration");
            helper.runAfterDelay(1, () -> {
                try (scene) {
                    helper.assertTrue(weather.getRainTime() == rainTime - 1
                                    && WorldEffects.find(scene.level, acceleration.key()).isPresent()
                                    && WorldEffects.find(scene.level, row.key()).isEmpty(),
                            "The actual next level tick must advance natural weather once while the climb continues");
                    helper.assertTrue(acceleration.cancel(editor) && TimeAccelerationService.startByFate(owner,
                                    TimeAccelerationMode.WORLD_ACCELERATES)
                                    && madeInHeavenEffects(scene.level).stream().anyMatch(next ->
                                            next.type() == WorldEffects.Type.WEATHER && !next.key().equals(row.key())),
                            "An old weather release carried over to a fresh acceleration");
                }
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = NS, batch = "mihC8CatchUp", timeoutTicks = 40)
    public static void worldEffectsCancelMadeInHeavenCatchUpAcrossItsScope(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.madeInHeaven("MihC8CatchOwner");
            ServerPlayer dead = scene.player("MihC8CatchDead", new Vec3(4.5D, 2.0D, 1.5D), true);
            scene.runToCatchUp(owner, 240_000L, Set.of(dead.getUUID()));
            ServerLevel nether = scene.server.getLevel(Level.NETHER);
            helper.assertTrue(nether != null, "Setup: a covered Nether is required");
            List<WorldEffects.Entry> rows = madeInHeavenEffects(nether);
            helper.assertTrue(rows.size() == 1 && rows.getFirst().type() == WorldEffects.Type.TIME_ACCELERATION
                            && rows.getFirst().owner() == owner,
                    "A covered Nether must show the cross-dimension catch-up owner and only its acceleration row");
            WorldEffects.Entry row = rows.getFirst();
            helper.assertTrue(madeInHeavenEffects(scene.level).stream().anyMatch(entry -> entry.key().equals(row.key())),
                    "The same catch-up did not keep one occurrence across covered dimensions");
            long dayTime = scene.level.getDayTime();
            helper.assertTrue(row.cancel(caster(nether, new Vec3(0.5D, 70.0D, 0.5D)))
                            && !scene.data.catchUpRunning() && scene.data.awaitsCatchUpBy(owner.getUUID())
                            && scene.level.getDayTime() == dayTime && madeInHeavenEffects(scene.level).isEmpty()
                            && WorldEffects.find(nether, row.key()).isEmpty(),
                    "C8 did not stop the catch-up in every covered dimension through its native interruption");
            ServerPlayer reborn = scene.server.getPlayerList().getPlayer(dead.getUUID());
            helper.assertTrue(reborn != null && reborn != dead && scene.data.isReborn(dead.getUUID()),
                    "C8 catch-up cancellation skipped native rebirth");
            scene.track(reborn);
        }
        helper.succeed();
    }

    private static List<WorldEffects.Entry> madeInHeavenEffects(ServerLevel level) {
        return WorldEffects.list(level).stream().filter(row -> row.key().modId().equals(MadeInHeavenAddon.MOD_ID)).toList();
    }

    // Who presses does not matter to these rows, only that he is not the session's owner; nothing of it is added.
    private static Zombie caster(ServerLevel level, Vec3 at) {
        Zombie caster = EntityType.ZOMBIE.create(level);
        caster.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        return caster;
    }

    // Evidence pass 2 row 36 (owner, Bites the Dust G3 group 2 item 5): a whole-world rewind takes the acceleration back
    // to the mark with the sky, and the fate ledger starts the recorded acceleration again at its moment.
    @GameTest(template = "empty", templateNamespace = NS, batch = "mihHistoryRewind", timeoutTicks = 120)
    public static void aWorldRewindTakesTheAccelerationBackAndFateStartsItAgainAtItsMoment(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        ServerPlayer owner;
        WholeWorldSession history;
        long markDay = 1_000L;
        long[] before = new long[1];
        Object[] recording = new Object[1];
        boolean[] rewound = new boolean[1];
        try {
            owner = scene.madeInHeaven("mih-rewind-owner");
            scene.level.setDayTime(markDay);
            history = history(helper, scene.server, "rewind");
        }
        catch (RuntimeException | Error failure) {
            scene.close();
            throw failure;
        }
        Runnable end = () -> {
            if (recording[0] instanceof LedgerRecording open) {
                open.close();
            }
            for (LedgerSession running : FateLedger.sessions(scene.server)) {
                running.end(MadeInHeavenAddon.id("test"));
            }
            history.close();
            scene.close();
        };
        // the mark is sampled at the end of the first tick; the ledger's landing is now, as after a rewind's commit
        helper.runAfterDelay(2, () -> guardedStep(end, () -> {
            helper.assertTrue(history.state() == HistorySession.State.OPEN, "Setup: the mark is sampled: " + history.state());
            recording[0] = FateLedger.record(scene.server, new LedgerRequest(MadeInHeavenAddon.id("test_rewind"), null,
                    history)).orElseThrow();
        }));
        helper.runAfterDelay(12, () -> guardedStep(end, () -> {
            helper.assertTrue(TimeAccelerationService.startByFate(owner, TimeAccelerationMode.WORLD_ACCELERATES)
                            && ((LedgerRecording) recording[0]).nodes() >= 1,
                    "Setup: the climb begins after the mark and the recording keeps it as a node");
        }));
        helper.runAfterDelay(40, () -> guardedStep(end, () -> {
            before[0] = scene.level.getDayTime();
            helper.assertTrue(before[0] > markDay + 140L, "Setup: the climb ran the sky ahead: " + before[0]);
            WorldHistory.runAtSafePoint(scene.server, () -> {
                Ledger ledger = ((LedgerRecording) recording[0]).cut();
                rewound[0] = history.prepareRewind(RewindRequest.by(null).leaving(owner.getUUID())).run();
                if (rewound[0]) {
                    FateLedger.apply(scene.server, ledger, ApplyRequest.plain());
                }
            });
        }));
        helper.runAfterDelay(43, () -> guardedStep(end, () -> {
            TimeAccelerationState state = MadeInHeavenAddon.accelerationState(scene.level);
            helper.assertTrue(rewound[0] && !state.hasSession() && scene.level.getDayTime() <= markDay + 10L,
                    "Right after the rewind the acceleration is as it was at the mark (none) and the sky is the mark's: "
                            + "rewound " + rewound[0] + ", session " + state.hasSession() + ", day time "
                            + scene.level.getDayTime() + " (mark " + markDay + ", before the rewind " + before[0] + ")");
        }));
        helper.runAfterDelay(70, () -> {
            try {
                TimeAccelerationState state = MadeInHeavenAddon.accelerationState(scene.level);
                helper.assertTrue(state.active() && state.ownsSession(owner.getUUID()),
                        "Fate starts the recorded climb again by itself at its moment after the landing");
            }
            finally {
                end.run();
            }
            helper.succeed();
        });
    }

    private static void guardedStep(Runnable cleanup, Runnable step) {
        try {
            step.run();
        }
        catch (RuntimeException | Error failure) {
            cleanup.run();
            throw failure;
        }
    }

    // A whole-world session of the core's world history, opened just before a barrier point.
    private static WholeWorldSession history(GameTestHelper helper, MinecraftServer server, String point) {
        OpenResult<WholeWorldSession> opened = WorldHistory.openWholeWorld(server,
                WholeWorldRequest.of(MadeInHeavenAddon.id("test_history_" + point), null));
        helper.assertTrue(opened.opened(), "Setup: a whole-world history session opens, refused: " + opened.refusal());
        return opened.session();
    }

    private static void assertBarrier(GameTestHelper helper, WholeWorldSession session, String point) {
        helper.assertTrue(session.state() == HistorySession.State.CLOSED
                        && session.closeReason() == HistoryCloseReason.BARRIER,
                point + " is a barrier in the world's history: the session is " + session.state() + ", "
                        + session.closeReason());
    }

    private static boolean isDiamondArmour(ItemStack stack) {
        return stack.is(Items.DIAMOND_HELMET) || stack.is(Items.DIAMOND_CHESTPLATE)
                || stack.is(Items.DIAMOND_LEGGINGS) || stack.is(Items.DIAMOND_BOOTS);
    }

    private static Arrow arrow(GameTestHelper helper, Vec3 relative, Vec3 motion) {
        Arrow arrow = new Arrow(EntityType.ARROW, helper.getLevel());
        Vec3 at = helper.absoluteVec(relative);
        arrow.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(motion);
        helper.assertTrue(helper.getLevel().addFreshEntity(arrow), "Setup: could not add an arrow");
        return arrow;
    }

    // What a brand-new player would not have, to see it gone after the rebirth.
    private static void give(MinecraftServer server, ServerPlayer player) {
        // the part of NeoForge's persistent data a respawn carries over
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        persisted.putBoolean("mih_test_mark", true);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        player.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 3);
        player.getEnderChestInventory().setItem(0, new ItemStack(Items.DIAMOND));
        player.getInventory().setItem(0, new ItemStack(Items.EMERALD));
        player.setExperienceLevels(12);
        player.addTag("mih_test_tag");
        player.getStats().setValue(player, Stats.CUSTOM.get(Stats.JUMP), 7);
        AdvancementHolder root = server.getAdvancements().get(ResourceLocation.withDefaultNamespace("story/root"));
        if (root != null) {
            player.getAdvancements().award(root, "crafting_table");
        }
        StandPower power = PowerClass.STAND.attachGet(player);
        power.setStand(MadeInHeavenAddon.MADE_IN_HEAVEN.get());
    }

    private static void assertNewPerson(GameTestHelper helper, MinecraftServer server, ServerPlayer player) {
        Integer arrows = player.getExistingDataOrNull(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW);
        helper.assertTrue(!player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains("mih_test_mark")
                        && (arrows == null || arrows == 0)
                        && player.getTags().isEmpty(),
                "A new person: no mod's saved data, persistent data or tags on him; arrows " + arrows);
        helper.assertTrue(player.getEnderChestInventory().isEmpty() && player.getInventory().isEmpty()
                        && player.experienceLevel == 0,
                "A new person: empty ender chest and inventory, no experience");
        helper.assertTrue(player.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP)) == 0,
                "A new person: statistics start over");
        AdvancementHolder root = server.getAdvancements().get(ResourceLocation.withDefaultNamespace("story/root"));
        helper.assertTrue(root == null || !player.getAdvancements().getOrStartProgress(root).isDone(),
                "A new person: advancements start over");
        StandPower power = StandPower.get(player);
        helper.assertTrue(power == null || !power.hasPower(), "A new person: no Stand");
    }

    /** The world state these tests touch, restored on close; the universe back to none. */
    static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final MinecraftServer server;
        UniverseSavedData data;
        private final UniverseSavedData original;
        private final long dayTime;
        private final boolean daylight;
        private final boolean weatherCycle;
        private final int clearTime;
        private final int rainTime;
        private final int thunderTime;
        private final boolean raining;
        private final boolean thundering;
        private final float rainLevel;
        private final float thunderLevel;
        private final List<ServerPlayer> players = new ArrayList<>();
        private final List<ServerPlayer> listed;
        private final Map<UUID, ServerPlayer> byUuid;

        @SuppressWarnings("unchecked")
        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            server = level.getServer();
            data = UniverseSavedData.get(server);
            original = data;
            dayTime = level.getDayTime();
            daylight = level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
            weatherCycle = level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE);
            ServerLevelData weather = server.getWorldData().overworldData();
            clearTime = weather.getClearWeatherTime();
            rainTime = weather.getRainTime();
            thunderTime = weather.getThunderTime();
            raining = weather.isRaining();
            thundering = weather.isThundering();
            rainLevel = level.getRainLevel(1.0F);
            thunderLevel = rainLevel > 0.0F ? level.getThunderLevel(1.0F) / rainLevel : 0.0F;
            try {
                Field players = PlayerList.class.getDeclaredField("players");
                players.setAccessible(true);
                listed = (List<ServerPlayer>) players.get(server.getPlayerList());
                Field uuids = PlayerList.class.getDeclaredField("playersByUUID");
                uuids.setAccessible(true);
                byUuid = (Map<UUID, ServerPlayer>) uuids.get(server.getPlayerList());
            }
            catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not reach PlayerList's players", failure);
            }
            helper.assertTrue(!MadeInHeavenAddon.accelerationState(level).hasSession(),
                    "Setup: another acceleration is running");
            data.wipe();
            MadeInHeavenServerConfig.overrideUniverse(MadeInHeavenServerConfig.Universe.DEFAULTS);
            MadeInHeavenServerConfig.overrideFate(MadeInHeavenServerConfig.Fate.DEFAULTS);
            MihFateService.reset(server);
            UniverseGate.forceMultiplayerForTests(null);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, server);
        }

        ServerPlayer player(String name, Vec3 relative, boolean online) {
            return add(new GameProfile(UUID.randomUUID(), name), relative, online);
        }

        ServerPlayer madeInHeaven(String name) {
            ServerPlayer owner = player(name, new Vec3(1.5D, 2.0D, 1.5D), true);
            owner.setRespawnPosition(Level.OVERWORLD, owner.blockPosition(), 0.0F, true, false);
            StandPower power = PowerClass.STAND.attachGet(owner);
            power.setStand(MadeInHeavenAddon.MADE_IN_HEAVEN.get());
            power.skipProgression();
            return owner;
        }

        private ServerPlayer add(GameProfile profile, Vec3 relative, boolean online) {
            ServerPlayer player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            new Listener(server, connection, player, CommonListenerCookie.createInitial(profile, false));
            Vec3 position = helper.absoluteVec(relative);
            player.moveTo(position.x, position.y, position.z);
            level.addNewPlayer(player);
            player.setGameMode(GameType.SURVIVAL);
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
            players.add(player);
            if (online) {
                online(player);
            }
            return player;
        }

        void online(ServerPlayer player) {
            if (!listed.contains(player)) {
                listed.add(player);
            }
            byUuid.put(player.getUUID(), player);
        }

        void offline(ServerPlayer player) {
            listed.remove(player);
            byUuid.remove(player.getUUID(), player);
        }

        /** Nobody on the server, as before the first login; returns who was on it, for {@link #refill}. */
        List<ServerPlayer> emptyServer() {
            List<ServerPlayer> before = List.copyOf(listed);
            before.forEach(this::offline);
            return before;
        }

        void refill(List<ServerPlayer> before) {
            before.forEach(this::online);
        }

        void track(ServerPlayer player) {
            if (!players.contains(player)) {
                players.add(player);
            }
        }

        Listener listener(ServerPlayer player) {
            return (Listener) player.connection;
        }

        /** A logout and a login: the player saved, gone, then loaded again from his saved data. */
        ServerPlayer relogin(ServerPlayer player) {
            CompoundTag saved = player.saveWithoutId(new CompoundTag());
            offline(player);
            player.discard();
            ServerPlayer back = new ServerPlayer(server, level, player.getGameProfile(), ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            new Listener(server, connection, back, CommonListenerCookie.createInitial(player.getGameProfile(), false));
            back.load(saved);
            back.loadGameTypes(saved);
            level.addNewPlayer(back);
            players.add(back);
            online(back);
            UniverseResetService.onPlayerLogin(back);
            return back;
        }

        /** A first login of a player the world knows only by his UUID. */
        ServerPlayer join(GameProfile profile) {
            ServerPlayer player = add(profile, new Vec3(6.5D, 2.0D, 1.5D), true);
            UniverseResetService.onPlayerLogin(player);
            return player;
        }

        /** The reset decided and its cut applied: the catch-up waits for the cinematic's end. */
        void runToCut(ServerPlayer owner, long t0, Set<UUID> dead) {
            level.setDayTime(t0 + 744_000L);
            data.beginReset(owner.getUUID(), t0, level.getDayTime(), TimeAccelerationMode.WORLD_ACCELERATES, dead,
                    level.getGameTime() - UniverseTimeline.CUT_TICK);
            UniverseResetService.tick(server);
            helper.assertTrue(data.cutDone() && data.stage() == UniverseStage.CATCH_UP, "Setup: the cut is done");
        }

        void endCinematic() {
            data.startCinematic(CinematicKind.RESET, level.getGameTime() - UniverseTimeline.END);
        }

        /** Then the cinematic over and the catch-up's first tick run. */
        void runToCatchUp(ServerPlayer owner, long t0, Set<UUID> dead) {
            runToCut(owner, t0, dead);
            endCinematic();
            UniverseResetService.tick(server);
            helper.assertTrue(data.catchUpRunning() && MadeInHeavenAddon.accelerationState(level).isCatchUp(),
                    "Setup: the catch-up runs with its owner's session");
        }

        /** The saved record through NBT into a fresh instance in the world's storage, as a restart would load it. */
        UniverseSavedData restart() {
            CompoundTag saved = data.save(new CompoundTag(), server.registryAccess());
            UniverseSavedData loaded = UniverseSavedData.load(saved, server.registryAccess());
            level.getDataStorage().set(UniverseSavedData.FILE, loaded);
            data = loaded;
            return loaded;
        }

        @Override
        public void close() {
            MihFateService.reset(server);
            TimeAccelerationService.clear(level, TimeAccelerationService.ClearReason.MANUAL);
            CinematicHold.release(server, data);
            for (ServerPlayer player : players) {
                CinematicHold.release(player);
                offline(player);
                player.discard();
            }
            data.wipe();
            if (data != original) {
                level.getDataStorage().set(UniverseSavedData.FILE, original);
                original.wipe();
            }
            MadeInHeavenServerConfig.overrideUniverse(null);
            MadeInHeavenServerConfig.overrideFate(null);
            UniverseGate.forceMultiplayerForTests(null);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(daylight, server);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(weatherCycle, server);
            level.setDayTime(dayTime);
            ServerLevelData weather = server.getWorldData().overworldData();
            weather.setClearWeatherTime(clearTime);
            weather.setRainTime(rainTime);
            weather.setThunderTime(thunderTime);
            weather.setRaining(raining);
            weather.setThundering(thundering);
            level.setRainLevel(rainLevel);
            level.setThunderLevel(thunderLevel);
        }
    }

    static final class Listener extends ServerGamePacketListenerImpl {
        final List<String> messages = new ArrayList<>();
        final List<ClientboundSoundPacket> sounds = new ArrayList<>();
        private final List<ClientboundSoundEntityPacket> voices = new ArrayList<>();
        private final List<ClientboundStopSoundPacket> stops = new ArrayList<>();

        private void checkCue(GameTestHelper helper, Entity speaker, ResourceLocation id, SoundSource source, boolean hears) {
            var starts = voices.stream().filter(p -> id.equals(p.getSound().value().getLocation())).toList();
            helper.assertTrue(starts.size() == (hears ? 1 : 0)
                    && starts.stream().allMatch(p -> p.getId() == speaker.getId() && p.getSource() == source
                            && p.getVolume() == 1 && p.getPitch() == 1)
                    && sounds.stream().noneMatch(p -> id.equals(p.getSound().value().getLocation()))
                    && stops.stream().anyMatch(p -> id.equals(p.getName()) && p.getSource() == source),
                    "Wrong acceleration sound delivery or stop for " + id);
        }
        final List<TimeAccelerationStatePayload> accelerationSnapshots = new ArrayList<>();
        final List<CriticalPointPayload> criticalSnapshots = new ArrayList<>();

        private Listener(MinecraftServer server, Connection connection, ServerPlayer player, CommonListenerCookie cookie) {
            super(server, connection, player, cookie);
        }

        @Override
        public void send(Packet<?> packet) {
            capture(packet);
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener sendListener) {
            capture(packet);
        }

        private void capture(Packet<?> packet) {
            if (packet instanceof ClientboundSystemChatPacket chat) {
                Component content = chat.content();
                if (content.getContents() instanceof TranslatableContents translatable) {
                    messages.add(translatable.getKey());
                }
            }
            else if (packet instanceof ClientboundSoundPacket sound) {
                sounds.add(sound);
            }
            else if (packet instanceof ClientboundSoundEntityPacket voice) {
                voices.add(voice);
            }
            else if (packet instanceof ClientboundStopSoundPacket stop) {
                stops.add(stop);
            }
            else if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof TimeAccelerationStatePayload snapshot) {
                    accelerationSnapshots.add(snapshot);
                }
                else if (custom.payload() instanceof CriticalPointPayload snapshot) {
                    criticalSnapshots.add(snapshot);
                }
            }
        }
    }
}
