package rotp.addons.harvest.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.harvest.HarvestAddon;
import rotp.addons.harvest.ability.HarvestCommandAbility.Command;
import rotp.addons.harvest.entity.HarvestMemberEntity;
import rotp.addons.harvest.entity.HarvestMemberMode;
import rotp.addons.harvest.entity.HarvestStandEntity;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

/** R773 Disabler row HV1 of Harvest: another user's swarm with members in range is let go. */
@GameTestHolder(HarvestAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HarvestNullificationGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation DISABLER = ResourceLocation.fromNamespaceAndPath("geraddon", "disabler");

    private HarvestNullificationGameTests() {}

    @GameTest(template = "empty", batch = "harvest_stand_nullification", timeoutTicks = 200)
    public static void anotherUsersSwarmWithMembersInRangeIsLetGo(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        helper.getLevel().isPositionEntityTicking(scene.casterPos)
                                && helper.getLevel().isPositionEntityTicking(scene.farPos),
                        "Harvest's chunk never started ticking entities."))
                .thenExecute(scene::summon)
                .thenWaitUntil(() -> helper.assertTrue(scene.allHaveMembers(), "A Harvest spawned no member"))
                .thenExecute(() -> {
                    try {
                        scene.run();
                    }
                    finally {
                        scene.close();
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "harvest_stand_target_nullification", timeoutTicks = 200)
    public static void targetedDispelReleasesOnlyLinkedHarvestState(GameTestHelper helper) {
        Scene scene = new Scene(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(helper.getLevel().isPositionEntityTicking(scene.casterPos),
                        "Harvest's chunk never started ticking entities"))
                .thenExecute(scene::summon)
                .thenWaitUntil(() -> helper.assertTrue(scene.allHaveMembers() && scene.members(scene.other).size() >= 3,
                        "Fixture: Harvest did not summon enough members"))
                .thenExecute(scene::runTargeted)
                .thenIdle(HarvestStandEntity.AUTO_TARGET_SCAN_INTERVAL_TICKS + 1)
                .thenExecute(scene::checkTargetedAfterTicks)
                .thenSucceed();
    }

    private static final class User {
        private final ServerPlayer player;
        private StandPower power;
        private HarvestStandEntity stand;

        private User(ServerPlayer player) {
            this.player = player;
        }
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos casterPos;
        private final BlockPos otherPos;
        private final BlockPos farPos;
        private final User caster;
        private final User other;
        private final User far;
        private final List<ItemEntity> fixtureItems = new ArrayList<>();
        private Mob doseRecipient;
        private HarvestMemberEntity unrelated;
        private boolean closed;

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            BlockPos template = helper.absolutePos(new BlockPos(0, 2, 0));
            ChunkPos chunk = new ChunkPos(template);
            int y = template.getY() + 8;
            casterPos = new BlockPos(chunk.getMinBlockX() + 8, y, chunk.getMinBlockZ() + 4);
            otherPos = new BlockPos(chunk.getMinBlockX() + 8, y, chunk.getMinBlockZ() + 5);
            farPos = new BlockPos(chunk.getMinBlockX() + 8, y, chunk.getMinBlockZ() + 14);
            caster = user(casterPos);
            other = user(otherPos);
            far = user(farPos);
            helper.testInfo.addListener(this);
        }

        private User user(BlockPos pos) {
            ServerPlayer player = HarvestWallsGameTests.makeServerPlayer(level, pos);
            player.setNoGravity(true);
            player.setGameMode(GameType.SURVIVAL);
            return new User(player);
        }

        private void summon() {
            for (User user : List.of(caster, other, far)) {
                user.power = PowerClass.STAND.attachGet(user.player);
                helper.assertTrue(StandPowerTransitions.insert(user.power,
                                new StandInstance(HarvestAddon.HARVEST_STAND.get())).status()
                                == StandPowerTransitions.Status.APPLIED,
                        "Could not grant Harvest");
                helper.assertTrue(HarvestAddon.HARVEST_STAND.get().summon(user.player, user.power)
                                && user.power.getSummonedStandEntity() instanceof HarvestStandEntity,
                        "Production Harvest summon failed");
                user.stand = (HarvestStandEntity) user.power.getSummonedStandEntity();
            }
        }

        private List<HarvestMemberEntity> members(User user) {
            UUID owner = user.player.getUUID();
            return level.getEntitiesOfClass(HarvestMemberEntity.class,
                    new AABB(casterPos).inflate(40.0D),
                    member -> member.isAlive() && member.isOwnedBy(owner) && member.isBoundTo(user.stand.getUUID()));
        }

        private boolean allHaveMembers() {
            return !members(caster).isEmpty() && !members(other).isEmpty() && !members(far).isEmpty();
        }

        private void run() {
            HarvestMemberEntity carrier = members(other).get(0);
            carrier.setNoAi(true);
            carrier.setNoGravity(true);
            carrier.moveTo(Vec3.atBottomCenterOf(casterPos).add(1.0D, 1.0D, 0.0D));
            carrier.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BONE));
            // the member counts what it carries as its own once it holds it, which only a search or a load sets
            carrier.load(carrier.saveWithoutId(new CompoundTag()));
            HarvestMemberEntity farMember = members(far).get(0);
            farMember.setNoAi(true);
            farMember.setNoGravity(true);
            farMember.moveTo(Vec3.atBottomCenterOf(casterPos).add(5.0D, 1.0D, 0.0D));
            HarvestMemberEntity ownMember = members(caster).get(0);
            ownMember.setNoAi(true);
            ownMember.setNoGravity(true);
            ownMember.moveTo(Vec3.atBottomCenterOf(casterPos).add(-1.0D, 1.0D, 0.0D));
            int farBefore = members(far).size();
            int casterBefore = members(caster).size();
            helper.assertTrue(members(other).size() > 1 && carrier.isAlive(),
                    "Fixture: the other user's swarm is not out");

            StandNullificationEvent.post(caster.player, Vec3.atBottomCenterOf(casterPos), 2.0D, DISABLER);

            helper.assertTrue(members(other).isEmpty() && carrier.isRemoved(),
                    "Another user's swarm with a member in range must be let go: " + members(other).size()
                            + " members left");
            List<ItemEntity> dropped = level.getEntitiesOfClass(ItemEntity.class,
                    new AABB(casterPos).inflate(4.0D), item -> item.getItem().is(Items.BONE));
            helper.assertTrue(!dropped.isEmpty(), "The member in range must drop what it carried");
            helper.assertTrue(!other.stand.isRemoved() && other.power.getSummonedStandEntity() == other.stand,
                    "Its Stand stays out: only the swarm is let go");
            helper.assertTrue(members(far).size() == farBefore && !farMember.isRemoved(),
                    "A swarm with no member in range must stay: " + members(far).size() + " of " + farBefore);
            helper.assertTrue(members(caster).size() == casterBefore && !ownMember.isRemoved(),
                    "The caster's own swarm must stay: " + members(caster).size() + " of " + casterBefore);
            LOGGER.info("R773_HARVEST_NULLIFY_PASS other_left={} far={} own={} dropped={}", members(other).size(),
                    members(far).size(), members(caster).size(), dropped.size());
        }

        private void runTargeted() {
            List<HarvestMemberEntity> foreignMembers = members(other);
            HarvestMemberEntity carrier = foreignMembers.get(0);
            HarvestMemberEntity linked = foreignMembers.get(1);
            unrelated = foreignMembers.get(2);
            HarvestMemberEntity callerMember = members(caster).get(0);
            HarvestMemberEntity ownMember = members(far).get(0);
            ServerPlayer target = far.player;
            target.moveTo(other.player.position().add(4.0D, 0.0D, 0.0D));
            other.player.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(target.getX(), other.player.getEyeY(), target.getZ()));
            other.stand.executeCommand(Command.STAY_WITH, other.player);
            helper.assertTrue(other.stand.commandTarget().filter(target.getUUID()::equals).isPresent(),
                    "Fixture: the foreign coordinator did not bind the target");
            unrelated.stayWith(caster.player.getUUID());
            callerMember.stayWith(target.getUUID());
            ownMember.stayWith(caster.player.getUUID());
            holdItem(linked, new ItemStack(Items.BONE, 2));
            holdItem(unrelated, new ItemStack(Items.STICK));
            unrelated.moveTo(target.position().add(0.0D, 0.0D, 0.1D));
            carrier.moveTo(target.position());
            helper.assertTrue(target.startRiding(carrier, true), "Fixture: the actual external passenger did not mount");
            ItemEntity delivered = new ItemEntity(level, target.getX(), target.getY(), target.getZ(), new ItemStack(Items.DIAMOND));
            delivered.getPersistentData().putBoolean(HarvestMemberEntity.RETURNED_ITEM_TAG, true);
            fixtureItems.add(delivered);
            helper.assertTrue(level.addFreshEntity(delivered), "Fixture: the completed delivery was not placed");

            StandNullificationEvent.postStandTarget(caster.player, target, DISABLER);
            helper.assertTrue(target.getVehicle() == null, "A58 Harvest did not release the actual external passenger");
            helper.assertTrue(target.hasEffect(MobEffects.SLOW_FALLING), "A58 Harvest did not protect the released passenger's fall");
            helper.assertTrue(other.stand.commandTarget().isEmpty() && linked.getMode() == HarvestMemberMode.FOLLOW,
                    "A58 Harvest did not clear the live coordinator/member recipient relationship");
            helper.assertTrue(carrier.isAlive() && unrelated.isAlive() && unrelated.isEngaging(caster.player)
                            && unrelated.getMainHandItem().is(Items.STICK) && other.power.getSummonedStandEntity() == other.stand,
                    "A58 Harvest disturbed the unrelated member or dismissed the swarm");
            checkDropped(Items.BONE, 2);
            helper.assertTrue(delivered.isAlive() && delivered.getItem().is(Items.DIAMOND),
                    "A58 Harvest changed an already-completed delivery");
            helper.assertTrue(callerMember.isEngaging(target) && ownMember.isEngaging(caster.player),
                    "A58 Harvest disturbed a protected owner's member command");

            for (HarvestMemberEntity mount : List.of(callerMember, ownMember)) {
                helper.assertTrue(target.startRiding(mount, true), "Fixture: the protected passenger did not mount");
                StandNullificationEvent.postStandTarget(caster.player, target, DISABLER);
                helper.assertTrue(target.getVehicle() == mount, "A58 Harvest released a protected owner's passenger");
                target.stopRiding();
            }

            holdItem(carrier, new ItemStack(Items.IRON_INGOT));
            StandNullificationEvent.postStandTarget(caster.player, carrier, DISABLER);
            helper.assertTrue(carrier.isRemoved() && linked.isAlive() && unrelated.isAlive(),
                    "A58 Harvest failed to release just the exact member");
            checkDropped(Items.IRON_INGOT, 1);
            checkNativePayload(linked);
        }

        private void checkNativePayload(HarvestMemberEntity member) {
            doseRecipient = EntityType.PILLAGER.create(level);
            helper.assertTrue(doseRecipient != null, "Fixture: no Harvest payload recipient");
            doseRecipient.setNoAi(true);
            doseRecipient.setNoGravity(true);
            doseRecipient.moveTo(other.player.position().add(4.0D, 0.0D, 2.0D));
            helper.assertTrue(level.addFreshEntity(doseRecipient), "Fixture: payload recipient did not spawn");
            doseRecipient.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 300));
            helper.assertTrue(member.tryAddPotionPayload(List.of(new MobEffectInstance(MobEffects.POISON, 80),
                    new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80))), "Fixture: the member did not load its potion");
            member.setNoAi(true);
            member.setNoGravity(true);
            member.attackTarget(doseRecipient.getUUID());
            for (int i = 0; i < 25 && !doseRecipient.hasEffect(MobEffects.POISON); i++) {
                member.moveTo(doseRecipient.position().add(0.7D, 0.0D, 0.0D));
                member.setDeltaMovement(Vec3.ZERO);
                member.tick();
            }
            MobEffectInstance applied = doseRecipient.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            helper.assertTrue(doseRecipient.hasEffect(MobEffects.POISON) && applied != null && applied.getAmplifier() == 1,
                    "Fixture: the native Harvest stab did not apply its potion payload");
            StandNullificationEvent.postStandTarget(caster.player, doseRecipient, DISABLER);
            MobEffectInstance ordinary = doseRecipient.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
            helper.assertTrue(!doseRecipient.hasEffect(MobEffects.POISON) && ordinary != null && ordinary.getAmplifier() == 0,
                    "A58 Harvest did not remove the foreign dose and preserve the ordinary potion");
        }

        private void checkTargetedAfterTicks() {
            helper.assertTrue(other.stand.resolveAutomaticTarget(other.player) != doseRecipient,
                    "A58 Harvest let the same swarm immediately reacquire the released recipient");
            helper.assertTrue(unrelated.isAlive() && unrelated.isEngaging(caster.player),
                    "A58 Harvest did not preserve the unrelated member after entity ticks");
        }

        private void checkDropped(net.minecraft.world.item.Item type, int count) {
            List<ItemEntity> dropped = level.getEntitiesOfClass(ItemEntity.class,
                    new AABB(casterPos).inflate(15.0D), entity -> entity.getItem().is(type));
            fixtureItems.addAll(dropped);
            helper.assertTrue(dropped.size() == 1 && dropped.get(0).getItem().getCount() == count,
                    "A58 Harvest did not return the exact member's carried stack once: " + type);
        }

        private static void holdItem(HarvestMemberEntity member, ItemStack item) {
            member.setItemSlot(EquipmentSlot.MAINHAND, item);
            member.load(member.saveWithoutId(new CompoundTag()));
        }

        private void close() {
            if (closed) return;
            closed = true;
            if (doseRecipient != null) doseRecipient.discard();
            fixtureItems.forEach(ItemEntity::discard);
            List<User> users = new ArrayList<>(List.of(caster, other, far));
            for (User user : users) {
                try {
                    if (user.power != null && user.power.isSummoned()) {
                        HarvestAddon.HARVEST_STAND.get().forceUnsummon(user.player, user.power);
                    }
                }
                finally {
                    user.player.discard();
                }
            }
        }

        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) { close(); }
    }
}
