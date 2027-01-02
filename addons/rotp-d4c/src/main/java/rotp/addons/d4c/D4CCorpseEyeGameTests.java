package rotp.addons.d4c;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.StandEffectResistanceEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.nullification.StandStatusOrigins;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseEyeGameTests {
    private static final String BATCH = "d4c_corpse_eyes_r774";
    private static final Vec3 SELF = new Vec3(1.5D, 2.0D, 1.5D);

    private D4CCorpseEyeGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void leftEyeResistsOnlyStandStatusEffects(GameTestHelper helper) {
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "EyeResist", SELF);
        ServerPlayer source = D4CCorpseTestPlayers.silent(helper, "EyeEffectSource", SELF.add(2, 0, 0));
        ItemStack left = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
        player.getInventory().setItem(0, left);
        D4CCorpseService.tickPlayer(player);
        helper.assertTrue(!D4CCorpsePassiveGameTests.seesInTheDark(player), "The left eye must not grant Night Vision");

        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 160), source);
        helper.assertTrue(player.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() == 160,
                "An ordinary effect from another player must retain its duration");
        var incoming = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1);
        StandStatusOrigins.apply(player, incoming, source);
        helper.assertTrue(player.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() == 50
                        && incoming.getDuration() == 100
                        && StandStatusOrigins.hasTrackedEffect(player, MobEffects.MOVEMENT_SLOWDOWN),
                "Only the incoming Stand layer must be halved, with its provenance intact");
        StandStatusOrigins.clear(player, ignored -> false);
        helper.assertTrue(player.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getDuration() == 160,
                "Removing the Stand layer must reveal the ordinary effect at its original duration");

        player.getInventory().setItem(0, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, left);
        StandPowerTransitions.insert(StandPower.get(source), StandInstance.fromExistingStandId(D4CAddon.D4C.getId()));
        try (var scope = StandDamageContext.enter(StandPower.get(source))) {
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100));
        }
        helper.assertTrue(player.getEffect(MobEffects.WEAKNESS).getDuration() == 50,
                "A left eye in the offhand must also recognize the Stand execution scope");
        helper.assertTrue(D4CCorpseEvents.absorb(player, player.getOffhandItem()).isEmpty()
                        && player.getOffhandItem().isEmpty()
                        && D4CSaintCorpse.hasAbsorbed(player, D4CAddon.SAINT_CORPSE_LEFT_EYE.get())
                        && StandEffectResistanceEvent.multiplier(player) == 0.5D,
                "The absorbed left eye must still provide resistance");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void rightEyeGuidesToTheNearbyHolder(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "EyeGuide", SELF);
            try (var holder = new D4CRecordingServerPlayer(helper, "EyeGuideTarget",
                    helper.absoluteVec(SELF.add(12, 3, 0)))) {
                player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
                holder.player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
                D4CCorpseEvents.scan(player);
                D4CCorpseEvents.scan(holder.player);
                var ordinary = D4CCorpseGuidance.nearestPull(player);
                helper.assertTrue(ordinary != null && !ordinary.detailed(), "Ordinary parts must use coarse guidance");
                player.getInventory().setItem(1, new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()));
                var detailed = D4CCorpseGuidance.update(player);
                helper.assertTrue(detailed != null && detailed.detailed() && detailed.direction().equals("east")
                                && detailed.distanceInBlocks() == 12
                                && detailed.target().getY() - player.getBlockY() == 3,
                        "The right eye must give the nearby holder's precise distance and height");
                assertPullRanges(helper, player, holder.player, 72, 96, 384, 3072);
                player.getInventory().setItem(0, ItemStack.EMPTY);
                assertPullRanges(helper, player, holder.player, 48, 64, 256, 2048);
            } finally {
                D4CCorpseGuidance.forget(player.getUUID());
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void rightEyeIsQuietAboutOwnChestsAndWhoeverStandsStill(GameTestHelper helper) {
        BlockPos at = new BlockPos(3, 2, 1);
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            var level = helper.getLevel();
            var clock = (ServerLevelData) level.getLevelData();
            long now = level.getGameTime();
            helper.setBlock(at, Blocks.CHEST);
            ChestBlockEntity chest = helper.getBlockEntity(at);
            try (var eye = new D4CRecordingServerPlayer(helper, "QuietEye", helper.absoluteVec(SELF));
                    var other = new D4CRecordingServerPlayer(helper, "QuietEyeTarget",
                            helper.absoluteVec(SELF.add(12, 0, 0)))) {
                ServerPlayer player = eye.player;
                var head = D4CAddon.SAINT_CORPSE_HEAD.get();
                player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get()));
                player.getInventory().setItem(1, new ItemStack(head));
                other.player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEART.get()));
                D4CCorpseEvents.scan(player);
                D4CCorpseEvents.scan(other.player);
                ItemStack putAway = player.getInventory().getItem(1);
                player.getInventory().setItem(1, ItemStack.EMPTY);
                D4CCorpseEvents.scan(player);
                chest.setItem(0, putAway);
                registry.storage().scanLevel(level);
                helper.assertTrue(registry.entry(head).holderKind() == D4CCorpseRegistry.HolderKind.CONTAINER
                                && D4CCorpseGuidance.nearestPull(player).distanceInBlocks() == 2,
                        "Fixture: the head is not booked to the chest beside its owner");

                eye.clear();
                var first = D4CCorpseGuidance.update(player);
                helper.assertTrue(first != null && first.distanceInBlocks() == 12 && heartbeats(eye) == 1,
                        "The eye must point past the own chest at the other player's heart, got " + first);
                clock.setGameTime(now + 100);
                helper.assertTrue(D4CCorpseGuidance.update(player) == null && heartbeats(eye) == 1
                                && eye.actionBarMessages().size() == 1, "The eye repeated itself to a player at rest");
                player.setPos(player.getX() + 2, player.getY(), player.getZ());
                clock.setGameTime(now + 200);
                var closer = D4CCorpseGuidance.update(player);
                helper.assertTrue(closer != null && closer.distanceInBlocks() == 10 && heartbeats(eye) == 1,
                        "A step closer must be told without a second heartbeat, got " + closer);
                player.setPos(player.getX() - 1, player.getY(), player.getZ());
                clock.setGameTime(now + 1200);
                helper.assertTrue(D4CCorpseGuidance.update(player) != null && heartbeats(eye) == 2,
                        "After a minute the part must be heard again");
            } finally {
                clock.setGameTime(now);
                chest.clearContent();
                helper.setBlock(at, Blocks.AIR);
                D4CCorpseGuidance.clear();
            }
        });
        helper.succeed();
    }

    private static long heartbeats(D4CRecordingServerPlayer heard) {
        return heard.packets(ClientboundSoundPacket.class).stream()
                .filter(packet -> packet.getSound().value() == SoundEvents.WARDEN_HEARTBEAT).count();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void heartAndEarsExtendThePullOnceEach(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "PullGuide", SELF);
            try (var holder = new D4CRecordingServerPlayer(helper, "PullTarget",
                    helper.absoluteVec(SELF.add(2, 0, 0)))) {
                holder.player.getInventory().setItem(0, new ItemStack(D4CAddon.SAINT_CORPSE_HEAD.get()));
                D4CCorpseEvents.scan(holder.player);
                ItemStack left = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
                ItemStack right = new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
                var heart = D4CAddon.SAINT_CORPSE_HEART.get();
                helper.assertTrue(registry.allocateFromExternal(left, player) && registry.allocateFromExternal(right, player)
                                && registry.setLimit(heart, 2),
                        "The fixture needs two genuine eyes and two distinct hearts");
                player.getInventory().setItem(0, right);
                player.getInventory().setItem(3, left);
                ItemStack firstHeart = new ItemStack(heart);
                player.setItemInHand(InteractionHand.OFF_HAND, firstHeart);
                D4CCorpseEvents.scan(player);
                assertPullRanges(helper, player, holder.player, 72, 96, 384, 3072);
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                assertPull(helper, player, holder.player, 49, 0, false);
                player.setItemInHand(InteractionHand.OFF_HAND, firstHeart);
                helper.assertTrue(D4CCorpseEvents.absorb(player, player.getOffhandItem()).isEmpty()
                                && D4CSaintCorpse.hasAbsorbed(player, heart), "The first heart must be absorbed");
                player.getInventory().setItem(1, new ItemStack(heart));
                D4CCorpseEvents.scan(player);
                helper.assertTrue(registry.activeStack(player.getInventory().getItem(1)),
                        "The second heart must remain a genuine carried part");
                assertPull(helper, player, holder.player, 72, 0, true);
                assertPull(helper, player, holder.player, 73, 0, false);
                player.getInventory().setItem(1, ItemStack.EMPTY);
                player.getInventory().setItem(2, new ItemStack(D4CAddon.SAINT_CORPSE_EARS.get()));
                D4CCorpseEvents.scan(player);
                assertPullRanges(helper, player, holder.player, 96, 128, 512, 4096);
                player.getInventory().setItem(2, ItemStack.EMPTY);
                assertPull(helper, player, holder.player, 96, 1, false);
            }
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void wholeCorpseIncludesBothPullBonusesAndTheRightEye(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "WholeGuide", SELF);
            try (var holder = new D4CRecordingServerPlayer(helper, "WholeTarget",
                    helper.absoluteVec(SELF.add(2, 0, 0)))) {
                var head = D4CAddon.SAINT_CORPSE_HEAD.get();
                helper.assertTrue(registry.setLimit(head, 2), "The fixture needs space for a distant second head");
                D4CCorpseTestPlayers.issueWhole(helper, registry, player, 0);
                holder.player.getInventory().setItem(0, new ItemStack(head));
                D4CCorpseEvents.scan(holder.player);
                assertPull(helper, player, holder.player, 96, 0, true);
                assertPull(helper, player, holder.player, 127, 0, false);
                assertPull(helper, player, holder.player, 128, 1, false);
            }
        });
        helper.succeed();
    }

    private static void assertPullRanges(GameTestHelper helper, ServerPlayer player, ServerPlayer target,
            int eyeLimit, int firstBand, int secondBand, int thirdBand) {
        assertPull(helper, player, target, eyeLimit, 0, true);
        assertPull(helper, player, target, eyeLimit + 1, 0, false);
        int[] boundaries = {firstBand, secondBand, thirdBand};
        for (int band = 0; band < boundaries.length; band++) {
            assertPull(helper, player, target, boundaries[band] - 1, band, false);
            assertPull(helper, player, target, boundaries[band], band + 1, false);
        }
    }

    private static void assertPull(GameTestHelper helper, ServerPlayer player, ServerPlayer target,
            int distance, int band, boolean detailed) {
        target.setPos(player.getX() + distance, player.getY(), player.getZ());
        var pull = D4CCorpseGuidance.nearestPull(player);
        helper.assertTrue(pull != null && pull.target().equals(target.blockPosition()) && pull.distance() == distance
                        && pull.band() == band && pull.detailed() == detailed,
                "Expected band " + band + " and detailed=" + detailed + " at " + distance + " blocks, got " + pull);
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void bothEyesTogetherGiveBothPassivesAndBothStaminaBonuses(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "BothEyes", SELF);
            ItemStack left = new ItemStack(D4CAddon.SAINT_CORPSE_LEFT_EYE.get());
            ItemStack right = new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            helper.assertTrue(registry.allocateFromExternal(left, player) && registry.allocateFromExternal(right, player),
                    "Fixture must have genuine eyes");
            player.getInventory().setItem(0, left);
            player.getInventory().setItem(1, right);
            D4CCorpseService.tickPlayer(player);
            assertBothEyes(helper, player, "carried");
            helper.assertTrue(D4CCorpseEvents.absorb(player, right).isEmpty(), "The right eye did not go in");
            D4CCorpseService.tickPlayer(player);
            assertBothEyes(helper, player, "one of them absorbed");
        });
        helper.succeed();
    }

    private static void assertBothEyes(GameTestHelper helper, ServerPlayer player, String how) {
        helper.assertTrue(StandEffectResistanceEvent.multiplier(player) == 0.5D
                        && D4CCorpseEyes.hasRightEyeGuidance(player) && !D4CCorpsePassiveGameTests.seesInTheDark(player),
                "Both eyes, " + how + ", must give both passives without granting Night Vision");
        helper.assertTrue(D4CCorpseService.staminaCapacityMultiplier(player) == 1.6F
                        && D4CCorpseService.staminaRegenerationMultiplier(player) == 1.3F,
                "Both eyes, " + how + ", must give both parts' stamina bonuses");
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void absorbingTheRightEyeClearsTheRealScaryInfection(GameTestHelper helper)
            throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("scary_monsters")) {
            helper.succeed();
            return;
        }
        ServerPlayer player = D4CCorpseTestPlayers.silent(helper, "EyeCure", SELF);
        StandPowerTransitions.insert(StandPower.get(player), StandInstance.fromExistingStandId(D4CAddon.D4C.getId()));
        var dataType = Class.forName("rotp.addons.scarymonsters.state.ScaryInfectionData");
        Object data = dataType.getMethod("get", ServerLevel.class).invoke(null, player.serverLevel());
        UUID target = player.getUUID();
        var getInfection = dataType.getMethod("get", UUID.class);
        var infection = BuiltInRegistries.MOB_EFFECT.getHolderOrThrow(ResourceKey.create(Registries.MOB_EFFECT,
                ResourceLocation.fromNamespaceAndPath("scary_monsters", "dinosaur_infection")));
        dataType.getMethod("infect", UUID.class, UUID.class, int.class).invoke(data, target, UUID.randomUUID(), 100);
        player.addEffect(new MobEffectInstance(infection, 100));
        try {
            helper.assertTrue(getInfection.invoke(data, target) != null && player.hasEffect(infection),
                    "Fixture must have both the native infection and its status effect");
            ItemStack right = new ItemStack(D4CAddon.SAINT_CORPSE_RIGHT_EYE.get());
            helper.assertTrue(D4CCorpseEvents.absorb(player, right).isEmpty() && getInfection.invoke(data, target) == null
                            && !player.hasEffect(infection)
                            && StandPower.get(player).getPowerType() == D4CAddon.D4C.get(),
                    "Right-eye absorption must clear the infection record and effect while preserving the player's Stand");
        } finally {
            dataType.getMethod("remove", UUID.class).invoke(data, target);
        }
        helper.succeed();
    }
}
