package rotp.addons.kingcrimson.state;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClip;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipFates;
import rotp.addons.kingcrimson.epitaph.clip.EpitaphClipView;
import rotp.addons.kingcrimson.epitaph.sandbox.FatedBeat;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.LedgerSession;

/**
 * The Epitaph that comes by itself ahead of a fate. The owner, 2026-12-06: "這裏緋紅之王替身使者會在命運節點即將到來前自動觸發墓誌銘
 * 預測到自身未來，從而可以提前時刪規避（或者是被動時刪直接規避致死傷害從而不受傷）", and on what that left open: "黃鎮優先級更高，而且我不記得
 * 黃鎮有類似命運的能力……然後其他按你建議即可"; and on its timing: it is there for him to see the prediction and still be in
 * time to erase, the node coming as it has played being "來得及反應" (the lane's DECISIONS.md keeps all of it whole). So:
 * <ul>
 * <li>When: the prediction begins {@link #LEAD_TICKS} before its node. In the worst case Epitaph's own clock takes the 40
 * ticks it may think and 61 to play the longest clip (60 ticks and the tick its last frame stays), and he is left a second
 * (20 ticks) to answer; that is 121. A prediction that could not begin then (he is busy, his passive is not ready) begins
 * as soon as it can within the 40 ticks to {@link #LEAST_LEAD_TICKS}, which still leaves the shortest clip its second; a
 * node first seen nearer than that brings none. The clip is cut so that it is over a second ahead of the node
 * (EpitaphClipChooser.longest), whenever it is decided. A node in that window begins the prediction and the nodes of
 * the same player behind it come along into its room, as far as {@link #REACH_TICKS} ahead: while it is decided and its
 * clip plays, no second prediction can begin (up to {@link #HELD_TICKS}), and a node that would leave the window of the
 * least lead meanwhile is never foretold by a prediction of its own, a death that follows an injury being the case.</li>
 * <li>What he is shown: the node itself. Every harmful node of his in that span is brought into his room as a beat, and
 * his phantom is killed, hurt or poisoned there at its tick as the core will do to him; the clip is about it, and cut
 * to hold it whole. The foresight reaches the node and what follows it.</li>
 * <li>Which nodes: those of a fate running in the core's ledger that name him and are harmful to him: his death, an
 * injury, a harmful effect put on him. His death and his injury are void for a player in creative or spectator mode, as
 * the core has it. Nor are those of a player the fate no longer has: one an add-on let go of the rest of its fate (an
 * erase of his in a loop of Bites the Dust), or who died for real since (LedgerSession.isExempt); such a node will not
 * come. A prediction that has begun is not called off for it.</li>
 * <li>Which fates: those of Bites the Dust and of Made in Heaven, by the mod ids of their add-ons. Gold Experience
 * Requiem's death loop is no ledger and brings none, and nothing answers it: it pierces the passive erase as every
 * other answer (KingCrimsonEraseReach); nor does Epitaph's own clip fate, which would feed on itself.</li>
 * <li>Cost: none, no stamina and no cooldown. It begins where his passive could answer him
 * (KingCrimsonReflexErase.passiveReady), and not while his own prediction or a clip of his still plays; a clip about one he
 * pointed at is called off for it, for his own press could cover the whole window of the node.</li>
 * <li>It only shows the prediction. Whether to erase is his; if he does not, the hit that comes goes to the passive as
 * ever.</li>
 * <li>Form: the one he configured, the manga clip unless set otherwise, as at the press of the key.</li>
 * </ul>
 * Sound only, no voice: nobody around is told, as at the passive's erase. What was foretold is kept for as long as its
 * fate runs, node by node, so that a node is foretold once; a node that came along in the room of another counts as
 * foretold, whether or not that prediction lived to it before it was decided.
 */
@EventBusSubscriber(modid = KingCrimsonAddon.MOD_ID)
public final class KingCrimsonFateEpitaph {
    /**
     * The ticks from the beginning of a prediction to the node it is about, in the worst case: it is decided at the latest
     * 40 ticks after it begins, the longest clip is played to its end 61 ticks after that (EpitaphClipView.playedAfter),
     * and he is left a reaction (a second) before the node.
     */
    public static final int LEAD_TICKS = EpitaphClip.DECIDE_DEADLINE_TICKS
            + EpitaphClipView.playedAfter(EpitaphClip.MAX_TICKS) + EpitaphClip.REACTION_TICKS;
    /** The same for the shortest clip: a prediction that begins nearer than this to its node cannot leave him his second. */
    public static final int LEAST_LEAD_TICKS = EpitaphClip.DECIDE_DEADLINE_TICKS
            + EpitaphClipView.playedAfter(EpitaphClip.MIN_TICKS) + EpitaphClip.REACTION_TICKS;
    /**
     * The most that a prediction and its clip hold back the next one for: it is decided at the latest 40 ticks after it
     * begins and its longest clip is played to its end 61 ticks after that (the passive's own prediction is not begun
     * while either lasts).
     */
    public static final int HELD_TICKS = EpitaphClip.DECIDE_DEADLINE_TICKS
            + EpitaphClipView.playedAfter(EpitaphClip.MAX_TICKS);
    /**
     * How far ahead of a prediction that begins now the nodes of the same player are taken into its room: those that are
     * due before the next prediction could begin (after {@link #HELD_TICKS}) with the least lead still before them, which
     * is the soonest it can be of use; a node further than this is left to a prediction of its own.
     */
    public static final int REACH_TICKS = LEAST_LEAD_TICKS + HELD_TICKS - 1;
    // Killer Queen's mod id and Made in Heaven's
    private static final Set<String> FATE_NAMESPACES = Set.of("rotp_zkq", "rotp_mih");
    /** A running ledger, by its id, and the places of its nodes that his Epitaph has been given for. */
    private record Told(UUID ledger, BitSet nodes) {}

    /** What was foretold, for as long as its ledger runs. */
    private static final List<Told> TOLD = new ArrayList<>();

    /** A node of a ledger that is due to be foretold, and where its record of having been is kept. */
    private record Pick(BitSet told, int index, FateNode node, int at) {}

    private KingCrimsonFateEpitaph() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        List<LedgerSession> sessions = FateLedger.sessions(server);
        if (sessions.isEmpty()) {
            TOLD.clear();
            return;
        }
        Set<UUID> running = new HashSet<>();
        Map<UUID, List<Pick>> due = new LinkedHashMap<>();
        for (LedgerSession session : sessions) {
            running.add(session.id());
            if (session.running() && FATE_NAMESPACES.contains(session.source().getNamespace())) {
                collect(session, due);
            }
        }
        TOLD.removeIf(told -> !running.contains(told.ledger()));
        due.forEach((subject, picks) -> foretell(server, subject, picks));
    }

    // The harmful nodes of this ledger that come due within the reach of a prediction ahead of a fate, by whom they name:
    // those of a player the fate no longer has are left out.
    private static void collect(LedgerSession session, Map<UUID, List<Pick>> due) {
        List<FateNode> nodes = session.ledger().nodes();
        int offset = session.offset();
        int index = nodesFrom(nodes, offset + LEAST_LEAD_TICKS);
        BitSet told = toldOf(session.id());
        for (; index < nodes.size() && nodes.get(index).offset() <= offset + REACH_TICKS; index++) {
            FateNode node = nodes.get(index);
            if (node.subject() == null || told.get(index) || !harms(node) || session.isExempt(node.subject())) {
                continue;
            }
            due.computeIfAbsent(node.subject(), id -> new ArrayList<>()).add(new Pick(told, index, node, node.offset() - offset));
        }
    }

    private static BitSet toldOf(UUID ledger) {
        for (Told known : TOLD) {
            if (known.ledger().equals(ledger)) {
                return known.nodes();
            }
        }
        BitSet nodes = new BitSet();
        TOLD.add(new Told(ledger, nodes));
        return nodes;
    }

    // One prediction for the nodes of one player that are due: a clip shows one of them, and no second begins over it. A
    // node in the window begins it; those behind it only come along, and are foretold with it.
    private static void foretell(MinecraftServer server, UUID subject, List<Pick> picks) {
        ServerPlayer player = playerOf(server, subject);
        if (player == null) {
            return;
        }
        List<Pick> script = new ArrayList<>();
        boolean inWindow = false;
        for (Pick pick : picks) {
            if (harms(pick.node(), player)) {
                script.add(pick);
                inWindow |= pick.at() <= LEAD_TICKS;
            }
        }
        if (!inWindow || !KingCrimsonReflexErase.passiveReady(player) || EpitaphSessions.of(player) != null
                || EpitaphClipFates.plays(player) && !EpitaphClipFates.giveWay(player)) {
            return;
        }
        List<FatedBeat> beats = new ArrayList<>();
        for (Pick pick : script) {
            beats.add(new FatedBeat(pick.at(), pick.node()));
        }
        boolean begun = EpitaphSessions.begin(player, null, beats) != null;
        for (Pick pick : script) {
            pick.told().set(pick.index());
        }
        if (begun) {
            player.playNotifySound(KingCrimsonAddon.KINGCRIMSON_EPITAPH.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        }
    }

    @Nullable
    private static ServerPlayer playerOf(MinecraftServer server, UUID subject) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(subject) instanceof ServerPlayer player && player.isAlive()) {
                return player;
            }
        }
        return null;
    }

    /** The place of the first node that comes due at this offset or after it, in nodes in the order they come due. */
    public static int nodesFrom(List<FateNode> nodes, int offset) {
        int low = 0;
        int high = nodes.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (nodes.get(middle).offset() < offset) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    /** The nodes that come due from one offset to another, both included, of nodes in the order they come due. */
    public static List<FateNode> nodesBetween(List<FateNode> nodes, int from, int to) {
        int low = nodesFrom(nodes, from);
        int end = low;
        while (end < nodes.size() && nodes.get(end).offset() <= to) {
            end++;
        }
        return nodes.subList(low, end);
    }

    /** Whether what the node brings is harm to its subject: his death, an injury, an effect of the harmful category. */
    public static boolean harms(FateNode node) {
        ResourceLocation kind = node.kind();
        if (kind.equals(FateKinds.DEATH) || kind.equals(FateKinds.INJURY)) {
            return true;
        }
        if (!kind.equals(FateKinds.EFFECT_GAINED)) {
            return false;
        }
        ResourceLocation effect = ResourceLocation.tryParse(node.payload().getString("Effect"));
        return effect != null && BuiltInRegistries.MOB_EFFECT.getOptional(effect)
                .map(found -> found.getCategory() == MobEffectCategory.HARMFUL).orElse(false);
    }

    // Nothing hurts a player who has stepped out of the game, fate neither (the core voids his death and his injury).
    private static boolean harms(FateNode node, ServerPlayer player) {
        boolean wound = node.kind().equals(FateKinds.DEATH) || node.kind().equals(FateKinds.INJURY);
        return harms(node) && !(wound && (player.isCreative() || player.isSpectator()));
    }
}
