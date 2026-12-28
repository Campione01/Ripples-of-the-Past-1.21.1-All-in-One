package rotp.addons.anubis.api;

import java.util.Objects;

/** Where the parts of the module find one another. Set once while the mod is built; never null afterwards. */
public final class AnubisServices {
    public record All(Strikes strikes, Moves moves, AttackMemory memory, Attunement attunement, Will will, Loans loans,
            Moving moving, Cues cues) {
        public All {
            Objects.requireNonNull(strikes, "strikes");
            Objects.requireNonNull(moves, "moves");
            Objects.requireNonNull(memory, "memory");
            Objects.requireNonNull(attunement, "attunement");
            Objects.requireNonNull(will, "will");
            Objects.requireNonNull(loans, "loans");
            Objects.requireNonNull(moving, "moving");
            Objects.requireNonNull(cues, "cues");
        }
    }

    private static volatile All all;

    private AnubisServices() {}

    public static synchronized void install(All services) {
        if (all != null) {
            throw new IllegalStateException("The services are already set");
        }
        all = Objects.requireNonNull(services, "services");
    }

    private static All all() {
        return Objects.requireNonNull(all, "asked for a service before the mod was built");
    }

    public static Strikes strikes() {
        return all().strikes();
    }

    public static Moves moves() {
        return all().moves();
    }

    public static AttackMemory memory() {
        return all().memory();
    }

    public static Attunement attunement() {
        return all().attunement();
    }

    public static Will will() {
        return all().will();
    }

    public static Loans loans() {
        return all().loans();
    }

    public static Moving moving() {
        return all().moving();
    }

    public static Cues cues() {
        return all().cues();
    }
}
