package rotp.addons.scarymonsters.gametest;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.gametest.ScaryKindGameTests.Fixture;
import rotp.addons.scarymonsters.object.ObjectRules;
import rotp.addons.scarymonsters.skill.MakeTarget;
import rotp.addons.scarymonsters.skill.MakeDinosaurChannel;
import rotp.addons.scarymonsters.tool.DinosaurTools;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.ability.input.AbilityInput.InputEventType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryHeldChannelInputGameTests {
    private static final short KEY = 88;

    private ScaryHeldChannelInputGameTests() {}

    @GameTest(template = "empty", batch = "scary_held_channel_input",
            timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 100)
    public static void heldAbilityPacketsStartBothChannels(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture maker = new Fixture(h, "HoldMake");
            Fixture toolUser = new Fixture(h, "HoldTool");
            toolUser.owner.teleportTo(toolUser.origin.x + 5, toolUser.origin.y, toolUser.origin.z);

            var pig = maker.mob(EntityType.PIG, maker.at(0, 0, 2));
            pig.setHealth(4);
            ScaryMakeDinosaurGameTests.aim(maker, pig.getBoundingBox().getCenter());
            toolUser.owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));

            long makePress = press(h, maker, "make_dinosaur", new ActionTarget(pig));
            long toolPress = press(h, toolUser, "dinosaurize_tool", ActionTarget.EMPTY);

            h.runAfterDelay(2, () -> {
                var channel = MakeDinosaurChannel.active(maker.owner);
                var makePhase = actionPhase(maker);
                var toolPhase = actionPhase(toolUser);
                h.assertTrue(channel != null && makePhase == ActionPhase.PERFORM && toolPhase == ActionPhase.PERFORM,
                        "PRESS_HOLD reached PERFORM but did not start both channels: make=" + makePhase
                                + ", make channel=" + channel + ", tool=" + toolPhase);
            });

            h.runAfterDelay(50, () -> {
                h.assertTrue(pig.isRemoved(), "Held Make Dinosaur did not convert the pig");
                maker.dinosaurFrom(pig);
                h.assertTrue(DinosaurTools.isDinosaurized(toolUser.owner.getMainHandItem()),
                        "Held Dinosaurize Tool did not convert the iron sword");
                send(h, maker, ClAbilityInputPacket.releaseHold(KEY, makePress));
                send(h, toolUser, ClAbilityInputPacket.releaseHold(KEY, toolPress));
                LogUtils.getLogger().info("R773_SCARY_HELD_CHANNEL_INPUT_PASS: pig and iron sword converted");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_make_release_input",
            timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 80)
    public static void releasingMakeDinosaurCancelsTheHeldChannel(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "HoldRelease");
            var pig = f.mob(EntityType.PIG, f.at(0, 0, 2));
            pig.setHealth(4);
            ScaryMakeDinosaurGameTests.aim(f, pig.getBoundingBox().getCenter());
            float stamina = f.power.getStamina();
            long key = press(h, f, "make_dinosaur", new ActionTarget(pig));
            h.runAfterDelay(3, () -> {
                h.assertTrue(MakeDinosaurChannel.active(f.owner) != null, "Make Dinosaur release fixture never started");
                send(h, f, ClAbilityInputPacket.releaseHold(KEY, key));
                h.assertTrue(MakeDinosaurChannel.active(f.owner) == null,
                        "Releasing the Make Dinosaur input did not end its channel");
            });
            h.runAfterDelay(35, () -> {
                h.assertTrue(pig.isAlive() && f.dinosaurs().isEmpty() && f.power.getStamina() >= stamina,
                        "Released Make Dinosaur converted the pig or spent stamina");
                LogUtils.getLogger().info("SCARY_G5_MAKE_RELEASE_PASS");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_make_look_input",
            timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 80)
    public static void lookingAwayByPacketCancelsTheHeldChannel(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "HoldLookAway");
            var pig = f.mob(EntityType.PIG, f.at(0, 0, 2));
            pig.setHealth(4);
            ScaryMakeDinosaurGameTests.aim(f, pig.getBoundingBox().getCenter());

            acknowledgePlacement(f);

            long key = press(h, f, "make_dinosaur", new ActionTarget(pig));
            h.runAfterDelay(3, () -> {
                h.assertTrue(MakeDinosaurChannel.active(f.owner) != null, "Make Dinosaur look fixture never started");
                new ServerboundMovePlayerPacket.Rot(f.owner.getYRot(), -90.0F, f.owner.onGround()).handle(f.owner.connection);
                h.assertTrue(f.owner.getXRot() <= -89.0F, "The look packet did not reach the server player");
            });
            h.runAfterDelay(5, () -> {
                h.assertTrue(MakeDinosaurChannel.active(f.owner) == null,
                        "Make Dinosaur kept channeling after the server received a look away");
                send(h, f, ClAbilityInputPacket.releaseHold(KEY, key));
            });
            h.runAfterDelay(35, () -> {
                h.assertTrue(pig.isAlive() && f.dinosaurs().isEmpty(), "Looking away still converted the pig");
                LogUtils.getLogger().info("SCARY_G5_MAKE_LOOK_PASS");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_tool_slot_input",
            timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 80)
    public static void changingSelectedSlotByPacketCancelsDinosaurizeTool(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "HoldChangeSlot");
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            int originalSlot = f.owner.getInventory().selected;
            int unusedSlot = (originalSlot + 1) % 9;
            f.owner.setItemInHand(InteractionHand.MAIN_HAND, sword);
            long key = press(h, f, "dinosaurize_tool", ActionTarget.EMPTY);
            h.runAfterDelay(3, () -> {
                h.assertTrue(actionPhase(f) == ActionPhase.PERFORM, "Dinosaurize Tool slot fixture never started");
                new ServerboundSetCarriedItemPacket(unusedSlot).handle(f.owner.connection);
                h.assertTrue(f.owner.getInventory().selected == unusedSlot, "The hotbar packet did not change the selected slot");
            });
            h.runAfterDelay(30, () -> {
                h.assertTrue(!DinosaurTools.isDinosaurized(sword) && DinosaurTools.used(f.owner) == 0,
                        "Leaving the original hotbar slot still dinosaurized its iron sword");
                send(h, f, ClAbilityInputPacket.releaseHold(KEY, key));
                LogUtils.getLogger().info("SCARY_G5_TOOL_SLOT_PASS");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_make_move_input",
            timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 65)
    public static void movingByPacketInterruptsALargeChannel(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "HoldMove");
            var cow = f.mob(EntityType.COW, f.at(0, 0, 2));
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(120);
            cow.setHealth(20);
            ScaryMakeDinosaurGameTests.aim(f, cow.getBoundingBox().getCenter());
            acknowledgePlacement(f);
            long key = press(h, f, "make_dinosaur", new ActionTarget(cow));

            h.runAfterDelay(3, () -> {
                var current = MakeDinosaurChannel.active(f.owner);
                h.assertTrue(current != null && current.size() == ScaryDinosaurType.LARGE,
                        "Movement fixture did not start a large channel");
                double fromX = f.owner.getX();
                new ServerboundMovePlayerPacket.Pos(fromX + 0.4, f.owner.getY(), f.owner.getZ(), f.owner.onGround())
                        .handle(f.owner.connection);
                h.assertTrue(f.owner.getX() - fromX > 0.35, "The lateral movement packet did not move the player");
                h.assertTrue(ScaryMonstersService.aim(f.owner, 3.0D) instanceof MakeTarget.Creature target
                                && target.living() == cow,
                        "The movement fixture no longer aims at the large target");
            });
            h.runAfterDelay(5, () -> {
                h.assertTrue(MakeDinosaurChannel.active(f.owner) == null && cow.isAlive(),
                        "A large channel continued after the server received lateral movement");
                send(h, f, ClAbilityInputPacket.releaseHold(KEY, key));
                LogUtils.getLogger().info("SCARY_G5_MAKE_MOVE_PASS");
                h.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "scary_make_rare_input",
            timeoutTicks = GameTestChunkTickets.WAIT_TICKS + 65)
    public static void aHeldInputReportsTheSpecificPlacedBlockRefusal(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "HoldRefusal");
            BlockPos pos = BlockPos.containing(f.at(0, 0, 2));
            h.assertTrue(f.level.setBlockAndUpdate(pos, Blocks.BEACON.defaultBlockState()), "Could not place the rare source");
            ScaryMakeDinosaurGameTests.aim(f, Vec3.atCenterOf(pos));
            float stamina = f.power.getStamina();
            var seen = new java.util.ArrayList<String>();
            f.owner.observePackets(packet -> {
                if (packet instanceof ClientboundSystemChatPacket message && message.overlay()
                        && message.content().getContents() instanceof TranslatableContents contents) {
                    seen.add(contents.getKey());
                }
            });
            var aimed = f.owner.pick(3.0D, 1.0F, false);
            h.assertTrue(aimed instanceof BlockHitResult block && block.getBlockPos().equals(pos),
                    "The rare-block fixture did not actually aim at the beacon");
            long key = press(h, f, "make_dinosaur", ActionTarget.fromVanilla(aimed));

            h.runAfterDelay(4, () -> {
                f.owner.observePackets(null);
                h.assertTrue(seen.contains("scary_monsters.make_dinosaur.refused.forbidden_tag"),
                        "The beacon did not send its tag-specific refusal: " + seen);
                h.assertTrue(MakeDinosaurChannel.active(f.owner) == null && f.level.getBlockState(pos).is(Blocks.BEACON)
                                && f.power.getStamina() == stamina,
                        "Refusal began a channel, removed the block, or spent stamina");
                assertPlacedRefusal(h, f, pos, Blocks.BEDROCK, "UNBREAKABLE");
                assertPlacedRefusal(h, f, pos, Blocks.OBSIDIAN, "HIGH_BLAST_RESISTANCE");
                assertPlacedRefusal(h, f, pos, Blocks.ANCIENT_DEBRIS, "HIGH_BLAST_RESISTANCE");
                assertPlacedRefusal(h, f, pos, Blocks.DRAGON_EGG, "FORBIDDEN_TAG");
                assertPlacedRefusal(h, f, pos, Blocks.HEAVY_CORE, "HIGH_BLAST_RESISTANCE");
                assertPlacedRefusal(h, f, pos, Blocks.STRUCTURE_VOID, "RARITY");
                var configured = ScaryMonstersConfig.NEVER_DINOSAURIFY.get();
                try {
                    ScaryMonstersConfig.NEVER_DINOSAURIFY.set(List.of("minecraft:stone"));
                    assertPlacedRefusal(h, f, pos, Blocks.STONE, "CONFIG_BLACKLIST");
                }
                finally {
                    ScaryMonstersConfig.NEVER_DINOSAURIFY.set(configured);
                }
                send(h, f, ClAbilityInputPacket.releaseHold(KEY, key));
                LogUtils.getLogger().info("SCARY_G5_MAKE_REFUSAL_PASS");
                h.succeed();
            });
        });
    }

    private static void assertPlacedRefusal(GameTestHelper helper, Fixture fixture, BlockPos pos,
            net.minecraft.world.level.block.Block block, String expected) {
        ObjectRules.Refusal actual = ObjectRules.block(fixture.level, pos, block.defaultBlockState(), null);
        helper.assertTrue(actual.name().equals(expected), block + " was refused as " + actual + " instead of " + expected);
    }

    // The player sends movement after acknowledging its initial server teleport.
    private static void acknowledgePlacement(Fixture f) {
        AtomicInteger teleport = new AtomicInteger(-1);
        f.owner.observePackets(packet -> {
            if (packet instanceof ClientboundPlayerPositionPacket position) teleport.set(position.getId());
        });
        f.owner.connection.teleport(f.owner.getX(), f.owner.getY(), f.owner.getZ(), f.owner.getYRot(), f.owner.getXRot());
        f.owner.observePackets(null);
        f.helper.assertTrue(teleport.get() >= 0, "No teleport packet from the fixture player");
        new ServerboundAcceptTeleportationPacket(teleport.get()).handle(f.owner.connection);
    }

    private static long press(GameTestHelper helper, Fixture fixture, String name, ActionTarget target) {
        fixture.stand.summonLockTicks = 0;
        fixture.power.setResolveLevel(4);
        var ability = fixture.power.getAbility(name);
        helper.assertTrue(ability != null && ability.checkConditions(fixture.power).isPositive(),
                "Fixture ability unavailable: " + name);
        long generation = fixture.owner.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get())
                .latestInputGeneration(KEY) + 1;
        send(helper, fixture, ClAbilityInputPacket.keyPress(KEY, generation, fixture.owner,
                ability, ability, InputEventType.PRESS_HOLD, 0, target, target));
        helper.assertTrue(actionPhase(fixture) == ActionPhase.PERFORM,
                "Fixture PRESS_HOLD packet did not install the " + name + " action in PERFORM");
        return generation;
    }

    private static ActionPhase actionPhase(Fixture fixture) {
        var action = LivingComponentAction.getComponent(fixture.stand).getAction();
        return action == null ? null : action.getPhase();
    }

    // The fixture supplies the offline player, and the production handler decodes and validates the input.
    private static void send(GameTestHelper helper, Fixture fixture, ClAbilityInputPacket packet) {
        var handler = new ClAbilityInputPacket.Handler(packet.type().id());
        IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
                    if (method.getName().equals("player")) return fixture.owner;
                    throw new UnsupportedOperationException(method.getName());
                });
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            handler.encode(packet, buffer);
            handler.handle(handler.decode(buffer), context);
        } finally {
            buffer.release();
        }
    }
}
