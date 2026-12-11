package rotp.addons.twoh;

import java.util.Set;

import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohDarkZeroingGameTests {
    private static final String GER = "geraddon";

    @GameTest(template = "empty", batch = "twoh_dark_zeroing")
    public static void o78ZeroingEndsOnlyReleasedDarkFields(GameTestHelper helper) {
        for (String name : new String[]{"dark_energy", "dark_tornado"}) {
            var user = new TwohMockPlayer(helper);
            var power = PowerClass.STAND.attachGet(user);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power.setStand(type);
            try {
                helper.assertTrue(type.summon(user, power), "Dark field caster's Stand did not summon");
                var stand = power.getSummonedStandEntity();
                power.setStamina(power.getMaxStamina());
                var press = BufferingState.clickOnly();
                power.getAbility(name).onKeyPress(helper.getLevel(), user, null, InputMethod.CLICK, 0, press);
                var cast = stand.getCurStandAction();
                helper.assertTrue(press.isActionSuccess && cast != null && cast.getPhase() == ActionPhase.WINDUP,
                        name + " did not enter windup");
                var covering = AABB.ofSize(stand.position(), 16, 16, 16);
                var authors = TwohTimeIntegration.zeroReleasedSkills(helper.getLevel(), covering);
                helper.assertTrue(cast.getPhase() == ActionPhase.WINDUP && authors.isEmpty(),
                        "Zeroing cancelled a charge that had not released");

                cast.setPhaseStart(ActionPhase.PERFORM);
                cast._tickAction();
                var away = AABB.ofSize(stand.position().add(new Vec3(64, 0, 0)), 6, 6, 6);
                authors = TwohTimeIntegration.zeroReleasedSkills(helper.getLevel(), away);
                helper.assertTrue(cast.getPhase() == ActionPhase.PERFORM && authors.isEmpty(),
                        "Zeroing ended a field outside the rewind");
                authors = TwohTimeIntegration.zeroReleasedSkills(helper.getLevel(), covering);
                helper.assertTrue(authors.equals(Set.of(user.getUUID())) && cast.getPhase() == ActionPhase.PERFORM,
                        "Committed zeroing did not report the field or cut the body animation");
                helper.assertTrue(TwohTimeIntegration.zeroReleasedSkills(helper.getLevel(), covering).isEmpty(),
                        "Committed zeroing reported an ended field twice");
            } finally {
                power.getPowerType().unsummon(user, power);
                user.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_lightning_zeroing")
    public static void o78ZeroingStopsPendingLightningBolts(GameTestHelper helper) {
        var level = helper.getLevel();
        var user = new TwohMockPlayer(helper);
        var power = PowerClass.STAND.attachGet(user);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        power.setStand(type);
        var origin = helper.absoluteVec(new Vec3(0.5, 1, 0.5));
        user.setPos(origin);
        var aim = origin.add(6, user.getEyeHeight(), 0);
        var block = net.minecraft.core.BlockPos.containing(aim);
        level.setBlockAndUpdate(block, net.minecraft.world.level.block.Blocks.OXIDIZED_COPPER.defaultBlockState());
        var region = AABB.ofSize(aim, 12, 12, 12);
        var far = AABB.ofSize(aim.add(64, 0, 0), 4, 4, 4);
        try {
            helper.assertTrue(type.summon(user, power), "Lightning caster's Stand did not summon");
            var stand = power.getSummonedStandEntity();
            power.setStamina(power.getMaxStamina());
            user.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, aim);
            stand.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, aim);
            var press = BufferingState.clickOnly();
            power.getAbility("lightning_strike").onKeyPress(level, user, null, InputMethod.CLICK, 0, press);
            var action = stand.getCurStandAction();
            helper.assertTrue(press.isActionSuccess && action != null && action.getPhase() == ActionPhase.WINDUP,
                    "Lightning failed to enter windup");
            helper.assertTrue(TwohTimeIntegration.zeroReleasedSkills(level, region).isEmpty()
                            && action.getPhase() == ActionPhase.WINDUP,
                    "Zeroing cancelled a lightning charge before release");

            action.setPhaseStart(ActionPhase.PERFORM);
            action._tickAction();
            var landed = level.getEntitiesOfClass(TwohLightningBolt.class, region);
            helper.assertTrue(!landed.isEmpty() && landed.size() < TwohTuning.LIGHTNING_BOLT_COUNT,
                    "Fixture did not publish the first bolt with later bolts still pending");
            helper.assertTrue(TwohTimeIntegration.zeroReleasedSkills(level, far).isEmpty(),
                    "Zeroing stopped a lightning cluster outside the rewind");
            helper.assertTrue(TwohTimeIntegration.zeroReleasedSkills(level, region).equals(Set.of(user.getUUID()))
                            && action.getPhase() == ActionPhase.PERFORM && !landed.getFirst().isRemoved(),
                    "Released lightning was not stopped without cancelling the body action or landed bolt");
            helper.assertTrue(TwohTimeIntegration.zeroReleasedSkills(level, region).isEmpty(),
                    "Stopped lightning was reported twice");
            for (int tick = 0; tick < 12 && action.getPhase() == ActionPhase.PERFORM; tick++) {
                action._tickAction();
            }
            helper.assertTrue(level.getEntitiesOfClass(TwohLightningBolt.class, region).equals(landed)
                            && action.getPhase() == ActionPhase.RECOVERY,
                    "Zeroed lightning spawned later bolts or lost its scheduled recovery");
        } finally {
            for (var bolt : level.getEntitiesOfClass(TwohLightningBolt.class, region)) {
                bolt.discard();
            }
            power.getPowerType().unsummon(user, power);
            user.discard();
            level.removeBlock(block, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_ger_lightning_rewind")
    public static void gerZeroingKeepsLandedLightningUntilItExpires(GameTestHelper helper) {
        if (!ModList.get().isLoaded(GER)) {
            helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requireGer"),
                    "The native lightning rewind fixture requires geraddon");
            helper.succeed();
            return;
        }

        var level = helper.getLevel();
        var caster = new TwohMockPlayer(helper);
        var zeroer = new TwohMockPlayer(helper);
        var casterPower = PowerClass.STAND.attachGet(caster);
        var gerPower = PowerClass.STAND.attachGet(zeroer);
        var twoh = TheWorldOverHeavenAddon.TWOH.get();
        var ger = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.fromNamespaceAndPath(GER, "ger_stand"));
        helper.assertTrue(ger != null, "The GER stand is missing from the native fixture");
        casterPower.setStand(twoh);
        gerPower.setStand(ger);

        // Keep the impact and the zeroer inside one marked chunk.
        BlockPos anchor = helper.absolutePos(BlockPos.ZERO);
        ChunkPos chunk = new ChunkPos(anchor);
        BlockPos target = new BlockPos(chunk.getMinBlockX() + 8, anchor.getY() + 9, chunk.getMinBlockZ() + 8);
        Vec3 aim = Vec3.atCenterOf(target);
        var previous = level.getBlockState(target);
        level.setBlockAndUpdate(target, Blocks.OXIDIZED_COPPER.defaultBlockState());
        caster.setPos(aim.add(-6, -caster.getEyeHeight(), 0));
        zeroer.setPos(aim.add(0, -1, 6));
        var region = new AABB(target).inflate(6);

        var beforeMark = TwohLightningBolt.create(level, aim, false);
        var expiredId = beforeMark.getUUID();
        var control = new ItemEntity(level, aim.x, aim.y + 2, aim.z, new ItemStack(Items.COBBLESTONE));
        try {
            helper.assertTrue(ger.summon(zeroer, gerPower) && WorldStateExemptions.isExempt(zeroer),
                    "The native GER user could not zero TWOH skills");
            gerPower.setStamina(gerPower.getMaxStamina());
            var rewind = Class.forName("rotp.addons.ger.state.GerRtzRewindService");
            helper.assertTrue(level.addFreshEntity(beforeMark), "Could not spawn the lightning present at the mark");
            assertGerSuccess(helper, rewind, "mark", rewind.getMethod("setMark",
                    ServerLevel.class, ServerPlayer.class, int.class).invoke(null, level, zeroer, 0));
            tickBolt(beforeMark, TwohTuning.LIGHTNING_VISUAL_TICKS);
            helper.assertTrue(beforeMark.isRemoved() && level.getEntity(expiredId) == null,
                    "The bolt present at the mark did not expire before the rewind");

            helper.assertTrue(twoh.summon(caster, casterPower), "Lightning caster's Stand did not summon");
            var stand = casterPower.getSummonedStandEntity();
            casterPower.setStamina(casterPower.getMaxStamina());
            caster.lookAt(Anchor.EYES, aim);
            stand.lookAt(Anchor.EYES, aim);
            var press = BufferingState.clickOnly();
            casterPower.getAbility("lightning_strike").onKeyPress(level, caster, null, InputMethod.CLICK, 0, press);
            var action = stand.getCurStandAction();
            helper.assertTrue(press.isActionSuccess && action != null && action.getPhase() == ActionPhase.WINDUP,
                    "Lightning failed to enter windup");
            action.setPhaseStart(ActionPhase.PERFORM);
            action._tickAction();
            var landed = level.getEntitiesOfClass(TwohLightningBolt.class, region);
            helper.assertTrue(!landed.isEmpty() && landed.size() < landed.getFirst().twohCastCount(),
                    "Lightning did not have a landed bolt with later bolts still pending");
            var landedIds = landed.stream().map(TwohLightningBolt::getUUID).toList();
            int ageBeforeRewind = 4;
            landed.forEach(bolt -> tickBolt(bolt, ageBeforeRewind));
            helper.assertTrue(level.addFreshEntity(control), "Could not spawn an ordinary post-mark item");

            assertGerSuccess(helper, rewind, "manual rewind", rewind.getMethod("rewind",
                    ServerLevel.class, ServerPlayer.class, LivingEntity.class, StandPower.class, float.class)
                    .invoke(null, level, zeroer, gerPower.getSummonedStandEntity(), gerPower, 200.0F));
            helper.assertTrue(level.getEntity(expiredId) == null, "GER resurrected an expired bolt from the mark");
            helper.assertTrue(control.isRemoved(), "GER kept an ordinary post-mark item");
            for (int i = 0; i < landed.size(); i++) {
                helper.assertTrue(level.getEntity(landedIds.get(i)) == landed.get(i) && !landed.get(i).isRemoved(),
                        "GER removed or replaced a landed bolt");
            }

            helper.assertTrue(TwohAttacks.activeStand(caster, stand) && action.getPhase() == ActionPhase.PERFORM,
                    "The lightning caster lost the ability to run the remaining schedule");
            for (int tick = 0; tick < 12 && action.getPhase() == ActionPhase.PERFORM; tick++) {
                action._tickAction();
            }
            helper.assertTrue(action.getPhase() == ActionPhase.RECOVERY
                            && level.getEntitiesOfClass(TwohLightningBolt.class, region).equals(landed),
                    "GER zeroing emitted another bolt or stopped the body's recovery animation");

            for (int i = 0; i < landed.size(); i++) {
                var bolt = landed.get(i);
                var id = landedIds.get(i);
                tickBolt(bolt, TwohTuning.LIGHTNING_VISUAL_TICKS - ageBeforeRewind - 1);
                helper.assertTrue(!bolt.isRemoved() && level.getEntity(id) == bolt,
                        "GER shortened the landed bolt's remaining lifetime");
                bolt.tick();
                helper.assertTrue(bolt.isRemoved() && level.getEntity(id) == null,
                        "GER extended the landed bolt's remaining lifetime");
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not run GER's native mark and rewind", failure);
        } finally {
            level.getEntitiesOfClass(TwohLightningBolt.class, region).forEach(TwohLightningBolt::discard);
            control.discard();
            level.setBlockAndUpdate(target, previous);
        }
        helper.succeed();
    }

    private static void tickBolt(TwohLightningBolt bolt, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            bolt.tick();
        }
    }

    private static void assertGerSuccess(GameTestHelper helper, Class<?> service, String operation, Object result)
            throws ReflectiveOperationException {
        if (!(result instanceof Enum<?> outcome && outcome.name().equals("SUCCESS"))) {
            Object refusal = service.getMethod("lastRefusalForTests").invoke(null);
            helper.fail("GER " + operation + " returned " + result + ": " + refusal);
        }
    }
}
