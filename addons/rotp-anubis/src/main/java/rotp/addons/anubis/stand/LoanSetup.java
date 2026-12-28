package rotp.addons.anubis.stand;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Loans;
import rotp.core.api.stand.StandBlow;
import rotp.core.api.stand.StandWeaponHand;
import rotp.core.api.stand.StandWeaponProfile;
import rotp.core.api.stand.StandWeaponProfiles;
import rotp.core.init.ModSoundEvents;

/** The sword in the hand of its holder's Stand. */
public final class LoanSetup {
    /** The clips of all Stands with the sword; those of one alone are in {@code <namespace>/<path>} of its type below it. */
    public static final ResourceLocation CLIPS = AnubisAddon.id("anubis_stand");

    private LoanSetup() {}

    public static Loans register(IEventBus modBus) {
        OpenLoan.register(modBus);
        OpeningPose.register(modBus);
        TwoSwordStyle.register(modBus);
        modBus.addListener(LoanSetup::commonSetup);
        return new StandLoans();
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        OpenLoan.keepThroughRewinds();
        StandWeaponProfiles.registerComponent(
                DeferredHolder.create(Registries.DATA_COMPONENT_TYPE, AnubisAddon.id("display")), inAStandsHand());
    }

    /** For whatever sword the spirit lives in. */
    private static StandWeaponProfile inAStandsHand() {
        return StandWeaponProfile.builder()
                .blow(StandBlow.LIGHT, StandWeaponHand.WEAPON, ModSoundEvents.SILVER_CHARIOT_SWEEP_LIGHT, ModSoundEvents.KNIFE_HIT)
                .blow(StandBlow.HEAVY, StandWeaponHand.WEAPON, ModSoundEvents.SILVER_CHARIOT_SWEEP_HEAVY, ModSoundEvents.KNIFE_HIT)
                .blow(StandBlow.BARRAGE, StandWeaponHand.IN_TURN, ModSoundEvents.SILVER_CHARIOT_BARRAGE_SWIPE, null)
                .clipVariant("anubis")
                .animations(CLIPS)
                .build();
    }
}
