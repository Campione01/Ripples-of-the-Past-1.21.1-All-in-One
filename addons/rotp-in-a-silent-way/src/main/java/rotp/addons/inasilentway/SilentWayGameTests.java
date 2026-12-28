package rotp.addons.inasilentway;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.strike.Stroke;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputKey;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.itemtracking.ItemTracking;
import rotp.core.subsystems.itemtracking.KnownItemState;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.objects_mc.ContainerSlotInput;

@GameTestHolder(InASilentWayAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SilentWayGameTests {
    private SilentWayGameTests() {}

    private record Scene(Cow user, StandPower power, StandEntity stand) {
        EntityActionInstance action(String name) {
            EntityActionType type = (EntityActionType) power.getAbility(name);
            return type.initActionOnAbilityUse(user.level(), user, stand, null);
        }

        void perform(String name) {
            EntityActionInstance action = action(name);
            LivingComponentAction.getComponent(stand).setAction(action, user, SyncType.NO_SYNC);
            action.actionPerformStart();
        }
    }

    // GameTestHelper measures from the structure block. The template's stone floor is one block above it.
    private static final int FLOOR = 1;

    private static Scene scene(GameTestHelper helper) {
        Cow owner = helper.spawnWithNoFreeWill(EntityType.COW, 2, FLOOR + 1, 2);
        StandPower power = PowerClass.STAND.attachGet(owner);
        power.setStand(InASilentWayAddon.STAND.get());
        power.skipProgression();
        power.setStamina(power.getMaxStamina());
        helper.assertTrue(InASilentWayAddon.STAND.get().summon(owner, power), "Stand failed to summon");
        return new Scene(owner, power, power.getSummonedStandEntity());
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void summonAndGuard(GameTestHelper helper) {
        Scene s = scene(helper);
        helper.assertTrue(s.stand.getUser() == s.user && s.power.isLeapUnlocked(), "Body or leap missing");
        for (String key : new String[] {"punch", "punch2", "punch3", "punch4", "barrage", "heavy_punch",
                "heavy_charged", "guard", "wae_screen", "wae_inventory", "wae_offhand", "wae_delete_sounds",
                "detonate", "sound_leap", "whoosh_deflect", "whoosh_platform", "sound_homunculus"}) {
            helper.assertTrue(s.power.getAbility(key) != null, "Missing move " + key);
        }
        LivingComponentAction.getComponent(s.stand).setAction(s.action("guard"), s.user, SyncType.NO_SYNC);
        helper.assertTrue(s.stand.isStandBlocking(), "RMB hold must enter the shared guard");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void distinctSkillsHaveDirectHotbarSlots(GameTestHelper helper) {
        var group = InASilentWayAddon.STAND.get().makeDefaultControlSchemeTemplate().defaultGroup;
        var bar = group.hotbars.getFirst();
        String[] moves = {"wae_screen", "sound_homunculus", "whoosh_platform", "wae_delete_sounds",
                "whoosh_deflect", "wae_offhand", "sound_leap", "detonate"};
        for (int i = 0; i < moves.length; i++) {
            var slot = bar.slots.get(i);
            helper.assertTrue(moves[i].equals(slot.get(null).get(InputMethod.CLICK))
                    && !slot.containsKey(InputKey.Modifier.SHIFT), "Expected a direct skill in slot " + (i + 1));
        }
        var heavy = group.separateBinds.get("heavy_punch");
        var guard = group.separateBinds.get("guard");
        helper.assertTrue(heavy.getFirst() == InputMethod.CLICK && heavy.getSecond() == InputKey.RMB
                && guard.getFirst() == InputMethod.HOLD && guard.getSecond() == InputKey.RMB
                && !group.separateBinds.containsKey("whoosh_deflect"), "Right click and hold must stay heavy and guard");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void selectAndLeap(GameTestHelper helper) {
        Scene s = scene(helper);
        SoundBank bank = SoundBank.get(s.user);
        for (SoundKind kind : SoundKind.values()) {
            bank.select(kind);
            helper.assertTrue(!bank.has(kind) && bank.selected() == SoundKind.NONE,
                    "A new library must start locked, including " + kind);
        }
        helper.assertTrue(!s.power.getAbility("sound_leap").checkSpecificConditions(s.power).isPositive(),
                "Leap requires an actual WHOOSH harvest");
        SoundCapture.weapon(s.user, new ItemStack(Items.IRON_SWORD));
        s.perform("wae_screen");
        helper.assertTrue(bank.selected() == SoundKind.CUT, "Cycle must pick the first learned sound");
        bank.select(SoundKind.BURN);
        helper.assertTrue(bank.selected() == SoundKind.CUT, "A locked sound replaced the selection");
        helper.getLevel().playSound(null, s.user.blockPosition(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP,
                s.user.getSoundSource(), 1F, 1F);
        helper.assertTrue(bank.has(SoundKind.WHOOSH), "The sweep must teach WHOOSH");
        s.user.setYRot(0);
        s.perform("sound_leap");
        helper.assertTrue(Math.abs(s.user.getDeltaMovement().z - 1.3) < 0.001
                && s.user.getDeltaMovement().y > 0.8, "Leap lost its forward or upward impulse");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void punchWritesTouchTrap(GameTestHelper helper) {
        Scene s = scene(helper);
        SoundBank.get(s.user).harvest(SoundKind.CUT);
        SoundBank.get(s.user).select(SoundKind.CUT);
        BlockPos floor = helper.absolutePos(new BlockPos(9, FLOOR, 9));
        SoundMelee.Punch.Strike punch = (SoundMelee.Punch.Strike) s.action("punch");
        punch.hitBlock(new ActionTarget(floor, Direction.UP), helper.getLevel(), s.stand);
        helper.assertTrue(SoundTraps.loaded(s.user).size() == 1 && !SoundTraps.onBlock(s.user, floor.east()),
                "Punch must imprint once and start the 30 tick placement cooldown");
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 9, FLOOR + 1, 9);
        Cow bystander = helper.spawnWithNoFreeWill(EntityType.COW, 11, FLOOR + 1, 9);
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(target.getHealth() < target.getMaxHealth() && bystander.getHealth() == bystander.getMaxHealth(),
                    "A surface must strike on contact only");
            s.perform("wae_delete_sounds");
            helper.assertTrue(SoundTraps.loaded(s.user).isEmpty(), "Clear left a live mark");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void barrageCarrierAndRemoteRelease(GameTestHelper helper) {
        Scene s = scene(helper);
        SoundBank bank = SoundBank.get(s.user);
        bank.harvest(SoundKind.BURN);
        bank.select(SoundKind.BURN);
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 7, FLOOR + 1, 7);
        SoundMelee.Barrage.Flurry barrage = (SoundMelee.Barrage.Flurry) s.action("barrage");
        barrage.hitEntity(new ActionTarget(host), helper.getLevel(), s.stand);
        helper.assertTrue(SoundTraps.carrier(host) != null && host.getHealth() == host.getMaxHealth()
                && bank.has(SoundKind.BURN), "The first flurry impact must imprint in place of damage");
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 9, FLOOR + 1, 7);
        float before = s.power.getStamina();
        target.hurt(host.damageSources().mobAttack(host), 1);
        helper.assertTrue(target.isOnFire() && bank.has(SoundKind.BURN)
                && (s.power.isStaminaInfinite() || Math.abs(before - s.power.getStamina()
                        - s.power.getStaminaCostShare(20)) < 0.001F),
                "A carrier must pay the BURN price and keep the learned sound");
        s.perform("detonate");
        helper.assertTrue(host.isOnFire() && SoundTraps.carrier(host) == null, "Remote release did not spend the mark");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1, timeoutTicks = 210)
    public static void sixStampsExpireAndFreeCapacity(GameTestHelper helper) {
        Scene s = scene(helper);
        SoundBank.get(s.user).harvest(SoundKind.WHOOSH);
        SoundBank.get(s.user).select(SoundKind.WHOOSH);
        BlockPos start = helper.absolutePos(new BlockPos(5, FLOOR, 10));
        for (int i = 0; i < 6; i++) {
            BlockPos block = start.east(i);
            helper.runAfterDelay(1 + 30 * i, () ->
                    helper.assertTrue(SoundTraps.onBlock(s.user, block), "Slot did not open on time"));
        }
        helper.runAfterDelay(182, () -> {
            helper.assertTrue(!SoundTraps.onBlock(s.user, start.west()), "A seventh trap was accepted");
            var mark = SoundTraps.loaded(s.user).getFirst();
            helper.assertTrue(mark.expires - mark.tickCount <= s.user.level().getGameTime() + 2400
                    && mark.expires > s.user.level().getGameTime() + 2200, "Trap lifetime must be two minutes");
            mark.expires = s.user.level().getGameTime();
            helper.runAfterDelay(2, () -> {
                helper.assertTrue(SoundTraps.onBlock(s.user, start.west()), "Expired trap still occupies a slot");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void inventorySlotAndCleanup(GameTestHelper helper) {
        Player user = helper.makeMockPlayer(GameType.SURVIVAL);
        PowerClass.STAND.attachGet(user).setStand(InASilentWayAddon.STAND.get());
        SoundBank.get(user).harvest(SoundKind.CUT);
        SoundBank.get(user).select(SoundKind.CUT);
        ItemStack chosen = new ItemStack(Items.IRON_AXE);
        user.getInventory().setItem(9, chosen);
        user.getInventory().setItem(10, new ItemStack(Items.BREAD));
        helper.assertTrue(!SoundTraps.inventory(user, new ContainerSlotInput(7, 9)),
                "A stale container must not stamp anything");
        helper.assertTrue(SoundTraps.inventory(user, new ContainerSlotInput(0, 9))
                && ItemTracking.isProbablyTracked(chosen)
                && !ItemTracking.isProbablyTracked(user.getInventory().getItem(10)), "Wrong item imbued");
        SoundTraps.clear(user);
        helper.assertTrue(!ItemTracking.isProbablyTracked(chosen), "Clear left an item tracker");
        helper.succeed();
    }

    // The special key over an item imbues it with any move of the row selected. First at once, held on a slot that also has
    // a held move; then behind a busy body, where the waiting press must not become the selected leap.
    @GameTest(template = "empty", setupTicks = 1, timeoutTicks = 140)
    public static void theSpecialKeyOverAnItemImbuesWhateverIsSelected(GameTestHelper helper) {
        ServerPlayer user = traveller(helper);
        user.setNoGravity(true);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(InASilentWayAddon.STAND.get());
        power.skipProgression();
        power.setStamina(power.getMaxStamina());
        SoundBank.get(user).harvest(SoundKind.WHOOSH);
        SoundBank.get(user).harvest(SoundKind.CUT);
        SoundBank.get(user).select(SoundKind.CUT);
        helper.assertTrue(InASilentWayAddon.STAND.get().summon(user, power), "Stand failed to summon");
        ItemStack stack = new ItemStack(Items.STONE, 3);
        ItemStack axe = new ItemStack(Items.IRON_AXE);
        user.getInventory().setItem(20, stack);
        user.getInventory().setItem(21, axe);
        helper.runAfterDelay(5, () -> {
            press(helper, user, power, "whoosh_platform", "wae_inventory", AbilityInput.InputEventType.PRESS_HOLD,
                    new ContainerSlotInput(user.containerMenu.containerId, 20));
        });
        helper.runAfterDelay(30, () -> {
            AbilityInput.keyRelease(PRESSED_KEY, user);
            helper.assertTrue(stack.getCount() == 2 && SoundTraps.loaded(user).size() == 1
                    && power.getAbilityCooldown("whoosh_platform") == 0, "One held press must imbue one item and form no platform");
        });
        helper.runAfterDelay(50, () -> {
            press(helper, user, power, "wae_delete_sounds", "wae_delete_sounds", null);
            press(helper, user, power, "sound_leap", "wae_inventory", new ContainerSlotInput(user.containerMenu.containerId, 21));
            helper.assertTrue(!ItemTracking.isProbablyTracked(axe), "Fixture: the second press did not have to wait");
        });
        helper.runAfterDelay(110, () -> {
            try {
                helper.assertTrue(ItemTracking.isProbablyTracked(axe) && SoundTraps.loaded(user).size() == 1,
                        "The waiting press did not imbue the item under the mouse");
                helper.assertTrue(user.getDeltaMovement().y < 0.1 && power.getAbilityCooldown("sound_leap") == 0,
                        "The waiting press leapt");
            } finally {
                SoundTraps.clear(user);
                power.getPowerType().forceUnsummon(user, power);
                helper.getLevel().removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            }
            helper.succeed();
        });
    }

    // Imbue Item in the skill row, pressed over an item of the inventory while the body is still busy: the waiting press
    // must keep the item it was made over.
    @GameTest(template = "empty", setupTicks = 1, timeoutTicks = 80)
    public static void theRowsImbueOverAnInventoryItemStampsThatItem(GameTestHelper helper) {
        ServerPlayer user = traveller(helper);
        user.setNoGravity(true);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(InASilentWayAddon.STAND.get());
        power.skipProgression();
        power.setStamina(power.getMaxStamina());
        SoundBank.get(user).harvest(SoundKind.CUT);
        SoundBank.get(user).select(SoundKind.CUT);
        helper.assertTrue(InASilentWayAddon.STAND.get().summon(user, power), "Stand failed to summon");
        ItemStack chosen = new ItemStack(Items.IRON_AXE);
        ItemStack held = new ItemStack(Items.IRON_SWORD);
        user.getInventory().setItem(20, chosen);
        user.setItemInHand(InteractionHand.OFF_HAND, held);
        helper.runAfterDelay(5, () -> {
            press(helper, user, power, "wae_delete_sounds", "wae_delete_sounds", null);
            press(helper, user, power, "wae_offhand", "wae_inventory", new ContainerSlotInput(user.containerMenu.containerId, 20));
            helper.assertTrue(!ItemTracking.isProbablyTracked(chosen), "Fixture: the second press did not have to wait");
        });
        helper.runAfterDelay(60, () -> {
            try {
                helper.assertTrue(ItemTracking.isProbablyTracked(chosen) && !ItemTracking.isProbablyTracked(held)
                        && SoundTraps.loaded(user).size() == 1, "The press did not stamp the item under the mouse");
            } finally {
                SoundTraps.clear(user);
                power.getPowerType().forceUnsummon(user, power);
                helper.getLevel().removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            }
            helper.succeed();
        });
    }

    // the press as the client sends it, through the packet's codec and the server's handler; the hovered slot stands last
    private static void press(GameTestHelper helper, ServerPlayer user, StandPower power, String slotMove, String chosenMove,
            ContainerSlotInput hovered) {
        press(helper, user, power, slotMove, chosenMove, AbilityInput.InputEventType.PRESS_CLICK, hovered);
    }

    private static final short PRESSED_KEY = 1;

    private static void press(GameTestHelper helper, ServerPlayer user, StandPower power, String slotMove, String chosenMove,
            AbilityInput.InputEventType how, ContainerSlotInput hovered) {
        long generation = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(PRESSED_KEY) + 1;
        var sent = ClAbilityInputPacket.keyPress(PRESSED_KEY, generation, user, power.getAbility(slotMove),
                power.getAbility(chosenMove), how, 0);
        var context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[] {IPayloadContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("player")) return user;
                    throw new UnsupportedOperationException("fixture: the handler asked for " + method.getName());
                });
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            Field type = ClAbilityInputPacket.class.getDeclaredField("type");
            type.setAccessible(true);
            Object registered = type.get(null);
            try {
                var handler = new ClAbilityInputPacket.Handler(JojoMod.resLoc("clkey"));
                handler.encode(sent, buf);
                if (hovered != null) {
                    buf.writeBoolean(true);
                    ContainerSlotInput.STREAM_CODEC.encode(buf, hovered);
                }
                handler.handle(handler.decode(buf), context);
            } finally {
                type.set(null, registered);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("fixture: cannot reach the packet type", e);
        } finally {
            buf.release();
        }
    }

    // R775 review ISW p1 1: imbuing one of a stack moves it to the inventory without the slot's take, so a crafting or
    // trading result gave its product while the grid kept the inputs.
    @GameTest(template = "empty", setupTicks = 1)
    public static void aResultSlotIsNotImbued(GameTestHelper helper) {
        Player user = helper.makeMockPlayer(GameType.SURVIVAL);
        PowerClass.STAND.attachGet(user).setStand(InASilentWayAddon.STAND.get());
        SoundBank.get(user).harvest(SoundKind.CUT);
        SoundBank.get(user).select(SoundKind.CUT);
        user.inventoryMenu.getSlot(0).set(new ItemStack(Items.OAK_PLANKS, 4));
        helper.assertTrue(!SoundTraps.inventory(user, new ContainerSlotInput(0, 0))
                && user.inventoryMenu.getSlot(0).getItem().getCount() == 4
                && user.getInventory().countItem(Items.OAK_PLANKS) == 0,
                "A crafting result gave a plank its inputs did not pay for");
        user.getInventory().setItem(9, new ItemStack(Items.OAK_PLANKS, 4));
        helper.assertTrue(SoundTraps.inventory(user, new ContainerSlotInput(0, 9)),
                "A stack in the inventory must still take a sound");
        SoundTraps.clear(user);
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void offhandSplitAndPlacement(GameTestHelper helper) {
        Scene s = scene(helper);
        s.user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 3));
        SoundBank.get(s.user).harvest(SoundKind.CUT);
        SoundBank.get(s.user).select(SoundKind.CUT);
        s.perform("wae_offhand");
        helper.assertTrue(s.user.getMainHandItem().getCount() == 2 && s.user.getOffhandItem().getCount() == 1
                && ItemTracking.isProbablyTracked(s.user.getOffhandItem()), "Imbuing one item must preserve the stack");
        SoundMark mark = SoundTraps.loaded(s.user).getFirst();
        BlockPos floor = helper.absolutePos(new BlockPos(9, FLOOR, 9));
        SoundTraps.transfer(mark, floor);
        helper.assertTrue(mark.tracker == null && floor.equals(mark.block)
                && !ItemTracking.isProbablyTracked(s.user.getOffhandItem()), "Placement must transfer the same stamp");
        helper.succeed();
    }

    // R775 review ISW p1 2: a block placed from the main hand took the stamp of the same item in the off hand.
    @GameTest(template = "empty", setupTicks = 1)
    public static void aBlockFromTheOtherHandLeavesTheStamp(GameTestHelper helper) {
        ServerPlayer user = stamper(helper, new ItemStack(Items.STONE, 3));
        try {
            SoundMark mark = SoundTraps.loaded(user).getFirst();
            place(helper, user, helper.absolutePos(new BlockPos(9, FLOOR + 1, 9)), Blocks.STONE.defaultBlockState());
            helper.assertTrue(mark.tracker != null && mark.block == null && ItemTracking.isProbablyTracked(user.getOffhandItem()),
                    "A block placed from the main hand took the off hand's stamp");
        } finally {
            SoundTraps.clear(user);
            helper.getLevel().removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        }
        helper.succeed();
    }

    // R775 review ISW p1 N1: a torch set against a wall becomes a wall torch, not the torch item's own block.
    @GameTest(template = "empty", setupTicks = 1)
    public static void aWallTorchKeepsItsTorchStamp(GameTestHelper helper) {
        ServerPlayer user = stamper(helper, new ItemStack(Items.TORCH));
        try {
            helper.assertTrue(user.getMainHandItem().isEmpty(), "Fixture: the torch stayed in the main hand");
            SoundMark mark = SoundTraps.loaded(user).getFirst();
            BlockPos pos = helper.absolutePos(new BlockPos(9, FLOOR + 1, 9));
            helper.getLevel().setBlockAndUpdate(pos.south(), Blocks.STONE.defaultBlockState());
            place(helper, user, pos, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.NORTH));
            helper.assertTrue(mark.tracker == null && pos.equals(mark.block), "A wall torch lost its torch's stamp");
        } finally {
            SoundTraps.clear(user);
            helper.getLevel().removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void expiryWithoutTheCasterReleasesTheBodyAndItem(GameTestHelper helper) {
        ServerPlayer user = stamper(helper, new ItemStack(Items.IRON_AXE));
        SoundMark held = SoundTraps.loaded(user).getFirst();
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 8, FLOOR + 1, 8);
        user.getData(SoundBank.TRAPS).putLong("next", 0);
        helper.assertTrue(SoundTraps.onBody(user, host), "Fixture: the carrier did not take the stamp");
        SoundMark body = SoundTraps.carrier(host);
        helper.getLevel().removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        try {
            helper.assertTrue(body != null && body.user() == null && held.user() == null,
                    "Fixture: both marks must outlive the caster's departure");
            body.expires = held.expires = helper.getLevel().getGameTime();
            body.tick();
            held.tick();
            helper.assertTrue(!body.isAlive() && !host.getPersistentData().hasUUID(SoundTraps.CONTEXT),
                    "The absent caster's expired mark still owns the body");
            helper.assertTrue(!held.isAlive() && ItemTracking.getItemTracker(held.tracker, helper.getLevel()) == null,
                    "The absent caster's expired mark left a tracker");
        } finally {
            SoundTraps.clear(user);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void aStampFacesTheWallOrCeiling(GameTestHelper helper) {
        ServerPlayer user = stamper(helper, new ItemStack(Items.STONE));
        try {
            BlockPos wall = helper.absolutePos(new BlockPos(8, FLOOR + 2, 8));
            helper.getLevel().setBlockAndUpdate(wall.south(), Blocks.STONE.defaultBlockState());
            var hit = new BlockHitResult(Vec3.atCenterOf(wall).add(0, 0, 0.5), Direction.NORTH, wall.south(), false);
            var use = new UseOnContext(user, InteractionHand.OFF_HAND, hit);
            NeoForge.EVENT_BUS.post(new UseItemOnBlockEvent(use, UseItemOnBlockEvent.UsePhase.ITEM_AFTER_BLOCK));
            place(helper, user, wall, Blocks.STONE.defaultBlockState());
            SoundMark transferred = SoundTraps.loaded(user).getFirst();
            // MarkRenderer draws the middle of the letter a quarter block above its position.
            helper.assertTrue(transferred.face == Direction.NORTH && wall.equals(transferred.block)
                    && transferred.position().add(0, 0.25, 0).distanceTo(Vec3.atCenterOf(wall).add(0, 0, -0.75)) < 0.001,
                    "Placing a CUT stamp on a wall buried the letter above the block");
            user.getData(SoundBank.TRAPS).putLong("next", 0);
            BlockPos ceiling = wall.east(2);
            helper.getLevel().setBlockAndUpdate(ceiling, Blocks.STONE.defaultBlockState());
            helper.assertTrue(SoundTraps.onBlock(user, ceiling, Direction.DOWN), "Fixture: ceiling stamp failed");
            SoundMark struck = SoundTraps.loaded(user).stream().filter(m -> ceiling.equals(m.block)).findFirst().orElseThrow();
            helper.assertTrue(struck.position().add(0, 0.25, 0).distanceTo(Vec3.atCenterOf(ceiling).add(0, -0.75, 0)) < 0.001,
                    "The letter on a ceiling must hang below it");
        } finally {
            SoundTraps.clear(user);
            helper.getLevel().removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void aSlabOnlyStrikesOnItsSolidHalf(GameTestHelper helper) {
        Scene s = scene(helper);
        SoundBank.get(s.user).harvest(SoundKind.CUT);
        SoundBank.get(s.user).select(SoundKind.CUT);
        BlockPos slab = helper.absolutePos(new BlockPos(8, FLOOR, 8));
        helper.getLevel().setBlockAndUpdate(slab, Blocks.STONE_SLAB.defaultBlockState());
        helper.assertTrue(SoundTraps.onBlock(s.user, slab), "Fixture: slab stamp failed");
        SoundMark mark = SoundTraps.loaded(s.user).getFirst();
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 8, FLOOR + 1, 8);
        target.setPos(Vec3.atBottomCenterOf(slab.above()));
        mark.tick();
        helper.assertTrue(target.getHealth() == target.getMaxHealth(), "Air above a slab fired its stamp");
        target.setPos(Vec3.atCenterOf(slab));
        mark.tick();
        helper.assertTrue(target.getHealth() < target.getMaxHealth() && mark.isAlive(),
                "Actual slab contact must release the sound and keep the surface stamp");
        SoundTraps.clear(s.user);
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void aCreatureCanPlaceItsStampedItem(GameTestHelper helper) {
        Scene s = scene(helper);
        SoundBank.get(s.user).harvest(SoundKind.CUT);
        SoundBank.get(s.user).select(SoundKind.CUT);
        s.user.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STONE));
        s.perform("wae_offhand");
        try {
            SoundMark mark = SoundTraps.loaded(s.user).getFirst();
            UUID tracker = mark.tracker;
            BlockPos pos = helper.absolutePos(new BlockPos(8, FLOOR + 1, 8));
            place(helper, s.user, pos, Blocks.STONE.defaultBlockState());
            helper.assertTrue(tracker != null && pos.equals(mark.block) && mark.tracker == null
                    && SoundTraps.findItem(helper.getLevel(), tracker) == null,
                    "The creature's stamp must move from the item to its block");
        } finally {
            SoundTraps.clear(s.user);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void aDroppedItemSpendsItsStampOnContact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer user = stamper(helper, new ItemStack(Items.IRON_AXE));
        SoundMark mark = SoundTraps.loaded(user).getFirst();
        ItemStack item = user.getOffhandItem();
        user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        ItemEntity drop = new ItemEntity(level, user.getX(), user.getY(), user.getZ(), item);
        try {
            helper.assertTrue(level.addFreshEntity(drop), "Fixture: the item did not drop");
            ItemTracking.getItemTracker(mark.tracker, level).setAtEntity(drop.getItem(), drop.getId(), level,
                    KnownItemState.ENTITY_IS_ITEM, null);
            mark.tick();
            helper.assertTrue(mark.isAlive(), "Contact with the owner spent the stamp");
            Cow victim = helper.spawnWithNoFreeWill(EntityType.COW, 8, FLOOR + 1, 8);
            drop.setPos(victim.position());
            mark.tick();
            helper.assertTrue(victim.getHealth() < victim.getMaxHealth() && !mark.isAlive()
                    && !SoundTraps.active(user, mark) && ItemTracking.getItemTracker(mark.tracker, level) == null,
                    "An item that struck on the ground could release again on pickup");
        } finally {
            drop.discard();
            SoundTraps.clear(user);
            level.removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        }
        helper.succeed();
    }

    /**
     * Apart from the tests: the game reads the signature of every method of a test holder, lambdas too, and one with a type of
     * rotp-anubis stops each test server that runs without that module.
     */
    private static final class Slash {
        private static void at(ServerPlayer user, Entity only) {
            AnubisServices.strikes().slash(Wielders.of(user), Stroke.SLASHES.getFirst().shape(), (wielder, target) -> target == only);
        }
    }

    @GameTest(template = "empty", setupTicks = 1, batch = "silent_way_anubis")
    public static void aSoundFollowsTheAwakeSwordIntoTheOtherHand(GameTestHelper helper) {
        ServerPlayer user = traveller(helper);
        ItemStack sword = Dwellings.unseen(new ItemStack(Items.IRON_SWORD));
        boolean home = Dwellings.settle(user, sword);
        try {
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(InASilentWayAddon.STAND.get());
            power.setStamina(power.getMaxStamina());
            SoundBank.get(user).harvest(SoundKind.FREEZE);
            SoundBank.get(user).select(SoundKind.FREEZE);
            helper.assertTrue(home && Grips.takeUp(user, InteractionHand.MAIN_HAND, sword, true).done()
                    && Grips.holdsBare(user, sword), "The spirit did not take hold through the iron sword");
            Dwelling dwelling = Dwelling.of(sword);
            user.setYRot(0);
            user.setXRot(0);
            var first = helper.spawnWithNoFreeWill(EntityType.RAVAGER, 2, FLOOR + 1, 4);
            Slash.at(user, first);
            float after = first.getHealth();
            helper.assertTrue(after < first.getMaxHealth() && first.getTicksFrozen() == 0, "The unstamped blow must only cut");
            helper.assertTrue(SoundTraps.offhand(user, null) && user.getMainHandItem() == sword && user.getOffhandItem().isEmpty()
                    && ItemTracking.isProbablyTracked(sword) && dwelling != null && dwelling.spirit().isPresent()
                    && dwelling.equals(Dwelling.of(sword)), "Stamping moved the sword or changed its spirit");
            SoundMark mark = SoundTraps.loaded(user).getFirst();
            Slash.at(user, first);
            helper.assertTrue(first.getHealth() < after && first.getTicksFrozen() == 0 && mark.isAlive(),
                    "The main hand spent the stamp on a second blow in the same tick");

            user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            user.setItemInHand(InteractionHand.OFF_HAND, sword);
            user.setYRot(-90);
            var next = helper.spawnWithNoFreeWill(EntityType.RAVAGER, 4, FLOOR + 1, 2);
            Slash.at(user, next);
            helper.assertTrue(next.getHealth() < next.getMaxHealth() && next.getTicksFrozen() == 200
                    && !mark.isAlive() && SoundTraps.loaded(user).isEmpty() && !ItemTracking.isProbablyTracked(sword)
                    && user.getOffhandItem() == sword && dwelling.equals(Dwelling.of(sword)),
                    "The offhand blow must spend just the sound and leave the same spirit in the sword");
        } finally {
            SoundTraps.clear(user);
            Grips.release(user, EndReason.WENT_BACK);
            if (home) Dwellings.goBack(user.server);
            user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            helper.getLevel().removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void thornsLeavesTheWeaponForItsNextSwing(GameTestHelper helper) {
        ServerPlayer user = stamper(helper, new ItemStack(Items.IRON_AXE));
        try {
            SoundMark mark = SoundTraps.loaded(user).getFirst();
            ItemStack axe = user.getOffhandItem();
            user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            user.setItemInHand(InteractionHand.MAIN_HAND, axe);
            Cow first = helper.spawnWithNoFreeWill(EntityType.COW, 6, FLOOR + 1, 8);
            helper.assertTrue(first.hurt(user.damageSources().thorns(user), 1F) && mark.isAlive()
                    && ItemTracking.isProbablyTracked(axe), "Thorns spent an axe's stamp without an attack");
            Cow second = helper.spawnWithNoFreeWill(EntityType.COW, 8, FLOOR + 1, 8);
            helper.assertTrue(second.hurt(user.damageSources().playerAttack(user), 1F) && !mark.isAlive(),
                    "An actual swing did not release the stamp");
        } finally {
            SoundTraps.clear(user);
            helper.getLevel().removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void projectileLookupSkipsUnrelatedTrackers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var tracking = ItemTracking.getItemTracking(level);
        var shot = helper.spawn(EntityType.FIREWORK_ROCKET, 6, FLOOR + 1, 8);
        var first = tracking.startTracking(new ItemStack(Items.FIREWORK_ROCKET), level);
        var second = tracking.startTracking(new ItemStack(Items.FIREWORK_ROCKET), level);
        // Two trackers at the same projectile. Only the second in global traversal order has a sound.
        var pair = tracking.values().stream().filter(t -> t == first || t == second).toList();
        ServerPlayer user = traveller(helper);
        try {
            StandPower power = PowerClass.STAND.attachGet(user);
            power.setStand(InASilentWayAddon.STAND.get());
            power.setStamina(power.getMaxStamina());
            SoundBank.get(user).harvest(SoundKind.CUT);
            SoundBank.get(user).select(SoundKind.CUT);
            for (var tracker : pair) {
                tracker.setAtEntity(new ItemStack(Items.FIREWORK_ROCKET), shot.getId(), level,
                        KnownItemState.ENTITY_IS_ITEM, null);
            }
            user.setItemInHand(InteractionHand.OFF_HAND, pair.getLast().getItem());
            helper.assertTrue(SoundTraps.offhand(user, null), "Fixture: the rocket did not take a stamp");
            var stamp = SoundTraps.loaded(user).getFirst();
            var tracked = pair.getLast();
            tracked.setAtEntity(tracked.getItem(), shot.getId(), level, KnownItemState.ENTITY_IS_ITEM, null);
            Cow victim = helper.spawnWithNoFreeWill(EntityType.COW, 8, FLOOR + 1, 8);
            EventHooks.onProjectileImpact(shot, new EntityHitResult(victim));
            helper.assertTrue(!stamp.isAlive() && victim.getHealth() < victim.getMaxHealth()
                    && ItemTracking.getItemTracker(tracked.trackerId, level) == tracked,
                    "A foreign tracker obscured the projectile's stamp or was stopped with it");
        } finally {
            SoundTraps.clear(user);
            tracking.stopTracking(first.trackerId, level);
            tracking.stopTracking(second.trackerId, level);
            shot.discard();
            level.removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
        }
        helper.succeed();
    }

    private static ServerPlayer stamper(GameTestHelper helper, ItemStack main) {
        ServerPlayer user = traveller(helper);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(InASilentWayAddon.STAND.get());
        power.setStamina(power.getMaxStamina());
        SoundBank.get(user).harvest(SoundKind.CUT);
        SoundBank.get(user).select(SoundKind.CUT);
        user.setItemInHand(InteractionHand.MAIN_HAND, main);
        helper.assertTrue(SoundTraps.offhand(user, null) && ItemTracking.isProbablyTracked(user.getOffhandItem()),
                "Fixture: the off hand item was not stamped");
        return user;
    }

    private static void place(GameTestHelper helper, LivingEntity builder, BlockPos pos, BlockState state) {
        ServerLevel level = helper.getLevel();
        level.setBlockAndUpdate(pos, state);
        NeoForge.EVENT_BUS.post(new BlockEvent.EntityPlaceEvent(BlockSnapshot.create(level.dimension(), level, pos),
                level.getBlockState(pos.below()), builder));
    }

    // R775 review ISW p1 3: the core tracker stayed in the old dimension, so a carried stamp went dead at a portal.
    @GameTest(template = "empty", setupTicks = 1, timeoutTicks = 600)
    public static void aCarriedStampCrossesDimensions(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "Fixture: the test server has no Nether");
        BlockPos arrival = new BlockPos(8, 100, 8);
        nether.setChunkForced(0, 0, true);
        // An entity-ticking chunk needs the chunks two rings out at FULL. Generated here on the server thread they cost
        // no ticks; left to the worker threads they raced the tick budget, which the test server spends at full speed.
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                nether.getChunk(x, z, ChunkStatus.FULL, true);
            }
        }
        ServerPlayer user = traveller(helper);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(InASilentWayAddon.STAND.get());
        power.setStamina(power.getMaxStamina());
        SoundBank.get(user).harvest(SoundKind.CUT);
        SoundBank.get(user).select(SoundKind.CUT);
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
        helper.assertTrue(SoundTraps.offhand(user, null) && ItemTracking.isProbablyTracked(user.getOffhandItem()),
                "Fixture: the axe was not stamped");
        UUID tracker = ItemTracking.getTrackerId(user.getOffhandItem());
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(nether.isPositionEntityTicking(arrival), "The Nether chunk is loading"))
                .thenExecute(() -> user.teleportTo(nether, 8.5, 100, 8.5, 0, 0))
                .thenIdle(3)
                .thenExecute(() -> {
                    try {
                        var marks = SoundTraps.loaded(user);
                        helper.assertTrue(user.level() == nether && marks.size() == 1 && tracker.equals(marks.getFirst().tracker)
                                && ItemTracking.isProbablyTracked(user.getOffhandItem()), "The stamp stayed in the old dimension");
                    } finally {
                        SoundTraps.clear(user);
                        nether.removePlayerImmediately(user, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
                        nether.setChunkForced(0, 0, false);
                    }
                })
                .thenSucceed();
    }

    private static ServerPlayer traveller(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "silent-traveller"), false);
        var user = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        user.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, user, cookie) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        user.setPos(helper.absoluteVec(new Vec3(2.5, FLOOR + 1, 2.5)));
        level.addNewPlayer(user);
        user.setGameMode(GameType.SURVIVAL);
        return user;
    }

    // R775 review ISW p1 4: a carrier that unloaded was taken for dead and its mark was thrown away.
    @GameTest(template = "empty", setupTicks = 1)
    public static void anUnloadedCarrierKeepsItsMark(GameTestHelper helper) {
        Scene s = scene(helper);
        SoundBank.get(s.user).harvest(SoundKind.BURN);
        SoundBank.get(s.user).select(SoundKind.BURN);
        SoundMelee.Barrage.Flurry barrage = (SoundMelee.Barrage.Flurry) s.action("barrage");
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 7, FLOOR + 1, 7);
        barrage.hitEntity(new ActionTarget(host), helper.getLevel(), s.stand);
        SoundMark mark = SoundTraps.carrier(host);
        helper.assertTrue(mark != null, "Fixture: the flurry did not mark the cow");
        host.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        mark.tick();
        helper.assertTrue(mark.isAlive() && SoundTraps.active(s.user, mark), "An unloaded carrier lost its mark");
        s.user.getData(SoundBank.TRAPS).putLong("next", 0);
        Cow gone = helper.spawnWithNoFreeWill(EntityType.COW, 9, FLOOR + 1, 7);
        barrage.hitEntity(new ActionTarget(gone), helper.getLevel(), s.stand);
        SoundMark other = SoundTraps.carrier(gone);
        helper.assertTrue(other != null, "Fixture: the flurry did not mark the second cow");
        gone.discard();
        helper.assertTrue(!other.isAlive() && !SoundTraps.active(s.user, other), "A discarded carrier kept its mark");
        SoundTraps.clear(s.user);
        helper.succeed();
    }

    // R775 review ISW p1 N2: while the first caster was away a second one took the body, and both marks then ran.
    @GameTest(template = "empty", setupTicks = 1)
    public static void aBodyKeepsOneMarkWhileItsCasterIsAway(GameTestHelper helper) {
        Scene s = scene(helper);
        SoundBank.get(s.user).harvest(SoundKind.BURN);
        SoundBank.get(s.user).select(SoundKind.BURN);
        Cow host = helper.spawnWithNoFreeWill(EntityType.COW, 7, FLOOR + 1, 7);
        ((SoundMelee.Barrage.Flurry) s.action("barrage")).hitEntity(new ActionTarget(host), helper.getLevel(), s.stand);
        SoundMark first = SoundTraps.carrier(host);
        helper.assertTrue(first != null, "Fixture: the flurry did not mark the cow");
        Cow rival = helper.spawnWithNoFreeWill(EntityType.COW, 4, FLOOR + 1, 2);
        StandPower power = PowerClass.STAND.attachGet(rival);
        power.setStand(InASilentWayAddon.STAND.get());
        power.setStamina(power.getMaxStamina());
        SoundBank.get(rival).harvest(SoundKind.BURN);
        SoundBank.get(rival).select(SoundKind.BURN);
        first.owner = UUID.randomUUID();
        helper.assertTrue(!SoundTraps.onBody(rival, host), "A second caster took a body whose mark was still running");
        first.owner = s.user.getUUID();
        host.getPersistentData().putUUID(SoundTraps.CONTEXT, UUID.randomUUID());
        first.tick();
        helper.assertTrue(!first.isAlive() && !SoundTraps.active(s.user, first), "A mark kept a body bound to another mark");
        helper.succeed();
    }

    // R775 review ISW p1 5: a victim the strike refuses still set the trap off and took its stamina and contact.
    @GameTest(template = "empty", setupTicks = 1)
    public static void anUntouchableVictimLeavesTheTrapArmed(GameTestHelper helper) {
        Scene s = scene(helper);
        SoundBank.get(s.user).harvest(SoundKind.CUT);
        SoundBank.get(s.user).select(SoundKind.CUT);
        BlockPos floor = helper.absolutePos(new BlockPos(9, FLOOR, 9));
        ((SoundMelee.Punch.Strike) s.action("punch")).hitBlock(new ActionTarget(floor, Direction.UP), helper.getLevel(), s.stand);
        SoundMark mark = SoundTraps.loaded(s.user).getFirst();
        Cow guarded = helper.spawnWithNoFreeWill(EntityType.COW, 5, FLOOR + 1, 5);
        guarded.setInvulnerable(true);
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 6, FLOOR + 1, 5);
        float before = s.power.getStamina();
        helper.assertTrue(!mark.trigger(s.user, guarded) && s.power.getStamina() == before,
                "An invulnerable cow set the trap off and took its stamina");
        helper.assertTrue(mark.trigger(s.user, target) && target.getHealth() < target.getMaxHealth(),
                "The refused contact used up the trap's next contact");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void aRemoteReleasePassesOverAnUntouchableBody(GameTestHelper helper) {
        Scene s = scene(helper);
        SoundBank.get(s.user).harvest(SoundKind.CUT);
        SoundBank.get(s.user).select(SoundKind.CUT);
        BlockPos floor = helper.absolutePos(new BlockPos(9, FLOOR, 9));
        ((SoundMelee.Punch.Strike) s.action("punch")).hitBlock(new ActionTarget(floor, Direction.UP), helper.getLevel(), s.stand);
        Cow guarded = helper.spawnWithNoFreeWill(EntityType.COW, 9, FLOOR + 1, 9);
        guarded.setInvulnerable(true);
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 10, FLOOR + 1, 9);
        helper.assertTrue(SoundTraps.detonate(s.user) && target.getHealth() < target.getMaxHealth(),
                "The remote release went to the invulnerable cow on the stamp");
        helper.succeed();
    }

    // R775 review ISW p1 7: an empty bar still released and placed stamps, and only the bar paid for it.
    @GameTest(template = "empty", setupTicks = 1)
    public static void anUnpaidSoundStaysQuiet(GameTestHelper helper) {
        Scene s = scene(helper);
        helper.assertTrue(!s.power.isStaminaInfinite(), "Fixture: stamina must be finite");
        SoundBank.get(s.user).harvest(SoundKind.CUT);
        SoundBank.get(s.user).select(SoundKind.CUT);
        BlockPos floor = helper.absolutePos(new BlockPos(9, FLOOR, 9));
        ((SoundMelee.Punch.Strike) s.action("punch")).hitBlock(new ActionTarget(floor, Direction.UP), helper.getLevel(), s.stand);
        SoundMark mark = SoundTraps.loaded(s.user).getFirst();
        Cow target = helper.spawnWithNoFreeWill(EntityType.COW, 5, FLOOR + 1, 5);
        s.power.setStamina(0);
        helper.assertTrue(!mark.trigger(s.user, target) && target.getHealth() == target.getMaxHealth(),
                "A release the caster could not pay still struck");
        s.user.getData(SoundBank.TRAPS).putLong("next", 0);
        helper.assertTrue(!SoundTraps.onBlock(s.user, floor.east()) && SoundTraps.loaded(s.user).size() == 1,
                "A stamp the caster could not pay was placed");
        s.power.setStamina(s.power.getMaxStamina());
        helper.assertTrue(mark.trigger(s.user, target) && target.getHealth() < target.getMaxHealth(),
                "A paid release failed");
        helper.succeed();
    }

    // Slot 1 opens the Sound Library on a player's client, which chooses by SoundBank.Select; the press itself leaves
    // the active sound alone. A creature has no panel and still steps (selectAndLeap).
    @GameTest(template = "empty", setupTicks = 1)
    public static void playerPressKeepsTheSound(GameTestHelper helper) {
        ServerPlayer user = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "silent-panel-press"));
        user.setPos(helper.absoluteVec(new Vec3(2.5, FLOOR + 1, 2.5)));
        StandPower power = PowerClass.STAND.attachGet(user);
        try {
            power.setStand(InASilentWayAddon.STAND.get());
            power.skipProgression();
            power.setStamina(power.getMaxStamina());
            helper.assertTrue(InASilentWayAddon.STAND.get().summon(user, power), "Stand failed to summon");
            SoundBank bank = SoundBank.get(user);
            bank.harvest(SoundKind.CUT);
            bank.harvest(SoundKind.BOOM);
            bank.select(SoundKind.CUT);
            StandEntity stand = power.getSummonedStandEntity();
            EntityActionInstance press = ((EntityActionType) power.getAbility("wae_screen"))
                    .initActionOnAbilityUse(user.level(), user, stand, null);
            LivingComponentAction.getComponent(stand).setAction(press, user, SyncType.NO_SYNC);
            helper.assertTrue(press.getPowerUser() == user && press.getPerformer() == stand && !press.level().isClientSide(),
                    "Fixture: the press would not reach the server's perform step");
            press.actionPerformStart();
            helper.assertTrue(bank.selected() == SoundKind.CUT, "A player's press changed the active sound to " + bank.selected());
            bank.select(SoundKind.BOOM);
            helper.assertTrue(bank.selected() == SoundKind.BOOM, "Select must still choose the sound");
            helper.succeed();
        }
        finally {
            if (power.hasPower() && power.isSummoned()) {
                power.getPowerType().forceUnsummon(user, power);
            }
            user.discard();
        }
    }
}
