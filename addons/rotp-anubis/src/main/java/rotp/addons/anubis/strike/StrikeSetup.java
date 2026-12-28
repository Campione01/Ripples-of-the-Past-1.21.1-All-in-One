package rotp.addons.anubis.strike;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.Moves;
import rotp.addons.anubis.api.Strikes;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.api.damage.DefencePiercing.Defence;
import rotp.core.api.stand.StandDamageAuthorizers;

/** The blade's strokes and the holder's moves. */
public final class StrikeSetup {
    public record Services(Strikes strikes, Moves moves) {}

    private StrikeSetup() {}

    public static Services register(IEventBus modBus) {
        MoveAction.register(modBus);
        Rests.register(modBus);
        modBus.addListener(StrikeSetup::commonSetup);
        return new Services(new BladeStrikes(), new BladeMoves());
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            MagiciansRedBond red = new MagiciansRedBond();
            BladeBonds.register(red);
            BladeInfusions.register(red);
            HamonBond hamon = new HamonBond();
            BladeBonds.register(hamon);
            BladeInfusions.register(hamon);
        });
        // The spirit is a Stand itself: whoever fights with its blade can hurt Stands.
        StandDamageAuthorizers.register(AnubisAddon.id("blade"),
                query -> query.source() instanceof BladeDamage || AwakeBlows.strikerOf(query.source()) != null);
        // A guard, never the limits some bosses put on a hit: those stay whole.
        DefencePiercing.registerAttackerRule(AnubisAddon.id("blade"), (attacker, source, defence) ->
                defence == Defence.GUARD && source instanceof BladeDamage blade && blade.passesMatter());
    }
}
