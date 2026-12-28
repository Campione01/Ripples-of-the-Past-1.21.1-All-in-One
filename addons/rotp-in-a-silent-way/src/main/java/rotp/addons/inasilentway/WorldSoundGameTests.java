package rotp.addons.inasilentway;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.Relation;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.stand.StandUserSize;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(InASilentWayAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldSoundGameTests {
    // The structure block is at helper Y=0 and the template's stone floor is at Y=1.
    private static final int ABOVE_FLOOR = 2;
    private static final float TARGET_HEALTH = 40F;

    private WorldSoundGameTests() {}

    @GameTest(template = "empty", setupTicks = 1)
    public static void slimeReboundTeachesSpring(GameTestHelper helper) {
        Scene s = scene(helper, SoundKind.SPRING);
        BlockPos slime = s.source().below();
        helper.getLevel().setBlockAndUpdate(slime, Blocks.SLIME_BLOCK.defaultBlockState());
        Cow jumper = mob(helper, EntityType.COW, s.source());
        landOnSlime(jumper, slime, true);
        s.assertLocked();
        landOnSlime(jumper, slime, false);
        helper.assertTrue(jumper.getDeltaMovement().y > 0, "The source must actually bounce on slime");
        s.replay(Direction.UP, 10);
        helper.assertTrue(lost(s.target, 0) && impulse(s.target, Direction.UP, 0.85),
                "SPRING must bounce the contact upward at 0.85 without damage");
        helper.succeed();
    }

    // R775 review ISW p1 8: the gust pushed the caster's friends and bodies immune to displacement.
    @GameTest(template = "empty", setupTicks = 1)
    public static void windChargeSparesFriendsAndTheImmovable(GameTestHelper helper) {
        Scene s = scene(helper, SoundKind.WIND_CHARGE);
        SoundBank.get(s.user()).harvest(SoundKind.WIND_CHARGE);
        Pillager immovable = s.enemy(9, 8);
        try (var registration = PowerEffectImmunity.register(InASilentWayAddon.id("test_immovable"), 100,
                new Immovable(immovable))) {
            PowerEffectImmunity.protect(immovable);
            SoundKind.WIND_CHARGE.strike(s.user(), s.user(), s.target(), 1F);
        } finally {
            PowerEffectImmunity.unprotect(immovable);
        }
        helper.assertTrue(s.target().getDeltaMovement().y > 0.5, "The gust failed to launch its target");
        helper.assertTrue(untouched(s.owner()) && untouched(s.friend()) && immovable.getDeltaMovement().lengthSqr() < 1.0E-8,
                "The gust pushed the caster's friends or a body immune to displacement");
        helper.succeed();
    }

    private record Immovable(Entity body) implements PowerEffectImmunity.Provider {
        @Override public PowerEffectImmunity.Mode mode() { return PowerEffectImmunity.Mode.VOID; }
        @Override public boolean protects(Entity entity) { return entity == body; }

        @Override
        public PowerEffectImmunity.Verdict test(PowerEffectImmunity.Query query) {
            return query.kind() == PowerEffectImmunity.Kind.DISPLACEMENT
                    ? PowerEffectImmunity.Verdict.VOID : PowerEffectImmunity.Verdict.PASS;
        }

        @Override public PowerEffectImmunity.Verdict commit(PowerEffectImmunity.Query query) { return test(query); }
    }

    private static void landOnSlime(Cow jumper, BlockPos slime, boolean suppress) {
        jumper.setPos(Vec3.atBottomCenterOf(slime.above()).add(0, 0.5, 0));
        jumper.setOnGround(false);
        jumper.setShiftKeyDown(suppress);
        jumper.fallDistance = 2F;
        jumper.setDeltaMovement(0, -0.8, 0);
        jumper.move(MoverType.SELF, jumper.getDeltaMovement());
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void pistonExtensionTeachesThrust(GameTestHelper helper) {
        Scene blocked = scene(helper, SoundKind.THRUST);
        Scene open = scene(helper, SoundKind.THRUST, 6, 11);
        var level = helper.getLevel();
        BlockPos piston = blocked.source();
        Direction facing = helper.getTestRotation().rotate(Direction.NORTH);
        BlockState base = Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, facing);
        level.setBlockAndUpdate(piston, base);
        // Supply power without queuing another block event. Run the vanilla extension synchronously.
        level.setBlock(piston.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.assertTrue(base.triggerEvent(level, piston, PistonBaseBlock.TRIGGER_EXTEND, facing.get3DDataValue())
                && level.getBlockState(piston).getValue(PistonBaseBlock.EXTENDED), "The piston did not extend");
        Direction east = helper.getTestRotation().rotate(Direction.EAST);
        BlockPos wall = blocked.target.blockPosition().relative(east);
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(wall.above(), Blocks.STONE.defaultBlockState());
        blocked.replay(east, 15);
        open.replay(east.getOpposite(), 15);
        helper.assertTrue(impulse(blocked.target, east, 1.3) && lost(blocked.target, 3),
                "THRUST must deliver one 1.3 stroke along the marked face and three damage against stone");
        helper.assertTrue(impulse(open.target, east.getOpposite(), 1.3) && lost(open.target, 0),
                "Reversing the marked face must reverse the stroke, with no damage in open space");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "silent_way_raid_bell", setupTicks = 1)
    public static void raidBellTeachesResonate(GameTestHelper helper) {
        Scene s = scene(helper, SoundKind.RESONATE);
        giveAPlayersBody(helper, s.user());
        var level = helper.getLevel();
        BlockPos pos = s.source();
        level.setBlockAndUpdate(pos, Blocks.BELL.defaultBlockState());
        // The village center can shift up to 64 blocks, then match a raid within 96 more.
        helper.assertTrue(level.getRaids().getNearbyRaid(pos, 162 * 162) == null,
                "The test must never extend or stop an existing raid");
        resonateBell(helper, pos);
        s.assertLocked();
        // Ring a fresh bell at the same spot. The first is still resonating and cannot sound again yet.
        level.removeBlock(pos, false);
        level.setBlockAndUpdate(pos, Blocks.BELL.defaultBlockState());
        var raid = level.getRaids().createOrExtendRaid(FakePlayerFactory.getMinecraft(level), pos);
        helper.assertTrue(raid != null, "The isolated test raid could not start");
        try {
            helper.assertTrue(level.getRaidAt(pos) == raid, "The bell must be inside the test raid");
            resonateBell(helper, pos);
        } finally {
            raid.stop();
        }
        Pillager edge = s.enemy(14, 8);
        Pillager outside = s.enemy(14, 9);
        helper.assertTrue(!s.target.hasEffect(MobEffects.GLOWING), "Vanilla bell highlighting ran too early");
        s.replay(Direction.UP, 20);
        helper.assertTrue(effect(s.target, MobEffects.GLOWING, 80, 0) && effect(edge, MobEffects.GLOWING, 80, 0)
                && !outside.hasEffect(MobEffects.GLOWING) && lost(s.target, 0) && lost(edge, 0) && lost(outside, 0),
                "RESONATE must reveal only hostiles within six blocks for four seconds without damage");
        helper.succeed();
    }

    private static void resonateBell(GameTestHelper helper, BlockPos pos) {
        var level = helper.getLevel();
        BellBlockEntity bell = (BellBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(bell.triggerEvent(1, Direction.NORTH.get3DDataValue()), "The bell did not ring");
        // Tick only to the resonance sound, well before vanilla applies Glowing to raiders.
        for (int tick = 0; tick < 5; tick++) BellBlockEntity.serverTick(level, pos, bell.getBlockState(), bell);
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void glassBreakTeachesShatter(GameTestHelper helper) {
        Scene s = scene(helper, SoundKind.SHATTER);
        giveAPlayersBody(helper, s.user());
        var level = helper.getLevel();
        level.setBlockAndUpdate(s.source(), Blocks.GLASS.defaultBlockState());
        s.assertLocked();
        helper.assertTrue(level.destroyBlock(s.source(), false), "The glass source did not break");
        Pillager edge = s.enemy(10, 8);
        Pillager outside = s.enemy(10, 9);
        BlockPos glass = s.target.blockPosition().below();
        level.setBlockAndUpdate(glass, Blocks.GLASS.defaultBlockState());
        s.replay(Direction.UP, 25);
        helper.assertTrue(lost(s.target, 5) && lost(edge, 5) && effect(s.target, ModStatusEffects.BLEEDING, 40, 0)
                && effect(edge, ModStatusEffects.BLEEDING, 40, 0) && untouched(outside)
                && level.getBlockState(glass).is(Blocks.GLASS),
                "SHATTER must hit each hostile within two blocks once, bleed for two seconds and preserve the glass");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void stalactiteLandingTeachesPierce(GameTestHelper helper) {
        Scene s = scene(helper, SoundKind.PIERCE);
        BlockState tip = Blocks.POINTED_DRIPSTONE.defaultBlockState()
                .setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.DOWN)
                .setValue(PointedDripstoneBlock.THICKNESS, DripstoneThickness.TIP);
        landBlock(s, tip);
        s.target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        Pillager neighbor = s.enemy(9, 8);
        s.replay(Direction.UP, 30);
        helper.assertTrue(lost(s.target, 8) && effect(s.target, ModStatusEffects.BLEEDING, 60, 0) && untouched(neighbor),
                "PIERCE must deal eight damage and three seconds of bleeding to the contact alone");
        helper.succeed();
    }

    @GameTest(template = "empty", setupTicks = 1)
    public static void anvilLandingTeachesCrush(GameTestHelper helper) {
        Scene s = scene(helper, SoundKind.CRUSH);
        landBlock(s, Blocks.ANVIL.defaultBlockState());
        helper.assertTrue(helper.getLevel().getBlockState(s.source()).is(Blocks.ANVIL),
                "The original anvil must settle as a real block");
        Pillager neighbor = s.enemy(9, 8);
        s.replay(Direction.UP, 40);
        helper.assertTrue(lost(s.target, 10) && effect(s.target, MobEffects.MOVEMENT_SLOWDOWN, 40, 2)
                && untouched(neighbor), "CRUSH must deal ten damage and two seconds of Slowness III to one body");
        helper.succeed();
    }

    private static void landBlock(Scene s, BlockState state) {
        var level = s.helper.getLevel();
        BlockPos start = s.source().above(3);
        level.setBlockAndUpdate(start, state);
        FallingBlockEntity falling = FallingBlockEntity.fall(level, start, state);
        if (state.is(Blocks.POINTED_DRIPSTONE)) falling.disableDrop();
        for (int tick = 0; tick < 20 && !falling.isRemoved(); tick++) {
            s.assertLocked();
            falling.tick();
        }
        s.helper.assertTrue(falling.isRemoved() && falling.onGround() && falling.blockPosition().equals(s.source()),
                "The falling source must have landed on the test floor");
    }

    private record Scene(GameTestHelper helper, SoundKind kind, Wolf user, Cow owner, Wolf friend, Pillager target) {
        BlockPos source() {
            return helper.absolutePos(new BlockPos(4, ABOVE_FLOOR, 5));
        }

        Pillager enemy(int x, int z) {
            return hostile(helper, owner, x, z);
        }

        void assertLocked() {
            SoundBank bank = SoundBank.get(user);
            bank.select(kind);
            helper.assertTrue(!bank.has(kind) && bank.selected() == SoundKind.NONE,
                    kind + " must stay locked until the original event");
        }

        void replay(Direction face, int rawCost) {
            SoundBank bank = SoundBank.get(user);
            bank.select(kind);
            helper.assertTrue(bank.has(kind) && bank.selected() == kind, "The world event did not teach " + kind);
            var level = helper.getLevel();
            BlockPos stamp = target.blockPosition().relative(face.getOpposite());
            if (face != Direction.UP) level.setBlockAndUpdate(stamp, Blocks.STONE.defaultBlockState());
            StandPower power = InASilentWayAddon.power(user);
            float initial = power.getStamina();
            helper.assertTrue(SoundTraps.onBlock(user, stamp, face), "Could not stamp " + kind);
            var marks = SoundTraps.loaded(user);
            helper.assertTrue(marks.size() == 1 && marks.getFirst().sound() == kind, "Wrong sound or stamp count");
            SoundMark mark = marks.getFirst();
            checkCost(power, initial, 20);

            // A new listener inside the splash has never witnessed the source.
            Cow observer = mob(helper, EntityType.COW, target.blockPosition().offset(1, 0, -1));
            PowerClass.STAND.attachGet(observer).setStand(InASilentWayAddon.STAND.get());
            var area = target.getBoundingBox().inflate(2);
            var terrain = level.getBlockStates(area).toList();
            float before = power.getStamina();
            helper.assertTrue(!mark.trigger(user, owner) && !mark.trigger(user, friend) && !mark.trigger(user, user)
                    && power.getStamina() == before, kind + " must reject friendly contact without spending stamina");
            helper.assertTrue(mark.trigger(user, target), "Hostile contact failed to trigger " + kind);
            checkCost(power, before, rawCost);
            helper.assertTrue(kind.stamina() == rawCost && bank.has(kind) && !SoundBank.get(observer).has(kind),
                    kind + " must retain its unlock and raw price without teaching another listener");
            helper.assertTrue(untouched(owner) && untouched(friend) && untouched(user) && untouched(observer),
                    kind + " affected the owner, companion, user or neutral observer");
            helper.assertTrue(terrain.equals(level.getBlockStates(area).toList())
                    && level.getEntitiesOfClass(FallingBlockEntity.class, area).isEmpty()
                    && level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(),
                    kind + " replay changed terrain or spawned a real block or item");
        }

        void checkCost(StandPower power, float before, int rawCost) {
            float expected = power.isStaminaInfinite() ? 0 : power.getStaminaCostShare(rawCost);
            helper.assertTrue(Math.abs(before - power.getStamina() - expected) < 0.001F,
                    kind + " must charge " + rawCost + " raw stamina exactly once");
        }
    }

    private static Scene scene(GameTestHelper helper, SoundKind kind) {
        return scene(helper, kind, 5, 8);
    }

    private static Scene scene(GameTestHelper helper, SoundKind kind, int listenerZ, int targetZ) {
        Cow owner = mob(helper, EntityType.COW, helper.absolutePos(new BlockPos(8, ABOVE_FLOOR, targetZ - 1)));
        Wolf friend = follower(helper, owner, 8, targetZ + 1);
        Wolf user = follower(helper, owner, 6, listenerZ);
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(InASilentWayAddon.STAND.get());
        power.setStamina(power.getMaxStamina());
        Pillager target = hostile(helper, owner, 8, targetZ);
        helper.assertTrue(InASilentWayAddon.isUser(user) && CreatureBonds.relation(user, owner) == Relation.OWNER
                && CreatureBonds.relation(user, friend) == Relation.FRIEND
                && CreatureBonds.relation(user, target) == Relation.HOSTILE, "Expected real owner, friend and enemy bonds");
        Scene scene = new Scene(helper, kind, user, owner, friend, target);
        scene.assertLocked();
        helper.assertTrue(!SoundTraps.onBlock(user, target.blockPosition().below(), Direction.UP),
                "An unlearned sound must not create a usable imprint");
        return scene;
    }

    // A wolf's body is smaller than a player's, and so are its moves. The distances here are those of size 1.
    public static void giveAPlayersBody(GameTestHelper helper, Wolf wolf) {
        wolf.getAttribute(Attributes.SCALE).setBaseValue(1 / StandUserSize.stand(wolf).visualScale());
        helper.assertTrue(Math.abs(StandUserSize.stand(wolf).moveSizeScale() - 1) < 1.0E-4,
                "The wolf must cast at size 1");
    }

    private static Wolf follower(GameTestHelper helper, Cow owner, int x, int z) {
        Wolf wolf = mob(helper, EntityType.WOLF, helper.absolutePos(new BlockPos(x, ABOVE_FLOOR, z)));
        wolf.setOwnerUUID(owner.getUUID());
        wolf.setTame(true, false);
        wolf.setHealth(wolf.getMaxHealth());
        CreatureBonds.invalidate(wolf);
        return wolf;
    }

    private static Pillager hostile(GameTestHelper helper, Cow owner, int x, int z) {
        Pillager enemy = mob(helper, EntityType.PILLAGER, helper.absolutePos(new BlockPos(x, ABOVE_FLOOR, z)));
        // Bleeding reduces maximum health, so compare damage to a fixed starting value.
        enemy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(TARGET_HEALTH);
        enemy.setHealth(TARGET_HEALTH);
        enemy.setTarget(owner);
        return enemy;
    }

    private static <T extends Mob> T mob(GameTestHelper helper, EntityType<T> type, BlockPos pos) {
        T mob = type.create(helper.getLevel());
        mob.setNoAi(true);
        mob.setPos(Vec3.atBottomCenterOf(pos));
        mob.getPersistentData().putBoolean(MobPowerUtil.PROCESSED_TAG, true);
        helper.assertTrue(helper.getLevel().addFreshEntity(mob), "Fixture mob failed to spawn");
        return mob;
    }

    private static boolean impulse(LivingEntity body, Direction face, double speed) {
        return body.getDeltaMovement().distanceTo(Vec3.atLowerCornerOf(face.getNormal()).scale(speed)) < 0.001;
    }

    private static boolean lost(Pillager body, float damage) {
        return Math.abs(TARGET_HEALTH - body.getHealth() - damage) < 0.001F;
    }

    private static boolean effect(LivingEntity body, Holder<MobEffect> effect, int duration, int amplifier) {
        var active = body.getEffect(effect);
        return active != null && active.getDuration() == duration && active.getAmplifier() == amplifier;
    }

    private static boolean untouched(LivingEntity body) {
        return body.getHealth() == body.getMaxHealth() && body.getDeltaMovement().lengthSqr() < 1.0E-8
                && !body.hasEffect(MobEffects.GLOWING) && !body.hasEffect(ModStatusEffects.BLEEDING)
                && !body.hasEffect(MobEffects.MOVEMENT_SLOWDOWN);
    }
}
