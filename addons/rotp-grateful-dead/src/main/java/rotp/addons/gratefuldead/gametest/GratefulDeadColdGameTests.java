package rotp.addons.gratefuldead.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.gratefuldead.GratefulDeadAddon;
import rotp.addons.gratefuldead.service.AgingRate;
import rotp.addons.gratefuldead.service.AgingService;
import rotp.addons.gratefuldead.state.LivingAgingState;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.init.ModStatusEffects;

@GameTestHolder(GratefulDeadAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GratefulDeadColdGameTests {
    private GratefulDeadColdGameTests() {}

    // After 200 ticks the aura has grown to 10 blocks at size 1; the owner's body size scales it.
    @GameTest(template = "empty", batch = "gd_body_size")
    public static void theAuraReachesByTheOwnersBodySize(GameTestHelper helper) {
        var level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        // At these radii the aura visits a 3 by 3 set of chunks, one a tick: the cows stand in this tick's chunk, the
        // owner just across its edge.
        int cell = Math.floorMod((int) level.getGameTime(), 9);
        int dx = cell % 3 - 1;
        int dz = cell / 3 - 1;
        Vec3 above = new Vec3(chunk.getMinBlockX() + (dx > 0 ? 0.5 : dx < 0 ? 15.5 : 8.5),
                helper.absolutePos(BlockPos.ZERO).getY() + 6.0,
                chunk.getMinBlockZ() + (dz > 0 ? 0.5 : dz < 0 ? 15.5 : 8.5));
        Cow owner = EntityType.COW.create(level);
        owner.setPos(above.add(-dx, 0, -dz));
        for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
            owner.getAttribute(Attributes.SCALE).setBaseValue(size);
            Cow near = still(helper, above.add(0, 8.4, 0));
            Cow far = still(helper, above.add(0, 12, 0));
            AgingService.tickAura(owner, 200);
            boolean nearAged = LivingAgingState.get(near).progress() > 0;
            boolean farAged = LivingAgingState.get(far).progress() > 0;
            near.discard();
            far.discard();
            helper.assertTrue(nearAged == (size >= 1.0D) && farAged == (size > 1.0D), "At size " + size
                    + " the aura aged the cow 8.4 blocks up: " + nearAged + ", 12 blocks up: " + farAged);
        }
        helper.succeed();
    }

    // The aura looks at one of the nine chunks around its owner each tick, and waits for none that is still being made.
    @GameTest(template = "empty", batch = "gd_unfinished_land", timeoutTicks = 40)
    public static void theAuraWaitsForNoUnfinishedLand(GameTestHelper helper) {
        var level = helper.getLevel();
        if (Math.floorMod((int) level.getGameTime(), 9) == 4) {
            // This tick it is the owner's own chunk, which is there.
            helper.runAfterDelay(1, () -> auraAtUnfinishedLand(helper));
        }
        else {
            auraAtUnfinishedLand(helper);
        }
    }

    private static void auraAtUnfinishedLand(GameTestHelper helper) {
        var level = helper.getLevel();
        var chunks = level.getChunkSource();
        int cell = Math.floorMod((int) level.getGameTime(), 9);
        ChunkPos home = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        ChunkPos own = new ChunkPos(home.x + 300, home.z);
        ChunkPos next = new ChunkPos(own.x + cell % 3 - 1, own.z + cell / 3 - 1);
        BlockPos middle = own.getMiddleBlockPosition(helper.absolutePos(BlockPos.ZERO).getY() + 6);
        level.getChunk(own.x, own.z);
        chunks.addRegionTicket(TicketType.PORTAL, next, 0, middle);
        try {
            // Takes note of the ticket. The land itself is made by others, and nothing of it is done before this test returns.
            chunks.tick(() -> false, false);
            helper.assertTrue(chunks.hasChunk(next.x, next.z) && chunks.getChunkNow(next.x, next.z) == null,
                    "Setup: the chunk must have its ticket and not be finished");
            Cow owner = EntityType.COW.create(level);
            owner.setPos(Vec3.atBottomCenterOf(middle));
            AgingService.tickAura(owner, 200);
            helper.assertTrue(chunks.getChunkNow(next.x, next.z) == null, "The server stood still until the land was made");
        }
        finally {
            chunks.removeRegionTicket(TicketType.PORTAL, next, 0, middle);
        }
        helper.succeed();
    }

    private static Cow still(GameTestHelper helper, Vec3 at) {
        Cow cow = EntityType.COW.create(helper.getLevel());
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(at);
        helper.assertTrue(helper.getLevel().addFreshEntity(cow), "Setup: the cow was not added");
        return cow;
    }

    @GameTest(template = "empty", batch = "gd_body_temperature")
    public static void frostAndColdSlowAgingWhileHeatSpeedsItUp(GameTestHelper helper) {
        var pos = new BlockPos(1, 2, 1);
        var target = helper.spawn(EntityType.COW, pos);
        var warm = helper.spawn(EntityType.COW, pos);
        try {
            float normal = AgingRate.speed(warm);
            helper.assertTrue(normal == AgingRate.speed(target), "The temperature controls must agree");
            target.setTicksFrozen(1);
            float cold = AgingRate.speed(target);
            helper.assertTrue(cold < normal, "Vanilla frost did not slow aging");
            target.setTicksFrozen(0);
            target.addEffect(new MobEffectInstance(ModStatusEffects.FREEZE, 40));
            helper.assertTrue(target.getTicksFrozen() == 0 && AgingRate.speed(target) == cold,
                    "Freeze must count as cold before the first frost tick");
            target.removeEffect(ModStatusEffects.FREEZE);
            Interplay.charge(target, Element.COLD, 1, 40, warm.getUUID());
            helper.assertTrue(AgingRate.speed(target) == cold, "A cold charge must slow aging by itself");
            target.setTicksFrozen(1);
            helper.assertTrue(AgingRate.speed(target) == cold, "A single cold exposure was counted twice");
            Interplay.charge(warm, Element.FIRE, 1, 40, target.getUUID());
            helper.assertTrue(!warm.isOnFire() && AgingRate.speed(warm) > normal,
                    "A fire charge without actual flames must raise the aging rate");
        }
        finally {
            target.discard();
            warm.discard();
        }
        helper.succeed();
    }
}
