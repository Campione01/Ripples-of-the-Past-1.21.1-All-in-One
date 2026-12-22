package rotp.core.impl.stands.goldexperience.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.creature.LifeformBudget;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.network.c2s.ClGELifeformGenePacket;
import rotp.core.network.c2s.ClGELifeformPointQueryPacket;
import rotp.core.network.s2c.TrGELifeformGenesPacket.GeneRow;
import rotp.core.network.s2c.TrGELifeformPointDetailPacket;
import rotp.core.network.s2c.TrGELifeformRosterPacket;
import rotp.core.network.s2c.TrGELifeformStatePacket.KindCost;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.SubtypeResourceLocation;

import net.minecraft.ResourceLocationException;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

/**
 * Choose Lifeform's data as the server sends it to the user's GoldExperienceLifeformState: the budget and the records
 * holding it, each kind's points and humanoid flag, the gene library while the window is open, and on asking, a kind's or
 * a gene's point detail. One per window: the details it was told are kept for the window's life.
 */
public final class LifeformBudgetSync implements LifeformBudgetData {
    private final Consumer<CustomPacketPayload> sender;
    private final PointQueries queries;
    private final Set<String> deletedGenes = new HashSet<>();
    // the held list last read and the game time it was first read at: its ticks count on from then
    @Nullable private List<LifeformBudgets.Held> lastHeld;
    private long heldHeardAt;
    // a kind's own size and attributes on this client, by id (null: not a kind this client knows)
    private final Map<String, KindFacts> typeFacts = new HashMap<>();

    public LifeformBudgetSync(Consumer<CustomPacketPayload> sender) {
        this.sender = sender;
        this.queries = new PointQueries(sender, Util::getMillis);
    }

    @Nullable
    private static GoldExperienceLifeformState state() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? GoldExperienceLifeformState.get(mc.player) : null;
    }

    private static long gameTime() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }

    @Override
    public LifeformBudgetView budget() {
        GoldExperienceLifeformState state = state();
        if (state == null) {
            return LifeformBudgetView.NONE;
        }
        List<LifeformBudgets.Held> held = state.heldFromSync();
        if (held != lastHeld) {
            lastHeld = held;
            heldHeardAt = gameTime();
        }
        return view(state.budgetFromSync(), held, heldHeardAt, LifeformBudgetSync::heldName);
    }

    private static String heldName(LifeformBudgets.Held held) {
        return held.name() != null ? held.name().getString() : TrGELifeformRosterPacket.kindName(held.type()).getString();
    }

    /** The meter's view of a synced budget and its records (each named by {@code name}), heard at {@code heardAt}. */
    public static LifeformBudgetView view(LifeformBudget budget, List<LifeformBudgets.Held> held, long heardAt,
            java.util.function.Function<LifeformBudgets.Held, String> name) {
        List<LifeformBudgetView.Held> records = new ArrayList<>(held.size());
        for (LifeformBudgets.Held record : held) {
            records.add(new LifeformBudgetView.Held(name.apply(record), record.points(), record.ticksLeft(), record.geneCopy()));
        }
        return new LifeformBudgetView(budget.used(), budget.cap(), records, heardAt);
    }

    @Override
    public int points(String lifeformId) {
        GoldExperienceLifeformState state = state();
        KindCost cost = state != null ? state.kindCost(lifeformId) : null;
        return cost != null ? cost.points() : 0;
    }

    @Override
    public boolean humanoid(String lifeformId) {
        GoldExperienceLifeformState state = state();
        KindCost cost = state != null ? state.kindCost(lifeformId) : null;
        return cost != null && cost.humanoid();
    }

    @Override
    public boolean makesHumanoids() {
        GoldExperienceLifeformState state = state();
        return state != null && state.createsHumanoidsFromSync();
    }

    @Override
    public boolean creativeList() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.isCreative();
    }

    @Override
    public boolean allowedUndead(String lifeformId) {
        GoldExperienceLifeformState state = state();
        return allowedUndead(state != null && state.lifeformAllowUndeadFromSync(), lifeformId, LifeformBudgetSync::undead);
    }

    /** An undead kind is shown only while the server allows undead lifeforms: off, the server lists none of them. */
    public static boolean allowedUndead(boolean serverAllows, String lifeformId, Predicate<String> undead) {
        return serverAllows && undead.test(lifeformId);
    }

    private static boolean undead(String lifeformId) {
        return GoldExperienceLifeforms.subtypeFromId(lifeformId)
                .filter(kind -> kind.vanillaType.is(EntityTypeTags.UNDEAD)).isPresent();
    }

    @Nullable
    @Override
    public KindFacts facts(String lifeformId) {
        hear();
        TrGELifeformPointDetailPacket detail = queries.answer(lifeformId, null);
        return detail != null ? facts(detail.breakdown()) : typeFacts(lifeformId);
    }

    @Override
    public void ask(String lifeformId, @Nullable String geneId) {
        hear();
        queries.ask(lifeformId, geneId != null ? uuid(geneId) : null);
    }

    private void hear() {
        GoldExperienceLifeformState state = state();
        if (state != null) {
            queries.heard(state.pointDetailFromSync());
        }
    }

    /** A kind's facts from the server's point detail: its size, base health and attack, and its traits by name. */
    public static KindFacts facts(LifeformPoints.Breakdown breakdown) {
        return new KindFacts((float) breakdown.width(), (float) breakdown.height(), (float) breakdown.health(),
                (float) breakdown.attack(), traits(breakdown.traits()));
    }

    /** The traits a detail's bits name, in the order the tags are counted: flying, ranged, explosive. */
    public static List<Component> traits(int bits) {
        List<Component> names = new ArrayList<>(3);
        if ((bits & LifeformPoints.FLYING) != 0) {
            names.add(Component.translatable(LifeformPointsMeter.TEXT + "trait.flying"));
        }
        if ((bits & LifeformPoints.RANGED) != 0) {
            names.add(Component.translatable(LifeformPointsMeter.TEXT + "trait.ranged"));
        }
        if ((bits & LifeformPoints.EXPLOSIVE) != 0) {
            names.add(Component.translatable(LifeformPointsMeter.TEXT + "trait.explosive"));
        }
        return names;
    }

    // until the server's detail comes: the type's own size and attributes on this client, no traits
    @Nullable
    private KindFacts typeFacts(String lifeformId) {
        return typeFacts.computeIfAbsent(lifeformId, LifeformBudgetSync::readTypeFacts);
    }

    @Nullable
    private static KindFacts readTypeFacts(String lifeformId) {
        EntitySubtype<?> subtype;
        try {
            subtype = EntitySubtype.getSubtype(new SubtypeResourceLocation(lifeformId));
        }
        catch (ResourceLocationException notAnId) {
            return null;
        }
        if (subtype == null) {
            return null;
        }
        EntityType<?> type = subtype.vanillaType;
        EntityDimensions size = type.getDimensions();
        float health = 0;
        float attack = 0;
        if (DefaultAttributes.hasSupplier(type)) {
            @SuppressWarnings("unchecked")
            AttributeSupplier attributes = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
            health = attributes.hasAttribute(Attributes.MAX_HEALTH) ? (float) attributes.getBaseValue(Attributes.MAX_HEALTH) : 0;
            attack = attributes.hasAttribute(Attributes.ATTACK_DAMAGE) ? (float) attributes.getBaseValue(Attributes.ATTACK_DAMAGE) : 0;
        }
        return new KindFacts(size.width(), size.height(), health, attack, List.of());
    }

    @Override
    public boolean genesUsable() {
        GoldExperienceLifeformState state = state();
        return state != null && state.genesEnabledFromSync();
    }

    @Override
    public List<Gene> genes() {
        GoldExperienceLifeformState state = state();
        if (state == null) {
            return List.of();
        }
        hear();
        List<GeneRow> rows = state.geneRowsFromSync();
        deletedGenes.removeIf(id -> rows.stream().noneMatch(row -> row.gene().id().toString().equals(id)));
        List<Gene> genes = new ArrayList<>(rows.size());
        for (GeneRow row : rows) {
            String id = row.gene().id().toString();
            if (!deletedGenes.contains(id)) {
                TrGELifeformPointDetailPacket detail = queries.answer(row.gene().subtypeId(), row.gene().id());
                genes.add(gene(row, detail, detail == null ? typeFacts(row.gene().subtypeId()) : null));
            }
        }
        return genes;
    }

    /**
     * A library row as the Genes tab shows it: the Stand's share of its points once its detail is known (the copy's points
     * less the kind's own, 0 until then or without a Stand), the detail's facts (else {@code fallback}), and what a copy
     * keeps of itself when it is weakened at all.
     */
    public static Gene gene(GeneRow row, @Nullable TrGELifeformPointDetailPacket detail, @Nullable KindFacts fallback) {
        int standPoints = detail != null && row.gene().standId() != null
                ? Math.max(0, detail.effectivePoints() - detail.breakdown().points()) : 0;
        LifeformCopies.Weakening kept = row.weakening();
        Weakening weakening = kept.weakened()
                ? new Weakening((float) kept.health(), (float) kept.attack(), (float) kept.standStats()) : Weakening.NONE;
        return new Gene(row.gene().id().toString(), row.gene().subtypeId(), row.gene().name(), row.gene().standId(),
                row.gene().standResolveLevel(), row.points(), standPoints, row.timeLimitTicks(), row.humanoid(),
                detail != null ? facts(detail.breakdown()) : fallback, weakening);
    }

    @Override
    public int geneCap() {
        GoldExperienceLifeformState state = state();
        return state != null ? state.geneCapFromSync() : 16;
    }

    @Override
    public int hiddenGenes() {
        GoldExperienceLifeformState state = state();
        return state != null ? state.hiddenGeneCountFromSync() : 0;
    }

    @Nullable
    @Override
    public String chosenGene() {
        GoldExperienceLifeformState state = state();
        UUID chosen = state != null ? state.selectedGeneId() : null;
        return chosen != null && !deletedGenes.contains(chosen.toString()) ? chosen.toString() : null;
    }

    @Override
    public void deleteGene(String geneId) {
        UUID id = uuid(geneId);
        if (id != null && deletedGenes.add(geneId)) {
            sender.accept(new ClGELifeformGenePacket(ClGELifeformGenePacket.Action.FORGET, id));
        }
    }

    @Nullable
    static UUID uuid(String id) {
        try {
            return UUID.fromString(id);
        }
        catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /**
     * A window's questions for point details: one on its way at a time (the server answers at most ten a second, the
     * latest asked), each kind or gene asked once; an answer that has not come in a second frees the way and its target
     * is not asked again (the server tells nothing of a kind it no longer lists).
     */
    public static final class PointQueries {
        public static final long ANSWER_MILLIS = 1000;
        // never twice the same number, also across windows: the server refuses a number it was just asked by
        private static int lastRequestId;
        private final Consumer<CustomPacketPayload> sender;
        private final LongSupplier millis;
        private final Map<String, TrGELifeformPointDetailPacket> answers = new HashMap<>();
        private final Set<String> asked = new HashSet<>();
        private int pendingId = -1;
        @Nullable private String pendingKey;
        private long pendingSince;

        public PointQueries(Consumer<CustomPacketPayload> sender, LongSupplier millis) {
            this.sender = sender;
            this.millis = millis;
        }

        static String key(String kindId, @Nullable UUID geneId) {
            return geneId != null ? "gene " + geneId : kindId;
        }

        /** Asks for this kind's (or gene's) detail unless it is known, was asked already, or another is on its way. */
        public void ask(String kindId, @Nullable UUID geneId) {
            String key = key(kindId, geneId);
            if (answers.containsKey(key) || asked.contains(key)) {
                return;
            }
            if (pendingKey != null && millis.getAsLong() - pendingSince < ANSWER_MILLIS) {
                return;
            }
            pendingId = ++lastRequestId;
            pendingKey = key;
            pendingSince = millis.getAsLong();
            asked.add(key);
            sender.accept(new ClGELifeformPointQueryPacket(pendingId, kindId, geneId));
        }

        /** The detail the server sent last: kept when it answers the question on its way. */
        public void heard(@Nullable TrGELifeformPointDetailPacket detail) {
            if (detail != null && pendingKey != null && detail.requestId() == pendingId) {
                answers.put(pendingKey, detail);
                pendingKey = null;
            }
        }

        @Nullable
        public TrGELifeformPointDetailPacket answer(String kindId, @Nullable UUID geneId) {
            return answers.get(key(kindId, geneId));
        }
    }
}
