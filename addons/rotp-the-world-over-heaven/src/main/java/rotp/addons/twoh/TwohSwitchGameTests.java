package rotp.addons.twoh;

import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.timestop.TimeStopOvertimePolicy;
import rotp.core.event.ModEventHooks;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohSwitchGameTests {
    private TwohSwitchGameTests() {}

    @GameTest(template = "empty", batch = "twoh_switch")
    public static void o40SwitchRoundTripsBothStandHistoriesAndKeepsTheReservation(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        boolean initiallyEnabled = TwohConfig.enabled();
        var profile = new GameProfile(UUID.randomUUID(), "TwohSwitchPlayer");
        var clientInfo = ClientInformation.createDefault();
        var cookie = new CommonListenerCookie(profile, 0, clientInfo, false, ConnectionType.NEOFORGE);
        var player = new ServerPlayer(server, level, profile, clientInfo);
        var timeStops = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        var resumed = new FakePlayer(level, profile);
        TwohMockPlayer.connect(helper, resumed);
        var transport = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(transport);
        try {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
            // Login sync sends mod payloads before the player is added to the real player list.
            NetworkRegistry.configureMockConnection(transport);
            server.getPlayerList().placeNewPlayer(transport, player, cookie);
            TwohTestIsolation.of(helper).guard(player);
            player.setPos(helper.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
            var power = PowerClass.STAND.attachGet(player);
            var world = ModStands.THE_WORLD.get();
            power.setStand(world);
            train(power, 41.75F);
            int worldTicks = TimeStopLearning.getTimeStopTicks(power);
            int worldMaximum = TimeStopLearning.getMaxTimeStopTicks(power);

            StandInstance original = new StandInstance(TheWorldOverHeavenAddon.TWOH.get());
            original.setCustomSkin(Optional.of(TheWorldOverHeavenAddon.id("switch_test_skin")));
            power.setStandInstance(Optional.of(original));
            train(power, 151.5F);
            power.setResolveLevel(3);
            var originalTag = StandInstance.CODEC.encodeStart(NbtOps.INSTANCE, original).getOrThrow();
            var originalProgress = power.getCurTypeData().serializeNBT(player.registryAccess());
            var originalLoadout = new CompoundTag();
            originalLoadout.putString("armed", "rotp_twoh:harm");
            TwohOvertimePreferences.setLoadout(player, originalLoadout);
            TwohSoulEnergy.set(player, 2751);
            int baseTicks = TimeStopLearning.MIN_TIME_STOP_TICKS;
            var timeStop = TimeStopState.Instance.of(player.getId(), baseTicks, baseTicks, player.chunkPosition(), 1,
                    player, "the_world_time_stop");
            helper.assertTrue(timeStops.commitPreStart(ModEventHooks.onTimeStopPreStart(level, timeStop),
                    power.getAbility(TimeStopLearning.TIME_STOP)), "The fixture could not start the native time stop");
            for (int elapsed = 0; elapsed < baseTicks; elapsed++) {
                timeStops.tickLifecycle();
            }
            helper.assertTrue(timeStops.getInstance(player.getId()).filter(instance ->
                            instance.ticksLeft() == TimeStopOvertimePolicy.EXTENSION_TICKS).isPresent(),
                    "The fixture did not enter a paid overtime segment");
            helper.assertValueEqual(TwohSoulEnergy.get(player), 2749L, "The first overtime second was paid");
            TwohOvertimePreferences.update(player, false, true);
            var preferences = TwohOvertimePreferences.get(player);

            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(false);
            TwohSwitch.refresh(server);
            helper.assertTrue(TwohSwitch.isSuspended(player) && power.getPowerType() == world,
                    "A live config refresh did not actually install The World");
            helper.assertTrue(power.getAbility("overwrite_touch") == null && power.getAbility("time_stop") != null,
                    "The World did not receive its native moveset");
            helper.assertTrue(timeStops.getInstance(player.getId()).isEmpty(), "An already paid segment continued after disabling");
            helper.assertValueEqual(TimeStopLearning.getMaxTimeStopTicks(power), worldMaximum,
                    "Disabled users retained TWOH's time-stop maximum");
            helper.assertValueEqual(TimeStopLearning.getTimeStopTicks(power), worldTicks, "The World's learned time changed");
            var holdings = PlayerStandRegistry.get(server).snapshot().holdings().get(player.getUUID());
            helper.assertTrue(holdings != null && world.getId().equals(holdings.equipped())
                            && TheWorldOverHeavenAddon.STAND_ID.equals(holdings.loanReserved()),
                    "The core did not record the original Stand as reserved while The World was equipped");

            resumed.load(player.saveWithoutId(new CompoundTag()));
            helper.assertTrue(TwohSwitch.isSuspended(resumed), "Saving and loading lost the matching suspension token");
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
            TwohSwitch.refresh(server);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(resumed));
            for (ServerPlayer holder : new ServerPlayer[]{player, resumed}) {
                StandPower restored = StandPower.get(holder);
                helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(holder) && !TwohSwitch.isSuspended(holder),
                        "Re-enabling did not restore TWOH and settle its loan");
                helper.assertValueEqual(StandInstance.CODEC.encodeStart(NbtOps.INSTANCE,
                        restored.getStandInstance().orElseThrow()).getOrThrow(), originalTag, "TWOH and its selected skin");
                helper.assertValueEqual(restored.getCurTypeData().serializeNBT(holder.registryAccess()), originalProgress,
                        "TWOH progression after restoration");
                helper.assertValueEqual(TwohSoulEnergy.get(holder), 2749L, "Soul balance after restoration");
                helper.assertValueEqual(TwohOvertimePreferences.get(holder), preferences, "Preferences and loadout after restoration");
            }

            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(false);
            TwohSwitch.refresh(server);
            helper.assertValueEqual(TimeStopLearning.getTimeStopTicks(power), worldTicks,
                    "Returning to The World a second time changed its prior learning");
        }
        finally {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
            timeStops.removeInstance(player.getId());
            if (server.getPlayerList().getPlayer(player.getUUID()) == player) {
                TwohSwitch.apply(player);
                var power = StandPower.get(player);
                if (power != null) {
                    power.setStand(null);
                }
                server.getPlayerList().remove(player);
            }
            resumed.discard();
            channel.finishAndReleaseAll();
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(initiallyEnabled);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_switch")
    public static void o40SwitchRefusesAddedAbilitiesWhenAnotherLoanOwnsTheSlot(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "TwohSwitchVeto"));
        StandPower power = PowerClass.STAND.attachGet(player);
        boolean initiallyEnabled = TwohConfig.enabled();
        try {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
            power.setStand(ModStands.STAR_PLATINUM.get());
            var context = new TransitionContext(TheWorldOverHeavenAddon.id("switch_test_loan"), player);
            var foreign = StandPowerTransitions.beginTemporaryLoan(power,
                    new StandInstance(TheWorldOverHeavenAddon.TWOH.get()), context);
            helper.assertTrue(foreign.applied(), "Could not install the independent loan fixture");

            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(false);
            TwohSwitch.apply(player);
            helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(player) && !TwohSwitch.isSuspended(player)
                            && StandPowerTransitions.isTemporaryLoanActive(power, foreign.token()),
                    "The master switch took over a different loan");
            var refused = AbilityRefusals.refusal(power.getAbility("overwrite_touch"), power);
            helper.assertTrue(refused != null && !refused.isPositive(), "The fallback allows a TWOH-only ability");
            helper.assertValueEqual(TimeStopLearning.getMaxTimeStopTicks(power), TimeStopLearning.HUMAN_MAX_TIME_STOP_TICKS,
                    "Fallback time-stop maximum");
        }
        finally {
            StandPowerTransitions.abortTemporaryLoan(power);
            player.discard();
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(initiallyEnabled);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_switch")
    public static void o41DormantLivingRecordsResumeWithTheirAuthorOffline(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var author = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "TwohSwitchWriter"));
        var target = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 2));
        boolean initiallyEnabled = TwohConfig.enabled();
        boolean initiallyEnforcing = TwohConfig.disabledKeepsEnforcing();
        try {
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
            helper.assertTrue(TwohConfig.DISABLED_KEEPS_ENFORCING.getDefault(),
                    "Disabling TWOH must keep written states enforced by default");
            TwohConfig.DISABLED_KEEPS_ENFORCING.set(TwohConfig.DISABLED_KEEPS_ENFORCING.getDefault());
            PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
            var definitions = OverwriteDefinitions.current();
            var forbid = definitions.operation(TheWorldOverHeavenAddon.id("will_forbid"));
            var effect = definitions.operation(TheWorldOverHeavenAddon.id("effect_hostile"));
            helper.assertTrue(forbid != null && effect != null, "The living state definitions were unavailable");
            helper.assertTrue(LivingOverwriteHandlers.apply(author, target, forbid, "move", 0, null, 300)
                            && LivingOverwriteHandlers.apply(author, target, effect, "minecraft:blindness", 1, null, 120),
                    "Could not write the living state fixtures");
            var written = OverwriteStates.records(target);
            author.discard();
            helper.assertTrue(server.getPlayerList().getPlayer(author.getUUID()) == null,
                    "The enforcement fixture still has its author online");

            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(false);
            TwohSwitch.refresh(server);
            helper.assertValueEqual(target.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.0,
                    "The default disabled state kept the movement forbiddance");
            helper.assertTrue(target.hasEffect(MobEffects.BLINDNESS), "The standing effect was lost after disabling TWOH");

            TwohConfig.DISABLED_KEEPS_ENFORCING.set(false);
            TwohSwitch.refresh(server);
            helper.assertTrue(target.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0,
                    "Dormancy did not release the movement forbiddance");
            helper.assertTrue(target.hasEffect(MobEffects.BLINDNESS) && target.removeEffect(MobEffects.BLINDNESS),
                    "Dormant standing effects should remain as game state and allow ordinary removal");
            helper.assertValueEqual(OverwriteStates.records(target), written, "Dormancy preserved the authored state records");

            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(true);
            TwohSwitch.refresh(server);
            helper.assertValueEqual(target.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.0, "Movement forbiddance resumed");
            helper.assertTrue(target.hasEffect(MobEffects.BLINDNESS), "The missing effect did not resume");
            helper.assertValueEqual(OverwriteStates.records(target), written, "Re-enabling preserved the authored state records");
        }
        finally {
            for (var state : OverwriteStates.records(target)) {
                OverwriteStates.restore(target, state.id());
            }
            author.discard();
            target.discard();
            TwohConfig.ENABLE_THE_WORLD_OVER_HEAVEN.set(initiallyEnabled);
            TwohConfig.DISABLED_KEEPS_ENFORCING.set(initiallyEnforcing);
        }
        helper.succeed();
    }

    private static void train(StandPower power, float points) {
        power.getCurTypeData().setAbilityLearningProgressPoints(TimeStopLearning.TIME_STOP, points,
                TimeStopLearning.getMaxTrainingPoints(power), power);
    }
}
