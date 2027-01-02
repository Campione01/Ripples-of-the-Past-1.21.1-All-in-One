package rotp.addons.scarymonsters.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel;
import rotp.addons.scarymonsters.skill.MakeTarget;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.LivingComponentAction;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryCarriedLandingGameTests {
    private static final short KEY = 88;

    private ScaryCarriedLandingGameTests() {}

    @GameTest(template = "empty", batch = "scary_carried_ledge", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 40)
    public static void heldChestMakesItsDinosaurOnTopOfTheLedge(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "ChestLedge")) {
                // The template floor a step down otherwise ties the ledge a step up.
                f.owner.moveTo(f.owner.position().add(0, 16, 0));
                f.stand.moveTo(f.stand.position().add(0, 16, 0));
                BlockPos floor = f.owner.blockPosition().below();
                BlockPos ledge = floor.above().south(2);
                BlockPos roof = ledge.above(2);
                var oldFloor = f.level.getBlockState(floor);
                var oldLedge = f.level.getBlockState(ledge);
                var oldRoof = f.level.getBlockState(roof);
                try {
                    f.level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                    f.level.setBlockAndUpdate(ledge, Blocks.STONE.defaultBlockState());
                    // The chest dinosaur fits the gap at every size variation. A standing player does not.
                    f.level.setBlockAndUpdate(roof, Blocks.STONE_SLAB.defaultBlockState()
                            .setValue(SlabBlock.TYPE, SlabType.TOP));
                    var kind = DinosaurKinds.id("chest_proto");
                    f.owner.getData(ScaryMonstersAddon.CHOICES)
                            .set(KindList.OBJECT, ScaryDinosaurType.MEDIUM, Body.GROUND, kind);
                    f.owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CHEST));
                    ScaryMakeDinosaurGameTests.aim(f, f.owner.getEyePosition().add(0, 0, 4));
                    f.stand.summonLockTicks = 0;
                    f.power.setStamina(f.power.getMaxStamina());
                    ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.keyPress(KEY, 1, f.owner,
                            f.power.getAbility(MakeDinosaurChannel.ABILITY), InputEventType.PRESS_HOLD, 0));
                    var actions = LivingComponentAction.getComponent(f.stand);
                    actions.tick();
                    var channel = MakeDinosaurChannel.active(f.owner);
                    h.assertTrue(channel != null && channel.target() instanceof MakeTarget.Carried,
                            "The horizontal aim did not start a channel on the carried chest");
                    for (int i = 0; i < channel.total(); i++) actions.tick();
                    ScaryInfectionInputGameTests.send(f, ClAbilityInputPacket.releaseHold(KEY, 1));
                    var dinosaur = ScaryMakeDinosaurGameTests.onlyDinosaur(f);
                    h.assertTrue(f.owner.getOffhandItem().isEmpty() && dinosaur.getKind().id().equals(kind)
                                    && f.level.getBlockState(ledge).is(Blocks.STONE)
                                    && dinosaur.position().equals(Vec3.atBottomCenterOf(ledge.above()))
                                    && f.level.noCollision(dinosaur, dinosaur.getBoundingBox())
                                    && dinosaur.getHealth() == dinosaur.getMaxHealth(),
                            "The chest dinosaur did not land unharmed on the ledge: " + dinosaur.getBoundingBox());
                }
                finally {
                    MakeDinosaurChannel.forget(f.owner);
                    f.level.setBlockAndUpdate(roof, oldRoof);
                    f.level.setBlockAndUpdate(ledge, oldLedge);
                    f.level.setBlockAndUpdate(floor, oldFloor);
                }
            }
            h.succeed();
        });
    }
}
