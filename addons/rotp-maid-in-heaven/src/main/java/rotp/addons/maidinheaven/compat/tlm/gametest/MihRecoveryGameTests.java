package rotp.addons.maidinheaven.compat.tlm.gametest;

import static rotp.addons.maidinheaven.compat.tlm.gametest.MihGameTests.*;

import java.util.Optional;
import java.util.function.BiConsumer;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.core.init.ModItems;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.standarrow.StandArrowItem;
import rotp.core.mechanics.standarrow.StandVirusActualEffect;
import rotp.core.mechanics.standarrow.StandVirusEffect;

@GameTestHolder(MaidInHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MihRecoveryGameTests {
    private static final String PIN = "rotp_maid_in_heaven:recovery";

    private static void scene(GameTestHelper h, BiConsumer<Recorder, EntityMaid> test) {
        var player = recorder(h, "mih-recovery", OWNER_AT);
        var target = maid(h, player, MAID_AT, true);
        try {
            clearStand(target);
            test.accept(player, target);
            h.succeed();
        } finally {
            target.discard();
            clearStand(player);
            disconnect(player);
        }
    }

    private static void pierce(Recorder player, EntityMaid target) {
        StandArrowItem.onPiercedByArrow(target, new ItemStack(ModItems.STAND_ARROW.get()), target.level(), Optional.of(player));
    }

    private static void roll(Recorder player, EntityMaid target, long seed) {
        target.setHealth(2);
        pierce(player, target);
        resolve(target, seed);
    }

    private static void resolve(EntityMaid target, long seed) {
        var virus = StandVirusEffect.getActualVirusEffect(target, false);
        target.getRandom().setSeed(seed);
        for (int i = 0; i < 10; i++) virus.onTick();
        // Retire the resolved effect before another hit in the same test tick.
        rotp.core.entityattachment.custom_effect.EntityCustomEffectsClass.getCustomEffects(target, false).tick();
    }

    private static void feed(Recorder player, EntityMaid target, boolean enchanted) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(enchanted ? Items.ENCHANTED_GOLDEN_APPLE : Items.GOLDEN_APPLE));
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, target));
    }

    private static PlayerInteractEvent.EntityInteract interact(Recorder player, EntityMaid target) {
        var event = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, target);
        NeoForge.EVENT_BUS.post(event);
        return event;
    }

    private static boolean swallowed(PlayerInteractEvent.EntityInteract event) {
        return event.isCanceled() && event.getCancellationResult() == InteractionResult.SUCCESS;
    }

    // Holding the button repeats the use every 4 ticks: the repeats must not fall through to Touhou Little Maid's menu.
    @GameTest(template = "empty", batch = "maid_feed_hold", timeoutTicks = 60)
    public static void aHeldRightClickAfterTheFeedStaysOffTheMaidMenu(GameTestHelper h) {
        var owner = recorder(h, "mih-feed-hold", OWNER_AT);
        var bystander = recorder(h, "mih-feed-bystander", OWNER_AT);
        var target = maid(h, owner, MAID_AT, true);
        clearStand(target);
        roll(owner, target, 12);
        target.getPersistentData().remove(PIN);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLDEN_APPLE, 2));
        var results = new boolean[4];
        h.assertTrue(swallowed(interact(owner, target)) && owner.getMainHandItem().getCount() == 1
                && owner.actionBar.contains("rotp_maid_in_heaven.arrow.restored"), "The apple was not accepted");
        h.startSequence().thenIdle(4).thenExecute(() -> {
            results[0] = swallowed(interact(owner, target)) && owner.getMainHandItem().getCount() == 1;
            results[1] = !swallowed(interact(bystander, target));
        }).thenIdle(4).thenExecute(() -> results[2] = swallowed(interact(owner, target)))
                .thenIdle(12).thenExecute(() -> results[3] = !swallowed(interact(owner, target)));
        checkFrom(h, 21, () -> h.assertTrue(results[0] && results[1] && results[2] && results[3],
                "The repeat 4 ticks on, a bystander's use, the repeat 8 ticks on or the click after the hold: "
                        + java.util.Arrays.toString(results)), () -> {
                    target.discard();
                    disconnect(bystander);
                    disconnect(owner);
                });
    }

    @GameTest(template = "empty", batch = "maid_restab")
    public static void restabKillsBeforeEgg(GameTestHelper h) {
        scene(h, (p, m) -> {
            roll(p, m, 12);
            give(p, THE_WORLD);
            pierce(p, m);
            h.assertTrue(!m.isAlive() && !MihMaids.hasStand(m) && !m.hasEffect(ModStatusEffects.STAND_VIRUS),
                    "Re-stab did not kill before the egg");
        });
    }

    @GameTest(template = "empty", batch = "maid_meteorite")
    public static void pinRejectsMeteorite(GameTestHelper h) {
        scene(h, (p, m) -> {
            roll(p, m, 12);
            StandVirusEffect.onNearbyVirusSource(m);
            h.assertTrue(m.getPersistentData().getInt(PIN) == 1200 && !m.hasEffect(ModStatusEffects.STAND_VIRUS)
                    && !MihMaids.hasStand(m), "Meteorite reinfected a recovering maid");
        });
    }

    @GameTest(template = "empty", batch = "maid_halves")
    public static void repeatedFailuresPersist(GameTestHelper h) {
        scene(h, (p, m) -> {
            roll(p, m, 12);
            CompoundTag save = new CompoundTag();
            m.saveWithoutId(save);
            var copy = maidType().create(h.getLevel());
            copy.load(save);
            copy.getPersistentData().remove(PIN);
            roll(p, copy, 4096); // 9.79%
            h.assertFalse(MihMaids.hasStand(copy), "First halving lost on load");
            copy.getPersistentData().remove(PIN);
            roll(p, copy, 4700); // 4.67%
            h.assertFalse(MihMaids.hasStand(copy), "Second halving missing");
            copy.getPersistentData().remove(PIN);
            roll(p, copy, 5500); // 2.09%
            h.assertTrue(!MihMaids.hasStand(copy) && copy.getPersistentData().getInt(PIN) > 0, "Third halving missing");
        });
    }

    // Both give 5% to a sound maid. The roll is 4.67%.
    @GameTest(template = "empty", batch = "maid_halves_every_source")
    public static void meteoriteAndForeignArrowTakeTheHalvedChance(GameTestHelper h) {
        var stranger = recorder(h, "mih-other-arrow", OWNER_AT);
        try {
            scene(h, (p, m) -> {
                for (boolean meteorite : new boolean[]{true, false}) {
                    clearStand(m);
                    roll(p, m, 12);
                    h.assertTrue(!MihMaids.hasStand(m) && m.getPersistentData().getInt(PIN) > 0, "Setup: no near-death");
                    infect(stranger, m, meteorite);
                    resolve(m, 4700);
                    h.assertTrue(!MihMaids.hasStand(m) && m.getPersistentData().getInt(PIN) > 0,
                            "The full chance after a near-death, meteorite=" + meteorite);
                    feed(p, m, false);
                    infect(stranger, m, meteorite);
                    resolve(m, 4700);
                    h.assertTrue(MihMaids.hasStand(m), "The apple did not restore the chance, meteorite=" + meteorite);
                }
            });
        } finally {
            disconnect(stranger);
        }
    }

    private static void infect(Recorder stranger, EntityMaid target, boolean meteorite) {
        target.getPersistentData().remove(PIN);
        if (meteorite) {
            // A second meteorite would not infect her again.
            target.getPersistentData().remove("jojo_ripples:passive_awakening_rolls");
            StandVirusEffect.onNearbyVirusSource(target);
        } else {
            var arrow = new ItemStack(ModItems.STAND_ARROW.get());
            arrow.enchant(target.level().registryAccess().holderOrThrow(StandVirusActualEffect.VIRUS_INHIBITION),
                    StandVirusActualEffect.MAX_VIRUS_INHIBITION);
            StandArrowItem.onPiercedByArrow(target, arrow, target.level(), Optional.of(stranger));
        }
        // Low enough to resolve before the virus deals damage, which would draw random numbers first.
        target.setHealth(1);
    }

    @GameTest(template = "empty", batch = "maid_apples")
    public static void bothApplesRestore(GameTestHelper h) {
        scene(h, (p, m) -> {
            for (boolean enchanted : new boolean[]{false, true}) {
                clearStand(m);
                roll(p, m, 12);
                m.getPersistentData().remove(PIN);
                feed(p, m, enchanted);
                h.assertTrue(p.getMainHandItem().isEmpty() && p.actionBar.contains("rotp_maid_in_heaven.arrow.restored"),
                        "Apple not accepted, enchanted=" + enchanted);
                roll(p, m, 7900);
                h.assertTrue(MihMaids.hasStand(m), "15% not restored");
            }
        });
    }

    @GameTest(template = "empty", batch = "maid_apple_pin")
    public static void appleKeepsPin(GameTestHelper h) {
        scene(h, (p, m) -> {
            roll(p, m, 12);
            m.getPersistentData().putInt(PIN, 317);
            feed(p, m, false);
            m.heal(5);
            h.assertTrue(p.getMainHandItem().isEmpty() && m.getHealth() == 1 && m.getPersistentData().getInt(PIN) == 317,
                    "Apple changed the pin or was ignored");
            m.getPersistentData().remove(PIN);
            roll(p, m, 7900);
            h.assertTrue(MihMaids.hasStand(m), "Apple did not restore the chance during recovery");
        });
    }

    @GameTest(template = "empty", batch = "maid_success")
    public static void awakeningNotifiesShooter(GameTestHelper h) {
        scene(h, (p, m) -> {
            roll(p, m, 7900);
            h.assertTrue(MihMaids.hasStand(m) && p.actionBar.contains("rotp_maid_in_heaven.arrow.awakened"),
                    "Missing awakening line");
        });
    }
}
