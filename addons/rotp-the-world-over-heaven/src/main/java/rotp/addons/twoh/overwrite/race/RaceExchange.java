package rotp.addons.twoh.overwrite.race;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.twoh.overwrite.race.RaceArchives.Slot;
import rotp.core.api.playerpower.PlayerPowerTransitions;
import rotp.core.api.playerpower.PlayerPowerTransitions.SlotSnapshot;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

/**
 * Takes several powers from one being and gives it others, all of them or none. The core's reversible exchange, on which it
 * stands, knows one at a time. One object for one exchange; server thread.
 */
final class RaceExchange {
    /** @param in null when nothing came for what went */
    private record Step(SlotSnapshot out, @Nullable ResourceLocation in) {}

    private final LivingEntity target;
    private final PlayerPower power;
    private final RaceHeld before;
    private final float health;
    private final List<ResourceLocation> outgoing;
    private final Deque<ResourceLocation> leaving;
    private final List<Step> done = new ArrayList<>();

    /** @param outgoing what is to go, in the order it goes */
    RaceExchange(LivingEntity target, List<ResourceLocation> outgoing) {
        this.target = target;
        power = PowerClass.PLAYER_POWER.attachGet(target);
        before = RaceHeld.of(target);
        health = target.getHealth();
        this.outgoing = List.copyOf(outgoing);
        leaving = new ArrayDeque<>(outgoing);
    }

    /** Gives a power with its starting data; null only takes. False, with nothing changed, when the core refuses. */
    boolean run(@Nullable PlayerPowerType<?> fresh) {
        return begin() && (fresh == null
                || step(leaving.pollFirst(), fresh.getId(), out -> PlayerPowerTransitions.exchangeFresh(power, out, fresh))) && finish();
    }

    /**
     * Gives these. One that he holds when its turn comes is left out. False, with nothing changed, when the core refuses.
     *
     * @param first those that come before anything goes, if he does not hold them: what goes may have brought them along, and
     *              then it takes them with it again
     */
    boolean run(List<Slot> incoming, Set<ResourceLocation> first) {
        if (!begin()) return false;
        var rest = new ArrayList<Slot>();
        for (var slot : incoming) {
            if (!first.contains(slot.power()) || holds(slot.power())) rest.add(slot);
            else if (!give(null, slot)) return false;
        }
        for (var slot : rest) {
            // A power that goes takes along what it had lent him, and that may be this one.
            while (holds(slot.power()) && !leaving.contains(slot.power()) && !leaving.isEmpty()) {
                if (!take(leaving.pollFirst())) return false;
            }
            if (holds(slot.power()) && !leaving.contains(slot.power())) continue;
            // One and the same power can only go for itself.
            if (!give(leaving.remove(slot.power()) ? slot.power() : leaving.pollFirst(), slot)) return false;
        }
        return finish();
    }

    private boolean give(@Nullable ResourceLocation out, Slot slot) {
        var archive = SlotSnapshot.of(slot.power(), slot.data());
        return step(out, slot.power(), expected -> PlayerPowerTransitions.exchangeArchived(power, expected, archive));
    }

    private boolean begin() {
        return PlayerPowerTransitions.snapshotCurrent(power).isPresent();
    }

    private boolean finish() {
        while (!leaving.isEmpty()) {
            if (!take(leaving.pollFirst())) return false;
        }
        keepHealth();
        return true;
    }

    private boolean take(ResourceLocation out) {
        return step(out, null, expected -> PlayerPowerTransitions.exchangeFresh(power, expected, null));
    }

    private interface Exchange {
        Optional<SlotSnapshot> of(@Nullable ResourceLocation expected);
    }

    private boolean step(@Nullable ResourceLocation out, @Nullable ResourceLocation in, Exchange exchange) {
        var gone = exchange.of(out);
        if (gone.isEmpty()) {
            undo();
            return false;
        }
        done.add(new Step(gone.get(), in));
        return true;
    }

    /** What has gone, each as it was, in the order it was named. */
    List<Slot> taken() {
        return outgoing.stream().map(id -> done.stream().map(Step::out).filter(slot -> id.equals(slot.powerTypeId())).findFirst()
                .orElseThrow().power().orElseThrow()).map(slot -> new Slot(slot.powerTypeId(), slot.powerDataNbt())).toList();
    }

    List<ResourceLocation> given() {
        return done.stream().map(Step::in).filter(Objects::nonNull).toList();
    }

    /** Makes this one his main power if he holds it. */
    void choose(@Nullable ResourceLocation main) {
        var type = main != null ? PlayerPowerType.fromId(main) : null;
        if (type != null) power.choosePower(type);
    }

    /** Puts everything back as it was before this exchange. */
    void undo() {
        boolean whole = true;
        for (var step : done.reversed()) {
            whole &= PlayerPowerTransitions.exchangeArchived(power, step.in(), step.out()).isPresent();
        }
        done.clear();
        choose(before.main());
        keepHealth();
        if (!whole) throw new IllegalStateException("Could not put the powers of " + target.getScoreboardName() + " back");
    }

    // between two steps he may have a smaller body than before and after
    private void keepHealth() {
        if (target.getHealth() != health) target.setHealth(Math.min(health, target.getMaxHealth()));
    }

    private boolean holds(ResourceLocation id) {
        return power.getDataForPowerType(id) != null;
    }
}
