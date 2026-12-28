package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WritePlan.Participant;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Parameters;

/**
 * One rewrite, worked out and possible, but not yet written: what has to change in the present, what it costs, and what
 * the pasts say afterwards.
 */
final class PastPlan {
    /** Changes one thing of the present. It may refuse, which takes back what the acts before it did. */
    @FunctionalInterface
    interface Act {
        void write(PastActs acts) throws PastRefusal;
    }

    /** @param was what the game showed before, for a line that is no entry */
    record Told(LivingEntity being, PastSubject subject, PastFact now, Optional<PastFact> was) {}

    private final PastAsk ask;
    private final List<Act> acts = new ArrayList<>();
    private final List<Act> strikes = new ArrayList<>();
    private final Set<LivingEntity> others = new LinkedHashSet<>();
    private final Set<BlockPos> places = new LinkedHashSet<>();
    private final List<Told> told = new ArrayList<>();
    private Predicate<PastEntry> fallen = entry -> false;
    private Intent intent;
    private double souls;
    private boolean forGood;

    PastPlan(PastAsk ask) {
        this.ask = ask;
        intent = ask.own() ? Intent.BENEFICIAL : Intent.NEUTRAL;
    }

    PastPlan says(PastAsk line, PastFact now) {
        return says(line, now, Optional.empty());
    }

    PastPlan says(PastAsk line, PastFact now, Optional<PastFact> was) {
        return says(line.being(), line.subject(), now, was);
    }

    PastPlan says(LivingEntity being, PastSubject subject, PastFact now, Optional<PastFact> was) {
        told.add(new Told(being, subject, now, was));
        return this;
    }

    PastPlan does(Act act) {
        acts.add(act);
        return this;
    }

    /** What may take a life comes last, since a player's cannot be given back when something after it fails. */
    PastPlan strikes(Act act) {
        strikes.add(act);
        return this;
    }

    PastPlan costs(double more) {
        souls += more;
        return this;
    }

    /** Nothing takes it back once it is done, so it lasts whatever he answers. */
    PastPlan staysForGood() {
        forGood = true;
        return does(PastActs::settle);
    }

    /** Somebody else on whom it depends or whom it hurts: the host asks for them as well, and an undo waits for a player. */
    PastPlan with(LivingEntity other) {
        if (other != ask.being()) others.add(other);
        return this;
    }

    /** A place in this world where it changes blocks, or where a body goes or comes: its record outlives the being. */
    PastPlan at(BlockPos place) {
        places.add(place.immutable());
        return this;
    }

    /** It does another player harm, or sends somebody after them. */
    PastPlan harms() {
        intent = Intent.HOSTILE;
        return this;
    }

    /** The entries of this past that hang on what is rewritten now. */
    PastPlan undoes(Predicate<PastEntry> entries) {
        fallen = entries;
        return this;
    }

    PastAsk ask() {
        return ask;
    }

    List<Act> acts() {
        var all = new ArrayList<>(acts);
        all.addAll(strikes);
        return all;
    }

    /** Whether the past of this being says something new by it already. */
    boolean tells(LivingEntity being) {
        return told.stream().anyMatch(line -> line.being() == being);
    }

    List<Told> told() {
        return told;
    }

    Predicate<PastEntry> fallen() {
        return fallen;
    }

    boolean isLasting() {
        return !places.isEmpty();
    }

    WritePlan ready(WriteRequest request) {
        var key = TheWorldOverHeavenAddon.id("past/" + ask.subject().id());
        var dimension = request.level().dimension().location();
        var participants = new ArrayList<Participant>();
        participants.add(new Participant(request.target(), key, "", OptionalLong.empty()));
        for (LivingEntity other : others) {
            var kind = other == ask.writer() ? SubjectRef.Kind.SELF : other instanceof Player ? SubjectRef.Kind.PLAYER : SubjectRef.Kind.MOB;
            participants.add(new Participant(new SubjectRef.Entity(kind, dimension, other.getUUID()), key, "", OptionalLong.empty()));
        }
        for (BlockPos place : places) {
            participants.add(new Participant(new SubjectRef.Area(dimension, place, Optional.empty()), key, "", OptionalLong.empty()));
        }
        var asked = request.parameters();
        var effective = new Parameters(asked.magnitude(), asked.option(), asked.shape(), asked.permanent() || forGood, asked.inputs());
        return new WritePlan.Ready(effective, 0, PastPrice.terms(request, ask.being(), intent, souls), participants,
                Optional.empty(), Optional.of(PastWords.row(ask.option())), new CompoundTag());
    }

    static List<UUID> tellers(List<Told> told) {
        return told.stream().map(line -> line.being().getUUID()).distinct().toList();
    }
}
