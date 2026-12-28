package rotp.addons.d4c;

import java.util.List;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCorpseHandGameTests {
    private static final int HOLD = 5;

    private D4CCorpseHandGameTests() {}

    @GameTest(template = "empty", batch = "d4c_corpse_hand_part")
    public static void ordinaryUseAbsorbsHeartAndLoosePartAtConfiguredDuration(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = holder(helper);
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
            hold(helper, registry, player, InteractionHand.MAIN_HAND, issue(helper, registry, player, heart),
                    List.of(heart));
            hold(helper, registry, player, InteractionHand.OFF_HAND, issue(helper, registry, player, ears),
                    List.of(ears));
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_hand_complete")
    public static void completeCorpseTransfersTenPartsOnlyAfterFullHold(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = holder(helper);
            ItemStack complete = D4CCorpseUniquenessGameTests.issueComplete(helper, registry, player);
            hold(helper, registry, player, InteractionHand.MAIN_HAND, complete, D4CSaintCorpse.parts());
            helper.assertTrue(D4CSaintCorpse.absorbed(player).size() == 10, "Expected all ten parts in the body");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "d4c_corpse_hand_eyes")
    public static void releasingTheEyesEarlyKeepsTheBundleIntactForAnotherHold(GameTestHelper helper) {
        D4CCorpseUniquenessGameTests.enforced(helper, registry -> {
            ServerPlayer player = holder(helper);
            Item left = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
            Item right = D4CAddon.SAINT_CORPSE_RIGHT_EYE.get();
            var eyes = List.of(issue(helper, registry, player, left), issue(helper, registry, player, right));
            ItemStack bundle = new ItemStack(D4CAddon.SAINT_CORPSE_EYE_BUNDLE.get());
            helper.assertTrue(registry.assemble(eyes, bundle, player, player.serverLevel(), player.blockPosition()) != null,
                    "Could not assemble the eyes");
            hold(helper, registry, player, InteractionHand.OFF_HAND, bundle, List.of(left, right));
        });
        helper.succeed();
    }

    private static ServerPlayer holder(GameTestHelper helper) {
        var player = D4CCorpseTestPlayers.silent(helper, "d4c-hand", new Vec3(1.5D, 2.0D, 1.5D));
        PowerClass.STAND.attachGet(player).setStand(ModStands.STAR_PLATINUM.get());
        return player;
    }

    private static ItemStack issue(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player, Item item) {
        ItemStack stack = new ItemStack(item);
        helper.assertTrue(registry.allocateForIssue(stack, false, player), "Could not issue " + item);
        return stack;
    }

    private static void hold(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer player,
            InteractionHand hand, ItemStack stack, List<Item> parts) {
        int previous = D4CConfig.absorbTicks();
        try {
            D4CConfig.CORPSE_ABSORB_TICKS.set(HOLD);
            player.setItemInHand(hand, stack);
            D4CCorpseEvents.scan(player);
            var token = stack.get(D4CSaintCorpse.TOKEN.get());
            var before = D4CSaintCorpse.absorbed(player);
            var result = player.gameMode.useItem(player, player.serverLevel(), stack, hand);
            helper.assertTrue(!player.isShiftKeyDown() && result.consumesAction() && player.isUsingItem()
                            && player.getUsedItemHand() == hand && player.getUseItemRemainingTicks() == HOLD,
                    "Ordinary use did not start the configured hold for " + parts);
            D4CCorpseTestPlayers.ticks(player, HOLD - 1);
            player.releaseUsingItem();
            D4CCorpseTestPlayers.ticks(player, 1);
            ItemStack retained = player.getItemInHand(hand);
            helper.assertTrue(!player.isUsingItem() && registry.activeStack(retained)
                            && token != null && token.equals(retained.get(D4CSaintCorpse.TOKEN.get()))
                            && D4CSaintCorpse.absorbed(player).equals(before),
                    "Releasing early consumed or changed " + parts);
            boolean sneak = retained.is(D4CAddon.SAINT_CORPSE_EARS.get());
            player.setShiftKeyDown(sneak);
            player.gameMode.useItem(player, player.serverLevel(), retained, hand);
            D4CCorpseTestPlayers.ticks(player, HOLD);
            player.setShiftKeyDown(false);
            helper.assertTrue(player.getItemInHand(hand).isEmpty()
                            && D4CSaintCorpse.absorbed(player).size() == before.size() + parts.size()
                            && D4CSaintCorpse.absorbed(player).containsAll(before)
                            && parts.stream().allMatch(item -> D4CSaintCorpse.hasAbsorbed(player, item)
                                    && registry.body(item, player.getUUID()) != null),
                    "A full hold did not transfer " + parts + " into the body");
        } finally {
            D4CConfig.CORPSE_ABSORB_TICKS.set(previous);
        }
    }
}
