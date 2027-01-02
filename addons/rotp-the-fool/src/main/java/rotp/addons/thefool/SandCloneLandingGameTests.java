package rotp.addons.thefool;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.thefool.entity.SandCloneEntity;

@GameTestHolder(TheFoolAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SandCloneLandingGameTests {
    private SandCloneLandingGameTests() {}

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 30)
    public static void aGolemCopyFitsInASealedRoom(GameTestHelper helper) {
        var scene = new TheFoolGameTests.Scene(helper, 16, true);
        BlockPos center = BlockPos.containing(scene.origin);
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, -1, -2), center.offset(2, 3, 2))) {
            if (Math.abs(pos.getX() - center.getX()) == 2 || Math.abs(pos.getZ() - center.getZ()) == 2
                    || pos.getY() < center.getY() || pos.getY() == center.getY() + 3) {
                scene.putBlock(pos.immutable(), Blocks.STONE);
            }
        }
        // The target fits against the west wall. Its full-size copy fits only at the center, never on the 1.8 ring.
        scene.user.moveTo(scene.origin.add(-1, 0, 0));
        var golem = EntityType.IRON_GOLEM.create(scene.level);
        scene.check(golem != null, "Could not create the golem");
        golem.setNoAi(true);
        golem.getAttribute(Attributes.SCALE).setBaseValue(0.7);
        golem.refreshDimensions();
        golem.moveTo(scene.origin.add(-1, 0, 1));
        scene.spawned.add(golem);
        scene.check(scene.level.addFreshEntity(golem) && scene.level.noCollision(golem), "Target does not fit");
        scene.user.getInventory().setItem(0, new ItemStack(Items.SAND, 2));
        scene.press(FoolSandAbility.Move.SAND_CLONE_ANIMAL.id);
        var stand = scene.power.getSummonedStandEntity();
        for (int tick = 0; tick < 5 && FoolSandAbility.countClones(scene.user) == 0; tick++) {
            scene.level.tickNonPassenger(stand);
        }
        var clones = scene.level.getEntities(TheFoolAddon.SAND_CLONE.get(), c -> scene.user.getUUID().equals(c.getOwnerId()));
        scene.spawned.addAll(clones);
        scene.check(clones.size() == 1, "Expected one sand clone");
        SandCloneEntity clone = clones.getFirst();
        scene.check(clone.getCopiedType().equals("minecraft:iron_golem") && clone.getBbWidth() > 1.0F
                && clone.blockPosition().equals(center) && scene.level.noCollision(clone),
                "The golem copy intersected the room at " + clone.position());
        clone.setNoAi(true);
        scene.level.tickNonPassenger(clone);
        scene.check(clone.isAlive() && clone.getHealth() == clone.getMaxHealth() && scene.level.noCollision(clone),
                "The copy suffocated in the wall");
        helper.succeed();
    }
}
