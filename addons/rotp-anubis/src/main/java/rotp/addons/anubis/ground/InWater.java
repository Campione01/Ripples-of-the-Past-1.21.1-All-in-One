package rotp.addons.anubis.ground;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.AnubisVoice;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.ledger.SpiritRecord;

/** Water is the one thing a sword cannot help itself against: it goes to the bottom, stays there, and steel of ours rusts. */
final class InWater {
    static final int LOOKS_EVERY_TICKS = 20;
    private static final double KEEPS_IN_WATER = 0.99;
    private static final double SINKS_FASTER_BLOCKS_PER_TICK = 0.03;
    private static final double SINKS_AT_MOST_BLOCKS_PER_TICK = 0.12;
    private static final int RUSTS_EVERY_TICKS = Level.TICKS_PER_DAY;
    private static final double HEARD_WITHIN_BLOCKS = 8;

    private InWater() {}

    /** Which way it goes under water after this one, in blocks a tick. Both sides. */
    static Vec3 sinks(Vec3 way) {
        return new Vec3(way.x * KEEPS_IN_WATER, Math.max(way.y - SINKS_FASTER_BLOCKS_PER_TICK, -SINKS_AT_MOST_BLOCKS_PER_TICK),
                way.z * KEEPS_IN_WATER);
    }

    /** Server: it has been under water for {@link #LOOKS_EVERY_TICKS} more. */
    static void soak(LooseBlade blade) {
        // A copy, because the clients are told only of another stack.
        ItemStack rustier = blade.sword().copy();
        if (!Hosts.kindOf(rustier).rust(rustier)) {
            return;
        }
        int before = blade.soakedTicks();
        int now = before + LOOKS_EVERY_TICKS;
        blade.setSoakedTicks(now);
        if (before == 0 && blade.isBare() && Dwelling.of(blade.sword()) != null) {
            complain(blade);
        }
        if (now / RUSTS_EVERY_TICKS > before / RUSTS_EVERY_TICKS) {
            blade.setSword(rustier);
        }
    }

    /** To everybody near who knows its voice. */
    private static void complain(LooseBlade blade) {
        SpiritRecord record = SpiritLedger.get(blade.getServer()).spirit();
        for (ServerPlayer player : blade.level().getEntitiesOfClass(ServerPlayer.class,
                blade.getBoundingBox().inflate(HEARD_WITHIN_BLOCKS), EntitySelector.NO_SPECTATORS)) {
            if (record != null && record.knows(player.getUUID())) {
                AnubisServices.cues().speak(player, AnubisVoice.WATER.text());
            }
        }
    }
}
