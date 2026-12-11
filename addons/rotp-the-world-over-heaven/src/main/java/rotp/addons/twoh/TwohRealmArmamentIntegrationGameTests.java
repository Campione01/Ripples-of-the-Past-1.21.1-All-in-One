package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.ArmamentPayload;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmArmamentIntegrationGameTests {
    private TwohRealmArmamentIntegrationGameTests() {}

    @GameTest(template = "empty", batch = "twoh_realm_armament")
    public static void a50RealRealmGrantsPermanentArmamentOnlyToOwner(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        List<ArmamentPayload> packets = new ArrayList<>();
        var owner = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof ArmamentPayload armament) {
                packets.add(armament);
            }
        });
        var guest = new TwohMockPlayer(helper);
        for (var player : List.of(owner, guest)) {
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            helper.getLevel().addNewPlayer(player);
            PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
        }

        helper.assertTrue(!TwohArmament.active(owner) && !TwohArmament.active(guest),
                "A50 realm fixtures already have Armament before entry");
        try {
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(owner, guest), 45), "A50 could not open the real realm");
            var session = TwohRealm.ownSessionId(owner).orElseThrow();
            helper.assertTrue(TwohRealm.isInSession(guest, session) && !TwohRealm.isInOwnRealm(guest),
                    "A50 the guest was not admitted to the owner's session");

            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(guest));
            var permanent = new ArmamentPayload(owner.getId(), true, true, 0, ArmamentPayload.NO_CAST);
            helper.assertValueEqual(TwohArmament.snapshot(owner), permanent,
                    "A50 real owner did not gain permanent Armament");
            helper.assertTrue(!TwohArmament.active(guest) && !TwohArmament.snapshot(guest).permanent(),
                    "A50 a guest received permanent Armament");
            helper.assertTrue(packets.contains(permanent), "A50 owner did not receive the permanent Armament packet");

            helper.assertTrue(RealmService.back(owner), "A50 could not close the real realm");
            helper.assertTrue(!TwohRealm.isInSession(guest, session) && !TwohRealm.isInOwnRealm(owner),
                    "A50 the participants did not leave the session");
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
            var inactive = new ArmamentPayload(owner.getId(), false, false, 0, ArmamentPayload.NO_CAST);
            helper.assertValueEqual(TwohArmament.snapshot(owner), inactive, "A50 uncast Armament survived realm exit");
            helper.assertTrue(!StandPower.get(owner).isAbilityOnCooldown(TwohArmament.HEAVEN_PEERLESS),
                    "A50 uncast Armament started a cooldown after realm exit");
            helper.assertTrue(packets.contains(inactive), "A50 owner did not receive the Armament end packet");
        } finally {
            RealmService.back(owner);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_armament")
    public static void h1d15PeerlessCastInsideOwnHeavenResumesOnExit(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        var packets = new ArrayList<ArmamentPayload>();
        var owner = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof ArmamentPayload armament) {
                packets.add(armament);
            }
        });
        NetworkRegistry.configureMockConnection(owner.connection.getConnection());
        helper.getLevel().addNewPlayer(owner);
        var power = PowerClass.STAND.attachGet(owner);
        power.setStand(TheWorldOverHeavenAddon.TWOH.get());

        try {
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(owner), 45), "H1-D15 could not enter the test Heaven");
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
            helper.assertValueEqual(TwohArmament.snapshot(owner), new ArmamentPayload(owner.getId(), true, true, 0, ArmamentPayload.NO_CAST),
                    "H1-D15 entry should only grant passive Armament");
            var ability = power.getAbility(TwohArmament.HEAVEN_PEERLESS);
            var press = BufferingState.clickOnly();
            AbilityInput.keyPress((short) 51, ability, owner, null, InputMethod.CLICK, 0, press, ability.getAbilityId());
            helper.assertTrue(press.isActionSuccess, "H1-D15 permanent Armament refused the Peerless input");
            int ticks = TwohConfig.value(TwohConfig.ARMAMENT_SECONDS) * 20;
            var prepared = new ArmamentPayload(owner.getId(), true, true, ticks, ArmamentPayload.NO_CAST);
            helper.assertValueEqual(TwohArmament.snapshot(owner), prepared, "H1-D15 cast did not prepare its timer");
            helper.assertTrue(packets.contains(prepared), "H1-D15 the timed cast was not sent to the client");

            TwohArmament.tick(owner, owner.level().getGameTime() + 100, true);
            helper.assertValueEqual(TwohArmament.snapshot(owner), prepared, "H1-D15 time elapsed inside Heaven");
            press = BufferingState.clickOnly();
            AbilityInput.keyPress((short) 52, ability, owner, null, InputMethod.CLICK, 0, press, ability.getAbilityId());
            helper.assertTrue(!press.isActionSuccess, "H1-D15 a second press refreshed a prepared timer");

            helper.assertTrue(RealmService.back(owner), "H1-D15 could not return from Heaven");
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(owner));
            var resumed = new ArmamentPayload(owner.getId(), true, false, ticks, ArmamentPayload.NO_CAST);
            helper.assertValueEqual(TwohArmament.snapshot(owner), resumed, "H1-D15 the configured time did not resume");
            helper.assertTrue(packets.contains(resumed) && !power.isAbilityOnCooldown(TwohArmament.HEAVEN_PEERLESS),
                    "H1-D15 missing exit countdown packet or early cooldown");
            TwohArmament.tick(owner, owner.level().getGameTime() + ticks, false);
            helper.assertTrue(!TwohArmament.active(owner) && power.isAbilityOnCooldown(TwohArmament.HEAVEN_PEERLESS),
                    "H1-D15 cooldown did not start when the countdown finished");
            com.mojang.logging.LogUtils.getLogger().info("H1-D15 passive Heaven, accepted Peerless, full exit countdown={} ticks", ticks);
        } finally {
            RealmService.back(owner);
        }
        helper.succeed();
    }
}
