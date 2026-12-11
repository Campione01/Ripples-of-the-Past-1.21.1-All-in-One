package rotp.addons.kingcrimson.gametest;

import rotp.addons.kingcrimson.ability.KingCrimsonTimeEraseAbility;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.api.EpitaphPredictions;
import rotp.addons.kingcrimson.network.EpitaphSessionPayload;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.powersystem.standpower.packet.TrStandAbilityCooldownPacket;
import rotp.core.subsystems.timestop.TimeStopLearning;

@GameTestHolder(KingCrimsonAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KingCrimsonEpitaphEraseGameTests {
    private static final String ERASE = "kingcrimson_timeerase";
    private static final short X = KingCrimsonEraseFixture.ERASE_KEY;

    private KingCrimsonEpitaphEraseGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 220, batch = "kc_pf4_d1b")
    public static void immediateEndOfEmergencyEraseClosesEpitaphAndExplainsCooldown(GameTestHelper helper) {
        KingCrimsonEpitaphFixture fixture = new KingCrimsonEpitaphFixture(helper, "kc-pf4-d1b", 4, 14, 8);
        fixture.budget(0);
        ServerPlayer user = fixture.user;
        var listener = KingCrimsonEraseFixture.listener(user);
        EpitaphSession[] session = new EpitaphSession[1];
        int[] retryAt = {-1};
        helper.runAfterDelay(4, () -> fixture.guarded(() -> {
            session[0] = fixture.press(null);
            KingCrimsonEpitaphFixture.acceptTeleport(user);
            helper.assertTrue(!EpitaphPredictions.isForcedWalking(user), "Setup: Epitaph did not start forced walking");
        }));
        helper.runAfterDelay(8, () -> fixture.guarded(() -> {
            helper.assertTrue(fixture.base.holdErase(user).isActionSuccess, "The first press was refused during Epitaph");
            fixture.base.release(user, X);
            helper.assertTrue(!KingCrimsonEraseFixture.erasing(user) && !session[0].ended(),
                    "A release below the minimum charge should leave Epitaph running");
        }));
        helper.runAfterDelay(8 + TimeStopAbility.DOUBLE_PRESS_WINDOW_TICKS, () -> fixture.guarded(() -> {
            int packets = listener.sentCount();
            helper.assertTrue(fixture.base.holdErase(user).isActionSuccess && KingCrimsonEraseFixture.erasing(user),
                    "The emergency press did not start Time Erase during Epitaph");
            int max = KingCrimsonConfig.timeEraseMaxTicks(4);
            helper.assertTrue(KingCrimsonEraseFixture.state(user).eraseLengthTicks()
                            == TimeStopLearning.getReleasedTimeStopTicks(max, 1, KingCrimsonTimeEraseAbility.CHARGE_TICKS),
                    "The erase did not use the shortest charge");
            fixture.rule(session[0].ended() && EpitaphSessions.of(user) == null
                            && !user.hasData(KingCrimsonAddon.EPITAPH_FORESEEING) && !EpitaphPredictions.isForcedWalking(user),
                    "starting the shortest erase left Epitaph registered or held");
            fixture.rule(listener.payloadsSince(packets, EpitaphSessionPayload.class).stream()
                            .anyMatch(payload -> payload.session() == session[0].id()
                                    && payload.kind() == EpitaphSessionPayload.Kind.END),
                    "the successful start did not send Epitaph END to clear the prediction and tint");
            fixture.base.release(user, X);
            helper.assertTrue(fixture.base.endErase(user) && KingCrimsonEraseFixture.state(user).isIdle(),
                    "End Time Erase did not end the shortest erase in the same tick");

            int cooldown = fixture.power.getAbilityCooldown(ERASE);
            fixture.power._curAvailableMoves.update(fixture.power, fixture.power.getMoveset());
            var slot = fixture.power._curAvailableMoves.getContextVariationContainer(ERASE);
            int expected = fixture.power.getAbilityCooldownShare(KingCrimsonConfig.timeEraseCooldownTicks(0));
            fixture.rule(slot != null && ERASE.equals(slot.ability.name()) && cooldown == expected && cooldown > 0
                            && fixture.power.getAbilityCooldownRatio(slot.ability.name(), 0) > 0,
                    "the normal Time Erase slot did not expose the cooldown after the same-tick end");
            fixture.rule(listener.payloadsSince(packets, TrStandAbilityCooldownPacket.class).stream()
                            .anyMatch(sync -> sync.entityId() == user.getId() && ERASE.equals(sync.abilityName())
                                    && sync.cooldown() == cooldown && sync.totalCooldown() == expected),
                    "the normal cooldown packet did not reach the mock client");
            retryAt[0] = (int) helper.getTick() + cooldown + 2;
        }));
        helper.runAfterDelay(8 + TimeStopAbility.DOUBLE_PRESS_WINDOW_TICKS + 2, () -> fixture.guarded(() -> {
            int packets = listener.sentCount();
            fixture.rule(!fixture.base.holdErase(user).isActionSuccess && KingCrimsonEraseFixture.state(user).isIdle(),
                    "a retry during the cooldown started another erase");
            fixture.base.release(user, X);
            fixture.rule(listener.sentSince(packets).stream().anyMatch(packet ->
                            packet instanceof ClientboundSystemChatPacket notice && notice.overlay()
                                    && notice.content().getContents() instanceof TranslatableContents text
                                    && text.getKey().equals("rotp_kingcrimson.message.timeerase_cooldown")),
                    "the cooldown refused the retry without an action-bar message");
        }));
        helper.onEachTick(() -> fixture.guarded(() -> {
            if (helper.getTick() != retryAt[0]) {
                return;
            }
            fixture.rule(fixture.power.getAbilityCooldown(ERASE) == 0 && fixture.base.holdErase(user).isActionSuccess,
                    "the slot did not accept the first press after the cooldown elapsed");
            fixture.base.release(user, X);
            fixture.finish("PF4-D1b emergency erase, Epitaph teardown and cooldown");
        }));
    }
}
