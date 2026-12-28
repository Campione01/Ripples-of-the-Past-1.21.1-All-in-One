package rotp.addons.twoh;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.impl.powers.vampirism.VampirismUtil;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/** Whom a write that harms may reach, and that what was paid for is what was done. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohHostileWriteGameTests {
    private static final String BATCH = "twoh_hostile_writes";
    static final long SOULS = 20_000;
    static final TargetRef CROSSHAIR = new TargetRef(TargetKind.CROSSHAIR, -1);

    private TwohHostileWriteGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void withPvpOffNobodyShrinksAnotherOrTakesHisGoldenHearts(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        var writer = writer(helper);
        var victim = player(helper);
        victim.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(8);
        victim.setAbsorptionAmount(4);
        try {
            server.setPvpAllowed(false);
            for (var order : List.of(order("attr/scale", -50, ""), order("set_absorption", 0, ""))) {
                helper.assertValueEqual(TwohOverwriteChecks.check(writer, on(victim), order).code(), Code.PVP_OFF, "Quote of " + order.id());
                helper.assertValueEqual(TwohOverwriteWrites.write(writer, on(victim), CROSSHAIR, order).code(), ResultCode.PVP_OFF,
                        "Write of " + order.id());
            }
            helper.assertTrue(OverwriteStates.records(victim).isEmpty() && victim.getAbsorptionAmount() == 4
                    && TwohSoulEnergy.get(writer) == SOULS, "A refused write changed him or cost souls");
            writes(helper, writer, victim, order("set_absorption", 6, ""));
            helper.assertValueEqual(victim.getAbsorptionAmount(), 6F, "Golden hearts given to another player");

            server.setPvpAllowed(true);
            TwohSoulEnergy.set(writer, SOULS);
            writes(helper, writer, victim, order("attr/scale", -50, ""));
            helper.assertValueEqual(TwohSoulEnergy.get(writer), SOULS - 200, "Souls after another player was made half as large");
            // What he wrote himself he may take back whatever the rule is by then.
            server.setPvpAllowed(false);
            writes(helper, writer, victim, new TwohOverwriteOrder(id("restore_truth"), TargetMode.CROSSHAIR, 0, "", "", false,
                    OverwriteStates.records(victim).getFirst().id()));
            helper.assertTrue(OverwriteStates.records(victim).isEmpty(), "His own write stayed");
        } finally {
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aPlayerInCreativeModeIsSparedAndMayWriteOnHimself(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        var writer = writer(helper);
        var victim = player(helper);
        helper.setBlock(new BlockPos(5, 0, 3), Blocks.STONE);
        var banish = new TwohOverwriteOrder(id("pos_banish"), TargetMode.CROSSHAIR, 0, "", "", false, null, null,
                new PositionInput.Coordinates(helper.getLevel().dimension().location(), helper.absoluteVec(new Vec3(5.5, 1, 3.5))), null);
        try {
            server.setPvpAllowed(true);
            var hostile = List.of(order("erase", 0, ""), banish, order("harm", 4, ""), order("set_health", 5, ""),
                    order("will_forbid", 0, "move"));
            for (var order : hostile) {
                helper.assertValueEqual(TwohOverwriteChecks.check(writer, on(victim), order).code(), Code.OK, order.id() + " in survival");
            }
            victim.setGameMode(GameType.CREATIVE);
            for (var order : hostile) {
                helper.assertValueEqual(TwohOverwriteWrites.write(writer, on(victim), CROSSHAIR, order).code(), ResultCode.PVP_OFF,
                        order.id() + " in creative mode");
            }
            helper.assertTrue(victim.isAlive() && victim.getHealth() == 20 && OverwriteStates.records(victim).isEmpty()
                    && TwohSoulEnergy.get(writer) == SOULS, "A refused write changed him or cost souls");

            writer.setGameMode(GameType.CREATIVE);
            var own = new TwohOverwriteOrder(id("attr/scale"), TargetMode.SELF, -50, "", "", false, null);
            helper.assertValueEqual(TwohOverwriteWrites.write(writer, new Bound(TargetKind.SELF, null, false),
                    new TargetRef(TargetKind.SELF, -1), own).code(), ResultCode.SUCCESS, "His own write on himself");
            helper.assertValueEqual(OverwriteStates.records(writer).size(), 1, "What is written on him");
        } finally {
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHealthWriteOnASmallBodyTakesExactlyWhatWasWritten(GameTestHelper helper) {
        var writer = writer(helper);
        var husk = helper.spawn(EntityType.HUSK, new BlockPos(3, 1, 3));
        husk.setNoGravity(true);
        helper.assertTrue(TwohBodyScaleGameTests.write(writer, husk, -50), "Could not make the husk half as large");
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(husk.getMaxHealth() == 10 && husk.getHealth() == 10, "Half a husk has " + husk.getHealth()
                    + " of " + husk.getMaxHealth());
            TwohSoulEnergy.set(writer, SOULS);
            long price = TwohOverwriteChecks.check(writer, on(husk), order("set_health", 5, "")).cost();
            writes(helper, writer, husk, order("set_health", 5, ""));
            helper.assertTrue(husk.isAlive() && husk.getHealth() == 5, "Written to 5, it has " + husk.getHealth());
            helper.assertTrue(price > 0 && TwohSoulEnergy.get(writer) == SOULS - price, "Souls after the write: "
                    + TwohSoulEnergy.get(writer) + ", the price was " + price);
            husk.invulnerableTime = 0;
            writes(helper, writer, husk, order("harm", 4, ""));
            helper.assertValueEqual(husk.getHealth(), 1F, "Four points of harm on 5 health");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theOperatorsSwitchesReachAWriteInASlot(GameTestHelper helper) {
        var level = helper.getLevel();
        var writer = writer(helper);
        var stand = StandPower.get(writer).getSummonedStandEntity();
        var block = helper.absolutePos(new BlockPos(3, 1, 3));
        level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
        var drop = new ItemEntity(level, block.getX() + 0.5, block.getY() + 1, block.getZ() + 0.5, new ItemStack(Items.DIAMOND));
        drop.setNoGravity(true);
        level.addFreshEntity(drop);
        stand.setPos(Vec3.atCenterOf(block).add(0, 0, 2));
        var onBlock = Bound.object(TargetKind.CROSSHAIR, OverwriteTargetLock.fromHit(level, new OverwriteReach.Target(
                CrosshairKind.BLOCK, BuiltInRegistries.BLOCK.getKey(Blocks.STONE), block, null, null,
                Vec3.atCenterOf(block), 0)));
        var onDrop = Bound.object(TargetKind.CROSSHAIR, OverwriteTargetLock.fromHit(level, new OverwriteReach.Target(
                CrosshairKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.ITEM), null, null,
                drop.getUUID(), drop.position(), 0)));
        var harden = order("block_harden", 0, "");
        var pull = order("pos_pull", 0, "");
        boolean blocks = TwohConfig.ALLOW_BLOCK_OVERWRITE.get();
        boolean items = TwohConfig.ALLOW_ITEM_OVERWRITE.get();
        try {
            TwohConfig.ALLOW_BLOCK_OVERWRITE.set(true);
            TwohConfig.ALLOW_ITEM_OVERWRITE.set(true);
            helper.assertValueEqual(TwohOverwriteChecks.check(writer, onBlock, harden).code(), Code.OK, "A block");
            helper.assertValueEqual(TwohOverwriteChecks.check(writer, onDrop, pull).code(), Code.OK, "A dropped item");
            TwohConfig.ALLOW_BLOCK_OVERWRITE.set(false);
            TwohConfig.ALLOW_ITEM_OVERWRITE.set(false);
            var at = drop.position();
            helper.assertValueEqual(TwohOverwriteWrites.write(writer, onBlock, CROSSHAIR, harden).code(), ResultCode.DISABLED,
                    "A block while blocks are switched off");
            helper.assertValueEqual(TwohOverwriteWrites.write(writer, onDrop, CROSSHAIR, pull).code(), ResultCode.DISABLED,
                    "A dropped item while items are switched off");
            helper.assertTrue(drop.position().equals(at) && TwohSoulEnergy.get(writer) == SOULS, "A refused write moved the item or cost souls");
        } finally {
            TwohConfig.ALLOW_BLOCK_OVERWRITE.set(blocks);
            TwohConfig.ALLOW_ITEM_OVERWRITE.set(items);
            drop.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void healingAVampireCostsOnlyWhatHisBloodLetThrough(GameTestHelper helper) {
        var writer = writer(helper);
        var vampire = player(helper);
        PowerClass.PLAYER_POWER.attachGet(vampire).setPowerType(ModPlayerPowers.VAMPIRISM.get());
        vampire.setHealth(4);
        long five = TwohOverwriteChecks.check(writer, on(vampire), order("heal", 5, "")).cost();
        long sixteen = TwohOverwriteChecks.check(writer, on(vampire), order("heal", 16, "")).cost();
        VampirismState.get(vampire).blood().setCurrent(5 * VampirismUtil.healCost(helper.getLevel()));
        var result = TwohOverwriteWrites.write(writer, on(vampire), CROSSHAIR, order("heal", 16, ""));
        helper.assertTrue(vampire.getHealth() == 9 && result.code() == ResultCode.CLAMPED_BY_TARGET && result.number() == 9,
                "With blood for 5 points he has " + vampire.getHealth() + " health, and the writer is told " + result);
        helper.assertTrue(five < sixteen && TwohSoulEnergy.get(writer) == SOULS - five, "Souls after the heal: "
                + TwohSoulEnergy.get(writer) + "; 5 points cost " + five + ", 16 cost " + sixteen);
        VampirismState.get(vampire).blood().setCurrent(5 * VampirismUtil.healCost(helper.getLevel()));
        result = TwohOverwriteWrites.write(writer, on(vampire), CROSSHAIR, order("set_health", 20, ""));
        helper.assertTrue(vampire.getHealth() == 14 && result.code() == ResultCode.CLAMPED_BY_TARGET && result.number() == 14,
                "Written to 20 he has " + vampire.getHealth() + " health, and the writer is told " + result);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatAnotherPowerTookOffAHealthWriteStaysOffAndIsNotPaid(GameTestHelper helper) {
        var writer = writer(helper);
        var husk = helper.spawn(EntityType.HUSK, new BlockPos(3, 1, 3));
        husk.setNoGravity(true);
        writesAgainst(helper, writer, husk, order("set_health", 10, ""), 15, 0.5, event -> event.setNewDamage(event.getNewDamage() / 2));
        writesAgainst(helper, writer, husk, order("set_health", 0, ""), 1, 14 / 15.0, event -> {
            event.setNewDamage(0);
            husk.setHealth(1);
        });
        husk.setHealth(20);
        writesAgainst(helper, writer, husk, order("set_health", 0, ""), 20, 0, event -> event.setNewDamage(0));
        // A totem takes nothing off: the hit was deadly, and so it is whole.
        husk.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        writesAgainst(helper, writer, husk, order("set_health", 0, ""), 1, 1, event -> {});
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatAnotherPowerTookOffAHarmIsNotPaid(GameTestHelper helper) {
        var writer = writer(helper);
        var husk = helper.spawn(EntityType.HUSK, new BlockPos(3, 1, 3));
        husk.setNoGravity(true);
        writesAgainst(helper, writer, husk, order("harm", 8, ""), 16, 0.5, event -> event.setNewDamage(event.getNewDamage() / 2));
        writesAgainst(helper, writer, husk, order("harm", 8, ""), 16, 0, event -> event.setNewDamage(0));
        // Golden hearts are the target's own: what they lose was done.
        husk.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(8);
        husk.setAbsorptionAmount(6);
        writesAgainst(helper, writer, husk, order("harm", 8, ""), 14, 1, event -> {});
        husk.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        writesAgainst(helper, writer, husk, order("harm", 40, ""), 1, 1, event -> {});
        helper.succeed();
    }

    /** Writes {@code order} against {@code power}, which leaves {@code left} health: {@code share} of the price is paid. */
    private static void writesAgainst(GameTestHelper helper, ServerPlayer writer, LivingEntity target, TwohOverwriteOrder order,
            float left, double share, Consumer<LivingDamageEvent.Pre> power) {
        Consumer<LivingDamageEvent.Pre> onlyHis = event -> {
            if (event.getEntity() == target) power.accept(event);
        };
        TwohSoulEnergy.set(writer, SOULS);
        target.invulnerableTime = 0;
        String write = order.id() + " " + order.magnitude();
        long price = TwohOverwriteChecks.check(writer, on(target), order).cost();
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Pre.class, onlyHis);
        try {
            var result = TwohOverwriteWrites.write(writer, on(target), CROSSHAIR, order);
            helper.assertTrue(target.isAlive() && target.getHealth() == left, "After " + write + " it has " + target.getHealth());
            helper.assertTrue(share == 0 ? result.code() == ResultCode.REFUSED : share == 1 ? result.code() == ResultCode.SUCCESS
                    : result.code() == ResultCode.CLAMPED_BY_TARGET && result.number() == left, "The writer is told " + result);
            helper.assertTrue(price > 0 && TwohSoulEnergy.get(writer) == SOULS - (long) Math.ceil(price * share),
                    "Souls after " + write + ": " + TwohSoulEnergy.get(writer) + ", the price was " + price);
        } finally {
            NeoForge.EVENT_BUS.unregister(onlyHis);
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void fireThatDoesNothingIsRefusedForFree(GameTestHelper helper) {
        var writer = writer(helper);
        var blaze = helper.spawn(EntityType.BLAZE, new BlockPos(3, 1, 3));
        var cow = helper.spawn(EntityType.COW, new BlockPos(1, 1, 3));
        try {
            helper.assertTrue(cow.getRemainingFireTicks() <= 0, "The cow is burning already");
            helper.assertValueEqual(TwohOverwriteWrites.write(writer, on(blaze), CROSSHAIR, order("set_fire", 5, "")).code(),
                    ResultCode.IMMUNE, "Fire on a blaze");
            helper.assertValueEqual(TwohOverwriteWrites.write(writer, on(cow), CROSSHAIR, order("set_fire", 0, "")).code(),
                    ResultCode.ALREADY_EXISTS, "Putting out a cow that does not burn");
            helper.assertValueEqual(TwohSoulEnergy.get(writer), SOULS, "Souls after two refusals");
        } finally {
            blaze.discard();
        }
        helper.succeed();
    }

    static Bound on(LivingEntity target) {
        return new Bound(TargetKind.CROSSHAIR, target.getUUID(), false);
    }

    static TwohOverwriteOrder order(String operation, double magnitude, String option) {
        return new TwohOverwriteOrder(id(operation), TargetMode.CROSSHAIR, magnitude, "", option, false, null);
    }

    static void writes(GameTestHelper helper, ServerPlayer writer, LivingEntity target, TwohOverwriteOrder order) {
        helper.assertValueEqual(TwohOverwriteWrites.write(writer, on(target), CROSSHAIR, order).code(), ResultCode.SUCCESS,
                "Write of " + order.id());
    }

    static TwohMockPlayer writer(GameTestHelper helper) {
        var writer = player(helper);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(writer);
        power.setStand(stand);
        helper.assertTrue(stand.summon(writer, power), "Could not summon the Stand");
        TwohBodyScaleGameTests.hold(writer, CorpsePower.allPartIds());
        TwohSoulEnergy.grantAscension(writer);
        TwohSoulEnergy.set(writer, SOULS);
        return writer;
    }

    static TwohMockPlayer player(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        player.setNoGravity(true);
        helper.getLevel().addNewPlayer(player);
        return player;
    }
}
