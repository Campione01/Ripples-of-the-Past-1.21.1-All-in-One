package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.scarymonsters.ScaryInfections;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.AquaticScaryDinosaur;
import rotp.addons.scarymonsters.entity.FlyingScaryDinosaur;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.entity.ScaryMonstersStandEntity;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.kind.KindTint;
import rotp.addons.scarymonsters.object.ObjectSources;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.DamageUtil;

/**
 * Owner 2026-11-25: dinosaur kinds. The virus turns a source into a random kind of its size class (同體型隨機) and a
 * flying one into a pterosaur (翼龍系); a kind's stats are its size class's times its own; the virus hit keeps its
 * damage (去除傷害限制); old saves keep today's kind of their size.
 */
@GameTestHolder("scary_monsters_part_two")
@PrefixGameTestTemplate(false)
public final class ScaryKindGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int OWN_TICKS = 200;

    private ScaryKindGameTests() {}

    /** Realism g1 (the coordinator's gate): a red bed's maiasaura has a red blanket, a white pillow and a wood frame. */
    @GameTest(template = "empty", batch = "scary_r_g1_tint", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aRedBedGivesARedBlanketAWhitePillowAndAWoodFrame(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            ServerLevel level = h.getLevel();
            BlockPos foot = h.absolutePos(new BlockPos(1, 2, 1));
            BlockPos head = foot.north();
            var footState = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH)
                    .setValue(BedBlock.PART, BedPart.FOOT);
            int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
            try {
                level.setBlock(foot, footState, flags);
                level.setBlock(head, footState.setValue(BedBlock.PART, BedPart.HEAD), flags);
                int red = MapColor.COLOR_RED.col;
                h.assertTrue(ObjectSources.materialColor(level, foot, level.getBlockState(foot)) == red
                                && ObjectSources.materialColor(level, head, level.getBlockState(head)) == red
                                && ObjectSources.materialColor(new ItemStack(Items.RED_BED)) == red,
                        "A red bed is not red on both halves and in the hand: "
                                + Integer.toHexString(ObjectSources.materialColor(level, head, level.getBlockState(head))));
                var rules = DinosaurKinds.get(false, DinosaurKinds.id("maiasaura")).profile().tint();
                int wood = KindTint.mix(MapColor.WOOD.col);
                h.assertTrue(KindTint.boneColor(rules, "\u5e8a\u588a", red) == KindTint.mix(red)
                                && KindTint.boneColor(rules, "\u6795", red) == -1
                                && KindTint.boneColor(rules, "\u8eab\u4f53", red) == wood
                                && KindTint.boneColor(rules, "\u5c3e\u5df41", red) == wood,
                        "The server's maiasaura does not tint a red blanket, a white pillow and a wood frame: " + rules);
                h.assertTrue(DinosaurKinds.get(false, DinosaurKinds.id("chest_proto")).profile().tint().isEmpty(),
                        "chest_proto is tinted by bone");
            }
            finally {
                level.setBlock(head, Blocks.AIR.defaultBlockState(), flags);
                level.setBlock(foot, Blocks.AIR.defaultBlockState(), flags);
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_kinds_loaded", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theServerLoadsTheKindsFromData(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            List<DinosaurKind> kinds = DinosaurKinds.all(false);
            h.assertTrue(kinds.size() == 58, "The server did not load the fifty-eight kinds: " + kinds.size());
            DinosaurKind triceratops = DinosaurKinds.get(false, DinosaurKinds.id("triceratops"));
            DinosaurKind lamp = DinosaurKinds.get(false, DinosaurKinds.id("lamp_saur"));
            h.assertTrue(triceratops != null && triceratops.health() == 1.4D && triceratops.armor() == 4.0D
                            && lamp != null && lamp.list() == KindList.OBJECT,
                    "The loaded kinds lost their data: " + triceratops + " / " + lamp);
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_kinds_virus", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void theVirusKeepsTheSizeClassAndTheFlyingFamily(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Virus");
            try {
                record Case(EntityType<? extends Mob> type, Body body, ScaryDinosaurType size, int copies) {}
                List<Case> cases = List.of(
                        new Case(EntityType.PARROT, Body.FLYING, ScaryDinosaurType.SMALL, 1),
                        new Case(EntityType.BAT, Body.FLYING, ScaryDinosaurType.SMALL, 1),
                        new Case(EntityType.BEE, Body.FLYING, ScaryDinosaurType.MEDIUM, 1),
                        new Case(EntityType.COD, Body.AQUATIC, ScaryDinosaurType.SMALL, 3),
                        new Case(EntityType.SQUID, Body.AQUATIC, ScaryDinosaurType.MEDIUM, 2),
                        new Case(EntityType.AXOLOTL, Body.AQUATIC, ScaryDinosaurType.MEDIUM, 1),
                        new Case(EntityType.CHICKEN, Body.GROUND, ScaryDinosaurType.SMALL, 4),
                        new Case(EntityType.COW, Body.GROUND, ScaryDinosaurType.MEDIUM, 4),
                        new Case(EntityType.IRON_GOLEM, Body.GROUND, ScaryDinosaurType.LARGE, 4));
                int converted = 0;
                for (Case test : cases) {
                    for (int copy = 0; copy < test.copies(); copy++) {
                        Mob source = f.mob(test.type(), f.at(2.0D + copy, 0.0D, converted % 5));
                        ScaryMonstersService.convert(f.owner.getUUID(), source);
                        ScaryDinosaurEntity dinosaur = f.dinosaurFrom(source);
                        DinosaurKind kind = dinosaur.getKind();
                        Class<?> expected = switch (test.body()) {
                            case FLYING -> FlyingScaryDinosaur.class;
                            case AQUATIC -> AquaticScaryDinosaur.class;
                            case GROUND -> ScaryDinosaurEntity.class;
                        };
                        String what = EntityType.getKey(test.type()) + " -> " + kind.id() + " (" + dinosaur.getClass()
                                .getSimpleName() + ", " + dinosaur.getDinosaurType() + ")";
                        h.assertTrue(dinosaur.getClass() == expected && kind.body() == test.body()
                                        && kind.list() == KindList.LIVING,
                                "The virus left the body family: " + what);
                        h.assertTrue(dinosaur.getDinosaurType() == test.size() && kind.fits(test.size())
                                        && DinosaurKinds.get(false, kind.id()) == kind,
                                "The virus left the size class: " + what);
                        LOGGER.info("R773_SCARY_P2_VIRUS_KIND {}", what);
                        converted++;
                    }
                }
                OnlinePlayer victim = f.player("P2VirusV", f.at(-2.0D, 0.0D, 0.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), victim);
                h.assertTrue(victim.getVehicle() instanceof ScaryDinosaurEntity ridden
                                && ridden.getClass() == ScaryDinosaurEntity.class
                                && ridden.getKind().fits(ScaryDinosaurType.MEDIUM)
                                && ridden.getKind().body() == Body.GROUND,
                        "A player did not become a medium ground kind: " + victim.getVehicle());
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_kinds_stats", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aKindsStatsAreItsSizeClassTimesItsOwnAndSurviveASave(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Stats");
            try {
                DinosaurKind triceratops = DinosaurKinds.get(false, DinosaurKinds.id("triceratops"));
                Cow cow = f.mob(EntityType.COW, f.at(2.0D, 0.0D, 0.0D));
                ScaryMonstersService.convert(f.owner.getUUID(), cow, triceratops);
                ScaryDinosaurEntity dinosaur = f.dinosaurFrom(cow);
                String stats = stats(dinosaur);
                h.assertTrue(dinosaur.getKind() == triceratops && dinosaur.getDinosaurType() == ScaryDinosaurType.MEDIUM
                                && dinosaur.getMaxHealth() == (float) (40.0D * 1.4D) && dinosaur.getHealth() == dinosaur.getMaxHealth()
                                && dinosaur.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) == 8.0D * 1.1D
                                && Math.abs(dinosaur.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) - 0.35D * 0.8D) < 1.0E-9D
                                && dinosaur.getAttributeBaseValue(Attributes.ARMOR) == 4.0D,
                        "The triceratops did not get medium stats times its own: " + stats);
                h.assertTrue(dinosaur.getEntityData().getNonDefaultValues().stream()
                                .anyMatch(entry -> "scary_monsters:triceratops".equals(entry.value())),
                        "The kind is not in the spawn data clients get");
                CompoundTag saved = new CompoundTag();
                h.assertTrue(dinosaur.saveAsPassenger(saved) && "scary_monsters:triceratops".equals(saved.getString("Kind")),
                        "The kind was not saved: " + saved.getString("Kind"));
                Entity loaded = EntityType.loadEntityRecursive(saved, f.level, entity -> entity);
                h.assertTrue(loaded instanceof ScaryDinosaurEntity restored && restored.getKind() == triceratops
                                && stats(restored).equals(stats),
                        "The kind or its stats changed on reload: " + (loaded instanceof ScaryDinosaurEntity d ? stats(d) : loaded));
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_kinds_legacy", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void oldSavesTakeTodaysKindOfTheirSize(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            ServerLevel level = h.getLevel();
            String[][] expected = {{"small", "compsognathus", "12"}, {"medium", "utahraptor", "40"},
                    {"large", "tyrannosaurus", "120"}};
            for (String[] row : expected) {
                ScaryDinosaurEntity old = ScaryMonstersAddon.DINOSAUR.get().create(level);
                CompoundTag tag = new CompoundTag();
                h.assertTrue(old != null && old.saveAsPassenger(tag), "fixture: could not save a dinosaur");
                tag.remove("Kind");
                tag.putString("DinosaurType", row[0]);
                Entity loaded = EntityType.loadEntityRecursive(tag, level, entity -> entity);
                h.assertTrue(loaded instanceof ScaryDinosaurEntity dinosaur
                                && dinosaur.getKind().id().equals(DinosaurKinds.id(row[1]))
                                && dinosaur.getMaxHealth() == Float.parseFloat(row[2]),
                        "An old " + row[0] + " save did not load as today's " + row[1]);
            }
            ScaryDinosaurEntity gone = ScaryMonstersAddon.DINOSAUR.get().create(level);
            CompoundTag tag = new CompoundTag();
            h.assertTrue(gone != null && gone.saveAsPassenger(tag), "fixture: could not save a dinosaur");
            tag.putString("DinosaurType", "large");
            tag.putString("Kind", "scary_monsters:gone_with_its_datapack");
            Entity loaded = EntityType.loadEntityRecursive(tag, level, entity -> entity);
            h.assertTrue(loaded instanceof ScaryDinosaurEntity dinosaur && dinosaur.getKind() == DinosaurKinds.TYRANNOSAURUS
                            && dinosaur.getMaxHealth() == 120.0F
                            && "scary_monsters:gone_with_its_datapack".equals(dinosaur.saveWithoutId(new CompoundTag())
                                    .getString("Kind")),
                    "A kind no data defines did not fall back to its size, or its id was lost");
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_kinds_damage", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aVirusHitDealsItsFullDamage(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "P2Damage");
            try {
                f.arm();
                Cow cow = f.mob(EntityType.COW, f.at(2.0D, 0.0D, 0.0D));
                h.assertTrue(cow.hurt(DamageUtil.make(f.level, ModDamageTypes.STAND_ATTACK, f.stand), 7.0F),
                        "fixture: the Stand's hit did not land");
                h.assertTrue(cow.getHealth() == cow.getMaxHealth() - 7.0F,
                        "The virus hit did not deal its own damage: " + cow.getHealth() + "/" + cow.getMaxHealth());
                h.assertTrue(cow.hasEffect(ScaryMonstersAddon.DINOSAUR_INFECTION), "The hit did not infect the cow");
            }
            finally {
                f.close();
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_p2_kinds_bodies", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void eachBodyMovesAsItsFamily(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            ServerLevel level = h.getLevel();
            ScaryDinosaurEntity ground = ScaryMonstersAddon.DINOSAUR.get().create(level);
            FlyingScaryDinosaur flying = ScaryMonstersAddon.FLYING_DINOSAUR.get().create(level);
            AquaticScaryDinosaur aquatic = ScaryMonstersAddon.AQUATIC_DINOSAUR.get().create(level);
            h.assertTrue(ground != null && flying != null && aquatic != null, "fixture: a body could not be created");
            h.assertTrue(ground.getNavigation() instanceof GroundPathNavigation
                            && flying.getNavigation() instanceof FlyingPathNavigation
                            && aquatic.getNavigation() instanceof AmphibiousPathNavigation,
                    "A body does not move as its family: " + ground.getNavigation() + ", " + flying.getNavigation()
                            + ", " + aquatic.getNavigation());
            h.assertTrue(!flying.causeFallDamage(12.0F, 1.0F, level.damageSources().fall())
                            && flying.getHealth() == flying.getMaxHealth(),
                    "The pterosaur body took fall damage");
            h.assertTrue(aquatic.canBreatheUnderwater() && !ground.canBreatheUnderwater() && !aquatic.isPushedByFluid(),
                    "The swimming body cannot breathe under water, or the ground one can");
            h.succeed();
        });
    }

    /**
     * CONTROLLER-SPEC 4 (the coordinator: every viewer sees the same clip for the same swing, late joiners too): a swing
     * vanilla starts syncs its server tick, which a client that starts tracking later receives with the rest; the
     * damage is untouched (visual only).
     */
    @GameTest(template = "empty", batch = "scary_p2_kinds_melee", timeoutTicks = OWN_TICKS + GameTestChunkTickets.WAIT_TICKS)
    public static void aSwingSyncsItsMomentForEveryViewer(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            ServerLevel level = h.getLevel();
            ScaryDinosaurEntity dinosaur = ScaryMonstersAddon.DINOSAUR.get().create(level);
            h.assertTrue(dinosaur != null, "fixture: the dinosaur could not be created");
            dinosaur.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 2, 1))));
            dinosaur.setNoAi(true);
            dinosaur.setNoGravity(true);
            h.assertTrue(level.addFreshEntity(dinosaur), "fixture: the dinosaur was not added");
            boolean scheduled = false;
            try {
                long swung = level.getGameTime();
                h.assertTrue(dinosaur.getMeleeTick() == -1L && !paired(dinosaur, swung),
                        "A dinosaur that never swung has a melee moment");
                dinosaur.swing(InteractionHand.MAIN_HAND);
                h.assertTrue(dinosaur.getMeleeTick() == swung, "A swing did not sync its moment: " + dinosaur.getMeleeTick());
                h.assertTrue(paired(dinosaur, swung), "A client that starts tracking now is not told the swing's moment");
                h.runAfterDelay(2, () -> {
                    try {
                        dinosaur.swinging = true;
                        dinosaur.swingTime = 1;
                        dinosaur.swing(InteractionHand.MAIN_HAND);
                        h.assertTrue(dinosaur.getMeleeTick() == swung, "A swing vanilla did not start moved the melee moment");
                        dinosaur.swinging = false;
                        dinosaur.swing(InteractionHand.MAIN_HAND);
                        long later = level.getGameTime();
                        h.assertTrue(later > swung && dinosaur.getMeleeTick() == later && paired(dinosaur, later),
                                "A later swing did not sync its own moment: " + dinosaur.getMeleeTick() + " at " + later);
                        h.succeed();
                    } finally {
                        dinosaur.discard();
                    }
                });
                scheduled = true;
            } finally {
                if (!scheduled) dinosaur.discard();
            }
        });
    }

    /** Whether what a client that starts tracking the dinosaur is sent (its non-default synced data) carries this tick. */
    private static boolean paired(ScaryDinosaurEntity dinosaur, long tick) {
        var values = dinosaur.getEntityData().getNonDefaultValues();
        return values != null && values.stream().anyMatch(value -> value.value() instanceof Long number && number == tick);
    }

    private static String stats(ScaryDinosaurEntity dinosaur) {
        return "kind=" + dinosaur.getKind().id() + " type=" + dinosaur.getDinosaurType() + " health="
                + dinosaur.getHealth() + "/" + dinosaur.getMaxHealth() + " attack="
                + dinosaur.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) + " speed="
                + dinosaur.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) + " armor="
                + dinosaur.getAttributeBaseValue(Attributes.ARMOR);
    }

    /** A Scary Monsters user with the Stand out, and the mobs and players a test adds; all removed at the end. */
    static final class Fixture implements GameTestListener, AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final Vec3 origin;
        final OnlinePlayer owner;
        final StandPower power;
        final ScaryMonstersStandEntity stand;
        private final List<OnlinePlayer> players = new ArrayList<>();
        private final List<Entity> spawned = new ArrayList<>();
        private boolean closed;

        Fixture(GameTestHelper helper, String name) {
            this.helper = helper;
            level = helper.getLevel();
            origin = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 4, 0)));
            helper.testInfo.addListener(this);
            owner = player(name, origin);
            power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power,
                    new StandInstance(ScaryMonstersAddon.SCARY_MONSTERS.get())).status()
                    == StandPowerTransitions.Status.APPLIED, "Could not grant Scary Monsters");
            helper.assertTrue(ScaryMonstersAddon.SCARY_MONSTERS.get().summon(owner, power), "Could not summon Scary Monsters");
            stand = ScaryMonstersService.activeStand(owner);
            helper.assertTrue(stand != null, "Could not find the summoned Stand");
        }

        Vec3 at(double x, double y, double z) {
            return origin.add(x, y, z);
        }

        OnlinePlayer player(String name, Vec3 position) {
            OnlinePlayer player = ScaryOwnerDeathGameTests.onlinePlayer(helper, name, position, GameType.SURVIVAL);
            players.add(player);
            player.setNoGravity(true);
            return player;
        }

        <T extends Mob> T mob(EntityType<T> type, Vec3 position) {
            T mob = type.create(level);
            helper.assertTrue(mob != null, "Could not create " + type);
            mob.moveTo(position);
            mob.setNoAi(true);
            mob.setNoGravity(true);
            helper.assertTrue(level.addFreshEntity(mob), "Could not add " + type);
            spawned.add(mob);
            return mob;
        }

        /** Dinosaurify's armed window, as the ability opens it. */
        void arm() {
            stand.summonLockTicks = 0;
            EntityActionAbility ability = (EntityActionAbility) power.getAbility("dinosaurify");
            helper.assertTrue(ability.checkConditions(power).isPositive(), "Dinosaurify was unavailable before arming");
            LivingComponentAction component = LivingComponentAction.getComponent(stand);
            EntityActionInstance action = ability.initActionOnAbilityUse(level, owner, stand, null);
            component.setAction(action, owner, SyncType.NO_SYNC);
            action.setPhase(ActionPhase.PERFORM, 0);
            component.tick();
        }

        List<ScaryDinosaurEntity> dinosaurs() {
            return level.getEntitiesOfClass(ScaryDinosaurEntity.class, owner.getBoundingBox().inflate(48.0D),
                    dinosaur -> owner.getUUID().equals(dinosaur.getOwnerUuid()));
        }

        ScaryDinosaurEntity dinosaurFrom(LivingEntity source) {
            for (ScaryDinosaurEntity dinosaur : dinosaurs()) {
                CompoundTag nbt = dinosaur.getSourceEntityNbt();
                if (nbt.hasUUID("UUID") && source.getUUID().equals(nbt.getUUID("UUID"))) return dinosaur;
            }
            helper.fail("No dinosaur was made from " + source);
            throw new IllegalStateException();
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            ScaryInfections.cancelOwner(owner);
            for (ScaryDinosaurEntity dinosaur : dinosaurs()) {
                for (OnlinePlayer player : players) {
                    if (!player.isRemoved() && player.getUUID().equals(dinosaur.getPossessedPlayerUuid())) {
                        ScaryMonstersService.releasePossessedPlayer(player, dinosaur);
                    }
                }
                dinosaur.discard();
            }
            spawned.forEach(Entity::discard);
            for (OnlinePlayer player : players) ScaryMonstersService.cleanupAll(player);
            if (power.isSummoned()) ScaryMonstersAddon.SCARY_MONSTERS.get().forceUnsummon(owner, power);
            for (int index = players.size() - 1; index >= 0; index--) players.get(index).close();
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {}
    }
}
