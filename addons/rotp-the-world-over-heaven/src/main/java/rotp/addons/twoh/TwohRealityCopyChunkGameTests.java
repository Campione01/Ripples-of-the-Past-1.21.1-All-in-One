package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.LockSupport;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.realm.RealmEvolution;
import rotp.addons.twoh.realm.RealmRecovery;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.realm.mixin.RealmTicketAccess;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealityCopyChunkGameTests {
    private static final ResourceLocation EARS = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_ears");
    private static final Vec3 CAST_ORIGIN = new Vec3(430.5, 104, 6.5);

    private TwohRealityCopyChunkGameTests() {}

    @GameTest(template = "empty", batch = "twohRealityCopyColdChunks", timeoutTicks = 780)
    public static void absorbedEarsCopyHeavenWithColdChunks(GameTestHelper helper) throws IOException, ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requireRealityCopyFixture"), "D4C fixture is missing");
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var heaven = TwohRealmGameTests.heavenLevel(level);
        // Use a fresh room away from the Heaven spawn and leave its chunks to the cast's tickets.
        RealmRecovery.get(level.getServer()).allocateArenaSlot();
        var caster = new TwohMockPlayer(helper);
        caster.setPos(CAST_ORIGIN);
        caster.setNoGravity(true);
        level.addNewPlayer(caster);
        BlockPos marker = caster.blockPosition().below();
        level.setBlockAndUpdate(marker, Blocks.GOLD_BLOCK.defaultBlockState());
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(caster);
        power.setStand(type);
        helper.assertTrue(type.summon(caster, power), "Could not summon TWOH");
        ItemStack ears = new ItemStack(BuiltInRegistries.ITEM.get(EARS));
        var absorb = Class.forName("rotp.addons.d4c.D4CCorpseEvents").getMethod("absorb", ServerPlayer.class, ItemStack.class);
        var absorbed = Class.forName("rotp.addons.d4c.D4CSaintCorpse")
                .getMethod("absorbed", net.minecraft.world.entity.LivingEntity.class);
        helper.assertTrue(((ItemStack) absorb.invoke(null, caster, ears)).isEmpty()
                && Set.of(EARS).equals(absorbed.invoke(null, caster))
                && RealmEvolution.absorbedParts(caster) == 1,
                "The real D4C ears did not get absorbed");
        TwohSoulEnergy.set(caster, 100_000);
        var variation = power.getMoveset().getAbility(TwohRealm.COPY_ABILITY_NAME);
        helper.assertTrue(variation != null, "The Reality Copy variation is missing");
        variation.onKeyPress(level, caster, null, InputMethod.CLICK, 0F, BufferingState.clickOnly());
        var frame = TwohRealm.realityCopyProgress(caster).orElseThrow();
        helper.assertTrue(frame.radius() == 69 && frame.sourceCenter().equals(caster.blockPosition()),
                "The default one-part Reality Copy did not use the replay radius");
        helper.assertTrue(heaven.getChunkSource().getChunkNow(frame.arenaCenter().getX() >> 4,
                frame.arenaCenter().getZ() >> 4) == null, "The destination fixture was already warm");
        String ticket = ((RealmTicketAccess) heaven.getChunkSource().chunkMap.getDistanceManager())
                .twoh$ticketDebug(new ChunkPos(frame.arenaCenter()).toLong());
        helper.assertTrue(ticket.contains("rotp_twoh_copy_preparation") && ticket.contains(" 33 "),
                "A cold copy must request FULL data without a broad entity-ticking arena ticket: " + ticket);
        int started = level.getServer().getTickCount();
        long startedAt = System.nanoTime();
        var logger = LogUtils.getLogger();
        helper.onEachTick(() -> {
            int elapsed = level.getServer().getTickCount() - started;
            if (Boolean.getBoolean("rotp.twoh.gametest.traceRealityCopy")
                    && (elapsed == 0 || elapsed == 25 || elapsed == 50 || elapsed == 75 || elapsed == 99 || elapsed == 100)) {
                logger.info("UD-D08 replay tick={} session={} radius={} source={} destination={}", elapsed,
                        frame.sessionId(), frame.radius(), frame.sourceCenter(), frame.arenaCenter());
                trace(level, frame.sourceCenter(), frame.radius());
                trace(heaven, frame.arenaCenter(), frame.radius());
            }
            var progress = TwohRealm.realityCopyProgress(caster);
            if (caster.serverLevel() == level && progress.isEmpty()) {
                helper.fail("The cold Reality Copy was cancelled at tick " + elapsed + " before entering Heaven");
            }
            if (progress.isPresent() && progress.get().processed() == 0) {
                // GameTestServer runs as fast as it can. Give async generation the normal 20 TPS preparation window.
                long due = startedAt + elapsed * 50_000_000L;
                for (long left = due - System.nanoTime(); left > 0 && !Thread.currentThread().isInterrupted();
                        left = due - System.nanoTime()) {
                    LockSupport.parkNanos(left);
                }
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(caster.serverLevel() == heaven,
                        "Still waiting for the cold Reality Copy to open"))
                .thenExecute(() -> {
                    helper.assertTrue(heaven.getBlockState(frame.arenaCenter().below()).is(Blocks.GOLD_BLOCK),
                            "The source platform did not reach the destination");
                    RealmService.back(caster);
                })
                .thenSucceed();
    }

    private static void trace(ServerLevel level, BlockPos center, int radius) {
        var cache = level.getChunkSource();
        List<ChunkPos> missing = new ArrayList<>();
        for (int x = (center.getX() - radius) >> 4; x <= (center.getX() + radius) >> 4; x++) {
            for (int z = (center.getZ() - radius) >> 4; z <= (center.getZ() + radius) >> 4; z++) {
                if (cache.getChunkNow(x, z) == null) missing.add(new ChunkPos(x, z));
            }
        }
        String first = missing.isEmpty() ? "-" : cache.getChunkDebugData(missing.getFirst()).replace('\n', '/');
        LogUtils.getLogger().info("UD-D08 replay dimension={} boxCenter={} boxMissingCount={} boxMissing={} firstStatus={}",
                level.dimension().location(), new ChunkPos(center), missing.size(), missing, first);
    }
}
