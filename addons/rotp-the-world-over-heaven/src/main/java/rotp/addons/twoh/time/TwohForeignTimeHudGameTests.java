package rotp.addons.twoh.time;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.net.TimeImmunityPayload.Kind;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.stand.WorldEffects.Effect;
import rotp.core.api.stand.WorldEffects.Magnitude;
import rotp.core.api.stand.WorldEffects.Type;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohForeignTimeHudGameTests {
    @GameTest(template = "empty", batch = "twoh_foreign_time_hud")
    public static void timeHudUsesCoveredAccelerationOwnerAndRate(GameTestHelper test) {
        // The formal TWOH bundle exercises absent optional mods. A loaded MIH owns its provider key.
        if (ModList.get().isLoaded("rotp_mih")) {
            test.succeed();
            return;
        }
        var holder = new TwohMockPlayer(test);
        var owner = new TwohMockPlayer(test);
        PowerClass.STAND.attachGet(holder).setStand(TheWorldOverHeavenAddon.TWOH.get());
        try (var registration = WorldEffects.register("rotp_mih", level -> level == test.getLevel()
                ? List.of(new Effect("fast", owner, Type.TIME_ACCELERATION, Component.literal("test"),
                                new Magnitude(4, "multiplier"), null, null, null),
                        new Effect("other-unit", owner, Type.TIME_ACCELERATION, Component.literal("test"),
                                new Magnitude(5, "ticks"), null, null, null),
                        new Effect("own", holder, Type.TIME_ACCELERATION, Component.literal("test"),
                                new Magnitude(8, "multiplier"), null, null, null))
                : List.of())) {
            var acceleration = TwohForeignTimeHud.effects(holder).stream()
                    .filter(effect -> effect.kind() == Kind.TIME_ACCELERATION).toList();
            test.assertTrue(acceleration.size() == 1 && acceleration.getFirst().sharedRate() == 4
                    && acceleration.getFirst().ownerName().equals(owner.getDisplayName().getString()),
                    "The shared rate included an own or invalid effect, or lost its foreign owner");
        } finally {
            holder.discard();
            owner.discard();
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_foreign_time_hud")
    public static void timeHudUsesSlowCoverageAndUniverseExemptionSignal(GameTestHelper test) {
        var holder = new TwohMockPlayer(test);
        var distant = new TwohMockPlayer(test);
        var owner = new TwohMockPlayer(test);
        PowerClass.STAND.attachGet(holder).setStand(TheWorldOverHeavenAddon.TWOH.get());
        PowerClass.STAND.attachGet(distant).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var source = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("rotp_mih", "universe_reset");
        var coverage = TwohForeignTimeHud.setSlowCoverage((effect, subject) -> subject == holder);
        try (var registration = WorldEffects.register("twoh_test_slow_provider", level -> level == test.getLevel()
                ? List.of(new Effect("inside", owner, Type.SLOW_FIELD, Component.literal("test"),
                        new Magnitude(0.5, "multiplier"), null, null, null)) : List.of())) {
            test.assertTrue(TwohForeignTimeHud.effects(holder).stream().anyMatch(effect -> effect.kind() == Kind.SLOW)
                            && TwohForeignTimeHud.effects(distant).stream().noneMatch(effect -> effect.kind() == Kind.SLOW),
                    "Slow HUD used dimension membership instead of per-target coverage");

            long point = test.getLevel().getGameTime();
            TwohForeignTimeHud.universeResetExempted(holder, source, 1, point, holder.getUUID(), Component.literal("self"));
            test.assertTrue(TwohForeignTimeHud.effects(holder).stream().noneMatch(effect -> effect.kind() == Kind.REWIND),
                    "Universe HUD treated the owner as a protected foreign target");
            TwohForeignTimeHud.universeResetExempted(holder, source, 1, point, owner.getUUID(), Component.literal("author"));
            TwohForeignTimeHud.universeResetExempted(holder, source, 1, point, owner.getUUID(), Component.literal("duplicate"));
            var rewind = TwohForeignTimeHud.effects(holder).stream().filter(effect -> effect.kind() == Kind.REWIND).toList();
            test.assertTrue(rewind.size() == 1 && rewind.getFirst().ownerName().equals("author"),
                    "Universe HUD lost the supplied owner or repeated an epoch");
        } finally {
            TwohForeignTimeHud.setSlowCoverage(coverage);
            holder.discard();
            distant.discard();
            owner.discard();
        }
        test.succeed();
    }
}

