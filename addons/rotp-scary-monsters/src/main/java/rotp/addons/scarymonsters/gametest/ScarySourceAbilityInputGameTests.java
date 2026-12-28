package rotp.addons.scarymonsters.gametest;

import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Set;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.command.DinosaurOrders;
import rotp.addons.scarymonsters.command.OrderAim;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.addons.scarymonsters.object.ObjectSources;
import rotp.core.api.creature.CreatureDisguise;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScarySourceAbilityInputGameTests {
    private static final short SPECIAL_KEY = 88;
    private static final int SOURCE_SLOT = 7;

    private ScarySourceAbilityInputGameTests() {}

    @GameTest(template = "empty", batch = "scary_source_ability_input", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 80)
    public static void heldSourceSlotPosesAndItsRevealVariationTakesTheChestBack(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "SourceInput");
            f.stand.summonLockTicks = 0;
            f.power.setStamina(f.power.getMaxStamina());
            BlockPos pos = BlockPos.containing(f.at(3, 0, 0));
            var dinosaur = chestDinosaur(f, pos);
            var controls = ScaryMonstersAddon.SCARY_MONSTERS.get().makeDefaultControlSchemeTemplate();
            var bar = controls.defaultGroup.hotbars.getFirst();
            var slot = bar.slots.get(SOURCE_SLOT);
            String pose = slot.getOrDefault(null, Map.of()).get(InputMethod.HOLD);
            String reveal = slot.getOrDefault(InputKey.Modifier.SHIFT, Map.of()).get(InputMethod.HOLD);
            h.assertTrue("block_to_dinosaur".equals(pose) && "revert_block_to_dinosaur".equals(reveal),
                    "The default eighth slot did not bind held Hide and Reveal Variation");

            ScaryMakeDinosaurGameTests.aim(f, dinosaur.getBoundingBox().getCenter());
            var aimed = OrderAim.entity(f.owner, LivingEntity.class::isInstance);
            h.assertTrue(aimed == dinosaur, "The owner's eye ray did not pick the object-source dinosaur");
            long posePress = press(f, pose, new ActionTarget(aimed));

            h.runAfterDelay(2, () -> h.assertTrue(f.level.getBlockState(pos).isAir() && !CreatureDisguise.isHeld(dinosaur),
                    "Hide posed the dinosaur before the held charge was complete"));
            h.runAfterDelay(8, () -> {
                send(f, ClAbilityInputPacket.releaseHold(SPECIAL_KEY, posePress));
                h.assertTrue(CreatureDisguise.isHeld(dinosaur) && f.level.getBlockState(pos).is(Blocks.CHEST)
                                && CreatureOrders.active(dinosaur).stream().anyMatch(order ->
                                        DinosaurOrders.POSE_AS_SOURCE.getId().equals(order.id()) && "on_use".equals(order.param().mode())),
                        "The held Hide input did not pose the aimed dinosaur as a chest on use");
                var chest = chestAt(f, pos);
                h.assertTrue(chest.getItem(0).is(Items.IRON_INGOT) && chest.getItem(0).getCount() == 2,
                        "The posed chest did not retain its original contents");
                chest.setItem(1, new ItemStack(Items.GOLD_INGOT, 5));
            });

            h.runAfterDelay(30, () -> {
                h.assertTrue(CreatureDisguise.isHeld(dinosaur) && f.level.getBlockState(pos).is(Blocks.CHEST),
                        "The chest stopped posing before the Reveal input");
                long revealPress = press(f, reveal, ActionTarget.EMPTY);
                h.runAfterDelay(8, () -> {
                    send(f, ClAbilityInputPacket.releaseHold(SPECIAL_KEY, revealPress));
                    h.assertTrue(dinosaur.isAlive() && !CreatureDisguise.isHeld(dinosaur)
                                    && !CreatureOrders.has(dinosaur, DinosaurOrders.POSE_AS_SOURCE.getId())
                                    && f.level.getBlockState(pos).isAir() && f.level.getBlockEntity(pos) == null,
                            "The held Reveal Variation did not take back the posed chest and free its dinosaur");
                    var data = dinosaur.getObjectSource().getCompound("Data");
                    var contents = NonNullList.withSize(27, ItemStack.EMPTY);
                    ContainerHelper.loadAllItems(data.getCompound("BlockEntity"), contents, f.level.registryAccess());
                    h.assertTrue(ObjectSources.state(f.level, data).is(Blocks.CHEST)
                                    && contents.get(0).is(Items.IRON_INGOT) && contents.get(0).getCount() == 2
                                    && contents.get(1).is(Items.GOLD_INGOT) && contents.get(1).getCount() == 5,
                            "Reveal did not recapture both original and newly added chest contents");
                    h.assertTrue(f.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).stream()
                                    .noneMatch(item -> item.getItem().is(Items.CHEST) || item.getItem().is(Items.IRON_INGOT)
                                            || item.getItem().is(Items.GOLD_INGOT)),
                            "Reveal dropped the source or duplicated its contents");
                    h.succeed();
                });
            });
        });
    }

    // An order aims within 32 blocks at size 1; the user's body size scales it.
    @GameTest(template = "empty", batch = "scary_order_aim_size", timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 40)
    public static void anOrderAimsByTheUsersBodySize(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "OrderAimSize");
            for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                f.owner.getAttribute(Attributes.SCALE).setBaseValue(size);
                boolean near = orderTakes(f, 27);
                boolean far = orderTakes(f, 38);
                h.assertTrue(near == (size >= 1.0D) && far == (size > 1.0D), "At size " + size
                        + " the order aimed at a cow 27 blocks up: " + near + ", 38 blocks up: " + far);
            }
            h.succeed();
        });
    }

    private static boolean orderTakes(Fixture f, double up) {
        var cow = EntityType.COW.create(f.level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(f.owner.getEyePosition().add(0, up, 0));
        f.helper.assertTrue(f.level.addFreshEntity(cow), "Could not add the aimed cow");
        ScaryMakeDinosaurGameTests.aim(f, cow.getBoundingBox().getCenter());
        boolean taken = OrderAim.entity(f.owner, LivingEntity.class::isInstance) == cow;
        cow.discard();
        return taken;
    }

    private static ScaryDinosaurEntity chestDinosaur(Fixture f, BlockPos pos) {
        var state = Blocks.CHEST.defaultBlockState();
        f.level.setBlockAndUpdate(pos, state);
        chestAt(f, pos).setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        var source = ObjectSources.captureBlock(f.level, pos, state);
        ObjectSources.removeBlock(f.level, pos, state);
        var dinosaur = ScaryMonstersAddon.DINOSAUR.get().create(f.level);
        f.helper.assertTrue(dinosaur != null, "Could not create the source dinosaur");
        dinosaur.initialize(ScaryDinosaurType.MEDIUM, DinosaurKinds.get(false, DinosaurKinds.id("table_ankylo")), 1, 1);
        dinosaur.setPos(Vec3.atBottomCenterOf(pos));
        dinosaur.setOwnerUuid(f.owner.getUUID());
        dinosaur.setObjectSource(ObjectSources.BLOCK, source);
        dinosaur.setSourceClasses(Set.of(SourceClass.CONTAINER));
        dinosaur.setNoAi(true);
        dinosaur.setNoGravity(true);
        f.helper.assertTrue(f.level.addFreshEntity(dinosaur), "Could not spawn the source dinosaur");
        return dinosaur;
    }

    private static ChestBlockEntity chestAt(Fixture f, BlockPos pos) {
        f.helper.assertTrue(f.level.getBlockEntity(pos) instanceof ChestBlockEntity, "No chest block entity at " + pos);
        return (ChestBlockEntity) f.level.getBlockEntity(pos);
    }

    private static long press(Fixture f, String name, ActionTarget aim) {
        // The hotbar modifier selects its bound ability before the client constructs the input packet.
        var ability = f.power.getAbility(name);
        f.helper.assertTrue(ability != null && ability.checkConditions(f.power).isPositive(),
                "Source slot ability was unavailable: " + name);
        long generation = f.owner.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get())
                .latestInputGeneration(SPECIAL_KEY) + 1;
        send(f, ClAbilityInputPacket.keyPress(SPECIAL_KEY, generation, f.owner,
                ability, ability, InputEventType.PRESS_HOLD, 0, aim, aim));
        var action = LivingComponentAction.getComponent(f.stand).getAction();
        f.helper.assertTrue(action != null && action.ability == ability && action.getPhase() == ActionPhase.BUTTON_CHARGE
                        && AbilityInput.isHeldByKey(f.owner, action),
                "The held packet did not start the registered " + name + " charge");
        return generation;
    }

    private static void send(Fixture f, ClAbilityInputPacket packet) {
        var handler = new ClAbilityInputPacket.Handler(packet.type().id());
        var context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
                    if (method.getName().equals("player")) return f.owner;
                    throw new UnsupportedOperationException(method.getName());
                });
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), f.level.registryAccess());
        try {
            handler.encode(packet, buffer);
            var decoded = handler.decode(buffer);
            f.helper.assertTrue(!buffer.isReadable(), "The source ability payload left unread bytes");
            handler.handle(decoded, context);
        } finally {
            buffer.release();
        }
    }
}
