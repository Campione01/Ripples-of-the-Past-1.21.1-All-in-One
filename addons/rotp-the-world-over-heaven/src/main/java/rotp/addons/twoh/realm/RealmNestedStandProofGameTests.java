package rotp.addons.twoh.realm;

import java.util.List;

import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.StandProofGameTests;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RealmNestedStandProofGameTests {
    private RealmNestedStandProofGameTests() {}

    @GameTest(template = "empty", batch = "twoh_realm_stand_proof")
    public static void a49RealmCleanupDoesNotDestroyNestedStandProof(GameTestHelper helper) {
        StandProofGameTests.withProtectedItem(item -> {
            var level = helper.getLevel();
            var stack = Items.SHULKER_BOX.getDefaultInstance();
            stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(item.getDefaultInstance())));
            var protectedDrop = new ItemEntity(level, 0, 0, 0, stack);
            var ordinaryDrop = new ItemEntity(level, 0, 0, 0, Items.STICK.getDefaultInstance());
            helper.assertTrue(!RealmRules.discardBound(protectedDrop) && !protectedDrop.isRemoved()
                            && protectedDrop.getItem() == stack,
                    "A49_REALM_NESTED_LOST");
            helper.assertTrue(RealmRules.discardBound(ordinaryDrop) && ordinaryDrop.isRemoved(),
                    "Ordinary realm-bound drops must still be removed");
        });
        helper.succeed();
    }
}
