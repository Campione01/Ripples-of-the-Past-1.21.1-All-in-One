package rotp.addons.rokakaka;

import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.rokakaka.ExchangeEdgeGameTests.Scene;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.UsableWithStandOutItems;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder("rotp_rokakaka")
@PrefixGameTestTemplate(false)
public final class StandOutInputGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private StandOutInputGameTests() {}

    private static boolean routes(ItemStack main, ItemStack off, boolean bare) {
        return UsableWithStandOutItems.keepsRightClick(true, true, bare,
                UsableWithStandOutItems.inUseHand(main, off));
    }

    @GameTest(template = "empty")
    public static void standOutEatingPassesToItem(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            StandPower power = PowerClass.STAND.attachGet(s.user);
            try {
                h.assertTrue(StandPowerTransitions.insert(power, new StandInstance(ModStands.THE_WORLD.get())).status()
                        == StandPowerTransitions.Status.APPLIED && ModStands.THE_WORLD.get().summon(s.user, power),
                        "Could not summon The World");
                for (String name : List.of("rokakaka_fruit", "new_rokakaka_fruit", "rokakaka_6251_vial",
                        "mutated_rokakaka_branch", "appraiser_loupe", "rokakaka_branch", "rokakaka_pit")) {
                    ItemStack stack = new ItemStack(Content.item(name));
                    h.assertTrue(routes(stack, ItemStack.EMPTY, true) && routes(ItemStack.EMPTY, stack, true)
                            && !routes(stack, ItemStack.EMPTY, false), "Stand input routing for " + name);
                }
                h.assertTrue(!routes(new ItemStack(Items.SHEARS), ItemStack.EMPTY, true)
                        && !routes(ItemStack.EMPTY, ItemStack.EMPTY, true), "Untagged click bypassed Stand controls");
                h.assertTrue(new ItemStack(Content.item("new_rokakaka_fruit")).getUseDuration(s.user) == 60
                        && new ItemStack(Content.item("rokakaka_6251_vial")).getUseDuration(s.user) == 24
                        && new ItemStack(Content.item("mutated_rokakaka_branch")).getUseDuration(s.user) == 40,
                        "Unexpected item hold duration");
                s.user.setHealth(15);
                s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 240));
                var state = RokakakaState.get(s.user);
                state.zoneSeverities[0] = 2;
                state.disease(2);
                state.neuroPetrification = 2;
                ItemStack fruit = new ItemStack(Content.item("rokakaka_fruit"));
                s.user.setItemInHand(HAND, fruit);
                fruit.use(s.level, s.user, HAND);
                h.assertTrue(s.user.isUsingItem() && s.user.getUseItemRemainingTicks() == 32,
                        "The fruit did not start a 32 tick hold");
                for (int tick = 0; tick < 32; tick++) s.user.doTick();
                h.assertTrue(fruit.isEmpty() && !s.user.isUsingItem() && power.isSummoned()
                        && s.user.getHealth() == s.user.getMaxHealth() && !s.user.hasEffect(MobEffects.WEAKNESS),
                        "The held use did not heal with The World summoned");
                h.assertTrue(state.zoneSeverities[0] == 2 && state.rockDiseaseStage == 2 && state.neuroPetrification == 2
                        && state.zoneSeverities[1] + state.zoneSeverities[2] + state.zoneSeverities[3]
                        + state.zoneSeverities[4] == 1, "Low-weight fruit replaced an old injury or picked a vital zone");
            }
            finally {
                if (power.isSummoned()) power.getPowerType().forceUnsummon(s.user, power);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void feedingTamedWolfDoesNotToggleSitting(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            var wolf = s.mob(EntityType.WOLF, 1);
            wolf.tame(s.user);
            wolf.setOrderedToSit(false);
            wolf.setHealth(5);
            var fruit = new ItemStack(Content.item("rokakaka_fruit"));
            s.user.setItemInHand(HAND, fruit);
            h.assertTrue(s.user.interactOn(wolf, HAND) == InteractionResult.SUCCESS
                    && !wolf.isOrderedToSit() && fruit.isEmpty() && wolf.getHealth() == wolf.getMaxHealth(),
                    "The feeding fell through to the wolf's own interaction");
            h.assertTrue(RokakakaState.get(s.user).lastUseGameTime == s.level.getGameTime(),
                    "The feeder did not record the use");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void feedingVillagerDoesNotOpenTrade(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            var villager = s.mob(EntityType.VILLAGER, 1);
            villager.setHealth(8);
            s.user.setItemInHand(HAND, new ItemStack(Content.item("rokakaka_fruit")));
            h.assertTrue(s.user.interactOn(villager, HAND) == InteractionResult.SUCCESS
                    && villager.getTradingPlayer() == null && s.user.containerMenu == s.user.inventoryMenu
                    && villager.getHealth() == villager.getMaxHealth() && s.user.getMainHandItem().isEmpty(),
                    "The villager opened trade or did not receive the fruit");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void hostileMobAndOffSitePetRefuseFeeding(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            var wolf = s.mob(EntityType.WOLF, 1);
            wolf.setTarget(s.user);
            wolf.setHealth(4);
            var fruit = new ItemStack(Content.item("rokakaka_fruit"));
            s.user.setItemInHand(HAND, fruit);
            s.user.interactOn(wolf, HAND);
            h.assertTrue(!fruit.isEmpty() && wolf.getHealth() == 4, "Hostile wolf was fed");
            wolf.setTarget(null);
            wolf.tame(s.user);
            ItemStack special = new ItemStack(Content.item("new_rokakaka_fruit"));
            s.user.setItemInHand(HAND, special);
            s.user.interactOn(wolf, HAND);
            Pairings.flush(s.level.getServer());
            h.assertTrue(!special.isEmpty() && !Pairings.open(wolf), "A pet paired outside Wall Eyes");
        }
        h.succeed();
    }
}
