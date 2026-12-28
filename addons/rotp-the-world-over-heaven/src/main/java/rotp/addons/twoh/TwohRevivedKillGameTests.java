package rotp.addons.twoh;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.soul.SoulDescent;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRevivedKillGameTests {
    private static final long SOULS = 20_000;
    /** Makes a zombie worth more souls than its revival costs. */
    private static final double ATTACK = 800;
    private static final String BATCH = "twoh_revived_kills";

    private TwohRevivedKillGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void whoeverRevivedABodyGetsNoMoreForItThanThatCost(GameTestHelper helper) {
        var writer = user(helper);
        var other = user(helper);
        var zombie = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 2)));
        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(ATTACK);
        UUID identity = zombie.getUUID();
        long full = TwohSoulEnergy.killValue(zombie, false);
        try {
            helper.assertValueEqual(killed(helper, writer, writer, zombie), full, "Its first death");
            long price = revive(helper, writer, identity);
            var revived = (LivingEntity) helper.getLevel().getEntity(identity);
            helper.assertTrue(price > 0 && price < TwohSoulEnergy.killValue(revived, false),
                    "The fixture's zombie is worth no more than its revival: " + price);
            helper.assertValueEqual(killed(helper, writer, writer, revived), price, "Killed by the one who brought it back");

            revive(helper, writer, identity);
            revived = (LivingEntity) helper.getLevel().getEntity(identity);
            helper.assertValueEqual(killed(helper, writer, other, revived), full, "Killed by another");
        } finally {
            discard(helper, identity);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aRevivedBodyKeepsThatThroughAChangeOfForm(GameTestHelper helper) {
        var writer = user(helper);
        var zombie = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 2, 2)));
        zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(ATTACK);
        UUID identity = zombie.getUUID();
        LivingEntity form = null;
        LivingEntity drowned = null;
        try {
            killed(helper, writer, writer, zombie);
            long price = revive(helper, writer, identity);
            var revived = (LivingEntity) helper.getLevel().getEntity(identity);
            var changed = ConversionService.convert(writer, revived, new ConversionResult(ConversionResult.Kind.CREATURE,
                    EntityType.getKey(EntityType.HUSK)), 120, null, () -> true);
            helper.assertTrue(changed.success(), "The revived zombie did not take another form: " + changed.code());
            form = (LivingEntity) changed.representation();
            form.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(ATTACK);
            helper.assertValueEqual(TwohSoulEnergy.killValue(form, writer, false), price, "In another form");

            var back = ConversionService.restore(writer, changed.recordId(), () -> true);
            helper.assertTrue(back.success(), "The revived zombie did not get its own form back: " + back.code());
            var restored = (LivingEntity) back.representation();
            helper.assertValueEqual(TwohSoulEnergy.killValue(restored, writer, false), price, "Back in its own form");

            drowned = EntityType.DROWNED.create(helper.getLevel());
            drowned.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(ATTACK);
            EventHooks.onLivingConvert(restored, drowned);
            helper.assertValueEqual(TwohSoulEnergy.killValue(drowned, writer, false), price, "Drowned like any zombie");
        } finally {
            if (form != null) form.discard();
            discard(helper, identity);
        }
        helper.succeed();
    }

    /** Its fight stays over: what comes back is a dragon like one that a command makes. */
    @GameTest(template = "empty", batch = BATCH + "_dragon")
    public static void theDragonComesBackWithoutItsFight(GameTestHelper helper) {
        var writer = user(helper);
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(writer);
        var ground = writer.blockPosition().above(60);
        var floor = BlockPos.betweenClosedStream(ground.offset(-20, -1, -20), ground.offset(20, -1, 20)).map(BlockPos::immutable).toList();
        floor.forEach(pos -> SilentBlocks.set(helper.getLevel(), pos, Blocks.STONE.defaultBlockState()));
        writer.setPos(Vec3.atBottomCenterOf(ground));
        var dragon = EntityType.ENDER_DRAGON.create(helper.getLevel());
        dragon.moveTo(writer.position().add(0, 0, 2));
        helper.assertTrue(helper.getLevel().addFreshEntity(dragon), "There is no dragon");
        UUID identity = dragon.getUUID();
        try {
            helper.assertValueEqual(ReviveService.registerRevive(writer, dragon), ReviveService.Check.OK, "Registration");
            dragon.hurt(dragon.head, dragon.damageSources().playerAttack(writer), 10_000);
            dragon.discard();
            revive(helper, writer, identity);
            helper.assertTrue(helper.getLevel().getEntity(identity) instanceof EnderDragon back && back != dragon && back.isAlive()
                    && back.getHealth() > 1 && back.dragonDeathTime == 0 && back.getDragonFight() == null
                    && back.getPhaseManager().getCurrentPhase().getPhase() != EnderDragonPhase.DYING,
                    "The dragon that came back: " + helper.getLevel().getEntity(identity));
        } finally {
            discard(helper, identity);
            floor.forEach(pos -> SilentBlocks.set(helper.getLevel(), pos, Blocks.AIR.defaultBlockState()));
        }
        helper.succeed();
    }

    /** What the killer gains; the writer can bring the body back afterwards. */
    private static long killed(GameTestHelper helper, TwohMockPlayer writer, TwohMockPlayer killer, LivingEntity body) {
        helper.assertValueEqual(ReviveService.registerRevive(writer, body), ReviveService.Check.OK, "Registration");
        TwohSoulEnergy.set(killer, 0);
        body.hurt(body.damageSources().playerAttack(killer), Float.MAX_VALUE);
        helper.assertTrue(body.isDeadOrDying(), "The body survived");
        body.discard();
        return TwohSoulEnergy.get(killer);
    }

    private static long revive(GameTestHelper helper, TwohMockPlayer writer, UUID identity) {
        var row = ReviveRecords.get(writer.server).deadFor(writer.getUUID()).stream()
                .filter(dead -> dead.identity().equals(identity)).findFirst().orElseThrow();
        TwohSoulEnergy.set(writer, SOULS);
        var result = TwohOverwriteWrites.write(writer, new TwohOverwriteRuntime.Bound(TargetKind.DEAD, row.id(), false),
                new TargetRef(TargetKind.DEAD, 0), new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("revive"),
                        TargetMode.LATEST_DEAD, 0, "", "", false, null));
        helper.assertValueEqual(result.code(), ResultCode.SUCCESS, "The revival");
        // Nothing can hurt the body while its soul comes down.
        helper.assertTrue(SoulDescent.end((LivingEntity) helper.getLevel().getEntity(identity)), "The soul did not come down");
        return SOULS - TwohSoulEnergy.get(writer);
    }

    private static void discard(GameTestHelper helper, UUID identity) {
        var body = helper.getLevel().getEntity(identity);
        if (body != null) body.discard();
    }

    private static TwohMockPlayer user(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        helper.getLevel().addNewPlayer(player);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(stand);
        helper.assertTrue(stand.summon(player, power), "Could not summon the Stand");
        if (TwohCorpseLimits.restrictionsEnabled()) {
            TwohCorpsePartIdsGameTests.publishHeldParts(player, TwohCorpsePartIdsGameTests.FULL_CORPSE);
        }
        return player;
    }
}
