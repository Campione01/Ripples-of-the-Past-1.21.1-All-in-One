package rotp.addons.anubis.memory;

import net.neoforged.bus.api.IEventBus;
import rotp.addons.anubis.api.AttackMemory;

/** What the sword has seen once it knows again. */
public final class MemorySetup {
    private static final SpiritMemory MEMORY = new SpiritMemory();

    private MemorySetup() {}

    public static AttackMemory register(IEventBus modBus) {
        return MEMORY;
    }

    static SpiritMemory memory() {
        return MEMORY;
    }
}
