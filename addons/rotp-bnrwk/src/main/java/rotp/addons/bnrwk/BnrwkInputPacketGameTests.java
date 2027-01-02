package rotp.addons.bnrwk;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.bnrwk.BnrwkAbility.Move;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.addons.bnrwk.network.UseKeyPayload;
import rotp.addons.bnrwk.network.UseKeyTracker;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.objects_mc.ContainerSlotInput;

/** Evidence pass 2 row NEW-BNRWK-2: X on Plant Bomb with the crosshair on a cow, through the client's input packet. */
@GameTestHolder(BnrwkAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BnrwkInputPacketGameTests {
    private static final short KEY = 7;

    private BnrwkInputPacketGameTests() {}

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 60)
    public static void plantBombKeyOnACowPinsTheCow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(base);
        Vec3 origin = new Vec3(chunk.getMiddleBlockX() + 0.5, base.getY() + 102, chunk.getMiddleBlockZ() + 0.5);
        ServerPlayer user = mockPlayer(helper, "BnrwkPacket");
        user.setNoGravity(true);
        user.teleportTo(level, origin.x, origin.y, origin.z, 0.0F, 0.0F);
        checkUseKeyContexts(helper, user);
        StandPower power = PowerClass.STAND.attachGet(user);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(BnrwkAddon.STAND.get())).applied(),
                "Could not grant the Stand");
        helper.assertTrue(BnrwkAddon.STAND.get().summon(user, power), "Could not summon the Stand");
        power.setStamina(power.getMaxStamina());
        Cow cow = EntityType.COW.create(level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.moveTo(origin.x, origin.y, origin.z + 2.5, 180.0F, 0.0F);
        level.addFreshEntity(cow);
        String[] pressed = { "no press" };
        helper.runAfterDelay(5, () -> {
            // the crosshair on the cow, as the player in the evidence pass held it
            user.lookAt(EntityAnchorArgument.Anchor.EYES, cow.getBoundingBox().getCenter());
            ActionTarget aim = new ActionTarget(cow);
            Ability plant = power.getAbility(Move.PLANT_BOMB.id);
            AbilityConditionCheck slot = resolve(power, plant);
            helper.assertTrue(slot != null && slot.ability == plant && slot.conditionCheck.isPositive(),
                    "The Plant Bomb slot is not usable: " + (slot == null ? "nothing" : slot.conditionCheck.getWarning()));
            long generation = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(KEY) + 1;
            handle(helper, user, ClAbilityInputPacket.keyPress(KEY, generation, user, plant, slot.ability,
                    AbilityInput.InputEventType.PRESS_CLICK, 0, aim, aim));
            pressed[0] = String.valueOf(power.getSummonedStandEntity() == null ? null
                    : power.getSummonedStandEntity().getCurStandAction());
            handle(helper, user, ClAbilityInputPacket.releaseHold(KEY, generation));
        });
        helper.runAfterDelay(12, () -> {
            List<ClockBombEntity> pins = level.getEntitiesOfClass(ClockBombEntity.class, new AABB(origin, origin).inflate(8, 4, 8));
            helper.assertTrue(pins.size() == 1 && pins.get(0).isAttachedTo(cow),
                    "Plant Bomb with the crosshair on the cow did not pin it: " + pins.size() + " pins, Stand at "
                            + (power.getSummonedStandEntity() == null ? "none"
                                    : power.getSummonedStandEntity().position().subtract(origin))
                            + ", stamina spent " + (power.getMaxStamina() - power.getStamina()) + ", action after the press " + pressed[0]);
            pins.forEach(ClockBombEntity::discard);
            cow.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 40)
    public static void itemBombKeyOverAnInventoryItemArmsThatItem(GameTestHelper helper) {
        ServerPlayer user = mockPlayer(helper, "BnrwkInventory");
        user.setGameMode(GameType.SURVIVAL);
        user.setNoGravity(true);
        StandPower power = PowerClass.STAND.attachGet(user);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(BnrwkAddon.STAND.get())).applied(),
                "Could not grant the Stand");
        power.setResolveLevel(Move.ITEM_BOMB.resolve);
        BnrwkGameTests.UNLOCKS.forceUnlock(power, Move.ITEM_BOMB.id);
        helper.assertTrue(BnrwkAddon.STAND.get().summon(user, power), "Could not summon the Stand");
        power.setStamina(power.getMaxStamina());
        Inventory inventory = user.getInventory();
        inventory.setItem(inventory.selected, new ItemStack(Items.DIRT));
        inventory.setItem(21, new ItemStack(Items.STICK));
        helper.runAfterDelay(5, () -> {
            Ability slotAbility = power.getAbility(Move.ITEM_BOMB.id);
            Ability inventoryBomb = power.getAbility(InventoryItemBombAbility.ID);
            AbilityConditionCheck onServer = resolve(power, slotAbility);
            helper.assertTrue(onServer != null && onServer.ability == slotAbility, "The server changed the Item Bomb slot itself");
            float before = power.getStamina();
            long generation = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(KEY) + 1;
            var menu = user.containerMenu;
            handle(helper, user, ClAbilityInputPacket.keyPress(KEY, generation, user, slotAbility, inventoryBomb,
                    AbilityInput.InputEventType.PRESS_CLICK, 0), extra -> InventoryItemBombAbility.writeSelection(
                            extra, new ContainerSlotInput(menu.containerId, 21), menu.getStateId()));
            ListTag pins = ArmedItems.getPins(inventory.getItem(21));
            helper.assertTrue(inventory.getItem(21).is(Items.STICK) && pins != null && pins.size() == 1
                    && !ArmedItems.isArmed(user.getMainHandItem()), "The key armed the wrong item: " + inventory.getItem(21));
            helper.assertTrue(Math.abs(before - Move.ITEM_BOMB.stamina - power.getStamina()) < 0.01F,
                    "The key took " + (before - power.getStamina()) + " stamina");
            helper.assertTrue(power.getAbilityCooldown(InventoryItemBombAbility.ID) == Move.ITEM_BOMB.cooldown
                    && power.getAbilityCooldown(Move.ITEM_BOMB.id) == 0, "The cooldown went to the wrong move");
            helper.succeed();
        });
    }

    /** R778 #992: the clockwork is wound up as the whole Stand comes, not with each blow of the arms' mode. */
    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, batch = "bnrwk_arms_mode", timeoutTicks = 40)
    public static void theArmsOfTheModeComeWithoutTheClockwork(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer user = mockPlayer(helper, "BnrwkArms");
        user.setGameMode(GameType.SURVIVAL);
        user.setNoGravity(true);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
        user.teleportTo(level, at.x, at.y, at.z, 0.0F, 0.0F);
        StandPower power = PowerClass.STAND.attachGet(user);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(BnrwkAddon.STAND.get())).applied(),
                "Could not grant the Stand");
        power.setStamina(power.getMaxStamina());
        int[] heard = { 0 };
        Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            if (event.getLevel() == level && event.getSound() != null && event.getSound().value() == BnrwkAddon.SUMMON.get()
                    && event.getPosition().distanceToSqr(at) < 16.0) heard[0]++;
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayLevelSoundEvent.AtPosition.class, listener);
        try {
            Ability punch = power.getAbility(BnrwkAddon.PUNCH);
            long generation = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(KEY) + 1;
            handle(helper, user, ClAbilityInputPacket.keyPress(KEY, generation, user, punch, punch,
                    AbilityInput.InputEventType.PRESS_CLICK, 0, ActionTarget.EMPTY, ActionTarget.EMPTY, true));
            handle(helper, user, ClAbilityInputPacket.releaseHold(KEY, generation));
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null && stand.isArmsOfMode(), "Setup: no arms struck, but " + stand);
            helper.assertTrue(heard[0] == 0, "The arms of the mode came with the clockwork");
            BnrwkAddon.STAND.get().onUserSummonCommand(user, power);
            helper.assertTrue(power.getSummonedStandEntity() == stand && !stand.isArmsOnlyMode(), "Setup: the whole Stand did not come");
            helper.assertTrue(heard[0] == 1, "The whole Stand came to its arms with the clockwork " + heard[0] + " times");
            BnrwkAddon.STAND.get().forceUnsummon(user, power);
            helper.assertTrue(BnrwkAddon.STAND.get().summon(user, power) && heard[0] == 2,
                    "A plain summon was heard " + (heard[0] - 1) + " times");
        }
        finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        helper.succeed();
    }

    private static void checkUseKeyContexts(GameTestHelper helper, ServerPlayer user) {
        useKey(user, true);
        helper.assertTrue(!UseKeyTracker.isDown(user), "Unrelated use-key press reached the pin tracker");
        ClockBombEntity pin = new ClockBombEntity(helper.getLevel());
        pin.stickAt(user.position().add(0, 1, 2), Direction.UP);
        helper.assertTrue(helper.getLevel().addFreshEntity(pin), "Could not add the use-key fixture pin");
        try {
            useKey(user, true);
            helper.assertTrue(UseKeyTracker.isDown(user), "A first press near the pin was rejected before interaction");
            pin.interact(user, InteractionHand.MAIN_HAND);
            pin.stickAt(user.position().add(0, 1, 8), Direction.UP);
            useKey(user, true);
            helper.assertTrue(UseKeyTracker.isDown(user), "The holder lost use-key tracking beyond interaction reach");
        }
        finally {
            pin.discard();
            useKey(user, false);
        }
        helper.assertTrue(!UseKeyTracker.isDown(user), "Use-key release was ignored after the pin disappeared");

        ClockBombEntity attached = new ClockBombEntity(helper.getLevel());
        attached.attachTo(user, user.getBoundingBox().getCenter(), Direction.UP);
        helper.assertTrue(helper.getLevel().addFreshEntity(attached), "Could not add the carrier fixture pin");
        try {
            user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK));
            useKey(user, true);
            helper.assertTrue(UseKeyTracker.isDown(user), "An attached pin could not track a held use key");
            attached.tick();
            helper.assertTrue(!attached.isHeld(), "An occupied offhand paused an attached pin");
            user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            attached.tick();
            helper.assertTrue(attached.isHeld(), "Emptying both hands did not pause an attached pin during the hold");
            user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            attached.tick();
            helper.assertTrue(!attached.isHeld(), "An occupied main hand did not resume the attached fuse");
        }
        finally {
            attached.discard();
            user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            useKey(user, false);
        }

        ItemStack armed = new ItemStack(Items.STICK);
        ListTag pins = new ListTag();
        CompoundTag record = new CompoundTag();
        record.putLong("Detonate", helper.getLevel().getGameTime() + 100);
        pins.add(record);
        ArmedItems.setPins(armed, pins);
        int nextSlot = (user.getInventory().selected + 1) % Inventory.getSelectionSize();
        try {
            user.getInventory().setItem(nextSlot, armed);
            useKey(user, true);
            helper.assertTrue(UseKeyTracker.isDown(user), "Use-key press was lost ahead of the carried-slot packet");
            user.getInventory().setItem(nextSlot, ItemStack.EMPTY);
            user.setItemInHand(InteractionHand.OFF_HAND, armed);
            useKey(user, true);
            helper.assertTrue(UseKeyTracker.isDown(user), "Armed offhand use-key press was rejected");
            user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            useKey(user, false);
            helper.assertTrue(!UseKeyTracker.isDown(user), "Release after the last armed stack was removed was ignored");
        }
        finally {
            user.getInventory().setItem(nextSlot, ItemStack.EMPTY);
            user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            useKey(user, false);
        }
    }

    private static void useKey(ServerPlayer player, boolean down) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            UseKeyPayload.STREAM_CODEC.encode(buffer, new UseKeyPayload(down));
            UseKeyPayload.handle(UseKeyPayload.STREAM_CODEC.decode(buffer), payloadContext(player));
        }
        finally {
            buffer.release();
        }
    }

    private static AbilityConditionCheck resolve(StandPower power, Ability ability) {
        try {
            Field cached = Power.class.getDeclaredField("cachedMovesThisTick");
            cached.setAccessible(true);
            cached.setBoolean(power, false);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Power.cachedMovesThisTick is not reachable", e);
        }
        return power.updateAvailableMoves().getContextVariationContainer(ability);
    }

    // the press through the packet's codec and the server's handler, as lane BTD's BitesTheDustSafetyGameTests does
    private static void handle(GameTestHelper helper, ServerPlayer player, ClAbilityInputPacket sent) {
        handle(helper, player, sent, extra -> {});
    }

    // the extra input stands last in the packet; what a client's screen would write there comes from extraInput
    private static void handle(GameTestHelper helper, ServerPlayer player, ClAbilityInputPacket sent,
            Consumer<FriendlyByteBuf> extraInput) {
        Field typeField;
        Object registeredType;
        try {
            typeField = ClAbilityInputPacket.class.getDeclaredField("type");
            typeField.setAccessible(true);
            registeredType = typeField.get(null);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("fixture: cannot read the packet type", e);
        }
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            ClAbilityInputPacket.Handler handler = new ClAbilityInputPacket.Handler(JojoMod.resLoc("clkey"));
            handler.encode(sent, buf);
            extraInput.accept(buf);
            handler.handle(handler.decode(buf), payloadContext(player));
        }
        finally {
            buf.release();
            try {
                typeField.set(null, registeredType);
            }
            catch (ReflectiveOperationException e) {
                throw new IllegalStateException("fixture: cannot restore the packet type", e);
            }
        }
    }

    private static IPayloadContext payloadContext(ServerPlayer player) {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
                    if (method.getName().equals("player")) {
                        return player;
                    }
                    throw new UnsupportedOperationException("fixture: the handler asked for " + method.getName());
                });
    }

    static ServerPlayer mockPlayer(GameTestHelper helper, String name) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), profile,
                cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        helper.testInfo.addListener(new GameTestListener() {
            private void exit() {
                if (!player.hasDisconnected() && player.connection != null) {
                    player.connection.disconnect(Component.literal("BNRWK packet test complete"));
                }
            }
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { exit(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { exit(); }
            @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) { exit(); }
        });
        return player;
    }
}
