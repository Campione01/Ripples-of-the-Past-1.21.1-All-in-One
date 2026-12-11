package rotp.addons.mandom.state;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.mandom.MandomAddon;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.WorldEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(MandomAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MandomWorldEffectsGameTests {
    private static final ResourceLocation DISPEL_TEST = MandomAddon.id("gametest_nullification");

    private MandomWorldEffectsGameTests() {}

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_c8_rewind_anchor", timeoutTicks = 360)
    public static void mandomWorldEffectCancelsRewindWindowWithoutRewinding(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos changed = helper.absolutePos(new BlockPos(1, 3, 1));
        FakePlayer owner = player(helper, "MandomWindow", 1.5D);
        FakePlayer otherOwner = player(helper, "MandomOther", 2.5D);
        FakePlayer actor = player(helper, "WindowCanceller", 3.5D);
        Runnable cleanup = () -> {
            actor.discard();
            owner.discard();
            otherOwner.discard();
            level.setBlock(changed, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        };
        guard(cleanup, () -> {
            StandPower power = PowerClass.STAND.attachGet(owner);
            power.setStand(MandomAddon.MANDOM.get());
            PowerClass.STAND.attachGet(otherOwner).setStand(MandomAddon.MANDOM.get());
            helper.assertTrue(MandomAddon.isMandomUser(owner) && MandomAddon.isMandomUser(otherOwner),
                    "Fixture: Mandom was not granted to both owners");
            helper.assertTrue(level.getBlockState(changed).isAir()
                    && WorldEffects.list(level).stream().noneMatch(row -> row.owner() == owner),
                    "C8: a rewind window was listed without native samples");

            long firstSample = 20L - level.getGameTime() % 20L;
            helper.runAfterDelay(firstSample + 61L, () -> guard(cleanup, () -> {
                level.setBlock(changed, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                helper.runAfterDelay(60, () -> guard(cleanup, () -> {
                    WorldEffects.Entry row = row(helper, owner);
                    WorldEffects.Entry other = row(helper, otherOwner);
                    helper.assertTrue(!row.key().equals(other.key())
                            && row.type() == WorldEffects.Type.REWIND_ANCHOR
                            && row.name().equals(Component.translatable("action.rotp_mandom.time_rewind"))
                            && row.magnitude() == null && row.bounds() == null
                            && row.canCancel() && !row.canAlter(),
                            "C8: Mandom's live owner and cancellation-only anchor metadata were not published");
                    helper.assertTrue(!row.alter(actor, 1.0D) && WorldEffects.find(level, row.key()).isPresent(),
                            "C8: an unsupported anchor alteration changed the window");
                    helper.runAfterDelay(20, () -> guard(cleanup, () -> {
                        helper.assertTrue(WorldEffects.find(level, row.key()).isPresent()
                                && row(helper, owner).key().equals(row.key()),
                                "C8: rolling samples changed the active Mandom occurrence ID");

                        float stamina = power.getStamina();
                        helper.assertTrue(row.cancel(actor),
                                "C8: cancelling Mandom's live rewind window was refused");
                        helper.assertTrue(power.getAbilityCooldown("time_rewind") == MandomRollbackGate.COOLDOWN_TICKS
                                && power.getStamina() == stamina && level.getBlockState(changed).is(Blocks.STONE),
                                "C8: cancellation must charge the native cooldown without a rewind or refund");
                        helper.assertTrue(WorldEffects.find(level, row.key()).isEmpty() && !row.cancel(actor)
                                && MandomRewindService.rewind(level, owner, null)
                                        == MandomRewindService.Result.HISTORY_NOT_READY,
                                "C8: cancellation left the old rewind window usable");
                        helper.assertTrue(WorldEffects.find(level, other.key()).isPresent(),
                                "C8: cancelling one owner's window dropped the other owner's shared history");

                        helper.runAfterDelay(20, () -> guard(cleanup, () -> {
                            helper.assertTrue(WorldEffects.list(level).stream().noneMatch(entry -> entry.owner() == owner)
                                    && MandomRewindService.rewind(level, owner, null)
                                            == MandomRewindService.Result.HISTORY_NOT_READY,
                                    "C8: the next sample reopened a cancelled window with old history");
                            helper.runAfterDelay(120, () -> guard(cleanup, () -> {
                                WorldEffects.Entry next = row(helper, owner);
                                helper.assertTrue(!next.key().equals(row.key()) && !row.cancel(actor)
                                        && WorldEffects.find(level, next.key()).isPresent(),
                                        "C8: a stale row reached a replacement rewind window");
                                helper.assertTrue(next.cancel(actor) && other.cancel(actor)
                                        && MandomRewindService.blockRecordCount(level) == -1,
                                        "C8: dropping the last window left the native block journal open");
                                cleanup.run();
                                helper.succeed();
                            }));
                        }));
                    }));
                }));
            }));
        });
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_r773_dispel_range", timeoutTicks = 230)
    public static void rangeNullificationClosesMandomWindowInTimePhase(GameTestHelper helper) {
        assertDispelClosesOnlyMatchedWindow(helper, false);
    }

    @GameTest(template = "empty", templateNamespace = "rotp_mandom",
            batch = "mandom_r773_dispel_contact", timeoutTicks = 230)
    public static void contactNullificationClosesOnlyTouchedMandomWindow(GameTestHelper helper) {
        assertDispelClosesOnlyMatchedWindow(helper, true);
    }

    private static void assertDispelClosesOnlyMatchedWindow(GameTestHelper helper, boolean contact) {
        ServerLevel level = helper.getLevel();
        BlockPos changed = helper.absolutePos(new BlockPos(1, 3, 1));
        FakePlayer caster = player(helper, "MandomDispel", 1.5D);
        FakePlayer owner = player(helper, "MandomTouched", contact ? 5.5D : 2.5D);
        FakePlayer unhit = player(helper, "MandomUnhit", contact ? 3.5D : 5.5D);
        Runnable cleanup = () -> {
            caster.discard();
            owner.discard();
            unhit.discard();
            level.setBlock(changed, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        };
        guard(cleanup, () -> {
            StandPower ownerPower = PowerClass.STAND.attachGet(owner);
            StandPower casterPower = PowerClass.STAND.attachGet(caster);
            ownerPower.setStand(MandomAddon.MANDOM.get());
            casterPower.setStand(MandomAddon.MANDOM.get());
            PowerClass.STAND.attachGet(unhit).setStand(MandomAddon.MANDOM.get());

            long firstSample = 20L - level.getGameTime() % 20L;
            helper.runAfterDelay(firstSample + 61L, () -> guard(cleanup, () -> {
                level.setBlock(changed, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                helper.runAfterDelay(60L, () -> guard(cleanup, () -> {
                    WorldEffects.Entry hit = row(helper, owner);
                    WorldEffects.Entry own = row(helper, caster);
                    WorldEffects.Entry other = row(helper, unhit);
                    int records = MandomRewindService.blockRecordCount(level);
                    float stamina = ownerPower.getStamina();
                    Vec3 ownerPosition = owner.position();
                    helper.assertTrue(level.getBlockState(changed).is(Blocks.STONE) && records > 0,
                            "R773_DISPEL_MANDOM_JOURNAL_FIXTURE");

                    if (contact) {
                        StandNullificationEvent.postContact(caster, List.of(owner), DISPEL_TEST);
                    }
                    else {
                        postRangeAndAssertTimePhase(helper, caster, ownerPosition, hit.key());
                    }

                    helper.assertTrue(WorldEffects.find(level, hit.key()).isEmpty()
                                    && ownerPower.getAbilityCooldown("time_rewind") == MandomRollbackGate.COOLDOWN_TICKS,
                            "R773_DISPEL_MANDOM_NATIVE_COOLDOWN");
                    helper.assertTrue(WorldEffects.find(level, own.key()).isPresent()
                                    && casterPower.getAbilityCooldown("time_rewind") == 0,
                            "R773_DISPEL_MANDOM_OWNER_PROTECTED");
                    helper.assertTrue(WorldEffects.find(level, other.key()).isPresent()
                                    && MandomRewindService.blockRecordCount(level) == records,
                            "R773_DISPEL_MANDOM_OTHER_WINDOW_AND_JOURNAL_KEPT");
                    helper.assertTrue(level.getBlockState(changed).is(Blocks.STONE)
                                    && owner.position().equals(ownerPosition) && ownerPower.getStamina() == stamina
                                    && MandomRewindService.rewind(level, owner, null)
                                            == MandomRewindService.Result.HISTORY_NOT_READY,
                            "R773_DISPEL_MANDOM_NO_REWIND_OR_REFUND");

                    helper.runAfterDelay(20L, () -> guard(cleanup, () -> {
                        helper.assertTrue(WorldEffects.find(level, hit.key()).isEmpty()
                                        && MandomRewindService.rewind(level, owner, null)
                                                == MandomRewindService.Result.HISTORY_NOT_READY
                                        && row(helper, caster).key().equals(own.key())
                                        && row(helper, unhit).key().equals(other.key()),
                                "R773_DISPEL_MANDOM_SAMPLER_DID_NOT_REOPEN_CLOSED_WINDOW");
                        cleanup.run();
                        helper.succeed();
                    }));
                }));
            }));
        });
    }

    private static void postRangeAndAssertTimePhase(GameTestHelper helper, FakePlayer caster,
            Vec3 centre, WorldEffects.Key hit) {
        boolean[] closedBeforeOthers = { false };
        Consumer<StandNullificationEvent.Others> observer = event -> {
            if (event.getCaster() == caster && event.getSource().equals(DISPEL_TEST)) {
                closedBeforeOthers[0] = WorldEffects.find(event.getLevel(), hit).isEmpty();
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, StandNullificationEvent.Others.class, observer);
        try {
            StandNullificationEvent.post(caster, centre, 1.25D, DISPEL_TEST);
        }
        finally {
            NeoForge.EVENT_BUS.unregister(observer);
        }
        helper.assertTrue(closedBeforeOthers[0], "R773_DISPEL_MANDOM_TIME_PHASE_FIRST");
    }

    private static FakePlayer player(GameTestHelper helper, String name, double x) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        Vec3 position = helper.absoluteVec(new Vec3(x, 2.0D, 1.5D));
        player.moveTo(position.x, position.y, position.z, 0.0F, 0.0F);
        player.setNoGravity(true);
        player.setInvulnerable(true);
        helper.getLevel().addNewPlayer(player);
        return player;
    }

    private static WorldEffects.Entry row(GameTestHelper helper, FakePlayer owner) {
        return WorldEffects.list(helper.getLevel()).stream()
                .filter(entry -> entry.key().modId().equals(MandomAddon.MOD_ID) && entry.owner() == owner)
                .findFirst().orElseThrow(() -> new GameTestAssertException("C8: Mandom's ready window was not listed"));
    }

    private static void guard(Runnable cleanup, Runnable action) {
        try {
            action.run();
        }
        catch (RuntimeException | Error exception) {
            cleanup.run();
            throw exception;
        }
    }
}
