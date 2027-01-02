package rotp.addons.twoh;

import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.functions.DamageUtil;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;
import static rotp.addons.twoh.TwohHostileWriteGameTests.CROSSHAIR;
import static rotp.addons.twoh.TwohHostileWriteGameTests.SOULS;
import static rotp.addons.twoh.TwohHostileWriteGameTests.on;
import static rotp.addons.twoh.TwohHostileWriteGameTests.order;
import static rotp.addons.twoh.TwohHostileWriteGameTests.writes;

/** The owner, R775: nobody overwrites a Stand user who has the whole Saint's Corpse, or seals their Stand, until a part is gone. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohWholeCorpseGameTests {
    private static final String BATCH = "twoh_whole_corpse";
    private static final int ALL = CorpsePower.PART_COUNT;

    private TwohWholeCorpseGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void nobodyWritesOnTheHolderUntilAPartIsGone(GameTestHelper helper) {
        withPvp(helper, () -> {
            var writer = TwohHostileWriteGameTests.writer(helper);
            var holder = user(helper, ModStands.CRAZY_DIAMOND.get());
            helper.setBlock(new BlockPos(5, 0, 3), Blocks.STONE);
            var banish = new TwohOverwriteOrder(id("pos_banish"), TargetMode.CROSSHAIR, 0, "", "", false, null, null,
                    new PositionInput.Coordinates(helper.getLevel().dimension().location(), helper.absoluteVec(new Vec3(5.5, 1, 3.5))), null);
            var orders = List.of(order("attr/scale", -50, ""), order("heal", 4, ""), banish);
            parts(holder, ALL);
            holder.setHealth(10);
            var at = holder.position();
            for (var order : orders) {
                helper.assertValueEqual(TwohOverwriteChecks.check(writer, on(holder), order).code(), Code.PROTECTED,
                        "Quote of " + order.id() + " with every part");
                helper.assertValueEqual(TwohOverwriteWrites.write(writer, on(holder), CROSSHAIR, order).code(), ResultCode.PROTECTED,
                        "Write of " + order.id() + " with every part");
            }
            helper.assertTrue(OverwriteStates.records(holder).isEmpty() && holder.getHealth() == 10 && holder.position().equals(at)
                    && TwohSoulEnergy.get(writer) == SOULS, "A refused write changed them or cost souls");

            parts(holder, ALL - 1);
            for (var order : orders) {
                helper.assertValueEqual(TwohOverwriteChecks.check(writer, on(holder), order).code(), Code.OK,
                        "Quote of " + order.id() + " with a part less");
            }
            writes(helper, writer, holder, orders.getFirst());
            helper.assertValueEqual(OverwriteStates.records(holder).size(), 1, "What is written on them with a part less");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theAuthorStillTakesAnOldWriteOffTheHolder(GameTestHelper helper) {
        withPvp(helper, () -> {
            var writer = TwohHostileWriteGameTests.writer(helper);
            var holder = user(helper, ModStands.CRAZY_DIAMOND.get());
            writes(helper, writer, holder, order("attr/max_health", 50, ""));
            parts(holder, ALL);
            float written = holder.getMaxHealth();
            helper.assertTrue(written >= 30, "With every part the old write leaves them " + written + " health");
            var restore = new TwohOverwriteOrder(id("restore_truth"), TargetMode.CROSSHAIR, 0, "", "", false,
                    OverwriteStates.records(holder).getFirst().id());
            helper.assertValueEqual(TwohOverwriteChecks.check(writer, on(holder), restore).code(), Code.OK, "Quote of the restoring");
            writes(helper, writer, holder, restore);
            helper.assertTrue(OverwriteStates.records(holder).isEmpty() && holder.getMaxHealth() <= written - 10,
                    "After the restoring they have " + holder.getMaxHealth() + " health");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aHolderWithTheWorldOverHeavenIsWrittenOnByThemselfAlone(GameTestHelper helper) {
        withPvp(helper, () -> {
            var writer = TwohHostileWriteGameTests.writer(helper);
            var holder = TwohHostileWriteGameTests.writer(helper);
            parts(holder, ALL);
            helper.assertValueEqual(TwohOverwriteWrites.write(writer, on(holder), CROSSHAIR, order("attr/scale", -50, "")).code(),
                    ResultCode.PROTECTED, "Another writer's write on them");
            var own = new TwohOverwriteOrder(id("attr/scale"), TargetMode.SELF, -50, "", "", false, null);
            helper.assertValueEqual(TwohOverwriteWrites.write(holder, new Bound(TargetKind.SELF, null, false),
                    new TargetRef(TargetKind.SELF, -1), own).code(), ResultCode.SUCCESS, "Their own write on themself");
            helper.assertValueEqual(OverwriteStates.records(holder).stream().map(OverwriteStates.StateRecord::author).toList(),
                    List.of(holder.getUUID()), "Who has written on them");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void oldSealsLetTheStandGoUntilAPartIsGone(GameTestHelper helper) {
        var husk = helper.spawn(EntityType.HUSK, new BlockPos(3, 1, 3));
        husk.setNoGravity(true);
        var world = ModStands.THE_WORLD.get();
        var holder = user(helper, world);
        var power = StandPower.get(holder);
        withPvp(helper, () -> {
            var writer = TwohHostileWriteGameTests.writer(helper);
            for (var order : List.of(order("will_forbid", 0, "stand"), order("will_forbid", 0, "attack"),
                    order("seal_ability", 0, world.getId().withSuffix("/time_stop").toString()))) {
                writes(helper, writer, holder, order);
            }
        });
        world.onUserSummonCommand(holder, power);
        helper.assertTrue(!power.isSummoned() && refused(power), "The seals do nothing");

        parts(holder, ALL);
        world.onUserSummonCommand(holder, power);
        helper.assertTrue(power.isSummoned() && !refused(power), "With every part the Stand or its move is still sealed");
        var fist = holder.damageSources().playerAttack(holder);
        var stand = DamageUtil.make(helper.getLevel(), ModDamageTypes.STAND_ATTACK, power.getSummonedStandEntity());
        helper.assertTrue(hits(husk, stand) && !hits(husk, fist), "Their Stand strikes and they themself do not, with every part");

        parts(holder, ALL - 1);
        helper.assertTrue(refused(power) && !hits(husk, stand), "With a part less the seals do nothing");
        helper.assertValueEqual(OverwriteStates.records(holder).size(), 3, "What is written on them all the while");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(!power.isSummoned(), "With a part less the Stand stays out");
            helper.succeed();
        });
    }

    private static boolean refused(StandPower power) {
        return AbilityRefusals.refusal(power.getAbility("time_stop"), power) != null;
    }

    private static boolean hits(LivingEntity target, DamageSource blow) {
        target.invulnerableTime = 0;
        return target.hurt(blow, 1);
    }

    private static void parts(ServerPlayer player, int count) {
        TwohMaterialAreaRuntimeGameTests.giveParts(player, Set.copyOf(CorpsePower.PART_IDS.subList(0, count)), 20);
    }

    private static TwohMockPlayer user(GameTestHelper helper, StandType stand) {
        var player = TwohHostileWriteGameTests.player(helper);
        PowerClass.STAND.attachGet(player).setStand(stand);
        return player;
    }

    private static void withPvp(GameTestHelper helper, Runnable scene) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try {
            server.setPvpAllowed(true);
            scene.run();
        } finally {
            server.setPvpAllowed(pvp);
        }
    }
}
