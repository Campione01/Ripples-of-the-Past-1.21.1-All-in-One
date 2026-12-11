package rotp.addons.tournament.util;

import java.util.function.DoubleSupplier;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.addons.tournament.AddonMain;
import rotp.addons.tournament.init.AddonBlocks;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(AddonMain.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpikeWeaknessGameTests {
    private SpikeWeaknessGameTests() {}

    @GameTest(template = "empty", templateNamespace = "jojo_ripples")
    public static void tournamentSpikeSuppressionStopsVampireBloodDrain(
            GameTestHelper helper) {
        LivingEntity vampire = helper.spawn(EntityType.COW, 1, 3, 1);
        var power = PowerClass.PLAYER_POWER.attachGet(vampire);
        try {
            power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            var blood = VampirismState.get(vampire).blood();
            blood.setCurrent(100.0F);
            verifySpikeDrain(helper, vampire, blood::current);
            helper.succeed();
        }
        finally {
            vampire.discard();
        }
    }

    @GameTest(template = "empty", templateNamespace = "jojo_ripples")
    public static void tournamentSpikeSuppressionStopsZombieEnergyDrain(
            GameTestHelper helper) {
        LivingEntity zombie = helper.spawn(EntityType.COW, 1, 3, 1);
        var power = PowerClass.PLAYER_POWER.attachGet(zombie);
        try {
            power.setPowerType(ModPlayerPowers.ZOMBIE.get());
            var data = power.getCurTypeData(ModPlayerPowers.ZOMBIE).orElseThrow();
            data.setEnergy(zombie, 100.0F);
            verifySpikeDrain(helper, zombie, data::getEnergy);
            helper.succeed();
        }
        finally {
            zombie.discard();
        }
    }

    private static void verifySpikeDrain(GameTestHelper helper, LivingEntity subject,
            DoubleSupplier energy) {
        int[] spikeSounds = {0};
        Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getLevel() == subject.level()
                    && BlockPos.containing(event.getPosition()).equals(subject.blockPosition())
                    && event.getSound() != null
                    && event.getSound().value() == ModSoundEvents.STONE_MASK_ACTIVATION.get()) {
                spikeSounds[0]++;
            }
        };
        NeoForge.EVENT_BUS.addListener(PlayLevelSoundEvent.AtPosition.class, listener);
        try {
            double before = energy.getAsDouble();
            helper.assertTrue(before >= 20.0, "The subject needs enough energy for two spike drains");
            fall(subject, 0.0F);
            helper.assertTrue(energy.getAsDouble() == before && spikeSounds[0] == 0,
                    "A fall away from spikes drained energy or played the spike sound");

            var spikes = AddonBlocks.SPIKES.get().defaultBlockState();
            helper.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
            helper.setBlock(new BlockPos(1, 1, 1), spikes);
            helper.setBlock(new BlockPos(1, 2, 1),
                    spikes.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));

            LivingFallEvent unsuppressed = fall(subject, 0.0F);
            helper.assertTrue(energy.getAsDouble() == before - 10.0 && spikeSounds[0] == 1,
                    "An untreated spike landing must drain 10 energy and play the spike sound");
            helper.assertTrue(unsuppressed.getDamageMultiplier() == 1.0F,
                    "The untreated undead landing unexpectedly received doubled fall damage");

            helper.assertTrue(EntityWeaknesses.setSuppression(subject,
                    GameplayUtilHandler.SPIKE_UNDEAD_DRAIN, GameplayUtilHandler.FULL),
                    "The registered spike suppression did not apply to the subject");
            LivingFallEvent suppressed = fall(subject, 0.0F);
            helper.assertTrue(energy.getAsDouble() == before - 10.0 && spikeSounds[0] == 1,
                    "A suppressed spike landing still drained energy or played the spike sound");
            helper.assertTrue(suppressed.getDamageMultiplier() == 1.0F && !suppressed.isCanceled(),
                    "Spike suppression changed the fallout of the normal undead landing");

            helper.assertTrue(EntityWeaknesses.clearSuppression(subject, GameplayUtilHandler.SPIKE_UNDEAD_DRAIN),
                    "Could not clear the spike suppression");
            fall(subject, 0.0F);
            helper.assertTrue(energy.getAsDouble() == before - 20.0 && spikeSounds[0] == 2,
                    "Clearing suppression did not restore spike drain and sound");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    private static LivingFallEvent fall(LivingEntity subject, float distance) {
        LivingFallEvent event = new LivingFallEvent(subject, distance, 1.0F);
        NeoForge.EVENT_BUS.post(event);
        return event;
    }
}
