package rotp.addons.twoh.overwrite;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.Util;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.profiling.ActiveProfiler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohOvertimePreferences;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.impl.powers.hamon.entity.HamonZoomPunchEntity;
import rotp.core.impl.powers.pillarman.abilities.PillarmanAbsorptionAbility;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OverwriteMarksGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MARK_PROFILE_PATH = "root\u001e" + OverwriteMarks.PROFILE_SECTION;
    private static final int BARRAGE_TARGETS = 32;
    private static final int BARRAGE_TICKS = 2400;

    private OverwriteMarksGameTests() {}

    @GameTest(template = "empty")
    public static void o2StandHitsGuardAndCancellation(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            StandEntity stand = scene.summon(author, TheWorldOverHeavenAddon.TWOH.get());
            DamageSource source = DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, stand);
            LivingEntity target = scene.mob();
            float initialHealth = target.getHealth();
            helper.assertTrue(target.hurt(source, 2) && OverwriteMarks.hasMark(author, target),
                    "A landed TWOH Stand melee did not mark");
            helper.assertTrue(scene.snapshot(author, target) == null && target.getHealth() < initialHealth,
                    "A landed hit registered a revival or failed to deal damage");

            LivingEntity guarded = scene.mob();
            LivingEntity cancelled = scene.mob();
            Consumer<LivingShieldBlockEvent> shield = event -> {
                if (event.getEntity() == guarded && event.getDamageSource() == source) {
                    event.setBlocked(true);
                    event.setBlockedDamage(event.getOriginalBlockedDamage());
                    event.setShieldDamage(0);
                }
            };
            Consumer<LivingIncomingDamageEvent> cancelLast = event -> {
                if (event.getEntity() == cancelled) {
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(shield);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, cancelLast);
            try {
                guarded.hurt(source, 2);
                helper.assertTrue(guarded.getHealth() == initialHealth && OverwriteMarks.hasMark(author, guarded),
                        "A fully guarded contact lost its mark or dealt damage");
                helper.assertTrue(!cancelled.hurt(source, 2) && !OverwriteMarks.hasMark(author, cancelled)
                        && scene.snapshot(author, cancelled) == null, "A cancelled hit retained a mark or snapshot");
            } finally {
                NeoForge.EVENT_BUS.unregister(cancelLast);
                NeoForge.EVENT_BUS.unregister(shield);
            }

            LivingEntity standUser = scene.mob();
            StandEntity otherStand = scene.summon(standUser, ModStands.THE_WORLD.get());
            helper.assertTrue(otherStand.hurt(source, 3) && OverwriteMarks.hasMark(author, standUser)
                    && !OverwriteMarks.hasMark(author, otherStand), "A hit on a Stand failed to mark its host");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o2VanillaFistsAndExclusions(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            var standPower = PowerClass.STAND.attachGet(author);
            standPower.setStandInstance(Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            helper.assertTrue(!standPower.isSummoned(), "The test Stand should be recalled");
            LivingEntity bare = scene.mob();
            author.attack(bare);
            helper.assertTrue(OverwriteMarks.hasMark(author, bare) && bare.getHealth() < bare.getMaxHealth(),
                    "An empty-hand vanilla attack with the Stand recalled did not mark");
            for (var item : List.of(Items.IRON_SWORD, Items.IRON_PICKAXE, Items.STICK)) {
                LivingEntity armed = scene.mob();
                author.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
                author.attack(armed);
                helper.assertTrue(armed.getHealth() < armed.getMaxHealth() && !OverwriteMarks.hasMark(author, armed),
                        "A vanilla attack with " + item + " gave the wrong mark outcome");
            }
            author.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            var arrow = new Arrow(scene.level, author, new ItemStack(Items.ARROW), null);
            var knife = new KnifeEntity(scene.level, author, new ItemStack(ModItems.KNIFE.get()));
            for (var projectile : List.of(arrow, knife)) {
                LivingEntity victim = scene.mob();
                helper.assertTrue(victim.hurt(scene.level.damageSources().arrow(projectile, author), 2)
                        && !OverwriteMarks.hasMark(author, victim), "A projectile or knife left a mark");
            }
            ServerPlayer otherPlayer = scene.player();
            LivingEntity ordinary = scene.mob();
            otherPlayer.attack(ordinary);
            helper.assertTrue(!OverwriteMarks.hasMark(otherPlayer, ordinary), "A player without TWOH left a mark");

            boolean previouslyEnabled = TwohConfig.playerFistsMark();
            TwohConfig.PLAYER_FISTS_MARK.set(false);
            try {
                LivingEntity disabled = scene.mob();
                author.attack(disabled);
                helper.assertTrue(disabled.getHealth() < disabled.getMaxHealth() && !OverwriteMarks.hasMark(author, disabled),
                        "The own-fist config failed to disable marking");
                StandEntity stand = scene.summon(author, TheWorldOverHeavenAddon.TWOH.get());
                LivingEntity standHit = scene.mob();
                helper.assertTrue(standHit.hurt(DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, stand), 2)
                        && OverwriteMarks.hasMark(author, standHit), "The own-fist config disabled Stand melee");
            } finally {
                TwohConfig.PLAYER_FISTS_MARK.set(previouslyEnabled);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o2ListedPowerAbilitiesUseExecutingIdentity(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            PowerClass.STAND.attachGet(author).setStandInstance(Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            PlayerPower power = PowerClass.PLAYER_POWER.attachGet(author);
            power.setPowerType(ModPlayerPowers.HAMON.get());
            DamageSource hamon = DamageUtil.make(scene.level, ModDamageTypes.HAMON, author);
            for (String ability : List.of("hamon_beat", "hamon_overdrive", "metal_silver_overdrive", "overdrive_barrage",
                    "sunlight_yellow_overdrive", "sunlight_yellow_overdrive_barrage", "scarlet_overdrive", "rebuff_overdrive")) {
                scene.actionHit(author, power, ability, target -> target.hurt(hamon, 2), true);
            }
            for (String ability : List.of("metal_silver_overdrive_weapon", "sendo_wave_kick", "hamon_cutter",
                    "turquoise_blue_overdrive")) {
                scene.actionHit(author, power, ability, target -> target.hurt(hamon, 2), false);
            }
            var fist = new HamonZoomPunchEntity(author, scene.level);
            LivingEntity extended = scene.mob();
            helper.assertTrue(extended.hurt(DamageUtil.make(scene.level, DamageTypes.PLAYER_ATTACK, fist, author), 2)
                    && OverwriteMarks.hasMark(author, extended), "Zoom Punch without its running action did not mark");

            power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
            scene.actionHit(author, power, "vampirism_claw_lacerate",
                    target -> target.hurt(scene.level.damageSources().playerAttack(author), 2), true);
            scene.actionHit(author, power, "vampirism_blood_drain",
                    target -> target.hurt(DamageUtil.make(scene.level, ModDamageTypes.BLOOD_DRAIN, author), 2), true);
            scene.actionHit(author, power, "vampirism_freeze",
                    target -> DamageUtil.dealColdDamage(target, 2, author, null), true);

            power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
            scene.actionHit(author, power, "pillarman_heavy_punch",
                    target -> target.hurt(scene.level.damageSources().playerAttack(author), 2), true);
            scene.actionHit(author, power, "pillarman_absorption",
                    target -> PillarmanAbsorptionAbility.absorb(author, target, 2), true);
            scene.actionHit(author, power, "pillarman_blade_slash",
                    target -> target.hurt(scene.level.damageSources().playerAttack(author), 2), false);

            LivingEntity unowned = scene.mob();
            helper.assertTrue(unowned.hurt(DamageUtil.make(scene.level, ModDamageTypes.PILLAR_MAN_ABSORPTION), 2)
                    && !OverwriteMarks.hasMark(author, unowned), "An unowned absorption damage type was attributed");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o3AndO4TouchLifetimeWithoutRegistration(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            StandEntity stand = scene.summon(author, TheWorldOverHeavenAddon.TWOH.get());
            DamageSource source = DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, stand);
            LivingEntity target = scene.mob();
            float health = target.getHealth();
            var movement = target.getDeltaMovement();
            // A permanent mark must stay independent of the revival ledger.
            net.neoforged.neoforge.common.ModConfigSpec.ConfigValue<Integer> duration =
                    TwohConfig.SERVER.getValues().get(List.of("markDuration0Seconds"));
            int old = duration.get();
            try {
                duration.set(-1);
                helper.assertTrue(OverwriteMarks.contact(author, target), "Could not create a permanent mark");
            } finally {
                duration.set(old);
            }
            helper.assertTrue(OverwriteMarks.hasMark(author, target)
                    && target.getHealth() == health && target.getDeltaMovement().equals(movement),
                    "A non-damaging contact failed or changed the target's health or motion");
            helper.assertTrue(scene.snapshot(author, target) == null, "Touch created a revival registration");

            target.setHealth(health - 2);
            helper.assertTrue(OverwriteMarks.contact(author, target) && scene.snapshot(author, target) == null,
                    "A repeated touch registered a revival");
            var clock = scene.level.getServer().getWorldData().overworldData();
            long start = clock.getGameTime();
            try {
                clock.setGameTime(start + 6000);
                target.invulnerableTime = 0;
                helper.assertTrue(target.hurt(source, 2) && scene.snapshot(author, target) == null
                                && OverwriteMarks.marks(author).getFirst().contactGameTime() == start + 6000,
                        "A later hit failed to refresh the contact independently of revival");
                clock.setGameTime(start + 24_021);
                helper.assertTrue(OverwriteMarks.hasMark(author, target), "The mark expired after 20 minutes");
            } finally {
                clock.setGameTime(start);
            }
            helper.assertTrue(OverwriteMarks.forget(author, target.getUUID()) && !OverwriteMarks.hasMark(author, target)
                    && scene.snapshot(author, target) == null, "Forget left a mark or registered a revival");

            LivingEntity removed = scene.mob();
            helper.assertTrue(OverwriteMarks.contact(author, removed), "Could not mark the departing mob");
            removed.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            helper.assertTrue(!OverwriteMarks.hasMark(author, removed) && scene.snapshot(author, removed) == null,
                    "An unloaded target kept its mark or acquired a revival registration");
            var object = scene.add(EntityType.ARMOR_STAND.create(scene.level));
            helper.assertTrue(!OverwriteMarks.contact(author, object), "An armor stand received a creature mark");

            ServerPlayer markedPlayer = scene.player();
            helper.assertTrue(OverwriteMarks.contact(author, markedPlayer), "Could not mark another loaded player");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(markedPlayer));
            helper.assertTrue(!OverwriteMarks.hasMark(author, markedPlayer), "A player's logout left his mark");
            helper.assertTrue(OverwriteMarks.contact(author, target), "Could not mark before dimension change");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(author, Level.OVERWORLD, Level.NETHER));
            helper.assertTrue(OverwriteMarks.marks(author).isEmpty(), "The author kept marks after changing dimension");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o4TouchActionMarksOnlyLivingCrosshairTarget(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            StandEntity stand = scene.summon(author, TheWorldOverHeavenAddon.TWOH.get());
            stand.summonLockTicks = 0;
            LivingEntity target = scene.mob();
            target.setPos(author.position().add(0, 0, 1.5));
            stand.setPos(author.position().add(0, 0, 0.5));

            BlockPos block = helper.absolutePos(new BlockPos(2, 2, 1));
            var previousBlock = scene.level.getBlockState(block);
            try {
                // owner decisions 5 and 6: the touch is a fist strike that swings at whatever it meets (a block takes a
                // selected quick-write), but only a living target is marked
                scene.level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
                aim(author, stand, block.getCenter(), new ActionTarget(block, Direction.SOUTH));
                helper.assertTrue(pressTouch(author), "The touch did not swing at a block");
                swingOut(stand);
                helper.assertTrue(OverwriteMarks.marks(author).isEmpty(), "Using the touch action on a block left a mark");
                // Straight up into the open sky: a level aim reached the next test's bodies 6 blocks along x in a
                // shared batch, which the fist rightly marked (final-green, 2026-12-17).
                aim(author, stand, author.getEyePosition().add(0, 6, 0), ActionTarget.EMPTY);
                OverwriteReach.Target onRay = OverwriteReach.contact(scene.level, author, stand);
                helper.assertTrue(onRay == null, "Fixture: the empty-space aim is not empty but meets " + (onRay == null
                        ? "" : onRay.kind() + " " + onRay.type() + " at " + onRay.hit()));
                helper.assertTrue(pressTouch(author), "The touch did not swing at empty space");
                swingOut(stand);
                helper.assertTrue(OverwriteMarks.marks(author).isEmpty(),
                        "Using the touch action on empty space left a mark on " + marked(scene.level, author));
            } finally {
                scene.level.setBlockAndUpdate(block, previousBlock);
            }

            stand.setPos(author.position().add(0, 0, 0.5));
            aim(author, stand, target.getBoundingBox().getCenter(), new ActionTarget(target));
            float health = target.getHealth();
            Vec3 movement = target.getDeltaMovement();
            helper.assertTrue(pressTouch(author), "The touch input rejected a living target in reach");
            EntityActionInstance action = stand.getCurStandAction();
            helper.assertTrue(action != null, "Touch did not install its Stand action");
            action._tickAction();
            helper.assertTrue(OverwriteMarks.hasMark(author, target) && scene.snapshot(author, target) == null
                    && target.getHealth() == health && target.getDeltaMovement().equals(movement),
                    "Touch failed, changed the target, or registered a revival");
        }
        helper.succeed();
    }

    /** The author's marked bodies as type, id and position, for a failure message. */
    private static String marked(ServerLevel level, ServerPlayer author) {
        List<String> out = new ArrayList<>();
        for (OverwriteMarks.Mark mark : OverwriteMarks.marks(author)) {
            Entity body = level.getEntity(mark.targetId());
            out.add(body == null ? mark.targetId() + " (not loaded)"
                    : BuiltInRegistries.ENTITY_TYPE.getKey(body.getType()) + " " + body.getId() + " at " + body.position());
        }
        return out.toString();
    }

    private static void aim(ServerPlayer author, StandEntity stand, Vec3 point, ActionTarget target) {
        author.lookAt(Anchor.EYES, point);
        stand.lookAt(Anchor.EYES, point);
        LivingComponentAction.getComponent(author).entityAim.setTarget(target);
        LivingComponentAction.getComponent(stand).entityAim.setTarget(target);
    }

    /** Runs the touch's swing to its end and frees the Stand's action slot, so the next press is not buffered. */
    private static void swingOut(StandEntity stand) {
        EntityActionInstance swing = stand.getCurStandAction();
        for (int tick = 0; swing != null && !swing.isOver() && tick < 40; tick++) {
            swing._tickAction();
        }
        LivingComponentAction.getComponent(stand, PowerClass.STAND).setAction(null, SyncType.NO_SYNC);
    }

    private static boolean pressTouch(ServerPlayer author) {
        return pressClick(author, StandPower.get(author).getAbility("overwrite_touch"));
    }

    private static boolean pressClick(ServerPlayer author, Ability ability) {
        short key = 62;
        BufferingState buffering = BufferingState.clickOnly();
        AbilityInput.keyPress(key, ability, author, null, InputMethod.CLICK, 0, buffering, ability.getAbilityId());
        AbilityInput.keyRelease(key, author);
        return buffering.isActionSuccess;
    }

    @GameTest(template = "empty")
    public static void o44FirstLethalHitClearsDirectAndLinkedMarks(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            StandEntity stand = scene.summon(author, TheWorldOverHeavenAddon.TWOH.get());
            DamageSource source = DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, stand);
            LivingEntity slain = scene.mob();
            var records = ReviveRecords.get(scene.level.getServer());
            helper.assertTrue(slain.hurt(source, 80) && !slain.isAlive(), "The first hit was not lethal");
            helper.assertTrue(!OverwriteMarks.hasPositionHistoryMark(slain) && !records.hasSnapshots(slain.getUUID())
                            && !records.hasDeadForIdentity(slain.getUUID()),
                    "A first-hit kill left a mark or a revival record");

            LivingEntity linked = scene.mob();
            StandEntity linkedStand = scene.summon(linked, ModStands.THE_WORLD.get());
            linkedStand.hurt(source, 240);
            helper.assertTrue(!linked.isAlive() && !OverwriteMarks.hasPositionHistoryMark(linked)
                            && !records.hasSnapshots(linked.getUUID()) && !records.hasDeadForIdentity(linked.getUUID()),
                    "A lethal hit through a Stand's health link left a mark or a revival record");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void rangeRemovalForgetsOnlyTheEnclosedMark(GameTestHelper helper) {
        try (Scene scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            scene.summon(author, TheWorldOverHeavenAddon.TWOH.get());
            var enclosed = scene.mob();
            var survivor = scene.mob();
            survivor.setPos(enclosed.position().add(5, 0, 0));
            helper.assertTrue(OverwriteMarks.contact(author, enclosed) && OverwriteMarks.contact(author, survivor)
                    && scene.snapshot(author, enclosed) == null && scene.snapshot(author, survivor) == null,
                    "Could not mark both targets independently of revival");
            int removed = OverwriteMarks.forgetInRange(scene.level, enclosed.getBoundingBox().inflate(0.5));
            helper.assertTrue(removed == 1 && !OverwriteMarks.hasMark(author, enclosed)
                    && OverwriteMarks.hasMark(author, survivor), "Range removal did not remove exactly the enclosed mark");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = BARRAGE_TICKS + 20, batch = "twoh_marks_load")
    public static void o64BarrageWorkloadStaysBounded(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.closeWhenFinished();
        var author = scene.add(new MarkPlayer(scene.level));
        StandEntity stand = scene.summon(author, TheWorldOverHeavenAddon.TWOH.get());
        var barrage = new BarrageHit(author, stand);
        List<LivingEntity> targets = new ArrayList<>(BARRAGE_TARGETS);
        for (int i = 0; i < BARRAGE_TARGETS; i++) {
            var pig = scene.add(EntityType.PIG.create(scene.level));
            pig.setNoGravity(true);
            pig.setPersistenceRequired();
            pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            targets.add(pig);
        }
        Vec3 origin = targets.getFirst().position();
        ThreadMXBean threadTime = ManagementFactory.getThreadMXBean();
        helper.assertTrue(threadTime.isCurrentThreadCpuTimeSupported() && threadTime.isThreadCpuTimeEnabled(),
                "O64 requires an enabled current-thread CPU clock");
        var profiler = new BarrageProfiler(threadTime, scene);
        long[] wallTicks = new long[BARRAGE_TICKS];
        long[] cpuTicks = new long[BARRAGE_TICKS];
        long start = scene.level.getGameTime();
        for (int i = 0; i < BARRAGE_TICKS; i++) {
            int sample = i;
            helper.runAtTickTime(i + 1, () -> {
                var before = profiler.getEntry(MARK_PROFILE_PATH);
                long elapsed = before == null ? 0 : before.getDuration();
                long cpuBefore = profiler.markCpuNanos;
                profiler.startTick();
                try {
                    OverwriteMarks.withProfiler(profiler, () -> {
                        for (LivingEntity target : targets) {
                            target.setPos(origin);
                            target.setDeltaMovement(Vec3.ZERO);
                            target.setHealth(target.getMaxHealth());
                            target.invulnerableTime = 0;
                            barrage.strike(target, stand);
                        }
                    });
                } finally {
                    profiler.endTick();
                }
                var entry = profiler.getEntry(MARK_PROFILE_PATH);
                helper.assertTrue(entry != null, "The production mark profiler section did not run");
                wallTicks[sample] = entry.getDuration() - elapsed;
                cpuTicks[sample] = profiler.markCpuNanos - cpuBefore;
                if (sample == BARRAGE_TICKS - 1) {
                    helper.assertTrue(scene.level.getGameTime() - start == BARRAGE_TICKS,
                            "The barrage workload did not span 2,400 world ticks");
                    helper.assertTrue(entry.getCounters().getLong("markLookups") == BARRAGE_TARGETS * BARRAGE_TICKS
                            && entry.getCount() == 2L * BARRAGE_TARGETS * BARRAGE_TICKS,
                            "The workload did not execute both mark hooks for all 76,800 landed barrage hits");
                    helper.assertTrue(entry.getCounters().getLong("snapshotCaptures") == 0
                            && OverwriteMarks.marks(author).size() == BARRAGE_TARGETS
                            && targets.stream().allMatch(target -> scene.snapshot(author, target) == null),
                            "The barrage registered a revival or lost one of the 32 marks");
                    // The last tick's refresh is still waiting for ServerTickEvent.Post.
                    helper.assertTrue(entry.getCounters().getLong("markDifferences") == BARRAGE_TARGETS * BARRAGE_TICKS
                            && author.markPackets == BARRAGE_TARGETS + BARRAGE_TICKS - 2
                            && author.addedMarks.size() == BARRAGE_TARGETS
                            && targets.stream().allMatch(target -> author.addedMarks.contains(target.getId())),
                            "Expected one initial packet per target and one batch of deadline updates per subsequent tick");
                    Arrays.sort(wallTicks);
                    int p99 = BARRAGE_TICKS * 99 / 100 - 1;
                    long cpuMax = Arrays.stream(cpuTicks).max().orElseThrow();
                    LOGGER.info("O64 marks: {} hits over {} world ticks, {} marks, {} packets, "
                                    + "wall p99={} ns, wall max={} ns, CPU max={} ns",
                            BARRAGE_TARGETS * BARRAGE_TICKS, BARRAGE_TICKS, BARRAGE_TARGETS, author.markPackets,
                            wallTicks[p99], wallTicks[BARRAGE_TICKS - 1], cpuMax);
                    helper.assertTrue(wallTicks[p99] < 5_000_000L && cpuMax < 50_000_000L,
                            "Mark work exceeded its 5 ms wall p99 or 50 ms single-tick CPU budget: "
                                    + wallTicks[p99] + ", " + cpuMax + " ns");
                    helper.succeed();
                }
            });
        }
    }

    @GameTest(template = "empty", batch = "twoh_large_records")
    public static void unlimitedLivingMarksRetainAThousandContacts(GameTestHelper helper) {
        int previousLimit = TwohConfig.maxEntityMarks();
        TwohConfig.MAX_ENTITY_MARKS.set(TwohConfig.UNLIMITED);
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            PowerClass.STAND.attachGet(author).setStand(TheWorldOverHeavenAddon.TWOH.get());
            List<LivingEntity> targets = new ArrayList<>();
            for (int index = 0; index < 1_000; index++) {
                var target = scene.mob();
                helper.assertTrue(OverwriteMarks.contact(author, target), "Could not mark contact " + index);
                targets.add(target);
            }
            var expected = targets.stream().map(Entity::getUUID).toList();
            helper.assertValueEqual(OverwriteMarks.marks(author).stream().map(OverwriteMarks.Mark::targetId).toList(),
                    expected, "The live list lost a mark or reordered its initial contacts");
            helper.assertTrue(targets.stream().allMatch(target -> scene.snapshot(author, target) == null),
                    "A mark registered a revival in the large list");
            var first = targets.getFirst();
            var second = targets.get(1);
            long initialVersion = OverwriteMarks.version(author);
            helper.assertTrue(OverwriteMarks.contact(author, first)
                            && OverwriteMarks.marks(author).getLast().targetId().equals(first.getUUID())
                            && OverwriteMarks.version(author) != initialVersion,
                    "Recontact did not move the oldest mark to the newest position");
            helper.assertTrue(OverwriteMarks.forget(author, second.getUUID())
                            && scene.snapshot(author, second) == null
                            && !OverwriteMarks.isVisible(author, second.getUUID())
                            && OverwriteMarks.isVisible(author, first.getUUID())
                            && OverwriteMarks.marks(author).size() == 999,
                    "Forgetting one indexed contact changed unrelated marks or registered a revival");

            TwohConfig.MAX_ENTITY_MARKS.set(1_000);
            var oldest = targets.get(2);
            helper.assertTrue(OverwriteMarks.contact(author, scene.mob()) && OverwriteMarks.hasMark(author, oldest),
                    "A finite limit above the old wire cap evicted a mark too soon");
            var newest = scene.mob();
            helper.assertTrue(OverwriteMarks.contact(author, newest)
                            && !OverwriteMarks.hasMark(author, oldest) && scene.snapshot(author, oldest) == null
                            && OverwriteMarks.hasMark(author, newest) && OverwriteMarks.marks(author).size() == 1_000,
                    "The 1,001st contact did not evict exactly the oldest mark at a finite limit of 1,000");
        } finally {
            TwohConfig.MAX_ENTITY_MARKS.set(previousLimit);
        }
        helper.succeed();
    }

    private static final class BarrageProfiler extends ActiveProfiler {
        private final ThreadMXBean threadTime;
        private int depth;
        private int markDepth = -1;
        private long markStarted;
        private long markCpuNanos;

        private BarrageProfiler(ThreadMXBean threadTime, Scene scene) {
            super(Util::getNanos, scene.level.getServer()::getTickCount, false);
            this.threadTime = threadTime;
        }

        @Override
        public void push(String name) {
            super.push(name);
            depth++;
            if (markDepth == -1 && OverwriteMarks.PROFILE_SECTION.equals(name)) {
                markDepth = depth;
                markStarted = threadTime.getCurrentThreadCpuTime();
            }
        }

        @Override
        public void pop() {
            if (depth == markDepth) {
                // Wall-clock pauses can occur inside the section without using server-thread CPU.
                markCpuNanos += threadTime.getCurrentThreadCpuTime() - markStarted;
                markDepth = -1;
            }
            depth--;
            super.pop();
        }
    }

    @GameTest(template = "empty")
    public static void o64MarksReleaseIndexesAfterChurn(GameTestHelper helper) {
        // A prior GameTest in this tick may still have weak, canceled damage entries.
        OverwriteMarks.onTick(new ServerTickEvent.Post(() -> true, helper.getLevel().getServer()));
        var baseline = OverwriteMarks.storeSizes();
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            StandEntity stand = scene.summon(author, TheWorldOverHeavenAddon.TWOH.get());
            DamageSource source = DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, stand);
            var records = ReviveRecords.get(scene.level.getServer());
            for (int i = 0; i < 120; i++) {
                LivingEntity killed = scene.mob();
                helper.assertTrue(OverwriteMarks.contact(author, killed) && killed.hurt(source, 80),
                        "Could not mark and kill the test creature");
                helper.assertTrue(!OverwriteMarks.forget(author, killed.getUUID())
                        && !records.hasSnapshots(killed.getUUID()) && !records.hasDeadForIdentity(killed.getUUID()),
                        "A death kept the mark or registered a revival");

                LivingEntity unloaded = scene.mob();
                helper.assertTrue(OverwriteMarks.contact(author, unloaded), "Could not mark the creature to unload");
                UUID reloadedId = unloaded.getUUID();
                unloaded.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                helper.assertTrue(!OverwriteMarks.forget(author, reloadedId) && !records.hasSnapshots(reloadedId),
                        "An unloaded creature left a stored mark or general snapshot");

                var reloaded = EntityType.PIG.create(scene.level);
                reloaded.setUUID(reloadedId);
                scene.add(reloaded);
                helper.assertTrue(OverwriteMarks.contact(author, reloaded) && OverwriteMarks.hasMark(author, reloaded),
                        "A returned creature with the same UUID could not get a fresh mark");
                reloaded.discard();
                killed.discard();
                helper.assertTrue(!records.hasSnapshots(reloadedId) && OverwriteMarks.storeSizes().equals(baseline),
                        "Creature churn left entries in a mark or snapshot index: baseline=" + baseline
                                + ", current=" + OverwriteMarks.storeSizes());
            }
            var last = scene.mob();
            helper.assertTrue(OverwriteMarks.contact(author, last), "Could not seed Stand-change cleanup");
            StandPower.get(author).setStandInstance(Optional.empty());
            helper.assertTrue(OverwriteMarks.storeSizes().equals(baseline) && !records.hasSnapshots(last.getUUID()),
                    "Losing TWOH left marks or their snapshots before the next tick");
            PowerClass.STAND.attachGet(author).setStandInstance(Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            helper.assertTrue(OverwriteMarks.contact(author, last), "Could not seed logout cleanup");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(author));
            helper.assertTrue(OverwriteMarks.storeSizes().equals(baseline) && !records.hasSnapshots(last.getUUID()),
                    "Logout left marks or their snapshots in the indexes");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o64MarksSwitchIsAPreferenceNotASkill(GameTestHelper helper) {
        // the skill bar needs its slots for moves, so the marks switch is with the quick-write preferences
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            var power = PowerClass.STAND.attachGet(author);
            power.setStandInstance(Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            helper.assertTrue(power.getAbility("mark_toggle") == null, "The marks switch is still a TWOH skill");
            helper.assertTrue(TwohOvertimePreferences.get(author).marksEnabled(), "Marks should start switched on");

            ServerPlayer other = scene.player();
            PowerClass.STAND.attachGet(other).setStandInstance(
                    Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            TwohOvertimePreferences.setMarksEnabled(author, false);
            helper.assertTrue(!TwohOvertimePreferences.get(author).marksEnabled(), "The preference did not switch marks off");
            helper.assertTrue(TwohOvertimePreferences.get(other).marksEnabled(),
                    "Switching one player's marks off changed another player's");
            TwohOvertimePreferences.setMarksEnabled(author, true);
            helper.assertTrue(TwohOvertimePreferences.get(author).marksEnabled(), "The preference did not switch marks on again");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o64DisabledHitsSkipMarkWorkAndKeepTouch(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var author = scene.add(new MarkPlayer(scene.level));
            StandEntity stand = scene.summon(author, TheWorldOverHeavenAddon.TWOH.get());
            TwohOvertimePreferences.setMarksEnabled(author, false);
            helper.assertTrue(!TwohOvertimePreferences.get(author).marksEnabled(), "Could not switch off hit marks");
            var profiler = new ActiveProfiler(Util::getNanos, scene.level.getServer()::getTickCount, false);
            profiler.startTick();
            try {
                OverwriteMarks.withProfiler(profiler, () -> {
                    LivingEntity standHit = scene.mob();
                    helper.assertTrue(standHit.hurt(DamageUtil.make(scene.level, ModDamageTypes.STAND_ATTACK, stand), 2),
                            "The disabled fixture's Stand hit did not land");
                    LivingEntity bare = scene.mob();
                    author.attack(bare);
                    helper.assertTrue(bare.getHealth() < bare.getMaxHealth(), "The disabled fixture's bare hit did not land");
                    PlayerPower power = PowerClass.PLAYER_POWER.attachGet(author);
                    power.setPowerType(ModPlayerPowers.HAMON.get());
                    DamageSource hamon = DamageUtil.make(scene.level, ModDamageTypes.HAMON, author);
                    scene.actionHit(author, power, "hamon_beat", target -> target.hurt(hamon, 2), false);
                    helper.assertTrue(scene.snapshot(author, standHit) == null && scene.snapshot(author, bare) == null,
                            "A disabled hit took a snapshot");
                });
            } finally {
                profiler.endTick();
            }
            var entry = profiler.getEntry(MARK_PROFILE_PATH);
            helper.assertTrue((entry == null || entry.getCounters().getLong("markLookups") == 0)
                    && author.markPackets == 0 && OverwriteMarks.marks(author).isEmpty(),
                    "A disabled hit performed a mark lookup or emitted a mark");

            stand.summonLockTicks = 0;
            LivingEntity target = scene.mob();
            target.setPos(author.position().add(0, 0, 1.5));
            stand.setPos(author.position().add(0, 0, 0.5));
            aim(author, stand, target.getBoundingBox().getCenter(), new ActionTarget(target));
            helper.assertTrue(pressTouch(author) && stand.getCurStandAction() != null,
                    "The mark toggle blocked the overwrite_touch input");
            stand.getCurStandAction()._tickAction();
            helper.assertTrue(OverwriteMarks.hasMark(author, target) && scene.snapshot(author, target) == null
                    && author.markPackets == 1 && author.addedMarks.contains(target.getId()),
                    "Explicit touch with hits disabled did not create and sync a mark");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o64HolderAndOwnStandNeverBecomeMarks(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            ServerPlayer author = scene.player();
            StandEntity stand = scene.summon(author, TheWorldOverHeavenAddon.TWOH.get());
            helper.assertTrue(!OverwriteMarks.contact(author, author) && !OverwriteMarks.contact(author, stand)
                    && OverwriteMarks.marks(author).isEmpty(),
                    "The holder or their own Stand could receive an explicit mark");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o64StoreHasNoEntityFields(GameTestHelper helper) throws ClassNotFoundException {
        var classes = new ArrayList<Class<?>>(List.of(OverwriteMarks.class, ReviveRecords.class, ReviveSnapshot.class,
                Class.forName("rotp.addons.twoh.TwohOverwriteRuntime$Bound"),
                Class.forName("rotp.addons.twoh.TwohOverwriteRuntime$UserState"),
                Class.forName("rotp.addons.twoh.TwohOverwriteOrder"),
                Class.forName("rotp.addons.twoh.TwohOverwritePage")));
        classes.addAll(List.of(OverwriteMarks.class.getDeclaredClasses()));
        classes.addAll(List.of(ReviveRecords.class.getDeclaredClasses()));
        for (Class<?> owner : classes) {
            for (var field : owner.getDeclaredFields()) {
                Class<?> type = field.getType();
                String generic = field.getGenericType().getTypeName();
                boolean storesEntity = Entity.class.isAssignableFrom(type)
                        || (type.isArray() && Entity.class.isAssignableFrom(type.componentType()))
                        || ((Map.class.isAssignableFrom(type) || Iterable.class.isAssignableFrom(type))
                            && (generic.contains("net.minecraft.world.entity.LivingEntity")
                                || generic.contains("net.minecraft.world.entity.Entity>")
                                || generic.contains("net.minecraft.world.entity.Entity,")
                                || generic.contains("net.minecraft.server.level.ServerPlayer")));
                helper.assertTrue(!storesEntity, owner.getName() + "." + field.getName() + " retains an Entity");
            }
        }
        helper.succeed();
    }

    private static final class BarrageHit extends StandEntityBarrage {
        private BarrageHit(ServerPlayer author, StandEntity stand) {
            super((EntityActionType) StandPower.get(author).getAbility("barrage"));
            this.performer = stand;
            this.powerUser.setEntity(author);
            this.hitsThisTick = 1;
        }

        private void strike(LivingEntity target, StandEntity stand) {
            hitEntity(new ActionTarget(target), stand.level(), stand);
        }
    }

    private static final class MarkPlayer extends FakePlayer implements AutoCloseable {
        private final EmbeddedChannel channel;
        private final Set<Integer> addedMarks = new HashSet<>();
        private int markPackets;

        private MarkPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "TwohMarkPacket"));
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    if (packet instanceof ClientboundCustomPayloadPacket custom
                            && custom.payload() instanceof TouchMarksV2Payload marks) {
                        markPackets++;
                        if (!marks.reset() && marks.removedIds().isEmpty() && marks.marks().size() == 1) {
                            addedMarks.add(marks.marks().getFirst().entityId());
                        }
                    }
                }
            };
        }

        @Override
        public void close() {
            channel.finishAndReleaseAll();
        }
    }

    private static final class Scene implements AutoCloseable {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final List<Entity> entities = new ArrayList<>();

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
        }

        private void closeWhenFinished() {
            helper.testInfo.addListener(new GameTestListener() {
                @Override public void testStructureLoaded(GameTestInfo test) {}
                @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
                @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
                @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
            });
        }

        private <T extends Entity> T add(T entity) {
            entity.setPos(helper.absolutePos(new BlockPos(2, 1, 2)).getCenter());
            helper.assertTrue(level.addFreshEntity(entity), "Could not add " + entity.getType());
            entities.add(entity);
            return entity;
        }

        private ServerPlayer player() {
            var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "TwohMarkTest"));
            TwohMockPlayer.connect(helper, player);
            return add(player);
        }

        private LivingEntity mob() {
            return add(EntityType.PIG.create(level));
        }

        private StandEntity summon(LivingEntity user, StandType type) {
            var power = PowerClass.STAND.attachGet(user);
            if (power.getPowerType() != type) {
                power.setStandInstance(Optional.of(new StandInstance(type)));
            }
            helper.assertTrue(type.summon(user, power), "Could not summon " + type.getId());
            StandEntity stand = power.getSummonedStandEntity();
            helper.assertTrue(stand != null, "Summoned Stand missing");
            entities.add(stand);
            return stand;
        }

        private ReviveSnapshot snapshot(ServerPlayer author, LivingEntity target) {
            return ReviveRecords.get(level.getServer()).live(author.getUUID(), target.getUUID());
        }

        private void actionHit(ServerPlayer author, PlayerPower power, String name,
                Predicate<LivingEntity> strike, boolean marks) {
            LivingEntity victim = mob();
            EntityActionType ability = (EntityActionType) power.getAbility(name);
            var action = new EntityActionInstance(ability) {
                @Override
                public void actionTick() {
                    helper.assertTrue(strike.test(victim), "Fixture damage was rejected for " + name);
                }
            };
            action.phasesLength.put(ActionPhase.PERFORM, 5F);
            action.setStartingPhase();
            var slot = LivingComponentAction.getComponent(author);
            slot.setAction(action, author, SyncType.NO_SYNC);
            try {
                action._tickAction();
                helper.assertTrue(victim.getHealth() < victim.getMaxHealth(), "The damage did not run for " + name);
                helper.assertTrue(OverwriteMarks.hasMark(author, victim) == marks, "Wrong mark outcome for " + name);
            } finally {
                slot.setAction(null, SyncType.NO_SYNC);
            }
        }

        @Override
        public void close() {
            for (Entity entity : entities.reversed()) {
                if (entity instanceof ServerPlayer player) {
                    OverwriteMarks.onLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
                }
                entity.discard();
                if (entity instanceof MarkPlayer player) {
                    player.close();
                }
            }
        }
    }
}
