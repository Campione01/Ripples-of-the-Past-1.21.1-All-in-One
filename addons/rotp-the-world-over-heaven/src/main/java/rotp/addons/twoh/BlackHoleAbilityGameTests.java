package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.blackhole.BlackHoleAim;
import rotp.addons.twoh.blackhole.BlackHoleEntity;
import rotp.addons.twoh.blackhole.BlackHoleRuntime;
import rotp.addons.twoh.net.BlackHoleFxPayload;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BlackHoleAbilityGameTests {
    private static final int READY = 30;

    private BlackHoleAbilityGameTests() {}

    @GameTest(template = "empty", batch = "twohBlackHoleCast")
    public static void o49ChargeCancelsAt39AndOpensOnFourthReleaseTick(GameTestHelper helper) {
        var player = new Caster(helper);
        TwohSoulEnergy.set(player, 1000);
        helper.runAtTickTime(READY, () -> {
            var early = player.press();
            advance(early, 39);
            helper.assertTrue(player.packets("OPEN").isEmpty() && !early.isOver()
                    && early.getPhaseTick() == 39 && TwohSoulEnergy.get(player) == 1000,
                    "Charging spawned a hole, deducted souls or changed phase too soon");
            helper.assertTrue(player.packets("CHARGE").size() == 1 && player.packets("CHARGE").getFirst().chargeTicks() == 40
                    && player.packets("CHARGE").getFirst().standId() == player.stand.getId()
                    && player.packets("AIM").size() == 7, "CHARGE or its five-tick AIM cadence was incorrect");
            player.release();
            helper.assertTrue(early.isOver() && player.packets("CANCEL").size() == 1 && player.packets("OPEN").isEmpty()
                    && player.formSounds == 0 && TwohSoulEnergy.get(player) == 1000
                    && !player.power.isAbilityOnCooldown("black_hole"), "Early release did not cancel for free");
            LivingComponentAction.getComponent(player.stand).setAction(null, SyncType.NO_SYNC);

            var release = player.press();
            advance(release, 45);
            helper.assertTrue(release.getPhase() == ActionPhase.BUTTON_CHARGE && player.packets("AIM").size() == 16
                    && player.packets("OPEN").isEmpty(), "Holding past 40 must wait for the release");
            var expected = BlackHoleAim.compute(helper.getLevel(), player, player.stand, 1);
            player.release();
            helper.assertTrue(release.getPhase() == ActionPhase.WINDUP && player.formSounds == 1
                                        && expected.centre().equals(player.formSoundPosition) && TwohSoulEnergy.get(player) == 1000,
                    "Release did not begin WINDUP and play form immediately at the planned centre");
            player.setYRot(90);
            player.setXRot(0);
            advance(release, 3);
            helper.assertTrue(release.getPhase() == ActionPhase.WINDUP && player.packets("OPEN").isEmpty()
                    && TwohSoulEnergy.get(player) == 1000, "Hole opened before the fourth release tick");
            advance(release, 1);
            helper.assertTrue(release.getPhase() == ActionPhase.PERFORM && player.packets("OPEN").size() == 1
                    && TwohSoulEnergy.get(player) == 870, "Fourth release tick did not open one paid hole");

            var shout = player.getData(ModDataAttachmentTypes.PLAYER_VOICE_LINES.get()).getLastSaid();
            helper.assertTrue(shout != null && shout.sound() != null && !shout.interrupt()
                            && shout.sound().value().getLocation().equals(TheWorldOverHeavenAddon.id("twoh.voice.dark_energy")),
                    "A successful black-hole cast did not use the shared row 16 voice");
            var open = player.packets("OPEN").getFirst();
            var hole = helper.getLevel().getEntity(open.holeId());
            helper.assertTrue(hole instanceof BlackHoleEntity && hole.position().distanceToSqr(expected.centre()) < 1.0E-6
                    && Math.abs(Mth.wrapDegrees(hole.getYRot() - 37)) < 0.001 && open.clamped() == expected.clamped()
                    && open.aimedDistance() == expected.aimedDistance() && player.packets("RELEASE").isEmpty(),
                    "OPEN lost the authoritative pose or a separate RELEASE packet was emitted");
            advance(release, 1);
            helper.assertTrue(release.getPhase() == ActionPhase.PERFORM, "Perform ended after one tick");
            advance(release, 1);
            helper.assertTrue(release.getPhase() == ActionPhase.RECOVERY, "Perform did not end after two ticks");
            advance(release, 5);
            helper.assertTrue(release.getPhase() == ActionPhase.RECOVERY, "Recovery ended before its sixth tick");
            advance(release, 1);
            helper.assertTrue(release.isOver(), "Recovery lasted longer than six ticks");

            LivingComponentAction.getComponent(player.stand).setAction(null, SyncType.NO_SYNC);
            var collapse = player.press();
            helper.assertTrue(collapse.getPhase() == ActionPhase.WINDUP
                    && player.packets("COLLAPSE").size() == 1 && player.packets("CHARGE").size() == 2
                    && ((BlackHoleEntity) hole).ending(), "A second press did not command the existing hole to collapse");
            player.release();
            advance(collapse, 3);
            helper.assertTrue(collapse.getPhase() == ActionPhase.WINDUP, "Collapse clench ended before tick four");
            advance(collapse, 1);
            helper.assertTrue(collapse.getPhase() == ActionPhase.PERFORM, "Collapse clench lasted more than four ticks");
            advance(collapse, 1);
            helper.assertTrue(collapse.getPhase() == ActionPhase.RECOVERY, "Collapse perform lasted more than one tick");
            advance(collapse, 4);
            helper.assertTrue(collapse.getPhase() == ActionPhase.RECOVERY, "Collapse recovery ended before tick five");
            advance(collapse, 1);
            helper.assertTrue(collapse.isOver(), "Collapse recovery lasted longer than five ticks");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleCast")
    public static void o49DamageAboveFourInterruptsAndPreservesSouls(GameTestHelper helper) {
        var player = new Caster(helper);
        TwohSoulEnergy.set(player, 1000);
        // A normal server player has 60 ticks of respawn damage protection.
        helper.runAtTickTime(READY + 40, () -> {
            var charge = player.press();
            advance(charge, 10);
            var damage = helper.getLevel().damageSources().generic();
            float before = player.getHealth();
            helper.assertTrue(DamageUtil.hurtThroughInvulTicks(player, damage, 4),
                    "The player did not accept the four-damage hit");
            helper.assertValueEqual(player.getHealth(), before - 4, "Charge must disable Aura Armor");
            helper.assertTrue(!charge.isOver() && player.packets("CANCEL").isEmpty(),
                    "Exactly four damage interrupted the charge");
            helper.assertTrue(DamageUtil.hurtThroughInvulTicks(player, damage, 5),
                    "The player did not accept the five-damage hit");
            var stun = player.getEffect(ModStatusEffects.STUN);
            helper.assertTrue(charge.isOver() && player.packets("CANCEL").size() == 1 && player.packets("OPEN").isEmpty()
                    && TwohSoulEnergy.get(player) == 1000 && stun != null && stun.getDuration() == 20
                    && player.power.getAbilityCooldown("black_hole") == player.power.getAbilityCooldownShare(100),
                    "Damage above four did not produce the one-second guard break and charge cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleCast")
    public static void o60AimAndReleaseReportMissingSoulsToTheCaster(GameTestHelper helper) {
        var player = new Caster(helper);
        helper.runAtTickTime(READY, () -> {
            var charge = player.press();
            advance(charge, 4);
            helper.assertTrue(player.packets("AIM").isEmpty(), "AIM arrived before the fifth held tick");
            advance(charge, 1);
            var aim = player.packets("AIM").getFirst();
            var expected = BlackHoleAim.compute(helper.getLevel(), player, player.stand, 1);
            helper.assertTrue(aim.aim().distanceToSqr(expected.centre()) < 1.0E-6
                    && aim.clamped() == expected.clamped() && aim.aimedDistance() == expected.aimedDistance()
                    && "NO_SOULS".equals(aim.code()) && aim.number() == 130, "AIM lost placement or refusal data");
            advance(charge, 35);
            player.release();
            var refusal = player.packets("REFUSED").getFirst();
            helper.assertTrue(charge.isOver() && "NO_SOULS".equals(refusal.code()) && refusal.number() == 130,
                    "Release did not end charge with the exact NO_SOULS refusal");
            helper.assertTrue(player.packets("CANCEL").size() == 1 && player.packets("OPEN").isEmpty()
                            && player.formSounds == 0,
                    "Bad refusal sequence: cancel=" + player.packets("CANCEL").size()
                            + ", open=" + player.packets("OPEN").size() + ", form=" + player.formSounds);
            helper.assertValueEqual(TwohSoulEnergy.get(player), 0L, "Refusal must not deduct soul energy");
            helper.assertValueEqual(player.power.getAbilityCooldown("black_hole"),
                    player.power.getAbilityCooldownShare(20), "Refusal must set the 20-tick cooldown");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twohBlackHoleCast")
    public static void o50BlackHoleUsesHeavenPeerlessVariationHoldInBothSchemes(GameTestHelper helper) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var schemes = type.getDefaultMoveset().controlSchemes;
        helper.assertTrue(schemes.size() == 2, "Expected both control schemes");
        // the skill bar lives in "hotbar" alone; the client draws the merged template (one bar)
        helper.assertTrue(schemes.get("keybinds").groups.values().stream().allMatch(group -> group.hotbars.isEmpty()),
                "The keybinds scheme must hold no hotbar");
        var merged = type.makeDefaultControlSchemeTemplate();
        // Dark Tornado is held longer on Dark Energy's Variation, so Black Hole is held on Heaven Peerless's
        java.util.Map.of("hotbar", schemes.get("hotbar"), "merged", merged).forEach((name, scheme) -> {
            var slots = scheme.groups.values().stream().flatMap(group -> group.hotbars.stream())
                    .flatMap(hotbar -> hotbar.slots.stream()).toList();
            var darkEnergy = slots.stream()
                    .filter(slot -> slot.get(null) != null && "dark_energy".equals(slot.get(null).get(InputMethod.CLICK)))
                    .toList();
            helper.assertTrue(darkEnergy.size() == 1, "Wrong number of dark energy slots in " + name);
            var variation = darkEnergy.getFirst().get(InputKey.Modifier.SHIFT);
            helper.assertTrue(variation != null && variation.get(InputMethod.HOLD) == null
                    && "dark_tornado".equals(variation.get(InputMethod.CLICK)),
                    "Wrong dark energy variation in " + name + ": " + darkEnergy.getFirst());
            var peerless = slots.stream()
                    .filter(slot -> slot.get(null) != null && "heaven_peerless".equals(slot.get(null).get(InputMethod.CLICK)))
                    .toList();
            var peerlessVariation = peerless.size() == 1 ? peerless.getFirst().get(InputKey.Modifier.SHIFT) : null;
            helper.assertTrue(peerlessVariation != null && "black_hole".equals(peerlessVariation.get(InputMethod.HOLD)),
                    "Black Hole is not Heaven Peerless's Variation + hold in " + name + ": " + peerless);
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohBlackHoleCast")
    public static void o60DisabledAndBlockedUseCoreActionConditions(GameTestHelper helper) {
        var player = new Caster(helper);
        var allow = TwohConfig.value(TwohConfig.ALLOW_BLACK_HOLE);
        var dimensions = TwohConfig.value(TwohConfig.OVERWRITE_BLOCKED_DIMENSIONS);
        try {
            TwohConfig.ALLOW_BLACK_HOLE.set(false);
            helper.assertValueEqual(player.ability.checkConditions(player.power).getWarning(),
                    ConditionCheck.message("black_hole_disabled"), "Disabled condition");
            TwohConfig.ALLOW_BLACK_HOLE.set(true);
            TwohConfig.OVERWRITE_BLOCKED_DIMENSIONS.set(List.of(player.level().dimension().location().toString()));
            helper.assertValueEqual(player.ability.checkConditions(player.power).getWarning(),
                    ConditionCheck.message("black_hole_blocked_here"), "Blocked-dimension condition");
            var here = player.level().dimension().location();
            helper.assertValueEqual(here.getNamespace(), "minecraft", "The test level's namespace");
            TwohConfig.OVERWRITE_BLOCKED_DIMENSIONS.set(List.of(here.getPath()));
            helper.assertValueEqual(player.ability.checkConditions(player.power).getWarning(),
                    ConditionCheck.message("black_hole_blocked_here"), "Blocked-dimension condition by the short id");
            helper.assertTrue(player.packets("REFUSED").isEmpty(), "Core action conditions emitted release refusals");
        }
        finally {
            TwohConfig.ALLOW_BLACK_HOLE.set(allow);
            TwohConfig.OVERWRITE_BLOCKED_DIMENSIONS.set(dimensions);
        }
        helper.succeed();
    }

    private static void advance(EntityActionInstance action, int ticks) {
        for (int i = 0; i < ticks; i++) {
            action._tickAction();
        }
    }

    private static final class Caster extends ServerPlayer implements GameTestListener {
        private static final short USE_KEY = 62;
        private final GameTestHelper helper;
        private final EmbeddedChannel channel;
        private final StandPower power;
        private final StandEntity stand;
        private final Ability ability;
        private final List<BlackHoleFxPayload> payloads = new ArrayList<>();
        private final Consumer<PlayLevelSoundEvent.AtPosition> soundListener;
        private int formSounds;
        private Vec3 formSoundPosition;
        private Vec3 expectedFormSound;

        private Caster(GameTestHelper helper) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), "BlackHoleTest"), ClientInformation.createDefault());
            this.helper = helper;
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(serverLevel().getServer(), transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    if (packet instanceof ClientboundCustomPayloadPacket message
                            && message.payload() instanceof BlackHoleFxPayload fx) {
                        payloads.add(fx);
                    }
                }
            };
            var location = helper.absoluteVec(new Vec3(2.5, 5, 2.5));
            moveTo(location.x, location.y, location.z, 37, 90);
            setYHeadRot(37);
            setNoGravity(true);
            noPhysics = true;
            helper.assertTrue(serverLevel().addFreshEntity(this), "Could not add black-hole caster");
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power = PowerClass.STAND.attachGet(this);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                    && type.summon(this, power), "Could not summon TWOH");
            stand = power.getSummonedStandEntity();
            ability = power.getAbility("black_hole");
            helper.assertTrue(stand != null && ability != null && ability.isAbilityUnlocked(power),
                    "Summoned fixture lacks the unlocked black-hole action");
            soundListener = event -> {
                if (event.getLevel() == serverLevel() && event.getSound() != null && event.getSound().value().getLocation()
                        .equals(TheWorldOverHeavenAddon.id("twoh.black_hole_form"))
                        && event.getPosition().equals(expectedFormSound)) {
                    formSounds++;
                    formSoundPosition = event.getPosition();
                }
            };
            NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, soundListener);
            helper.testInfo.addListener(this);
        }

        private EntityActionInstance press() {
            var result = ability.checkConditions(power);
            helper.assertTrue(result.isPositive(), "Black hole prerequisite refused: " + result.getWarning());
            BufferingState buffering = BufferingState.clickOnly();
            AbilityInput.keyPress(USE_KEY, ability, this, null, InputMethod.HOLD, 0, buffering, ability.getAbilityId());
            EntityActionInstance action = stand.getCurStandAction();
            helper.assertTrue(buffering.isActionSuccess && action != null, "Black hole press did not set a Stand action");
            return action;
        }

        private void release() {
            expectedFormSound = BlackHoleAim.compute(serverLevel(), this, stand, 1).centre();
            AbilityInput.keyRelease(USE_KEY, this);
        }

        private List<BlackHoleFxPayload> packets(String phase) {
            return payloads.stream().filter(packet -> phase.equals(packet.phase())).toList();
        }

        private void close() {
            NeoForge.EVENT_BUS.unregister(soundListener);
            release();
            power.getPowerType().forceUnsummon(this, power);
            for (var packet : packets("OPEN")) {
                var entity = serverLevel().getEntity(packet.holeId());
                if (entity instanceof BlackHoleEntity hole && !BlackHoleRuntime.zero(hole)) {
                    hole.discard();
                }
            }
            discard();
            channel.finishAndReleaseAll();
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
