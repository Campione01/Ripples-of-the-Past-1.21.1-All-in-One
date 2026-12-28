package rotp.addons.anubis;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.breaking.Mending;
import rotp.addons.anubis.compat.SlashBladeKind;
import rotp.addons.anubis.flight.FlightSetup;
import rotp.addons.anubis.grip.GripAttachments;
import rotp.addons.anubis.ground.GroundKeeper;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.memory.MemorySetup;
import rotp.addons.anubis.mob.MobSetup;
import rotp.addons.anubis.move.MoveSetup;
import rotp.addons.anubis.net.AnubisPackets;
import rotp.addons.anubis.net.NetworkCues;
import rotp.addons.anubis.sound.AnubisSounds;
import rotp.addons.anubis.stand.LoanSetup;
import rotp.addons.anubis.strike.StrikeSetup;
import rotp.addons.anubis.sword.SwordSetup;
import rotp.addons.anubis.taming.TamingSetup;
import rotp.addons.anubis.will.WillSetup;
import rotp.addons.anubis.world.WorldSetup;
import rotp.core.api.history.HistoryPreservation;

/** Puts the parts together. Each part registers what is its own; none of them has to change this class. */
@Mod(AnubisAddon.MOD_ID)
public final class AnubisAddon {
    public static final String MOD_ID = "rotp_anubis";

    public AnubisAddon(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, AnubisConfig.SPEC);
        SwordStacks.register(modBus);
        GripAttachments.register(modBus);
        GroundKeeper.register(modBus);
        modBus.addListener(AnubisPackets::register);
        modBus.addListener(AnubisAddon::commonSetup);

        SwordSetup.register(modBus);
        AnubisSounds.register(modBus);
        FlightSetup.register(modBus);
        SlashBladeKind.registerIfThere();
        WorldSetup.register(modBus);
        MobSetup.register(modBus);
        StrikeSetup.Services strike = StrikeSetup.register(modBus);
        AnubisServices.install(new AnubisServices.All(strike.strikes(), strike.moves(), MemorySetup.register(modBus),
                TamingSetup.register(modBus), WillSetup.register(modBus), LoanSetup.register(modBus), MoveSetup.register(modBus),
                new NetworkCues()));
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        // All three together: a rewind that took back one of stack, ledger and hold would leave them at odds.
        HistoryPreservation.keepWorldData(SpiritLedger.FILE);
        GripAttachments.keepThroughRewinds();
        Mending.registerForCrazyDiamond();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
