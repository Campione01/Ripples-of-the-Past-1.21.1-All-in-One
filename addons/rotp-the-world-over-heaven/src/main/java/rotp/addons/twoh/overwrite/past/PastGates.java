package rotp.addons.twoh.overwrite.past;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Params;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Requirement;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Status;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Tier;
import rotp.core.api.overwrite.Refusal.Code;

/**
 * The past asks for no part of the Saint's Corpse by itself. Where a rewrite ends in the very same thing as another
 * overwrite, the rule of that overwrite holds, and it is asked there: there is no number for it here or in the data of the past.
 */
final class PastGates {
    private static final ResourceLocation ERASE = TheWorldOverHeavenAddon.id("erase");
    private static final ResourceLocation FORM = TheWorldOverHeavenAddon.id("form");
    private static final ResourceLocation REVIVE = TheWorldOverHeavenAddon.id("revive");
    private static final ResourceLocation ENRAGE = TheWorldOverHeavenAddon.id("will_enrage");
    /** The names of these rules in the data of those overwrites. */
    private static final String BOSS = "boss";
    private static final String STRANGERS_LIVE = "general_targets";
    private static final String MOST_ALLIES = "max_allies";
    private static final String PEOPLE_OBEY = "humanoid_and_stand_targets";
    private static final String BLOCKS_AROUND = "radius";

    private PastGates() {}

    /** A boss is no more, as when it is erased. */
    static void bossGoes(ServerPlayer writer) throws PastRefusal {
        mayTouchBosses();
        ask(writer, ERASE, BOSS);
    }

    /** A boss becomes something else or something else a boss, as when a form is changed. */
    static void bossChanges(ServerPlayer writer) throws PastRefusal {
        mayTouchBosses();
        askNumber(writer, FORM, BOSS);
    }

    private static void mayTouchBosses() throws PastRefusal {
        if (!TwohConfig.allowBossErase()) throw new PastRefusal(Code.PROTECTED);
    }

    /** Somebody dead lives again, as when they are revived. A follower of the writer's own asks for nothing. */
    static void livesAgain(ServerPlayer writer, boolean boss) throws PastRefusal {
        if (boss) ask(writer, REVIVE, BOSS);
        else askNumber(writer, REVIVE, STRANGERS_LIVE);
    }

    /** How many beings may belong to somebody by one writer, as when they are made to obey. */
    static double mostOwned(ServerPlayer writer) {
        return TwohCorpseLimits.limitsFor(writer, PastTies.SWORN).number(MOST_ALLIES, 32);
    }

    /** One like a person, or with a Stand, belongs to somebody now, as when it is made to obey. */
    static void ownsPeople(ServerPlayer writer) throws PastRefusal {
        askNumber(writer, PastTies.SWORN, PEOPLE_OBEY);
    }

    /** Several turn on somebody now, as when they are made to fight. */
    static void turnsSeveral(ServerPlayer writer) throws PastRefusal {
        askNumber(writer, ENRAGE, BLOCKS_AROUND);
    }

    /** How far around one being others can turn with it now, as when they are made to fight. */
    static double turnsWithinBlocks(ServerPlayer writer) {
        return TwohCorpseLimits.limitsFor(writer, ENRAGE).number(BLOCKS_AROUND, 0);
    }

    private static void ask(ServerPlayer writer, ResourceLocation overwrite, String variant) throws PastRefusal {
        var decision = TwohCorpseLimits.check(writer, overwrite, new Params(0, variant, 1));
        if (decision.status() == Status.DENY) throw new PastRefusal(decision.requirement());
    }

    /** For a rule that is a number in the data, which one part or several together raise above nothing. */
    private static void askNumber(ServerPlayer writer, ResourceLocation overwrite, String key) throws PastRefusal {
        var limits = TwohCorpseLimits.limitsFor(writer, overwrite);
        if (limits.number(key, 1) != 0) return;
        throw new PastRefusal(limits.upgrades().entrySet().stream().filter(part -> part.getValue().getOrDefault(key, 0.0) != 0)
                .map(part -> new Requirement(part.getKey(), 0, false)).findFirst()
                .or(() -> limits.tiers().stream().filter(tier -> tier.values().getOrDefault(key, 0.0) != 0).map(Tier::requirement).findFirst())
                .orElseGet(() -> new Requirement(null, 0, true)));
    }
}
