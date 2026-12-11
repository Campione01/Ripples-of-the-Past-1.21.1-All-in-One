package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.entityattachment.PlayerVoiceLineData;
import rotp.core.impl.stands.theworld.TheWorldBarrageAbility.TheWorldBarrage;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModStands;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandStatFormulas;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.SummonedStand.BlankSummonedStand;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohVoiceGameTests {
    private TwohVoiceGameTests() {}

    @GameTest(template = "empty")
    public static void allContractVoiceEventsAreRegistered(GameTestHelper helper) {
        Set<String> expected = new HashSet<>(Set.of("over_heaven", "over_heaven_sp", "over_heaven_success",
                "over_heaven_success_sp", "overwrite_charge", "overwrite_ready", "overwrite_release", "erase_charge",
                "erase_release", "erase_release_sp", "negate", "revive", "no_souls", "countered", "hit_by_overwrite",
                "rush", "takedown", "takedown_sp", "blink", "lightning", "dark_energy", "grab", "knives", "realm",
                "aura_armor", "hurt", "hurt_heavy", "guard_break", "status", "low_health", "defeat", "defeat_sp", "time_stop_intruder",
                "time_stop_intruder_sp", "kill", "kill_sp", "rampage", "sp_engage", "sp_low", "ascension_hold",
                "ascension", "ascension_phrases", "ascension_laugh", "diary_intro", "diary_one_left", "diary_complete", "diary_locked",
                "realm_close", "realm_collapse", "world_rule", "world_rule_ritual", "heaven_peerless"));
        for (int i = 1; i <= 10; i++) {
            expected.add("diary_note_" + i);
        }
        Set<String> actual = BuiltInRegistries.SOUND_EVENT.keySet().stream()
                .filter(id -> id.getNamespace().equals(TheWorldOverHeavenAddon.MOD_ID) && id.getPath().startsWith("twoh.voice."))
                .map(id -> id.getPath().substring("twoh.voice.".length()))
                .collect(Collectors.toSet());
        helper.assertTrue(actual.equals(expected), "Voice registry must contain all " + expected.size() + " contract events: " + actual);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void summonAndBarrageUseRegisteredCharacterShouts(GameTestHelper helper) {
        RecordingPlayer player = new RecordingPlayer(helper.getLevel());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        try {
            player.setPos(helper.absolutePos(new BlockPos(1, 1, 1)).getCenter());
            helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not track the shout test player");
            give(player, type, false);
            var power = StandPower.get(player);
            helper.assertTrue(type.summon(player, power), "Could not summon TWOH");
            assertVoiceSound(helper, player, voice(player).getLastSaid(),
                    TheWorldOverHeavenAddon.id("twoh.the_world_shout"), false);

            var stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "Summon did not produce a Stand entity");
            power.setStamina(power.getMaxStamina());
            var press = BufferingState.clickOnly();
            power.getAbility("barrage").onKeyPress(helper.getLevel(), player, null, InputMethod.HOLD, 0.0F, press);
            helper.assertTrue(press.isActionSuccess && stand.getCurStandAction() instanceof TheWorldBarrage barrage
                    && barrage.isStandCrySuppressed(), "Starting barrage did not say a character shout");
            assertVoiceSound(helper, player, voice(player).getLastSaid(),
                    TheWorldOverHeavenAddon.id("twoh.barrage_voice"), false);
        }
        finally {
            var power = StandPower.get(player);
            if (power != null && power.isSummoned()) {
                type.forceUnsummon(player, power);
            }
            player.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void actionNeedsSummonedTwohAndVariantsShareRepeatDelay(GameTestHelper helper) {
        Player speaker = mockLivingPlayer(helper);
        Player opponent = mockLivingPlayer(helper);
        give(opponent, ModStands.STAR_PLATINUM.get(), false);
        give(speaker, ModStands.THE_WORLD.get(), true);
        helper.assertTrue(!TwohVoice.trigger(speaker, TwohVoice.Trigger.TAKEDOWN, opponent), "The World played a TWOH line");
        give(speaker, TheWorldOverHeavenAddon.TWOH.get(), false);
        helper.assertTrue(!TwohVoice.trigger(speaker, TwohVoice.Trigger.TAKEDOWN, opponent), "Unsummoned TWOH played a combat line");
        StandPower.get(speaker).setSummonedStand(new BlankSummonedStand());
        helper.assertTrue(TwohVoice.trigger(speaker, TwohVoice.Trigger.TAKEDOWN, opponent), "Summoned TWOH skipped Takedown");
        assertLine(helper, speaker, "takedown_sp", false);
        for (int i = 0; i < 119; i++) {
            voice(speaker).tick();
        }
        helper.assertTrue(!TwohVoice.trigger(speaker, TwohVoice.Trigger.TAKEDOWN), "Changing target bypassed the six-second delay");
        voice(speaker).tick();
        helper.assertTrue(TwohVoice.trigger(speaker, TwohVoice.Trigger.TAKEDOWN), "Takedown did not re-arm at tick 120");
        assertLine(helper, speaker, "takedown", false);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohVoiceLightning")
    public static void a44LightningCastSendsOnlyLightningVoice(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RecordingPlayer player = new RecordingPlayer(level);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        BlockPos anchor = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(anchor);
        Vec3 origin = new Vec3(chunk.getMinBlockX() + 3.5, anchor.getY() + 9, chunk.getMinBlockZ() + 8.5);
        BlockPos impact = BlockPos.containing(origin.add(6, player.getEyeHeight(), 0));
        var originalBlock = level.getBlockState(impact);
        Cow enemy = EntityType.COW.create(level);
        helper.assertTrue(enemy != null, "Could not create the blink enemy");
        try {
            level.setBlockAndUpdate(impact, Blocks.STONE.defaultBlockState());
            player.setPos(origin);
            helper.assertTrue(level.addFreshEntity(player), "Could not track the lightning test player");
            Vec3 landing = Vec3.atBottomCenterOf(impact.above());
            enemy.setPos(landing.add(0, 0, 3));
            helper.assertTrue(level.addFreshEntity(enemy), "Could not track the blink enemy");
            give(player, type, false);
            var power = StandPower.get(player);
            helper.assertTrue(type.summon(player, power), "Could not summon TWOH");
            var stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "Summon did not produce a Stand entity");
            power.setStamina(power.getMaxStamina());
            Vec3 aim = Vec3.atCenterOf(impact);
            player.lookAt(Anchor.EYES, aim);
            stand.lookAt(Anchor.EYES, aim);
            Vec3 eyes = player.getEyePosition();
            var groundHit = level.clip(new ClipContext(eyes, eyes.add(player.getLookAngle().scale(
                    TwohTuning.LIGHTNING_AIM_RANGE)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
            helper.assertValueEqual(groundHit.getBlockPos(), impact, "A44 exact aim fixture");
            ActionTarget target = new ActionTarget(impact, Direction.WEST);
            LivingComponentAction.getComponent(player).entityAim.setTarget(target);
            LivingComponentAction.getComponent(stand).entityAim.setTarget(target);

            player.received.clear();
            var press = BufferingState.clickOnly();
            power.getAbility("lightning_strike").onKeyPress(level, player, null, InputMethod.CLICK, 0.0F, press);
            var strike = stand.getCurStandAction();
            helper.assertTrue(press.isActionSuccess && strike != null && TwohAttacks.isChargingLightning(player),
                    "Lightning did not begin charging");
            helper.assertTrue(player.received.isEmpty(), "Lightning spoke before the cast committed");

            enemy.setTarget(player);
            helper.assertTrue(enemy.getTarget() == player, "Blink enemy did not target the speaker");
            strike.setPhaseStart(ActionPhase.PERFORM);
            strike._tickAction();

            helper.assertTrue(player.position().distanceToSqr(landing) < 0.001, "Lightning did not finish its blink");
            helper.assertTrue(player.received.size() == 1,
                    "Lightning Strike emitted a blink voice despite priority: " + player.received);
            assertPacket(helper, player, player.received.getFirst(), "lightning", false);

            Vec3 center = groundHit.getLocation();
            var bolts = level.getEntitiesOfClass(LightningBolt.class, new AABB(center, center).inflate(0.01));
            helper.assertTrue(bolts.size() == 1 && bolts.getFirst() instanceof TwohLightningBolt bolt
                    && BuiltInRegistries.ENTITY_TYPE.getKey(bolt.getType()).equals(TheWorldOverHeavenAddon.id("twoh_bolt"))
                    && !bolt.twohRed(),
                    "A44 Lightning Strike must start with its yellow bolt at the ground hit");
        }
        finally {
            var power = StandPower.get(player);
            if (power != null && power.isSummoned()) {
                type.forceUnsummon(player, power);
            }
            enemy.discard();
            player.discard();
            level.setBlockAndUpdate(impact, originalBlock);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void a41LightningVoiceRearmsAtTick200(GameTestHelper helper) {
        Player speaker = mockLivingPlayer(helper);
        give(speaker, TheWorldOverHeavenAddon.TWOH.get(), true);
        helper.assertTrue(TwohVoice.trigger(speaker, TwohVoice.Trigger.LIGHTNING), "Lightning skipped its first voice");
        assertLine(helper, speaker, "lightning", false);
        for (int i = 0; i < 199; i++) {
            voice(speaker).tick();
        }
        helper.assertTrue(!TwohVoice.trigger(speaker, TwohVoice.Trigger.LIGHTNING),
                "Lightning spoke before its 200-tick repeat delay elapsed");
        voice(speaker).tick();
        helper.assertTrue(TwohVoice.trigger(speaker, TwohVoice.Trigger.LIGHTNING), "Lightning did not re-arm at tick 200");
        assertLine(helper, speaker, "lightning", false);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void diaryMilestonesSendOnlyTheirHolderTheExpectedPayload(GameTestHelper helper) {
        helper.assertTrue(TwohVoice.diaryCuesArePrivate(), "Diary cue routes to trackers");
        RecordingPlayer holder = new RecordingPlayer(helper.getLevel());
        TwohVoice.diaryCredit(holder, 33, 34);
        TwohVoice.diaryCredit(holder, 34, 35);
        TwohVoice.diaryCredit(holder, 35, 35);
        TwohVoice.diaryCredit(holder, 35, 36);
        TwohVoice.diaryCredit(holder, 36, 36);
        helper.assertTrue(holder.received.size() == 1, "Only the one-left cue uses the legacy voice packet");
        assertPacket(helper, holder, holder.received.get(0), "diary_one_left", false);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void damageAndSourcedStatusUseTheVoicePath(GameTestHelper helper) {
        Player speaker = mockLivingPlayer(helper);
        Player attacker = mockLivingPlayer(helper);
        give(speaker, TheWorldOverHeavenAddon.TWOH.get(), true);
        speaker.hurt(helper.getLevel().damageSources().playerAttack(attacker), 4.0F);
        assertLine(helper, speaker, "hurt", false);
        speaker.invulnerableTime = 0;
        speaker.hurt(helper.getLevel().damageSources().playerAttack(attacker), 6.0F);
        assertLine(helper, speaker, "hurt_heavy", false);
        speaker.addEffect(new MobEffectInstance(MobEffects.POISON, 80), speaker);
        assertLine(helper, speaker, "hurt_heavy", false);
        speaker.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80), attacker);
        assertLine(helper, speaker, "status", false);
        speaker.invulnerableTime = 0;
        speaker.hurt(helper.getLevel().damageSources().playerAttack(attacker), 5.0F);
        assertLine(helper, speaker, "low_health", false);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void ascensionHoldIsFollowedByLaughAtTick60(GameTestHelper helper) {
        RecordingPlayer player = new RecordingPlayer(helper.getLevel());
        give(player, ModStands.THE_WORLD.get(), true);
        TwohVoice.ascensionHold(player);
        assertLine(helper, player, "ascension_hold", true);
        give(player, TheWorldOverHeavenAddon.TWOH.get(), true);
        List<ResourceLocation> effects = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtEntity> listener = event -> {
            if (event.getEntity() == player && event.getSound() != null) {
                effects.add(event.getSound().value().getLocation());
            }
        };
        NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtEntity.class, listener);
        try {
            TwohVoice.ascensionFlash(player);
        }
        finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        helper.assertTrue(effects.equals(List.of(TheWorldOverHeavenAddon.id("twoh.ascension"))),
                "Expected the registered ascension SFX at the switch, got " + effects);
        assertLine(helper, player, "ascension_hold", true);
        helper.runAfterDelay(48, () -> assertLine(helper, player, "ascension_hold", true));
        helper.runAfterDelay(49, () -> assertLine(helper, player, "ascension_hold", true));
        helper.runAfterDelay(60, () -> assertLine(helper, player, "ascension_hold", true));
        helper.runAfterDelay(61, () -> {
            assertLine(helper, player, "ascension_laugh", true);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohVoicePeerless")
    public static void a50PeerlessVoiceInterruptsOnlyOnSuccessfulCast(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RecordingPlayer player = new RecordingPlayer(level);
        try {
            player.setPos(helper.absoluteVec(new Vec3(0.5, 2, 0.5)));
            helper.assertTrue(level.addFreshEntity(player), "Could not track the Peerless test player");
            helper.assertTrue(!TwohArmament.activate(player) && player.received.isEmpty(),
                    "A50 refused Peerless did not remain silent");
            give(player, TheWorldOverHeavenAddon.TWOH.get(), false);
            long now = level.getGameTime();
            TwohArmament.tick(player, now, true);
            helper.assertTrue(TwohArmament.active(player) && player.received.isEmpty(),
                    "A50 permanent Armament played the activation line");
            TwohArmament.tick(player, now, false);
            helper.assertTrue(TwohArmament.activate(player), "A50 voice test could not start Peerless");
            helper.assertValueEqual(player.received.size(), 1, "A50 Peerless did not send one activation line");
            assertPacket(helper, player, player.received.getFirst(), "heaven_peerless", true);
            helper.assertTrue(!TwohArmament.activate(player) && player.received.size() == 1,
                    "A50 repeated Peerless press sent another line");
        } finally {
            player.discard();
        }
        helper.succeed();
    }

    private static Player mockLivingPlayer(GameTestHelper helper) {
        return new Player(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)), 0.0F,
                new GameProfile(UUID.randomUUID(), "twoh-voice")) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return false; }
        };
    }

    private static void give(Player user, StandType type, boolean summoned) {
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(type);
        power.setSummonedStand(summoned ? new BlankSummonedStand() : null);
    }

    private static PlayerVoiceLineData voice(Player speaker) {
        return speaker.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get());
    }

    private static void assertLine(GameTestHelper helper, Player speaker, String event, boolean interrupt) {
        assertPacket(helper, speaker, voice(speaker).getLastSaid(), event, interrupt);
    }

    private static void assertPacket(GameTestHelper helper, Player speaker, @Nullable PlayVoiceLinePacket packet,
            String event, boolean interrupt) {
        assertVoiceSound(helper, speaker, packet, TheWorldOverHeavenAddon.id("twoh.voice." + event), interrupt);
    }

    private static void assertVoiceSound(GameTestHelper helper, Player speaker, @Nullable PlayVoiceLinePacket packet,
            ResourceLocation expected, boolean interrupt) {
        helper.assertTrue(packet != null && packet.sound() != null && packet.sound().value().getLocation().equals(expected)
                        && packet.entityId() == speaker.getId() && packet.interrupt() == interrupt && packet.source() == SoundSource.VOICE,
                "Expected " + expected + " for speaker " + speaker.getId() + " with interrupt=" + interrupt + ", got " + packet);
    }

    @GameTest(template = "empty", batch = "twohVoiceBarrage")
    public static void a44ShortBarrageStopsTheVoiceAtRelease(GameTestHelper helper) {
        withSpokenBarrage(helper, press -> {
            press.input().onKeyRelease(press.player());
            assertStoppedBarrageVoice(helper, press.player());
            press.action().startRecovery();
            assertStoppedBarrageVoice(helper, press.player());
        });
    }

    @GameTest(template = "empty", batch = "twohVoiceBarrage")
    public static void a44HoldingBarrageToItsLimitDoesNotCutTheVoice(GameTestHelper helper) {
        withSpokenBarrage(helper, press -> {
            int maximum = StandStatFormulas.getBarrageMaxDuration(press.stand().getDurability());
            for (int tick = 0; tick <= maximum + 1 && press.action().getPhase() == ActionPhase.PERFORM; tick++) {
                press.power().setStamina(press.power().getMaxStamina());
                press.action()._tickAction();
            }
            helper.assertTrue(press.action().getPhase() == ActionPhase.RECOVERY,
                    "Held, empty barrage did not reach its natural limit");
            helper.assertTrue(press.player().stopped.isEmpty(), "Natural completion cut the barrage voice");
        });
    }

    private static void assertStoppedBarrageVoice(GameTestHelper helper, RecordingPlayer player) {
        helper.assertTrue(player.stopped.size() == 1, "Expected one barrage stop packet, got " + player.stopped);
        var stop = player.stopped.getFirst();
        helper.assertTrue(TheWorldOverHeavenAddon.id("twoh.barrage_voice").equals(stop.getName())
                && stop.getSource() == SoundSource.VOICE, "The barrage stopped the wrong event or category");
    }

    private static void withSpokenBarrage(GameTestHelper helper, Consumer<BarragePress> test) {
        RecordingPlayer player = new RecordingPlayer(helper.getLevel());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        try {
            player.setPos(helper.absolutePos(new BlockPos(1, 1, 1)).getCenter());
            helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not track the barrage test player");
            give(player, type, false);
            StandPower power = StandPower.get(player);
            helper.assertTrue(type.summon(player, power), "Could not summon TWOH");
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "Summon did not produce a Stand entity");
            power.setStamina(power.getMaxStamina());
            Vec3 look = player.getEyePosition().add(0, 6, -2);
            player.lookAt(Anchor.EYES, look);
            stand.lookAt(Anchor.EYES, look);
            var buffer = BufferingState.clickOnly();
            HeldInput held = power.getAbility("barrage").onKeyPress(helper.getLevel(), player, null, InputMethod.HOLD, 0.0F, buffer);
            var action = stand.getCurStandAction();
            helper.assertTrue(buffer.isActionSuccess && held != null && action instanceof TheWorldBarrage,
                    "Could not begin the held barrage");
            assertVoiceSound(helper, player, voice(player).getLastSaid(), TheWorldOverHeavenAddon.id("twoh.barrage_voice"), false);
            helper.assertTrue(player.stopped.isEmpty(), "Barrage voice stopped before the action ended");
            action.setPhaseStart(ActionPhase.PERFORM);
            test.accept(new BarragePress(player, power, stand, action, held));
        } finally {
            var power = StandPower.get(player);
            if (power != null && power.isSummoned()) {
                type.forceUnsummon(player, power);
            }
            player.discard();
        }
        helper.succeed();
    }

    private record BarragePress(RecordingPlayer player, StandPower power, StandEntity stand, EntityActionInstance action, HeldInput input) {}

    private static final class RecordingPlayer extends FakePlayer {
        private final List<PlayVoiceLinePacket> received = new ArrayList<>();
        private final List<ClientboundStopSoundPacket> stopped = new ArrayList<>();

        private RecordingPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "twoh-voice"));
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            this.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
                    if (packet instanceof ClientboundCustomPayloadPacket payload && payload.payload() instanceof PlayVoiceLinePacket line) {
                        received.add(line);
                    } else if (packet instanceof ClientboundStopSoundPacket stop) {
                        stopped.add(stop);
                    }
                }
            };
        }
    }
}
