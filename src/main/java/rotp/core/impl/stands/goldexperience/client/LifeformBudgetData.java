package rotp.core.impl.stands.goldexperience.client;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * What Choose Lifeform (with its Genes tab) shows that the server tells the client beside the kinds listed: the user's life
 * points, each kind's points and whether it is a humanoid, the gene library, and on asking a kind's or a gene's point
 * detail. Asked every frame: the answers are what was last heard. {@link LifeformBudgetSync} reads them.
 */
public interface LifeformBudgetData {
    /** The user's life points; {@link LifeformBudgetView#NONE} while none are known. */
    LifeformBudgetView budget();

    /** The points a creature of this kind takes; 0 while not known. */
    int points(String lifeformId);

    /** Whether the kind is a humanoid (Gold Experience cannot make one). */
    boolean humanoid(String lifeformId);

    /** Whether the user's Stand makes humanoids (Requiem). */
    boolean makesHumanoids();

    /** Whether the kinds listed are the creative list (every kind the game has) instead of the kinds met. */
    boolean creativeList();

    /** Whether this kind is undead and listed only because the server allows undead lifeforms (its tooltip says so). */
    boolean allowedUndead(String lifeformId);

    /** Size, health, attack and traits of a kind for its tooltip; null while not known. */
    @Nullable
    KindFacts facts(String lifeformId);

    /** A tooltip shows this kind (or gene, {@code geneId} not null): asks the server for its point detail once. */
    void ask(String lifeformId, @Nullable String geneId);

    /** Whether the user may draw on genes now (Gold Experience at its highest Resolve, Requiem): the Genes tab shows. */
    boolean genesUsable();

    /** The gene library, oldest first. */
    List<Gene> genes();

    /** How many genes the library holds at most. */
    int geneCap();

    /** Undead genes the library keeps but does not show while the server refuses undead lifeforms; they take no slot. */
    int hiddenGenes();

    /** The gene Create Lifeform makes a copy from next, null for none. */
    @Nullable
    String chosenGene();

    /** Asks the server to delete this gene from the library. */
    void deleteGene(String geneId);

    /** A kind's size, base health and attack, and its traits' names ("Flying", "Ranged"). */
    record KindFacts(float width, float height, float health, float attack, List<Component> traits) {
        public KindFacts {
            traits = List.copyOf(traits);
        }
    }

    /** What a copy keeps of its health, attack and Stand stats (1: all of it). */
    record Weakening(float health, float attack, float stand) {
        public static final Weakening NONE = new Weakening(1F, 1F, 1F);

        public boolean weakens() {
            return health < 1F || attack < 1F || stand < 1F;
        }
    }

    /**
     * One gene: its id in the library, the kind (subtype id), the creature's name, its Stand and that Stand's Resolve when
     * extracted, the points a copy takes (with its Stand's share {@code standPoints}), how long a copy lasts, whether the
     * kind is a humanoid, the kind's facts and how a copy is weakened.
     */
    record Gene(String id, String kindId, Component name, @Nullable ResourceLocation standId, int standResolve,
            int points, int standPoints, long timeLimitTicks, boolean humanoid, @Nullable KindFacts facts,
            Weakening weakening) {}
}
