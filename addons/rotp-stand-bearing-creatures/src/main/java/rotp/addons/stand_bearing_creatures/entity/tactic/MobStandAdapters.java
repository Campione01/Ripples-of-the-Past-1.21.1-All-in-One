package rotp.addons.stand_bearing_creatures.entity.tactic;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import rotp.addons.stand_bearing_creatures.api.MobStandTactics;

/**
 * mwp's own adapters for Stands a creature can hold but whose moves only a player can use (R773 STANDPOOL, design 13):
 * each is registered with MobStandTactics only when its add-on is loaded. The other seven live in their own add-ons.
 */
public final class MobStandAdapters {
    public static final ResourceLocation ECHOES_ACT0 = ResourceLocation.fromNamespaceAndPath("rotp_echoes", "echoes_act0");
    public static final ResourceLocation ECHOES_ACT1 = ResourceLocation.fromNamespaceAndPath("rotp_echoes", "echoes_act1");
    public static final ResourceLocation CREAM_STARTER = ResourceLocation.fromNamespaceAndPath("rotp_zcs", "cream_starter");
    public static final ResourceLocation JUSTICE = ResourceLocation.fromNamespaceAndPath("rotp_justice", "justice");
    public static final ResourceLocation PEARL_JAM = ResourceLocation.fromNamespaceAndPath("rotp_pj", "pearl_jam");

    private MobStandAdapters() {}

    public static void registerInstalled() {
        ModList mods = ModList.get();
        if (mods != null) {
            register(mods::isLoaded);
        }
    }

    /** Registers the adapter of each Stand whose mod is loaded; the Stand ids registered. */
    public static List<ResourceLocation> register(Predicate<String> loaded) {
        List<ResourceLocation> registered = new ArrayList<>();
        if (loaded.test(ECHOES_ACT0.getNamespace())
                && MobStandTactics.register(ECHOES_ACT0, new EchoesAct0MobTactic(ECHOES_ACT0, ECHOES_ACT1))) {
            registered.add(ECHOES_ACT0);
        }
        if (loaded.test(CREAM_STARTER.getNamespace())
                && MobStandTactics.register(CREAM_STARTER, new CreamStarterMobTactic())) {
            registered.add(CREAM_STARTER);
        }
        if (loaded.test(JUSTICE.getNamespace()) && MobStandTactics.register(JUSTICE, new JusticeMobTactic())) {
            registered.add(JUSTICE);
        }
        if (loaded.test(PEARL_JAM.getNamespace()) && MobStandTactics.register(PEARL_JAM, new PearlJamMobTactic())) {
            registered.add(PEARL_JAM);
        }
        return registered;
    }
}
