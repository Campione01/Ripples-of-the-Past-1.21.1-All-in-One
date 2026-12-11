package rotp.addons.kingcrimson.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongConsumer;
import java.util.function.UnaryOperator;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.epitaph.EpitaphEnd;
import rotp.addons.kingcrimson.epitaph.EpitaphMode;
import rotp.addons.kingcrimson.epitaph.EpitaphSession;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.sandbox.FatedBeat;
import rotp.addons.kingcrimson.state.KingCrimsonReflexErase;
import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.powersystem.standpower.StandPower;

/**
 * What the tests of the Epitaph that comes ahead of a fate share: a King Crimson user of Resolve 4 on a floor, whose
 * passive is on, and the predictions of the players watched, each seen in the very tick it began (a listener behind the
 * mod's own reads it there, so that the game time of its beginning is exact). A ledger is applied here by hand, as an
 * add-on applies one, and ended with the test, whatever came due. The prediction is called off at once unless the test
 * keeps it running.
 */
final class KingCrimsonFateEpitaphScene {
    static final ResourceLocation BITES_THE_DUST = ResourceLocation.fromNamespaceAndPath("rotp_zkq", "bites_the_dust");
    static final ResourceLocation MADE_IN_HEAVEN = ResourceLocation.fromNamespaceAndPath("rotp_mih", "universe_fate");
    static final ResourceLocation REQUIEM = ResourceLocation.fromNamespaceAndPath("geraddon", "death_loop");
    static final ResourceLocation ANOTHER_ADDON = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "spine_rescue");
    static final ResourceLocation CAUSE = KingCrimsonAddon.id("gametest_fate_epitaph");
    static final String EPITAPH = "kingcrimson_epitaph";

    /** A prediction seen to begin: whose, at what game time of the overworld, in which form, and the prediction itself. */
    record Shown(ServerPlayer player, long at, EpitaphMode mode, EpitaphSession session) {
        @Override
        public String toString() {
            return player.getScoreboardName() + "@" + at + "/" + mode;
        }
    }

    final GameTestHelper helper;
    final KingCrimsonEpitaphFixture fixture;
    final ServerLevel level;
    final ServerPlayer user;
    final StandPower power;
    final List<Shown> shown = new ArrayList<>();
    final List<ServerPlayer> watched = new ArrayList<>();
    /** Run at the end of each server tick, behind the mod's own handlers, with the game time of the overworld. */
    final List<LongConsumer> everyTick = new ArrayList<>();
    private final Set<EpitaphSession> seen = new HashSet<>();
    private final Map<EpitaphSession, Long> began = new HashMap<>();
    /** The session the last call of {@link #fate} applied: for a test that lets a subject go, or asks who still comes. */
    LedgerSession lastFate;
    private boolean ending = true;
    private int decideAfter;
    float lowestStamina = Float.MAX_VALUE;
    int longestCooldown;
    boolean everErasing;

    KingCrimsonFateEpitaphScene(GameTestHelper helper, String name) {
        this.helper = helper;
        fixture = KingCrimsonEpitaphClipGameTests.scene(helper, name, 12, 8);
        level = fixture.level;
        user = fixture.user;
        power = fixture.power;
        boolean on = KingCrimsonConfig.REFLEX_ERASE.get();
        fixture.base.onClose(() -> KingCrimsonConfig.REFLEX_ERASE.set(on));
        KingCrimsonConfig.REFLEX_ERASE.set(true);
        watched.add(user);
        fixture.listen(ServerTickEvent.Post.class, event -> look());
    }

    /** The predictions are left to run to their end, which what they cost and what they show is read after. */
    void keepRunning() {
        ending = false;
    }

    /**
     * Epitaph's worst case, as far as the room goes: every prediction is lived to the end of its foresight a tick before the
     * decision falls at this many ticks after it began, so that it decides on the whole of what it foresaw. Only with the
     * budget of the room at nothing is the decision made at the very tick of the deadline.
     */
    void decideAfter(int ticks) {
        keepRunning();
        decideAfter = ticks;
    }

    /** The room gets the budget of a tick that the server gives it by default: it is lived within a few ticks of the press. */
    void quickRoom() {
        fixture.budget(KingCrimsonConfig.EPITAPH_SIM_BUDGET_MILLIS.getDefault());
    }

    /** Another player with King Crimson, whose predictions are watched too. */
    ServerPlayer joined(String name, double x, double z) {
        ServerPlayer other = fixture.other(name, x, z);
        fixture.base.kingCrimson(other, 4);
        watched.add(other);
        return other;
    }

    FateCause cause() {
        return FateCause.ofAbility(CAUSE);
    }

    long now() {
        return level.getServer().overworld().getGameTime();
    }

    /** A ledger of this source applied now; the game time it landed at. Ended with the test, whatever came due. */
    long fate(ResourceLocation source, UnaryOperator<Ledger.Builder> nodes) {
        long landing = now();
        Ledger ledger = nodes.apply(Ledger.builder(source)).build();
        LedgerSession session = FateLedger.apply(level.getServer(), ledger, ApplyRequest.plain()).orElseThrow();
        lastFate = session;
        fixture.base.onClose(() -> session.end(CAUSE));
        return landing;
    }

    /** The single node a builder makes, for a prediction that is begun by hand. */
    FateNode node(UnaryOperator<Ledger.Builder> nodes) {
        return nodes.apply(Ledger.builder(BITES_THE_DUST)).build().nodes().getFirst();
    }

    FateNode death(int offset) {
        return node(ledger -> ledger.death(user.getUUID(), offset, cause()));
    }

    FateNode injury(int offset, float healthAfter) {
        return injury(offset, healthAfter, user.getMaxHealth());
    }

    /** An injury recorded for a maximum health that is not the one he has now. */
    FateNode injury(int offset, float healthAfter, float recordedMax) {
        return node(ledger -> ledger.injury(user.getUUID(), offset, healthAfter, recordedMax, cause()));
    }

    /** An injury that also lowers his absorption to this. */
    FateNode injuryTo(int offset, float healthAfter, float recordedMax, float absorptionAfter) {
        CompoundTag payload = health(healthAfter);
        payload.putFloat("MaxHealth", recordedMax);
        payload.putFloat("AbsorptionAfter", absorptionAfter);
        return node(ledger -> ledger.node(rotp.core.api.fate.FateKinds.INJURY, user.getUUID(), offset, payload, cause()));
    }

    FateNode effect(int offset, String id) {
        return node(ledger -> ledger.node(rotp.core.api.fate.FateKinds.EFFECT_GAINED, user.getUUID(), offset, effectPayload(id),
                cause()));
    }

    /** His prediction begun by hand, with these nodes of a fate to live in its room; the press of nobody. */
    EpitaphSession begin(FatedBeat... beats) {
        EpitaphSession session = EpitaphSessions.begin(user, null, List.of(beats));
        helper.assertTrue(session != null, "Setup: no prediction began");
        return session;
    }

    static CompoundTag effectPayload(String id) {
        CompoundTag payload = new CompoundTag();
        payload.putString("Effect", id);
        payload.putInt("Amplifier", 0);
        payload.putInt("Duration", 200);
        payload.putBoolean("Ambient", false);
        payload.putBoolean("Visible", true);
        payload.putBoolean("ShowIcon", true);
        return payload;
    }

    static CompoundTag health(float after) {
        CompoundTag payload = new CompoundTag();
        payload.putFloat("HealthAfter", after);
        payload.putFloat("MaxHealth", 20.0F);
        return payload;
    }

    // In the tick it began, after the mod's own handlers; each is ended at once so that the next node finds none running.
    private void look() {
        long now = now();
        lowestStamina = Math.min(lowestStamina, power.getStamina());
        longestCooldown = Math.max(longestCooldown, Math.max(power.getAbilityCooldown(EPITAPH),
                Math.max(power.getAbilityCooldown(KingCrimsonReflexErase.REFLEX),
                        power.getAbilityCooldown(KingCrimsonReflexErase.LAST_CHANCE))));
        everErasing |= !KingCrimsonEraseFixture.state(user).isIdle();
        for (ServerPlayer player : watched) {
            EpitaphSession session = EpitaphSessions.of(player);
            if (session != null && seen.add(session)) {
                shown.add(new Shown(player, now, session.mode(), session));
                began.put(session, now);
                if (ending) {
                    session.end(EpitaphEnd.CANCELLED);
                }
            }
        }
        if (decideAfter > 0) {
            for (Map.Entry<EpitaphSession, Long> one : began.entrySet()) {
                EpitaphSession session = one.getKey();
                if (!session.ended() && now == one.getValue() + decideAfter - 1) {
                    session.foreseeAll();
                }
            }
        }
        for (LongConsumer hook : List.copyOf(everyTick)) {
            hook.accept(now);
        }
    }

    boolean shownAt(long landing, ServerPlayer player, int offset) {
        return shown.stream().anyMatch(one -> one.player() == player && one.at() == landing + offset);
    }

    /** The first game time from landing + from through landing + to at which this player was shown a prediction, else -1. */
    long shownBetween(long landing, ServerPlayer player, int from, int to) {
        return shown.stream().filter(one -> one.player() == player && one.at() >= landing + from && one.at() <= landing + to)
                .mapToLong(Shown::at).findFirst().orElse(-1L);
    }

    String erase() {
        var state = KingCrimsonEraseFixture.state(user);
        return state.isIdle() ? "no erase" : "a " + state.eraseKind() + " erase of " + state.eraseLengthTicks() + " ticks";
    }
}
