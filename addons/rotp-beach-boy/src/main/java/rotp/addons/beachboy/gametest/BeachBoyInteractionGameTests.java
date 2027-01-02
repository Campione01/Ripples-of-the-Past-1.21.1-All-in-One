package rotp.addons.beachboy.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.beachboy.BeachBoyAddon;
import rotp.addons.beachboy.entity.BeachBoyHookEntity;
import rotp.addons.beachboy.entity.BeachBoyStandEntity;
import rotp.addons.beachboy.util.BeachBoyCombatUtil;
import rotp.addons.beachboy.util.BeachBoyLine;
import rotp.addons.beachboy.util.BeachBoyStandUtil;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.impl.powers.hamon.abilities.HamonOverdriveAbility;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.KnockbackCollisionImpact;
import rotp.core.mechanics.resolve.ResolveCounter;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;

@GameTestHolder(BeachBoyAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BeachBoyInteractionGameTests {
    private static final short OVERDRIVE_KEY = 1;

    private BeachBoyInteractionGameTests() {}

    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void statsMatchDonor(GameTestHelper helper) {
        var stats = BeachBoyAddon.BEACH_BOY.get().getStandStats();
        helper.assertTrue(stats.getBasePrecision() == 16.0 && stats.precision(1.0F) == 18.0,
                "Expected precision 16/18, got " + stats.getBasePrecision() + "/" + stats.precision(1.0F));
        helper.assertTrue(stats.power() == 8.0 && stats.power(1.0F) == 10.0, "Expected power 8/10");
        helper.assertTrue(stats.speed() == 14.0 && stats.speed(1.0F) == 16.0, "Expected speed 14/16");
        helper.assertTrue(stats.rangeEffective() == 100.0 && stats.rangeMax() == 100.0, "Expected range 100/100");
        helper.assertTrue(stats.durability() == 8.0 && stats.durability(1.0F) == 10.0, "Expected durability 8/10");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void remoteHookKeepsPlayerChat(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            StandEntity stand = scene.summon(scene.owner, BeachBoyAddon.BEACH_BOY.get());
            StandEntityManualControlToggle.on(helper.getLevel(), stand);
            helper.assertTrue(stand.isManuallyControlled() && BeachBoyStandUtil.findHook(scene.owner) != null,
                    "Remote control did not create a hook");
            var event = new ServerChatEvent(scene.owner, "hello", Component.literal("hello"));
            helper.assertTrue(!ResolveCounter.messageAsStand(event), "The hook spoke for the player");
            ResolveCounter.onChatMessage(event);
            helper.assertTrue(!event.isCanceled(), "Remote control cancelled ordinary player chat");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void aFullPackKeepsTheRodAwayAndLosesNothing(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer owner = scene.owner;
            EntityStandType type = BeachBoyAddon.BEACH_BOY.get();
            StandPower power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "Stand grant failed");
            var pack = owner.getInventory();
            for (int slot = 0; slot < pack.items.size(); slot++) {
                pack.setItem(slot, new ItemStack(slot == 0 ? Items.DIAMOND_SWORD : Items.DIRT));
            }
            pack.selected = 0;
            type.onUserSummonCommand(owner, power);
            helper.assertTrue(!power.isSummoned() && owner.getMainHandItem().is(Items.DIAMOND_SWORD),
                    "A full pack did not keep Beach Boy away, or the sword left the hand");

            pack.setItem(9, ItemStack.EMPTY);
            type.onUserSummonCommand(owner, power);
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "One free slot did not let Beach Boy come");
            stand.tick();
            helper.assertTrue(BeachBoyStandUtil.isRodItem(pack.getItem(9)) && owner.getMainHandItem().is(Items.DIAMOND_SWORD),
                    "The rod did not go to the free slot: " + pack.getItem(9));

            pack.setItem(9, new ItemStack(Items.DIRT));
            stand.tick();
            helper.assertTrue(!power.isSummoned() && owner.getMainHandItem().is(Items.DIAMOND_SWORD),
                    "A rod gone from a full pack came back in place of the sword");
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(3.0)).isEmpty(),
                    "Something of the pack fell to the ground");
            pack.clearContent();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, batch = "beach_hook_aim", timeoutTicks = 20)
    public static void hookPrefersRayHitToTouchingMob(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            scene.owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BeachBoyAddon.BEACH_BOY_ROD.get()));
            Zombie touching = EntityType.ZOMBIE.create(helper.getLevel());
            Zombie aimed = EntityType.ZOMBIE.create(helper.getLevel());
            try {
                touching.setPos(scene.owner.position().add(5.0, 0.0, 0.0));
                aimed.setPos(touching.position().add(1.5, 0.0, 0.0));
                helper.assertTrue(helper.getLevel().addFreshEntity(touching) && helper.getLevel().addFreshEntity(aimed),
                        "Could not spawn both hook targets");
                helper.assertTrue(scene.castThrough(touching).getHookedEntity() == aimed,
                        "The hook must hit the mob ahead before falling back to a mob around the ray origin");
                scene.hook.discard();
                aimed.discard();
                helper.assertTrue(scene.castThrough(touching).getHookedEntity() == touching,
                        "A ray miss must still hook the touching mob");
            }
            finally {
                aimed.discard();
                touching.discard();
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void standPunchCrossesLine(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            scene.cast();
            StandEntity stand = scene.summon(scene.attacker, ModStands.STAR_PLATINUM.get());
            stand.moveTo(scene.attacker.getX(), scene.attacker.getY(), scene.attacker.getZ(), 180.0F, 0.0F);
            stand.setYHeadRot(180.0F);
            helper.assertTrue(StandEntityPunchAbility.validatePunchTarget(stand, new ActionTarget(scene.target))
                    .isEmpty(helper.getLevel()), "The Stand can reach the zombie without the line");
            helper.assertTrue(StandEntityPunchAbility.getFreshPunchTarget(stand, ActionTarget.EMPTY).getEntity() == scene.target,
                    "The user's ray crossed the line but the punch missed the hooked zombie");
            scene.attacker.setYRot(180.0F);
            scene.attacker.setYHeadRot(180.0F);
            helper.assertTrue(StandEntityPunchAbility.getFreshPunchTarget(stand, ActionTarget.EMPTY).getEntity() != scene.target,
                    "Both rays missed the line but the punch still found the zombie");
            helper.assertTrue(StandEntityPunchAbility.getFreshPunchTarget(stand, new ActionTarget(scene.hook))
                    .getEntity() == scene.target, "A punch at the hook did not reach its host");
            stand.setYRot(0.0F);
            stand.setYHeadRot(0.0F);
            helper.assertTrue(StandEntityPunchAbility.getFreshPunchTarget(stand, ActionTarget.EMPTY).getEntity() == scene.target,
                    "The Stand's own ray did not find the line after the user missed");
            StandEntityManualControlToggle.on(helper.getLevel(), stand);
            helper.assertTrue(stand.isManuallyControlled()
                    && StandEntityPunchAbility.getFreshPunchTarget(stand, ActionTarget.EMPTY).getEntity() == scene.target,
                    "Manual control did not aim from the Stand");
            scene.hook.setLineThornsEnabled(false);
            helper.assertTrue(StandEntityPunchAbility.getFreshPunchTarget(stand, ActionTarget.EMPTY).getEntity() != scene.target,
                    "A line without thorns conducted the punch");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void hamonCrossesLineBeyondNormalReach(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            scene.cast();
            ServerPlayer user = scene.attacker;
            PlayerPower power = scene.giveHamon();
            var overdrive = (HamonOverdriveAbility) power.getAbility("hamon_overdrive");
            var actions = LivingComponentAction.getComponent(user);
            actions.entityAim.setTarget(ActionTarget.EMPTY);
            helper.assertTrue(!ActionTargetRange.isEntityWithinRange(user, scene.target,
                    ActionTargetRange.DEFAULT_ENTITY_RANGE_SQ), "The hooked zombie is inside normal Overdrive reach");
            helper.assertTrue(HamonAbilityHelpers.getAimTarget(user, user.level()).getEntity() == scene.target,
                    "An empty aim across the line did not find the hooked zombie");
            actions.entityAim.setTarget(new ActionTarget(scene.owner));
            helper.assertTrue(HamonAbilityHelpers.getAimTarget(user, user.level()).getEntity() == scene.owner,
                    "The line replaced a different entity target");
            actions.entityAim.setTarget(new ActionTarget(scene.target));
            scene.hook.setLineThornsEnabled(false);
            helper.assertTrue(!overdrive.checkSpecificConditions(power).isPositive(),
                    "An unarmed line bypassed the normal Overdrive range");
            actions.entityAim.setTarget(ActionTarget.EMPTY);
            helper.assertTrue(!HamonAbilityHelpers.hamonHurt(null, user, 1.0F), "A line without thorns carried Hamon");
            scene.hook.setLineThornsEnabled(true);
            helper.assertTrue(overdrive.checkSpecificConditions(power).isPositive(), "Overdrive refused the line target");
            float before = scene.target.getHealth();
            var action = overdrive.initActionOnAbilityUse(user.level(), user, user, null);
            actions.setAction(action, user, SyncType.NO_SYNC);
            actions.tick();
            helper.assertTrue(scene.target.getHealth() < before, "Overdrive lost the line target before its hit");
            float after = scene.target.getHealth();
            helper.assertTrue(HamonAbilityHelpers.hamonHurt(null, user, 1.0F) && scene.target.getHealth() < after,
                    "Direct Hamon damage with no ordinary target did not travel along the line");
        }
        helper.succeed();
    }

    // 1.16: the crosshair may be on the ground behind the line or on a wall before it, the Hamon runs along the line.
    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void hamonAimedAtALineReachesTheHookedOneWithABlockUnderTheCrosshair(GameTestHelper helper) {
        overdriveAtTheLine(helper, false);
        overdriveAtTheLine(helper, true);
        helper.succeed();
    }

    /** One Overdrive at a line over the ground. behindWall: with a block between the user's eyes and the line. */
    private static void overdriveAtTheLine(GameTestHelper helper, boolean behindWall) {
        Map<BlockPos, BlockState> saved = new HashMap<>();
        String place = behindWall ? "behind a wall" : "with the ground behind it";
        try (Scene scene = new Scene(helper)) {
            scene.cast();
            ServerPlayer user = scene.attacker;
            PlayerPower power = scene.giveHamon();
            Vec3 line = scene.lineAt(user.getX());
            user.moveTo(user.getX(), scene.owner.getY() + 1.5, line.z - 1.5, 0.0F, 0.0F);
            Vec3 toLine = line.subtract(user.getEyePosition());
            user.setXRot((float) -Math.toDegrees(Math.atan2(toLine.y, toLine.z)));
            BlockPos ground = BlockPos.containing(line.x, scene.owner.getY() - 0.5, line.z);
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 2; z++) {
                    place(helper, saved, ground.offset(x, 0, z));
                }
            }
            BlockPos wall = null;
            if (behindWall) {
                wall = BlockPos.containing(user.getEyePosition().add(user.getLookAngle().scale(0.9)));
                place(helper, saved, wall);
            }
            LivingComponentAction.getComponent(user).entityAim.setTarget(crosshair(helper, user, wall));
            float before = scene.target.getHealth();
            helper.assertTrue(pressOverdrive(user, power), "Overdrive refused a line " + place);
            helper.assertTrue(scene.target.getHealth() < before, "Overdrive at a line " + place + " did not hurt the hooked zombie");
        }
        finally {
            saved.forEach((pos, state) -> helper.getLevel().setBlock(pos, state, Block.UPDATE_CLIENTS));
        }
    }

    private static void place(GameTestHelper helper, Map<BlockPos, BlockState> saved, BlockPos pos) {
        saved.putIfAbsent(pos, helper.getLevel().getBlockState(pos));
        helper.getLevel().setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /** What the user's crosshair picks among the blocks. expected: the block it must be, null for any but none. */
    private static ActionTarget crosshair(GameTestHelper helper, ServerPlayer user, BlockPos expected) {
        ActionTarget picked = ActionTarget.fromVanilla(user.pick(user.blockInteractionRange(), 1.0F, false));
        helper.assertTrue(picked.getType() == ActionTarget.TargetType.BLOCK
                && (expected == null || picked.getBlockPos().equals(expected)), "premise: the crosshair is not on the block");
        return picked;
    }

    // checked, then started, as the server does with a press from the client
    private static boolean pressOverdrive(ServerPlayer user, PlayerPower power) {
        var overdrive = power.getAbility("hamon_overdrive");
        // the moves are checked once a tick, and the aim was set in this one
        power.recomputeAvailableMoves();
        if (!AbilityInput.withConditionCheck(overdrive, user)) {
            return false;
        }
        BufferingState result = BufferingState.clickOnly();
        AbilityInput.keyPress(OVERDRIVE_KEY, overdrive, user, null, InputMethod.CLICK, 0, result, overdrive.getAbilityId());
        AbilityInput.keyRelease(OVERDRIVE_KEY, user);
        LivingComponentAction.getComponent(user).tick();
        return result.isActionSuccess;
    }

    // The lash's block impact asks the core to sweep what the blocks stopped of this tick's swing, never the creature's
    // world position (which reached as far as its coordinates and loaded the chunks on the way).
    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void whipBlockImpactSweepsOnlyTheBlockedSwing(GameTestHelper helper) {
        Map<BlockPos, BlockState> saved = new HashMap<>();
        try (Scene scene = new Scene(helper)) {
            scene.cast();
            BeachBoyStandEntity stand = BeachBoyStandUtil.getStand(scene.owner);
            helper.assertTrue(stand != null, "The owner has no Stand");
            Zombie zombie = scene.target;
            BlockPos feet = zombie.blockPosition();
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 2; y++) {
                    for (int z = -1; z <= 1; z++) {
                        if (x == 0 && z == 0 && (y == 0 || y == 1)) {
                            continue;
                        }
                        BlockPos wall = feet.offset(x, y, z);
                        saved.putIfAbsent(wall, helper.getLevel().getBlockState(wall));
                        helper.getLevel().setBlock(wall, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
            List<Vec3> swept = new ArrayList<>();
            zombie.setData(ModDataAttachmentTypes.KB_IMPACT, new KnockbackCollisionImpact(zombie) {
                @Override
                public boolean collideBreakBlocks(Vec3 requested, Vec3 clipped, Level level) {
                    if (isActive()) {
                        swept.add(requested);
                    }
                    return false;
                }
            });
            stand.playWhip(false);
            Vec3 origin = BeachBoyHookEntity.getRodTip(scene.owner, 1.0F);
            List<Vec3> arc = BeachBoyCombatUtil.buildWhipArc(origin, scene.owner.getLookAngle(), false,
                    stand.isWhipLeftToRight(), stand.isWhipUpward(), 0.0F, BeachBoyCombatUtil.whipRange(scene.owner, false));
            Vec3 dest = arc.get(arc.size() - 1).subtract(0.0, zombie.getBbHeight() * 0.45, 0.0);
            Vec3 before = zombie.position();
            BeachBoyCombatUtil.tickWhippedHost(stand);
            helper.assertTrue(swept.size() == 1 && stand.getWhipTicks() == 0,
                    "The walled-in zombie did not take one block impact and end the swing: " + swept.size());
            Vec3 requested = swept.getFirst();
            helper.assertTrue(requested.distanceTo(dest.subtract(zombie.position())) < 1.0E-6,
                    "The sweep was not what was left of the swing: " + requested + " for the zombie at " + zombie.position());
            helper.assertTrue(!requested.equals(before) && requested.length() <= dest.distanceTo(before) + 0.01,
                    "The sweep reached further than the swing: " + requested);
        }
        finally {
            saved.forEach((pos, state) -> helper.getLevel().setBlock(pos, state, Block.UPDATE_CLIENTS));
        }
        helper.succeed();
    }

    // The rod's whip sweeps 8.5 blocks at size 1; the user's body size scales it.
    @GameTest(template = "empty", templateNamespace = BeachBoyAddon.MOD_ID, timeoutTicks = 20)
    public static void theWhipSweepsByTheUsersBodySize(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            scene.summon(scene.owner, BeachBoyAddon.BEACH_BOY.get());
            scene.owner.setYRot(-90.0F);
            scene.owner.setYHeadRot(-90.0F);
            for (double size : new double[] {0.5D, 1.0D, 2.0D}) {
                scene.owner.getAttribute(Attributes.SCALE).setBaseValue(size);
                boolean near = whipHits(scene, 7.0D);
                boolean far = whipHits(scene, 12.0D);
                helper.assertTrue(near == (size >= 1.0D) && far == (size > 1.0D), "At size " + size
                        + " the whip hit a zombie 7 blocks off: " + near + ", one 12 blocks off: " + far);
            }
        }
        helper.succeed();
    }

    private static boolean whipHits(Scene scene, double distance) {
        Zombie zombie = EntityType.ZOMBIE.create(scene.helper.getLevel());
        zombie.setPos(scene.owner.position().add(distance, 0.0, 0.0));
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        try {
            scene.helper.assertTrue(scene.helper.getLevel().addFreshEntity(zombie), "Could not spawn the zombie");
            BeachBoyCombatUtil.performWhip(scene.helper.getLevel(), scene.owner, StandPower.get(scene.owner), false);
            return zombie.getHealth() < zombie.getMaxHealth();
        }
        finally {
            zombie.discard();
        }
    }

    // The owner and zombie span one loaded chunk along X. The attacker faces south across the line, ten blocks
    // to the side of the zombie, so neither the crosshair nor the short aim ray can hit the hook itself.
    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final ServerPlayer owner;
        ServerPlayer attacker;
        Zombie target;
        BeachBoyHookEntity hook;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            BlockPos origin = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(origin);
            owner = player("BeachOwner", new Vec3(chunk.getMinBlockX() + 1.5, origin.getY() + 36, chunk.getMiddleBlockZ() + 0.5));
        }

        private ServerPlayer player(String name, Vec3 feet) {
            ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
            player.setGameMode(GameType.SURVIVAL);
            player.moveTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
            player.setYHeadRot(0.0F);
            player.yBodyRot = 0.0F;
            player.setNoGravity(true);
            helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add " + name);
            return player;
        }

        StandEntity summon(ServerPlayer player, EntityStandType type) {
            StandPower power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "Stand grant failed");
            helper.assertTrue(type.summon(player, power) && power.getSummonedStandEntity() != null, "Stand summon failed");
            return power.getSummonedStandEntity();
        }

        BeachBoyHookEntity castThrough(Zombie touching) {
            hook = new BeachBoyHookEntity(helper.getLevel(), owner);
            // The bobber moves before tracing. Start the trace inside the first mob at chest height.
            hook.setPos(touching.position().add(-2.0, 1.0, 0.0));
            hook.setDeltaMovement(2.0, 0.03, 0.0);
            helper.assertTrue(helper.getLevel().addFreshEntity(hook), "Could not spawn the flying hook");
            hook.tick();
            return hook;
        }

        void cast() {
            summon(owner, BeachBoyAddon.BEACH_BOY.get());
            attacker = player("BeachAttacker", owner.position().add(3.0, 0.0, -1.0));
            target = EntityType.ZOMBIE.create(helper.getLevel());
            target.setPos(owner.position().add(13.0, 0.0, 0.0));
            target.setNoAi(true);
            target.setNoGravity(true);
            helper.assertTrue(helper.getLevel().addFreshEntity(target), "Could not spawn the hooked zombie");
            hook = new BeachBoyHookEntity(helper.getLevel(), owner);
            hook.setLineThornsEnabled(true);
            hook.embedIn(target, false);
            helper.assertTrue(helper.getLevel().addFreshEntity(hook) && hook.getHookedEntity() == target,
                    "Could not embed the hook in the zombie");
        }

        PlayerPower giveHamon() {
            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(attacker);
            power.setPowerType(ModPlayerPowers.HAMON.get());
            var hamon = PlayerPower.getPowerData(attacker, ModPlayerPowers.HAMON).orElseThrow();
            hamon.learnSkill(ModHamonSkills.OVERDRIVE.get());
            hamon.setBreathStability(hamon.getMaxBreathStability());
            hamon.setEnergy(hamon.getMaxEnergy());
            return power;
        }

        /** The line's point at this world x; the line runs along x. */
        Vec3 lineAt(double x) {
            List<Vec3> path = BeachBoyLine.of(hook).orElseThrow().getPath(1.0F);
            for (int i = 1; i < path.size(); i++) {
                Vec3 a = path.get(i - 1);
                Vec3 b = path.get(i);
                if (a.x <= x && x <= b.x) {
                    return a.lerp(b, (x - a.x) / (b.x - a.x));
                }
            }
            throw new IllegalStateException("premise: the line does not pass x " + x + ": " + path);
        }

        private static void discard(ServerPlayer player) {
            StandPower power = StandPower.get(player);
            if (power != null && power.getSummonedStandEntity() != null) {
                StandEntityManualControlToggle.off(player.level(), power.getSummonedStandEntity(), false);
                power.getPowerType().forceUnsummon(player, power);
            }
            player.discard();
        }

        @Override
        public void close() {
            if (attacker != null) {
                LivingComponentAction.getComponent(attacker).setAction(null, SyncType.NO_SYNC);
                discard(attacker);
            }
            if (hook != null) {
                hook.discard();
            }
            if (target != null) {
                target.discard();
            }
            discard(owner);
        }
    }
}
