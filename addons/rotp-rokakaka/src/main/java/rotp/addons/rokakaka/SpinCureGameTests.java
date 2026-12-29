package rotp.addons.rokakaka;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.effect.InfiniteSpinEffect;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SpinCureGameTests {
    private SpinCureGameTests() {}

    private static void spin(GameTestHelper helper, LivingEntity eater) {
        helper.assertTrue(ModList.get().isLoaded("rotp_t"), "The rotation test needs Tusk");
        InfiniteSpinEffect.apply(eater, null, true);
        helper.assertTrue(TuskSpinApi.infiniteSpinAppliedWithPerfectGoldenSpin(eater), "The rotation did not start");
    }

    private static void checkOriginal(GameTestHelper helper, LivingEntity eater) {
        int price = 0;
        for (byte severity : RokakakaState.get(eater).zoneSeverities) price += severity;
        helper.assertTrue(!TuskSpinApi.isInfiniteSpinning(eater) && price == 1,
                "The original fruit left the rotation on or changed its stone price");
    }

    @GameTest(template = "empty")
    public static void theOriginalWorksAtFullHealthEvenWithoutSlowness(GameTestHelper helper) {
        try (var scene = new ExchangeEdgeGameTests.Scene(helper)) {
            var cow = scene.mob(EntityType.COW, 1);
            spin(helper, scene.user);
            spin(helper, cow);
            scene.user.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            cow.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            helper.assertTrue(Exchange.weight(scene.user) == 0 && Exchange.weight(cow) == 0,
                    "Another injury qualified the eaters for the fruit");
            helper.assertTrue(scene.use("rokakaka_fruit").isEmpty(), "The player kept the fruit");
            checkOriginal(helper, scene.user);
            var fruit = new ItemStack(Content.item("rokakaka_fruit"));
            scene.user.setItemInHand(InteractionHand.MAIN_HAND, fruit);
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(scene.user, InteractionHand.MAIN_HAND, cow));
            helper.assertTrue(fruit.isEmpty(), "Feeding did not spend the fruit");
            checkOriginal(helper, cow);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aNewFruitFreesOnlyTheEaterAfterTransfer(GameTestHelper helper) {
        try (var scene = new ExchangeEdgeGameTests.Scene(helper)) {
            spin(helper, scene.user);
            helper.assertTrue(scene.use("new_rokakaka_fruit").getCount() == 1 && TuskSpinApi.isInfiniteSpinning(scene.user),
                    "A failed exchange spent the fruit or cleared the rotation");
            var cow = scene.mob(EntityType.COW, 1);
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(30);
            cow.setHealth(30);
            spin(helper, cow);
            try {
                helper.assertTrue(scene.use("new_rokakaka_fruit").isEmpty() && !TuskSpinApi.isInfiniteSpinning(scene.user)
                        && TuskSpinApi.isInfiniteSpinning(cow) && cow.getHealth() == 18,
                        "A transfer changed its price or cleared the wrong rotation");
            } finally {
                TuskSpinApi.clearInfiniteSpin(cow);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aFedPetAndItsOwnerWaitForFusion(GameTestHelper helper) {
        var mode = Pairings.fusionDonorMode.get();
        try (var scene = new FusionScene(helper)) {
            Pairings.fusionDonorMode.set(Pairings.DonorMode.BOTH_SURVIVE);
            var owner = scene.player(0, 2);
            var wolf = scene.wolf(owner, 1);
            spin(helper, owner);
            spin(helper, wolf);
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(owner, InteractionHand.MAIN_HAND, wolf));
            scene.flush();
            helper.assertTrue(Pairings.open(wolf) && TuskSpinApi.isInfiniteSpinning(wolf)
                    && TuskSpinApi.isInfiniteSpinning(owner), "A refundable feeding ended a rotation");
            scene.eat(owner);
            helper.assertTrue(FusionScene.count(owner) == 0 && WallEyesFusionState.get(owner).fused && wolf.getHealth() == 1
                    && !TuskSpinApi.isInfiniteSpinning(owner) && !TuskSpinApi.isInfiniteSpinning(wolf),
                    "The completed fusion did not free both eaters at its usual price");
        } finally {
            Pairings.fusionDonorMode.set(mode);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theVialAndSapLeaveTheRotationOn(GameTestHelper helper) {
        try (var scene = new ExchangeEdgeGameTests.Scene(helper)) {
            spin(helper, scene.user);
            try {
                helper.assertTrue(scene.use("rokakaka_6251_vial").is(Items.GLASS_BOTTLE)
                        && TuskSpinApi.isInfiniteSpinning(scene.user), "The vial ended the rotation");
                scene.mob(EntityType.COW, 1);
                RokakakaState.get(scene.user).disease(1);
                helper.assertTrue(scene.use("mutated_rokakaka_branch").is(Items.STICK)
                        && TuskSpinApi.isInfiniteSpinning(scene.user), "Sap ended the rotation");
            } finally {
                TuskSpinApi.clearInfiniteSpin(scene.user);
            }
        }
        helper.succeed();
    }
}
