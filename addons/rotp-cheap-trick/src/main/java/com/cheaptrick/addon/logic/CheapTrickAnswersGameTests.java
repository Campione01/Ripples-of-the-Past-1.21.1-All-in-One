package com.cheaptrick.addon.logic;

import static com.cheaptrick.addon.logic.CheapTrickDamageGameTests.seen;
import static com.cheaptrick.addon.logic.CheapTrickGameTests.profile;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.logic.CheapTrickGameTests.Scene;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.d4c.D4CAddon;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalStateService;
import rotp.addons.tickettoride.state.LoveTrainService;
import rotp.addons.twentiethcenturyboy.TwentiethCenturyBoyAddon;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

/** What the Stands that can put a hit aside do to the 120 %, each by its own rule: Cheap Trick knows none of them. */
@GameTestHolder(CheapTrickAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CheapTrickAnswersGameTests {
    private CheapTrickAnswersGameTests() {}

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_answer_d4c")
    public static void loveTrainOfTheCorpseKeepsTheWoundOff(GameTestHelper helper) {
        unharmed(helper, carrier -> carrier.addEffect(new MobEffectInstance(D4CAddon.LOVE_TRAIN, 200)));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_answer_ttr")
    public static void loveTrainOfTicketToRideKeepsTheWoundOff(GameTestHelper helper) {
        unharmed(helper, carrier -> helper.assertTrue(LoveTrainService.activate(carrier), "setup: no Love Train"));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_answer_kc")
    public static void kingCrimsonsPassiveErasesTheMomentOfTheWound(GameTestHelper helper) {
        unharmed(helper, carrier -> stand(carrier, KingCrimsonAddon.KING_CRIMSON.get()),
                carrier -> helper.assertTrue(KingCrimsonTemporalStateService.isErasing(carrier), "No erase answered the wound"));
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_answer_ger")
    public static void requiemAsTheCarriersStandReturnsTheWoundToZeroForStamina(GameTestHelper helper) {
        unharmed(helper, carrier -> stand(carrier, GoldExperienceRequiemAddon.GER_STAND.get()), carrier -> {
            StandPower power = StandPower.get(carrier);
            helper.assertTrue(power.getStamina() < power.getMaxStamina(), "Requiem's answer cost nothing");
        });
    }

    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_answer_spine")
    public static void theSpineOfTheCorpseSavesALife(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTSpine"), 0);
            carrier.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(D4CAddon.SAINT_CORPSE_SPINE.get()));
            seen(scene, carrier, scene.player(profile("CTSpineSeer"), -4));
            helper.assertTrue(carrier.isAlive() && carrier.getHealth() == 1, "The spine did not save the carrier: " + carrier.getHealth());
        }
        helper.succeed();
    }

    // The suit stands firm two ticks after it is put on, and only on the ground.
    @GameTest(template = "empty", templateNamespace = CheapTrickAddon.MOD_ID, batch = "cheaptrick_answer_20cb", timeoutTicks = 60)
    public static void twentiethCenturyBoyLeadsTheWoundIntoTheGround(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        BlockPos ground = BlockPos.containing(scene.origin).below();
        ServerPlayer carrier = scene.player(profile("CTSuit"), 0);
        Runnable end = () -> {
            scene.level.setBlockAndUpdate(ground, Blocks.AIR.defaultBlockState());
            scene.close();
        };
        CheapTrickGameTests.guarded(end, () -> {
            scene.level.setBlockAndUpdate(ground, Blocks.STONE.defaultBlockState());
            StandPower power = PowerClass.STAND.attachGet(carrier);
            power.setStand(TwentiethCenturyBoyAddon.STAND.get());
            power.skipProgression();
            TwentiethCenturyBoyAddon.STAND.get().onUserSummonCommand(carrier, power);
        });
        helper.runAfterDelay(6, () -> CheapTrickGameTests.guarded(end, () -> {
            helper.assertTrue(TwentiethCenturyBoyAddon.defending(carrier), "setup: the suit does not defend");
            ServerPlayer observer = scene.player(profile("CTSuitSeer"), -4);
            seen(scene, carrier, observer);
            helper.assertTrue(carrier.getHealth() == carrier.getMaxHealth() && scene.data.isCarrier(observer.getUUID()),
                    "The suit did not keep the wound off: " + carrier.getHealth());
            end.run();
            helper.succeed();
        }));
    }

    private static void unharmed(GameTestHelper helper, Consumer<ServerPlayer> setup) {
        unharmed(helper, setup, carrier -> {});
    }

    private static void unharmed(GameTestHelper helper, Consumer<ServerPlayer> setup, Consumer<ServerPlayer> check) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer carrier = scene.player(profile("CTAnswerer"), 0);
            ServerPlayer observer = scene.player(profile("CTSeer"), -4);
            setup.accept(carrier);
            seen(scene, carrier, observer);
            helper.assertTrue(carrier.isAlive() && carrier.getHealth() == carrier.getMaxHealth(),
                    "The wound landed all the same: " + carrier.getHealth());
            helper.assertTrue(scene.data.isCarrier(observer.getUUID()), "Cheap Trick did not leave the back that was seen");
            check.accept(carrier);
        }
        helper.succeed();
    }

    static void stand(ServerPlayer user, StandType type) {
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(type);
        power.skipProgression();
        power.setResolveLevel(4);
        if (!type.summon(user, power)) {
            throw new IllegalStateException("setup: " + type.getId() + " did not come out");
        }
        power.getSummonedStandEntity().summonLockTicks = 0;
        power.setStamina(power.getMaxStamina());
    }
}
