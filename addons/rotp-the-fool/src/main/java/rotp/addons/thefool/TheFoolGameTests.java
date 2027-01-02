package rotp.addons.thefool;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.thefool.FoolSandAbility.Move;
import rotp.addons.thefool.client.SandHudLayout;
import rotp.addons.thefool.entity.SandBulletEntity;
import rotp.addons.thefool.entity.SandCloneEntity;
import rotp.addons.thefool.entity.SandSpikeEntity;
import rotp.addons.thefool.sand.SandConstructs;
import rotp.addons.thefool.sand.SandData;
import rotp.addons.thefool.sand.SandManager;
import rotp.addons.thefool.sand.SandPrisons;
import rotp.core.api.damage.LateDefences;
import rotp.core.api.power.PowerSkillUnlocks;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModSoundEvents;
import rotp.core.network.s2c.StandEntitySoundPacket;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TheFoolAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TheFoolGameTests {
    private static final short KEY = 1;
    private static final TicketType<ChunkPos> ASKED_FOR =
            TicketType.create("rotp_the_fool_gametest", Comparator.comparingLong(ChunkPos::toLong));
    private static final PowerSkillUnlocks.Owner UNLOCKS = PowerSkillUnlocks.register(TheFoolAddon.id("gametest"));

    private TheFoolGameTests() {}

    // The sand HUD hung 48 pixels above the bottom edge, which put its sources line under the hotbar at GUI 3. It now
    // hangs from the hotbar's top above the experience bar and the health, armor and food rows, at every scaled height.
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void sandHudStaysUnderTheChatAndBesideTheHotbar(GameTestHelper helper) {
        // R774 P-FOOL-03: under the chat's newest line and left of the off-hand slot, so neither chat nor the hotbar's
        // rows are covered
        for (int width = 320; width <= 960; width += 3) {
            for (int height = 240; height <= 540; height += 3) {
                SandHudLayout layout = SandHudLayout.of(width, height, 0);
                String at = "At scaled " + width + "x" + height + " ";
                helper.assertTrue(!layout.twoRows(), at + "a line that fits is parted");
                helper.assertTrue(layout.top() >= height - SandHudLayout.CHAT_BOTTOM && layout.bottom() <= height,
                        at + "the sand HUD spans " + layout.top() + " to " + layout.bottom() + ", into the chat");
                helper.assertTrue(layout.x() + layout.width() <= width / 2 - 91 - 29,
                        at + "the sand HUD reaches the off-hand slot or the hotbar: " + layout);
                helper.assertTrue(layout.statusY() + SandHudLayout.LINE_HEIGHT <= layout.sandY()
                                && layout.sandY() + SandHudLayout.LINE_HEIGHT <= layout.barTop()
                                && layout.barTop() + SandHudLayout.BAR_HEIGHT <= layout.sourcesY(),
                        at + "the sand HUD's lines overlap each other: " + layout);
                helper.assertTrue(layout.statusY() + SandHudLayout.LINE_HEIGHT <= height - 23
                                && layout.x() + layout.aboveWidth() < width / 2 - 91,
                        at + "the active states reach the off-hand slot or the hearts: " + layout);
                SandHudLayout rows = SandHudLayout.of(width, height, layout.width() + 1);
                helper.assertTrue(rows.twoRows() && rows.top() >= height - SandHudLayout.CHAT_BOTTOM
                                && rows.bottom() <= height && rows.statusY() + SandHudLayout.LINE_HEIGHT <= height - 23
                                && rows.sourcesY() + SandHudLayout.LINE_HEIGHT - 1 <= height - 23,
                        at + "the rows above the off-hand slot reach into the chat or the slot: " + rows);
                helper.assertTrue(rows.x() + rows.aboveWidth() < width / 2 - 91
                                && rows.x() + rows.width() < width / 2 - 91 - 29,
                        at + "a row's room reaches the hearts or the off-hand slot: " + rows);
                // digits and capitals leave the ninth pixel of the row of the sand held free
                helper.assertTrue(rows.statusY() + SandHudLayout.LINE_HEIGHT <= rows.sourcesY()
                                && rows.sourcesY() + SandHudLayout.LINE_HEIGHT - 1 <= rows.nearbyY()
                                && rows.nearbyY() + SandHudLayout.LINE_HEIGHT <= rows.sandY()
                                && rows.sandY() + SandHudLayout.LINE_HEIGHT <= rows.barTop(),
                        at + "the lines under the two rows overlap each other: " + rows);
            }
        }
        // "Held 9999, nearby 9999" is 119 wide: 3840x2400 at GUI scale 9 and 10 has no room for it, 640 units have
        helper.assertTrue(SandHudLayout.of(427, 267, 119).twoRows() && SandHudLayout.of(384, 240, 119).twoRows()
                && !SandHudLayout.of(640, 400, 119).twoRows(), "the sand within reach stands in the wrong place");
        for (int guiScale = 1; guiScale <= 10; guiScale++) {
            for (int room = 32; room <= 221; room++) {
                for (int widest = 30; widest <= 240; widest += 3) {
                    float scale = SandHudLayout.rowScale(widest, room, guiScale);
                    helper.assertTrue(widest <= room ? scale == 1.0F : scale > 0.0F && scale < 1.0F
                                    && widest * scale <= room + 0.001F,
                            "A row " + widest + " wide is drawn at " + scale + " in a room of " + room);
                }
            }
        }
        // vanilla's font: "Sand Armor: 20s" is 82 wide, with "Sand Gliding" 147, both states in Chinese 112, "nearby 9999" 64
        SandHudLayout narrow = SandHudLayout.of(384, 240, 119);
        SandHudLayout middle = SandHudLayout.of(427, 267, 119);
        helper.assertTrue(SandHudLayout.rowScale(82, narrow.aboveWidth(), 10) == 1.0F
                        && SandHudLayout.rowScale(64, narrow.width(), 10) == 1.0F
                        && SandHudLayout.rowScale(147, narrow.aboveWidth(), 10) == 0.6F
                        && SandHudLayout.rowScale(112, narrow.aboveWidth(), 10) == 0.8F
                        && SandHudLayout.rowScale(147, middle.aboveWidth(), 9) == 6 / 9.0F
                        && SandHudLayout.rowScale(112, middle.aboveWidth(), 9) == 1.0F
                        && SandHudLayout.rowScale(147, SandHudLayout.of(640, 400, 119).aboveWidth(), 6) == 1.0F,
                "a row of the sand HUD has the wrong size: " + narrow + ", " + middle);
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void registersTheStandItsMovesAndTheDonorConfig(GameTestHelper helper) {
        Scene scene = new Scene(helper, 28, false);
        helper.assertTrue(TheFoolAddon.STAND.get().getId().equals(TheFoolAddon.id("the_fool")), "Stand id");
        for (String name : List.of("punch", "barrage", "heavy_punch", "heavy_charged", "guard", "sand_glide", "sand_armor")) {
            helper.assertTrue(scene.power.getAbility(name) != null, "Missing ability " + name);
        }
        for (Move move : Move.values()) {
            helper.assertTrue(scene.power.getAbility(move.id) instanceof FoolSandAbility, "Missing sand move " + move.id);
        }
        helper.assertTrue(scene.power.getAbility("punch") instanceof FoolPunchAbility
                && scene.power.getAbility("heavy_charged") instanceof FoolChargedHeavyAbility, "Sand-paying punches");
        helper.assertTrue(TheFoolAddon.SAND_CONSTRUCT.get().defaultBlockState().getDestroySpeed(helper.getLevel(), BlockPos.ZERO) == 0.8F,
                "Construct hardness");
        helper.assertTrue(TheFoolConfig.COMMON.costSummon.get() == 50 && TheFoolConfig.COMMON.reservoirMax.get() == 100
                && TheFoolConfig.COMMON.spikeDamage.get() == 8.0, "Donor config defaults");
        var warning = scene.power.getAbility("sand_armor").checkSpecificConditions(scene.power).getWarning();
        scene.check(warning != null && warning.getContents() instanceof TranslatableContents text
                && text.getKey().equals("rotp_the_fool.message.not_enough_sand_for")
                && List.of(text.getArgs()).equals(List.of(TheFoolConfig.COMMON.costSummon.get() + TheFoolConfig.COMMON.costArmorTick.get() * 10)),
                "Ability shortage must use its own translation key and name the sand requirement");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 30)
    public static void summonTakesFiftyUnitsOnceAndNeedsSand(GameTestHelper helper) {
        Scene scene = new Scene(helper, 40, false);
        StandPower power = scene.power;
        scene.check(!TheFoolAddon.STAND.get().summon(scene.user, power) && !power.isSummoned(), "Summoned without any sand");
        scene.user.getInventory().setItem(0, new ItemStack(Items.SAND, 1));
        scene.check(TheFoolAddon.STAND.get().summon(scene.user, power) && power.isSummoned(), "Could not summon from one sand block");
        scene.check(SandData.getReservoir(scene.user) == 50 && SandManager.countInventoryBlocks(scene.user) == 0,
                "One block gives 100 units, the summon takes 50: reservoir " + SandData.getReservoir(scene.user));
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 30)
    public static void autoSummonRequiresSandForTheBodyAndTheMove(GameTestHelper helper) {
        TheFoolConfig cfg = TheFoolConfig.COMMON;
        Scene punch = new Scene(helper, 244, false);
        punch.pressWithSummon("punch", cfg.costPunch.get());
        punch.check(SandData.getReservoir(punch.user) == 0, "The punch and summon must each be paid once");

        Scene armor = new Scene(helper, 256, false);
        int reserve = cfg.costArmorTick.get() * 10;
        armor.pressWithSummon("sand_armor", reserve);
        armor.check(SandData.isArmorActive(armor.user) && SandData.getReservoir(armor.user) == reserve,
                "Armor must leave its reserve for upkeep");

        Scene shot = new Scene(helper, 268, false);
        shot.listen(EntityJoinLevelEvent.class, event -> {
            if (event.getEntity() instanceof SandBulletEntity bullet && bullet.getOwner() == shot.user) {
                shot.spawned.add(bullet);
            }
        });
        shot.pressWithSummon(Move.SAND_BULLET.id, cfg.costBullet.get());
        helper.runAfterDelay(shot.power.getSummonedStandEntity().summonLockTicks + 2, () -> {
            shot.check(shot.spawned.size() == 1 && SandData.getReservoir(shot.user) == 0,
                    "The summoned Stand must fire and pay for one bullet");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 30)
    public static void punchPaysTwoUnitsAsItStarts(GameTestHelper helper) {
        Scene scene = new Scene(helper, 52, true);
        SandData.setReservoir(scene.user, 10);
        scene.press("punch");
        scene.check(SandData.getReservoir(scene.user) == 8, "Punch cost: " + SandData.getReservoir(scene.user));
        var glide = scene.power.getAbility("sand_glide");
        int reserve = 10 * TheFoolConfig.COMMON.costGlideTick.get();
        SandData.setReservoir(scene.user, reserve - 1);
        scene.check(!glide.checkSpecificConditions(scene.power).isPositive(), "Glide dropped its ten-tick sand reserve");
        SandData.setReservoir(scene.user, reserve);
        float beforeGlide = scene.power.getStamina();
        scene.press("sand_glide");
        scene.check(SandData.isGliding(scene.user), "Glide did not activate at its ten-tick reserve");
        scene.near(beforeGlide - 10, scene.power.getStamina(), "Glide activation stamina");
        SandData.setReservoir(scene.user, 0);
        scene.power.setStamina(5);
        scene.power.restoreAbilityCooldown("sand_glide", 0);
        scene.press("sand_glide");
        scene.check(!SandData.isGliding(scene.user) && SandData.getReservoir(scene.user) == 0, "Glide could not stop with no sand");
        scene.near(5, scene.power.getStamina(), "Stopping Glide spent stamina");
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 30)
    public static void sandBulletIsTheUsersAndCostsTen(GameTestHelper helper) {
        Scene scene = new Scene(helper, 64, true);
        SandData.setReservoir(scene.user, 30);
        float stamina = scene.power.getStamina();
        scene.press(Move.SAND_BULLET.id);
        Scene barrage = new Scene(helper, 160, true);
        SandData.setReservoir(barrage.user, 20);
        barrage.listen(EntityJoinLevelEvent.class, event -> {
            if (event.getEntity() instanceof SandBulletEntity bullet && bullet.getOwner() == barrage.user) {
                barrage.spawned.add(bullet);
            }
        });
        barrage.press(Move.SAND_BULLET_BARRAGE.id);
        helper.runAfterDelay(2, () -> {
            List<SandBulletEntity> bullets = scene.level.getEntitiesOfClass(SandBulletEntity.class,
                    new AABB(scene.origin, scene.origin).inflate(8), b -> b.getOwner() == scene.user);
            scene.check(bullets.size() == 1, "Bullets owned by the user: " + bullets.size());
            scene.check(bullets.get(0).isNoGravity(), "The bullet must have no gravity");
            scene.check(SandData.getReservoir(scene.user) == 20, "Bullet sand: " + SandData.getReservoir(scene.user));
            scene.near(stamina - 25, scene.power.getStamina(), "Bullet stamina");
            bullets.forEach(Entity::discard);
        });
        helper.runAfterDelay(6, () -> {
            barrage.check(barrage.spawned.size() == 2 && SandData.getReservoir(barrage.user) == 0,
                    "The barrage must admit a partial volley and charge each of its two shots");
            helper.succeed();
        });
    }

    // The recorder hears every tracked Stand, including the delayed shot in the auto-summon test.
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, batch = "fool_bullet_sound", timeoutTicks = 50)
    public static void sandBulletPlaysPunchLightOnce(GameTestHelper helper) {
        FakePlayer user = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "FoolSound"));
        SoundRecorder recorder = new SoundRecorder(user);
        Scene scene = new Scene(helper, 136, true, user);
        int standId = scene.power.getSummonedStandEntity().getId();
        scene.check(recorder.spawned.contains(standId), "Fixture: the owner must track The Fool");
        scene.listen(EntityJoinLevelEvent.class, event -> {
            if (event.getEntity() instanceof SandBulletEntity bullet && bullet.getOwner() == user) {
                scene.spawned.add(bullet);
            }
        });
        SandData.setReservoir(user, 100);
        scene.check(recorder.punches.isEmpty(), "Summon must not play the bullet sound");
        scene.press(Move.SAND_BULLET.id);
        helper.runAfterDelay(2, () -> {
            scene.check(scene.spawned.size() == 1, "Single shot did not fire");
            scene.check(recorder.punches.size() == 1, "Expected one light punch for Sand Bullet, got " + recorder.punches.size());
            StandEntitySoundPacket punch = recorder.punches.get(0);
            scene.check(punch.entityId() == standId && punch.volume() == 1.0F && punch.pitch() == 1.0F,
                    "The bullet sound must come from The Fool at normal volume and pitch");
            scene.spawned.get(0).discard();
        });
        helper.runAfterDelay(10, () -> {
            SandData.setReservoir(user, 100);
            user.getInventory().setItem(0, new ItemStack(Items.SAND, 3));
            scene.press(Move.SAND_WALL.id);
        });
        helper.runAfterDelay(12, () -> {
            BlockPos base = user.blockPosition().relative(user.getDirection(), 3);
            for (BlockPos pos : BlockPos.betweenClosed(base.west(2), base.east(2).above(2))) {
                if (scene.level.getBlockState(pos).is(TheFoolAddon.SAND_CONSTRUCT.get())) {
                    scene.placed.add(pos.immutable());
                }
            }
            scene.check(!scene.placed.isEmpty(), "Sand Wall did not perform");
            scene.check(recorder.punches.size() == 1, "Sand Wall repeated the bullet sound");
        });
        helper.runAfterDelay(24, () -> {
            SandData.setReservoir(user, 100);
            scene.press(Move.SAND_BULLET_BARRAGE.id);
        });
        helper.runAfterDelay(38, () -> {
            scene.check(scene.spawned.size() > 1, "Sand Bullet Barrage did not fire");
            scene.check(recorder.punches.size() == 1, "Sand Bullet Barrage repeated the single shot sound");
            helper.succeed();
        });
    }

    private static final class SoundRecorder extends ServerGamePacketListenerImpl {
        final List<Integer> spawned = new ArrayList<>();
        final List<StandEntitySoundPacket> punches = new ArrayList<>();

        SoundRecorder(FakePlayer user) {
            super(user.getServer(), user.connection.getConnection(), user,
                    CommonListenerCookie.createInitial(user.getGameProfile(), false));
        }

        @Override
        public void send(Packet<?> packet) {
            if (packet instanceof ClientboundBundlePacket bundle) {
                bundle.subPackets().forEach(this::send);
            }
            else if (packet instanceof ClientboundAddEntityPacket add) {
                spawned.add(add.getId());
            }
            else if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof StandEntitySoundPacket sound
                    && sound.sound().value() == ModSoundEvents.STAND_PUNCH_LIGHT.get()) {
                punches.add(sound);
            }
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener listener) {
            send(packet);
        }
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 30)
    public static void sandWallRaisesFiveByThreeAndTakesAnInventoryBlock(GameTestHelper helper) {
        Scene scene = new Scene(helper, 76, true);
        SandData.setReservoir(scene.user, 100);
        scene.user.getInventory().setItem(0, new ItemStack(Items.SAND, 3));
        float beforeWall = scene.power.getStamina();
        scene.press(Move.SAND_WALL.id);
        Scene blocked = new Scene(helper, 172, true);
        SandData.setReservoir(blocked.user, 100);
        blocked.user.getInventory().setItem(0, new ItemStack(Items.SAND, 3));
        BlockPos blockedBase = blocked.user.blockPosition().relative(Direction.SOUTH, 3);
        for (BlockPos pos : BlockPos.betweenClosed(blockedBase.west(2), blockedBase.east(2).above(2))) {
            blocked.putBlock(pos.immutable(), Blocks.STONE);
        }
        float beforeBlockedWall = blocked.power.getStamina();
        blocked.press(Move.SAND_WALL.id);
        helper.runAfterDelay(2, () -> {
            BlockPos base = scene.user.blockPosition().relative(Direction.SOUTH, 3);
            int sand = 0;
            for (int w = -2; w <= 2; w++) {
                for (int h = 0; h < 3; h++) {
                    BlockPos pos = base.relative(Direction.WEST, w).above(h);
                    if (scene.level.getBlockState(pos).is(TheFoolAddon.SAND_CONSTRUCT.get())) {
                        sand++;
                        scene.placed.add(pos);
                    }
                }
            }
            scene.check(sand == 15, "Wall blocks: " + sand);
            scene.check(SandData.getReservoir(scene.user) == 0 && SandManager.countInventoryBlocks(scene.user) == 2,
                    "Wall paid 200 from the reservoir and one block: reservoir " + SandData.getReservoir(scene.user)
                            + ", blocks " + SandManager.countInventoryBlocks(scene.user));
            scene.near(beforeWall - Move.SAND_WALL.stamina, scene.power.getStamina(), "Built Wall stamina");
            blocked.check(SandData.getReservoir(blocked.user) == 100 && SandManager.countInventoryBlocks(blocked.user) == 3,
                    "A fully blocked Wall spent sand");
            blocked.near(beforeBlockedWall, blocked.power.getStamina(), "A fully blocked Wall spent stamina");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 40)
    public static void sandSpikeStrikesOnceForEightAtTickEight(GameTestHelper helper) {
        Scene scene = new Scene(helper, 88, true);
        SandData.setReservoir(scene.user, 100);
        scene.user.getInventory().setItem(0, new ItemStack(Items.SAND, 2));
        scene.inLava = true;
        scene.check(!scene.power.getAbility("sand_glide").checkSpecificConditions(scene.power).isPositive(),
                "Glide admitted an airborne user in lava");
        scene.inLava = false;
        BlockPos ground = BlockPos.containing(scene.origin.add(0, -1, 4));
        scene.level.setBlock(ground, Blocks.STONE.defaultBlockState(), 3);
        scene.placed.add(ground);
        Cow cow = scene.cow(new Vec3(ground.getX() + 0.5, ground.getY() + 1, ground.getZ() + 0.5));
        float health = cow.getHealth();
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(ground).add(0, 0.49, 0));
        scene.press(Move.SAND_SPIKE.id);
        helper.runAfterDelay(4, () -> scene.near(health, cow.getHealth(), "The spike struck before its rise"));
        helper.runAfterDelay(14, () -> {
            scene.near(health - 8, cow.getHealth(), "Spike damage");
            helper.succeed();
        });
    }

    // The summon key on a summoned Fool (onUserSummonCommand -> the unsummon action -> forceUnsummon by its user).
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 60)
    public static void ordinaryRecallKeepsThePrison(GameTestHelper helper) {
        Scene scene = new Scene(helper, 100, true);
        SandData.setReservoir(scene.user, 100);
        scene.user.getInventory().setItem(0, new ItemStack(Items.SAND, 4));
        Cow cow = scene.cow(scene.origin.add(0, 0, 5));
        scene.user.lookAt(EntityAnchorArgument.Anchor.EYES, cow.getBoundingBox().getCenter());
        float beforePrison = scene.power.getStamina();
        scene.press(Move.SAND_PRISON.id);

        Scene denied = new Scene(helper, 184, true);
        SandData.setReservoir(denied.user, 80);
        denied.user.getInventory().setItem(0, new ItemStack(Items.SAND, 4));
        Cow protectedCow = denied.cow(denied.origin.add(0, 0, 5));
        denied.user.lookAt(EntityAnchorArgument.Anchor.EYES, protectedCow.getBoundingBox().getCenter());
        denied.listen(EntityMobGriefingEvent.class, event -> {
            if (event.getEntity() == denied.user) {
                event.setCanGrief(false);
            }
        });
        float beforeDeniedPrison = denied.power.getStamina();
        denied.press(Move.SAND_PRISON.id);

        // A press schedules the action. The Stand builds the prison on its first PERFORM tick.
        Runnable checkCastAndRecall = () -> {
            SandPrisons prisons = SandPrisons.get(scene.level);
            scene.check(prisons.isImprisoned(cow.getUUID()), "The registered cast did not build the prison");
            UUID group = prisons.groupOf(cow.getUUID());
            scene.placed.addAll(SandConstructs.get(scene.level).groupPositions(group));
            scene.check(SandData.getReservoir(scene.user) == 0 && SandManager.countInventoryBlocks(scene.user) == 2,
                    "A successful Prison must charge 300 sand units");
            scene.near(beforePrison - Move.SAND_PRISON.stamina, scene.power.getStamina(), "Built Prison stamina");
            TheFoolAddon.STAND.get().onUserSummonCommand(scene.user, scene.power);
            helper.runAfterDelay(30, () -> {
                scene.check(!scene.power.isSummoned(), "The summon key did not recall The Fool");
                scene.check(prisons.isImprisoned(cow.getUUID()), "An ordinary recall released the prison");
                scene.check(!SandConstructs.get(scene.level).groupPositions(group).isEmpty(), "An ordinary recall removed the shell");
                TheFoolAddon.STAND.get().forceUnsummon(scene.user, scene.power);
                scene.check(!prisons.isImprisoned(cow.getUUID()), "A forced unsummon kept the prison");
                denied.check(!prisons.isImprisoned(protectedCow.getUUID()), "A fully refused Prison captured its target");
                denied.check(SandData.getReservoir(denied.user) == 80 && SandManager.countInventoryBlocks(denied.user) == 4,
                        "A fully refused Prison lost part of its sand refund");
                denied.near(beforeDeniedPrison, denied.power.getStamina(), "A fully refused Prison spent stamina");
                helper.succeed();
            });
        };
        helper.runAfterDelay(2, checkCastAndRecall);
    }

    // Alone: the range reaches into the fields beside this one.
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, batch = "fool_nullification", timeoutTicks = 30)
    public static void rangeDispelsOnlyInRangeForeignSand(GameTestHelper helper) {
        Scene scene = new Scene(helper, 112, true);
        scene.user.getInventory().setItem(0, new ItemStack(Items.SAND, 5));
        scene.press(Move.SAND_WALL.id);
        helper.runAfterDelay(2, () -> {
            BlockPos wallBase = scene.user.blockPosition().relative(Direction.SOUTH, 3);
            List<BlockPos> wall = new ArrayList<>();
            for (int w = -2; w <= 2; w++) {
                for (int h = 0; h < 3; h++) {
                    BlockPos pos = wallBase.relative(Direction.WEST, w).above(h);
                    scene.placed.add(pos);
                    wall.add(pos);
                }
            }
            scene.check(wall.stream().allMatch(pos -> scene.level.getBlockState(pos).is(TheFoolAddon.SAND_CONSTRUCT.get())),
                    "The Fool's registered wall cast did not create its shell");
            Cow caster = scene.cow(scene.origin.add(6, 0, 0));
            Cow external = scene.cow(scene.origin.add(0, 0, -2));
            Cow distant = scene.cow(scene.origin.add(6, 0, -4));
            Cow casterOwned = scene.cow(scene.origin.add(-2, 0, -2));
            UUID externalGroup = scene.imprison(scene.user, external);
            UUID distantGroup = scene.imprison(scene.user, distant);
            UUID casterGroup = scene.imprison(caster, casterOwned);

            SandData.setGlideTicks(scene.user, 3);
            SandData.setArmorTicks(scene.user, 80);
            int reservoir = SandData.getReservoir(scene.user);
            SandCloneEntity clone = scene.cloneOf(scene.user, scene.origin.add(-2, 0, 1));
            SandCloneEntity ownClone = scene.cloneOf(caster, scene.origin.add(2, 0, 1));
            SandCloneEntity distantClone = scene.cloneOf(scene.user, scene.origin.add(6, 0, 3));
            SandSpikeEntity spike = scene.spikeOf(scene.user, scene.origin.add(1, 0, 1));
            SandSpikeEntity ownSpike = scene.spikeOf(caster, scene.origin.add(2, 0, 2));

            BlockPos oldWall = BlockPos.containing(scene.origin.add(-3, 0, 1));
            BlockPos ownWall = BlockPos.containing(scene.origin.add(2, 0, 0));
            SandConstructs constructs = SandConstructs.get(scene.level);
            UUID oldWallGroup = UUID.randomUUID();
            UUID ownWallGroup = UUID.randomUUID();
            scene.constructGroups.add(oldWallGroup);
            scene.constructGroups.add(ownWallGroup);
            scene.check(constructs.place(scene.level, oldWall, 100, oldWallGroup), "Could not build the legacy wall fixture");
            scene.check(constructs.placeWall(scene.level, ownWall, 100, ownWallGroup, caster.getUUID()),
                    "Could not build the caster's wall fixture");

            StandNullificationEvent.post(caster, scene.origin.add(0, 1, 0), 3.5, TheFoolAddon.id("gametest"));

            SandPrisons prisons = SandPrisons.get(scene.level);
            scene.check(!prisons.isImprisoned(external.getUUID()) && constructs.groupPositions(externalGroup).isEmpty(),
                    "Range did not release the foreign prison and its shell");
            scene.check(prisons.isImprisoned(distant.getUUID()) && !constructs.groupPositions(distantGroup).isEmpty(),
                    "Range released a distant prisoner of the same owner");
            scene.check(prisons.isOwnedBy(casterOwned.getUUID(), caster.getUUID())
                    && !constructs.groupPositions(casterGroup).isEmpty(), "Range released the caster's prisoner");
            scene.check(!SandData.isGliding(scene.user) && !SandData.isArmorActive(scene.user)
                    && SandData.getReservoir(scene.user) == reservoir, "Range did not end personal sand states without spending sand");
            scene.check(clone.isRemoved() && spike.isRemoved(), "Range kept an owned enemy sand clone or spike");
            scene.check(ownClone.isAlive() && ownSpike.isAlive() && distantClone.isAlive(),
                    "Range removed the caster's construct or a distant clone");
            scene.check(wall.stream().allMatch(scene.level::isEmptyBlock), "Range left blocks from the registered foreign wall");
            scene.check(constructs.isConstruct(oldWall) && constructs.isConstruct(ownWall),
                    "Range removed an ownerless old wall or the caster's wall");
            rejectedCloneKeepsItsPayment(helper);
        });
    }

    private static void rejectedCloneKeepsItsPayment(GameTestHelper helper) {
        Scene scene = new Scene(helper, 196, true);
        float stamina = scene.power.getStamina();
        SandData.setReservoir(scene.user, 40);
        scene.user.getInventory().setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.RED_SAND));
        BlockPos sand = scene.user.blockPosition().west(2);
        BlockPos redSand = sand.west();
        scene.putBlock(sand.below(), Blocks.STONE);
        scene.putBlock(redSand.below(), Blocks.STONE);
        scene.putBlock(sand, Blocks.SAND);
        scene.putBlock(redSand, Blocks.RED_SAND);
        List<SandCloneEntity> refused = new ArrayList<>();
        scene.listen(EntityJoinLevelEvent.class, event -> {
            if (event.getEntity() instanceof SandCloneEntity clone && scene.user.getUUID().equals(clone.getOwnerId())) {
                refused.add(clone);
                event.setCanceled(true);
            }
        });
        scene.press(Move.SAND_CLONE_PLAYER.id);
        helper.runAfterDelay(2, () -> {
            scene.check(refused.size() == 1 && FoolSandAbility.countClones(scene.user) == 0,
                    "The Clone cast did not reach spawn rejection");
            scene.check(SandData.getReservoir(scene.user) == 40 && scene.user.getOffhandItem().is(Items.RED_SAND)
                    && scene.level.getBlockState(sand).is(Blocks.SAND) && scene.level.getBlockState(redSand).is(Blocks.RED_SAND),
                    "A rejected Clone lost reservoir, offhand or world sand");
            scene.near(stamina, scene.power.getStamina(), "A rejected Clone spent stamina");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 30)
    public static void contactDispelsOnlySelectedPrisoners(GameTestHelper helper) {
        Scene scene = new Scene(helper, 124, true);
        Cow enemy = scene.cow(scene.origin.add(0, 0, 4));
        Cow selected = scene.cow(scene.origin.add(-4, 0, 0));
        Cow overlapping = scene.cow(scene.origin.add(-3.4, 0, 0));
        Cow between = scene.cow(scene.origin.add(-2, 0, 0));
        Cow casterOwned = scene.cow(scene.origin.add(4, 0, 0));
        scene.check(selected.getBoundingBox().intersects(overlapping.getBoundingBox()), "Contact fixture boxes must intersect");
        scene.check(!selected.getBoundingBox().intersects(between.getBoundingBox())
                && !scene.user.getBoundingBox().intersects(between.getBoundingBox()), "Contact midpoint must miss both end bodies");

        UUID selectedGroup = scene.imprison(enemy, selected);
        UUID overlappingGroup = scene.imprison(enemy, overlapping);
        scene.imprison(enemy, between);
        scene.imprison(scene.user, casterOwned);
        SandCloneEntity bystander = scene.cloneOf(enemy, selected.position());
        SandCloneEntity selectedClone = scene.cloneOf(enemy, scene.origin.add(2, 0, 2));
        SandData.setGlideTicks(scene.user, 3);
        SandData.setArmorTicks(scene.user, 80);

        StandNullificationEvent.postContact(scene.user, List.of(selected, casterOwned, selectedClone), TheFoolAddon.id("gametest"));

        SandPrisons prisons = SandPrisons.get(scene.level);
        SandConstructs constructs = SandConstructs.get(scene.level);
        scene.check(!prisons.isImprisoned(selected.getUUID()) && constructs.groupPositions(selectedGroup).isEmpty(),
                "Contact did not release the selected foreign prison and its shell");
        scene.check(prisons.isOwnedBy(overlapping.getUUID(), enemy.getUUID())
                && !constructs.groupPositions(overlappingGroup).isEmpty(), "Contact released an unselected overlapping prisoner");
        scene.check(prisons.isOwnedBy(between.getUUID(), enemy.getUUID()), "Contact released a prisoner between the selected bodies");
        scene.check(prisons.isOwnedBy(casterOwned.getUUID(), scene.user.getUUID()), "Contact released the caster's prisoner");
        scene.check(selectedClone.isRemoved() && bystander.isAlive(), "Contact did not distinguish a selected clone from a bystander");
        scene.check(SandData.isGliding(scene.user) && SandData.isArmorActive(scene.user), "Contact canceled the caster's personal sand states");
        SandData.setReservoir(scene.user, 0);
        scene.power.setStamina(15);
        scene.press("sand_armor");
        scene.check(!SandData.isArmorActive(scene.user) && SandData.getReservoir(scene.user) == 0, "Armor could not stop with no sand");
        scene.near(15, scene.power.getStamina(), "Stopping Armor spent stamina");
        helper.succeed();
    }

    // A fast flight comes near land that is asked for and still being made. A look at its blocks holds the server up until it is there.
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void landStillBeingMadeIsNotSearchedForSand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerChunkCache chunks = level.getChunkSource();
        BlockPos here = helper.absolutePos(BlockPos.ZERO);
        ChunkPos land = new ChunkPos(here.offset(65536, 0, 0));
        BlockPos middle = land.getMiddleBlockPosition(here.getY());
        Player user = new Player(level, BlockPos.ZERO, 0, new GameProfile(UUID.randomUUID(), "FoolTest")) {
            @Override public boolean isCreative() { return false; }
            @Override public boolean isSpectator() { return false; }
        };
        user.moveTo(Vec3.atBottomCenterOf(middle));
        chunks.addRegionTicket(ASKED_FOR, land, 0, land);
        try {
            Method update = ServerChunkCache.class.getDeclaredMethod("runDistanceManagerUpdates");
            update.setAccessible(true);
            update.invoke(chunks);
            helper.assertTrue(level.isLoaded(middle) && chunks.getChunkNow(land.x, land.z) == null,
                    "Setup: the land must be asked for and not there yet");
            int found = SandManager.countWorldBlocksCached(user);
            boolean walled = SandConstructs.get(level).placeWall(level, middle, 100, UUID.randomUUID(), user.getUUID());
            helper.assertTrue(found == 0 && !walled && chunks.getChunkNow(land.x, land.z) == null,
                    "The server waited for the land: sand " + found + ", wall " + walled);

            level.getChunk(land.x, land.z);
            level.setBlockAndUpdate(middle.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(middle, Blocks.SAND.defaultBlockState());
            SandManager.forgetOwner(user.getUUID());
            helper.assertTrue(SandManager.countWorldBlocksCached(user) == 1, "The sand of finished land is not found");

            // a block set on its edge would ask the land beside it, which is not there
            BlockPos edge = land.getBlockAt(0, here.getY(), 8);
            helper.assertTrue(chunks.getChunkNow(land.x - 1, land.z) == null, "Setup: the land beside it must not be there");
            walled = SandConstructs.get(level).placeWall(level, edge, 100, UUID.randomUUID(), user.getUUID());
            helper.assertTrue(!walled && chunks.getChunkNow(land.x - 1, land.z) == null,
                    "The server waited for the land beside it: wall " + walled);
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException("ServerChunkCache.runDistanceManagerUpdates is not reachable", e);
        }
        finally {
            SandManager.forgetOwner(user.getUUID());
            chunks.removeRegionTicket(ASKED_FOR, land, 0, land);
        }
        helper.succeed();
    }

    // The field is 4 blocks wide to each side. Its user stands 1.5 blocks from land that is not there: 19 of its columns are left.
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void aSpikeFieldDoesNotWaitForTheLandBeside(GameTestHelper helper) {
        Scene scene = new Scene(helper, 148, true);
        ServerChunkCache chunks = scene.level.getChunkSource();
        BlockPos high = BlockPos.containing(scene.origin);
        ChunkPos land = new ChunkPos(high.offset(-65536, 0, 0));
        BlockPos ground = land.getBlockAt(1, high.getY() - 1, 8);
        List<SandSpikeEntity> spikes = new ArrayList<>();
        scene.listen(EntityJoinLevelEvent.class, event -> {
            if (event.getEntity() instanceof SandSpikeEntity spike && scene.user.getUUID().equals(spike.getOwnerId())) {
                spikes.add(spike);
                scene.spawned.add(spike);
            }
        });
        chunks.addRegionTicket(ASKED_FOR, land, 0, land);
        try {
            scene.level.getChunk(land.x, land.z);
            scene.level.setBlockAndUpdate(ground, Blocks.STONE.defaultBlockState());
            scene.check(chunks.getChunkNow(land.x - 1, land.z) == null, "Setup: the land beside it must not be there");
            scene.user.getInventory().setItem(0, new ItemStack(Items.SAND, 3));
            Entity stand = scene.power.getSummonedStandEntity();
            scene.user.moveTo(ground.getX() + 0.5, ground.getY() + 1, ground.getZ() + 0.5, 0, 90);
            stand.moveTo(scene.user.position());
            scene.press(Move.SAND_SPIKE_FIELD.id);
            // Nothing ticks by itself this far from the test.
            for (int i = 0; i < 5 && spikes.isEmpty(); i++) {
                scene.level.tickNonPassenger(stand);
            }
            scene.check(chunks.getChunkNow(land.x - 1, land.z) == null, "The server waited for the land beside it");
            scene.check(spikes.size() == 19 && spikes.stream().allMatch(spike -> spike.getX() >= land.getMinBlockX()),
                    "Spikes at " + spikes.stream().map(Entity::position).toList());
        }
        finally {
            chunks.removeRegionTicket(ASKED_FOR, land, 0, land);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 20)
    public static void sandArmorIsToldBeforeTheBlowLands(GameTestHelper helper) {
        Scene scene = new Scene(helper, 172, true);
        scene.press("sand_armor");
        scene.check(SandData.isArmorActive(scene.user), "Setup: no sand armor");
        scene.toldAsItLands(true);
        scene.check(SandData.isArmorActive(scene.user), "A paid blow ended the armor");
        SandData.setReservoir(scene.user, 0);
        scene.toldAsItLands(false);
        scene.check(!SandData.isArmorActive(scene.user), "The armor outlived its sand");
        helper.succeed();
    }

    // The wall is 5 blocks wide and 3 high at size 1; the user's body size scales both and its distance.
    @GameTest(template = "empty", templateNamespace = TheFoolAddon.MOD_ID, timeoutTicks = 30)
    public static void sandWallIsAsLargeAsTheUsersBodySize(GameTestHelper helper) {
        double[] sizes = {0.5, 1, 2};
        int[] blocks = {3 * 2, 5 * 3, 8 * 5};
        List<Scene> scenes = new ArrayList<>();
        for (int i = 0; i < sizes.length; i++) {
            Scene scene = new Scene(helper, 208 + 12 * i, true);
            scene.user.getAttribute(Attributes.SCALE).setBaseValue(sizes[i]);
            SandData.setReservoir(scene.user, 100);
            scene.user.getInventory().setItem(0, new ItemStack(Items.SAND, 3));
            scene.press(Move.SAND_WALL.id);
            scenes.add(scene);
        }
        helper.runAfterDelay(2, () -> {
            List<Integer> walls = new ArrayList<>();
            for (Scene scene : scenes) {
                BlockPos feet = scene.user.blockPosition();
                int before = scene.placed.size();
                for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-6, -1, 0), feet.offset(6, 7, 7))) {
                    if (scene.level.getBlockState(pos).is(TheFoolAddon.SAND_CONSTRUCT.get())) {
                        scene.placed.add(pos.immutable());
                    }
                }
                walls.add(scene.placed.size() - before);
            }
            for (int i = 0; i < sizes.length; i++) {
                scenes.get(i).check(walls.get(i) == blocks[i],
                        "At size " + sizes[i] + " the wall has " + walls.get(i) + " blocks instead of " + blocks[i]);
            }
            helper.succeed();
        });
    }

    static final class Scene implements GameTestListener {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 origin;
        final Player user;
        final StandPower power;
        final List<Entity> spawned = new ArrayList<>();
        final List<BlockPos> placed = new ArrayList<>();
        final List<UUID> prisoners = new ArrayList<>();
        final List<UUID> constructGroups = new ArrayList<>();
        final List<Object> listeners = new ArrayList<>();
        boolean inLava;
        boolean closed;

        Scene(GameTestHelper helper, int height, boolean summon) {
            this(helper, height, summon, null);
        }

        Scene(GameTestHelper helper, int height, boolean summon, FakePlayer recorded) {
            this.helper = helper;
            level = helper.getLevel();
            BlockPos base = helper.absolutePos(BlockPos.ZERO);
            ChunkPos chunk = new ChunkPos(base);
            origin = new Vec3(chunk.getMiddleBlockX() + 0.5, base.getY() + height, chunk.getMiddleBlockZ() + 0.5);
            user = recorded != null ? recorded : new Player(level, BlockPos.ZERO, 0, new GameProfile(UUID.randomUUID(), "FoolTest")) {
                @Override public boolean isCreative() { return false; }
                @Override public boolean isSpectator() { return false; }
                @Override public boolean isInLava() { return inLava || super.isInLava(); }
            };
            user.setNoGravity(true);
            user.moveTo(origin.x, origin.y, origin.z, 0, 0);
            helper.testInfo.addListener(this);
            check(level.addFreshEntity(user), "Could not add survival owner");
            if (recorded != null) {
                // The mock client has received the owner's chunk, including the Stand's summon position.
                recorded.connection.chunkSender.dropChunk(recorded, chunk);
            }
            power = PowerClass.STAND.attachGet(user);
            var type = TheFoolAddon.STAND.get();
            check(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "Could not grant registered Stand");
            power.setResolveLevel(4);
            for (Move move : Move.values()) {
                if (move.resolve > 0) {
                    UNLOCKS.forceUnlock(power, move.id);
                }
            }
            UNLOCKS.forceUnlock(power, "sand_glide");
            UNLOCKS.forceUnlock(power, "sand_armor");
            if (summon) {
                SandData.setReservoir(user, 100);
                check(type.summon(user, power) && power.getSummonedStandEntity() instanceof TheFoolEntity,
                        "Could not summon registered The Fool");
                var stand = power.getSummonedStandEntity();
                stand.summonLockTicks = 0;
                stand.gradualSummonWeaknessTicks = 0;
            }
            power.setStamina(power.getMaxStamina());
        }

        Cow cow(Vec3 at) {
            Cow cow = EntityType.COW.create(level);
            check(cow != null, "Could not create target");
            cow.setNoAi(true);
            cow.setNoGravity(true);
            return spawn(cow, at);
        }

        void putBlock(BlockPos pos, Block block) {
            check(level.setBlockAndUpdate(pos, block.defaultBlockState()), "Could not place fixture block " + pos);
            placed.add(pos);
        }

        <T extends Event> void listen(Class<T> type, Consumer<T> listener) {
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, type, listener);
            listeners.add(listener);
        }

        private <T extends Entity> T spawn(T entity, Vec3 at) {
            entity.moveTo(at.x, at.y, at.z, 0, 0);
            spawned.add(entity);
            check(level.addFreshEntity(entity), "Could not spawn " + entity.getType());
            return entity;
        }

        SandCloneEntity cloneOf(LivingEntity owner, Vec3 at) {
            return spawn(SandCloneEntity.create(level, owner, "minecraft:cow", null, "", SandCloneEntity.MODE_DECOY), at);
        }

        SandSpikeEntity spikeOf(LivingEntity owner, Vec3 at) {
            return spawn(new SandSpikeEntity(level, owner, at.x, at.y, at.z, 8, null), at);
        }

        UUID imprison(LivingEntity owner, LivingEntity target) {
            SandPrisons prisons = SandPrisons.get(level);
            UUID id = target.getUUID();
            check(prisons.imprison(level, owner, target, 100), "Could not build a fixture prison");
            prisoners.add(id);
            return prisons.groupOf(id);
        }

        void pressWithSummon(String name, int moveCost) {
            int price = TheFoolConfig.COMMON.costSummon.get() + moveCost;
            float stamina = power.getStamina();
            SandData.setReservoir(user, price - 1);
            var selected = resolve(name);
            check(selected != null && !AbilityInput.withConditionCheck(selected, user, InputMethod.CLICK),
                    "Admitted the summon and move one sand short: " + name);
            check(!power.isSummoned() && SandData.getReservoir(user) == price - 1 && power.getStamina() == stamina
                    && !power.isAbilityOnCooldown(name) && user.getInventory().isEmpty(),
                    "The refused press changed the Stand, sand, stamina, cooldown or inventory: " + name);
            SandData.setReservoir(user, price);
            press(name);
            check(power.getSummonedStandEntity() instanceof TheFoolEntity stand && stand.isAddedToLevel(),
                    "Exact payment did not summon The Fool: " + name);
        }

        void press(String name) {
            var selected = resolve(name);
            check(selected != null && AbilityInput.withConditionCheck(selected, user, InputMethod.CLICK),
                    "Registered input was refused: " + name);
            BufferingState state = BufferingState.clickOnly();
            AbilityInput.keyPress(KEY, selected.ability, user, null, InputMethod.CLICK, 0, state, power.getAbility(name).getAbilityId());
            check(state.isActionSuccess, "Registered input did not go off: " + name);
            AbilityInput.keyRelease(KEY, user);
        }

        // The power resolves its keys once a tick (Power.updateAvailableMoves); a press made in the tick of another needs a fresh one.
        AbilityConditionCheck resolve(String name) {
            try {
                Field cached = Power.class.getDeclaredField("cachedMovesThisTick");
                cached.setAccessible(true);
                cached.setBoolean(power, false);
            }
            catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Power.cachedMovesThisTick is not reachable", e);
            }
            return power.updateAvailableMoves().getContextVariationContainer(power.getAbility(name));
        }

        void toldAsItLands(boolean lessened) {
            DamageSource blow = level.damageSources().generic();
            float amount = 6;
            user.setHealth(user.getMaxHealth());
            user.invulnerableTime = 0;
            int sand = SandData.getReservoir(user);
            int armor = SandData.getArmorTicks(user);
            float told = LateDefences.past(user, blow, amount);
            check(SandData.getReservoir(user) == sand && SandData.getArmorTicks(user) == armor
                    && user.getHealth() == user.getMaxHealth(), "Asking what the armor takes changed its wearer");
            float withoutArmor = LateDefences.pastResolve(user, blow, amount);
            check(user.hurt(blow, amount), "The blow did not land");
            near(told, user.getMaxHealth() - user.getHealth(), "Told beforehand and taken with " + sand + " sand");
            check(told < withoutArmor == lessened, "With " + sand + " sand " + told + " was left of " + withoutArmor);
        }

        void near(double expected, double actual, String detail) {
            check(Math.abs(expected - actual) <= 0.005, detail + ": expected " + expected + ", got " + actual);
        }

        void check(boolean ok, String detail) {
            helper.assertTrue(ok, detail);
        }

        private void close() {
            if (closed) return;
            closed = true;
            listeners.forEach(NeoForge.EVENT_BUS::unregister);
            if (power != null && power.isSummoned()) {
                TheFoolAddon.STAND.get().forceUnsummon(user, power);
            }
            prisoners.forEach(id -> SandPrisons.get(level).release(level, id));
            constructGroups.forEach(id -> SandConstructs.get(level).removeGroup(level, id));
            spawned.forEach(Entity::discard);
            placed.forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3));
            user.discard();
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }
}
