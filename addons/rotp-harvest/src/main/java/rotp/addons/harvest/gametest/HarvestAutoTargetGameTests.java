package rotp.addons.harvest.gametest;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import org.slf4j.Logger;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.harvest.HarvestAddon;
import rotp.addons.harvest.entity.HarvestMemberEntity;
import rotp.addons.harvest.entity.HarvestMemberMode;
import rotp.addons.harvest.entity.HarvestStandEntity;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;

/**
 * 1.16 chose Harvest's automatic targets with vanilla TargetGoals on the member mob (051 HarvestMainEntity :204-207:
 * HarvestOwnerHurtTargetGoal, HarvestOwnerHurtByTargetGoal, NearestAttackableTargetGoal). They used
 * EntityPredicate.DEFAULT and dropped a player in Creative, so a Creative attacker and an invulnerable monster were
 * never chased. The commanded SET_TARGET set the target directly (SetTarget :25-37) and is not part of this rule.
 */
@GameTestHolder(HarvestAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HarvestAutoTargetGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();

    private HarvestAutoTargetGameTests() {}

    @GameTest(template = "empty", batch = "harvest_auto_target",
            timeoutTicks = 200 + GameTestChunkTickets.WAIT_TICKS)
    public static void automaticTargetsRefuseInvulnerableOnesAsIn116(GameTestHelper helper) {
        // The last attacker stands in the chunk west of the owner's; level.getEntity finds it only once that chunk
        // is loaded, and the framework waits for the template's own chunk alone.
        BlockPos owner = Fixture.ownerPos(helper);
        GameTestChunkTickets.forTest(helper)
                .coverBox(owner.getX() - 10.0D, owner.getZ(), owner.getX() + 9.0D, owner.getZ() + 1.0D)
                .whenTicking(() -> {}, h -> automaticTargetsRefuseInvulnerableOnesAsIn116Body(h));
    }

    private static void automaticTargetsRefuseInvulnerableOnesAsIn116Body(GameTestHelper helper) {
        Fixture f = new Fixture(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        helper.getLevel().isPositionEntityTicking(f.ownerPos),
                        "Harvest's chunk never started ticking entities."))
                .thenExecute(() -> {
                    try {
                        f.run();
                    }
                    finally {
                        f.close();
                    }
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "harvest_multipart",
            timeoutTicks = 200 + GameTestChunkTickets.WAIT_TICKS)
    public static void setTargetAttacksDragonThroughPart(GameTestHelper helper) {
        BlockPos owner = Fixture.ownerPos(helper);
        GameTestChunkTickets.forTest(helper)
                .coverBox(owner.getX(), owner.getZ(), owner.getX() + 19, owner.getZ() + 1)
                .whenTicking(() -> {}, h -> {
                    Fixture f = new Fixture(h);
                    try {
                        f.attackDragon();
                    }
                    finally {
                        f.close();
                    }
                    h.succeed();
                });
    }

    private static final class HarvestDragon extends EnderDragon {
        private int hits;
        private EnderDragonPart contact;
        private DamageSource source;

        HarvestDragon(ServerLevel level) {
            super(EntityType.ENDER_DRAGON, level);
        }

        @Override
        public boolean hurt(EnderDragonPart part, DamageSource damageSource, float damage) {
            hits++;
            contact = part;
            source = damageSource;
            return super.hurt(part, damageSource, damage);
        }
    }

    private static final class Fixture {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos ownerPos;
        private final ServerPlayer owner;
        private final StandPower power;
        private final List<LivingEntity> spawned = new ArrayList<>();

        private Fixture(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            ownerPos = ownerPos(helper);
            owner = HarvestWallsGameTests.makeServerPlayer(level, ownerPos);
            owner.setNoGravity(true);
            owner.setGameMode(GameType.SURVIVAL);
            power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power,
                            new StandInstance(HarvestAddon.HARVEST_STAND.get())).status()
                            == StandPowerTransitions.Status.APPLIED,
                    "Could not grant Harvest");
        }

        static BlockPos ownerPos(GameTestHelper helper) {
            BlockPos template = helper.absolutePos(new BlockPos(0, 2, 0));
            ChunkPos chunk = new ChunkPos(template);
            return new BlockPos(chunk.getMinBlockX() + 4, template.getY() + 8, chunk.getMinBlockZ() + 8);
        }

        private void attackDragon() {
            helper.assertTrue(HarvestAddon.HARVEST_STAND.get().summon(owner, power)
                            && power.getSummonedStandEntity() instanceof HarvestStandEntity,
                    "Production Harvest summon failed");
            HarvestStandEntity coordinator = (HarvestStandEntity) power.getSummonedStandEntity();
            coordinator.tick();
            HarvestMemberEntity member = level.getEntitiesOfClass(HarvestMemberEntity.class,
                    owner.getBoundingBox().inflate(5), m -> m.isBoundTo(coordinator.getUUID()) && m.slot() == 0)
                    .stream().findFirst().orElseThrow();
            member.setNoAi(true);
            member.setNoGravity(true);

            HarvestDragon dragon = new HarvestDragon(level);
            spawned.add(dragon);
            dragon.setPos(owner.position().add(18, 0, 0));
            helper.assertTrue(level.addFreshEntity(dragon), "Could not spawn the dragon");
            for (EnderDragonPart part : dragon.getSubEntities()) {
                part.setPos(dragon.position());
            }
            dragon.head.setPos(owner.getEyePosition().add(5, -0.5, 0));
            var aim = LivingComponentAction.getComponent(owner).entityAim;
            FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
            try {
                var codec = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID;
                codec.encode(wire, new ActionTarget(dragon.head));
                aim.setTargetFromClient(codec.decode(wire), level);
            }
            finally {
                wire.release();
            }
            ActionTarget picked = aim.standAttackTarget(owner);
            helper.assertTrue(aim.isClientEntityMissing() && picked.getEntity() == dragon.head
                            && picked.getMainEntity() == dragon,
                    "Expected a decoded dragon head outside ordinary entity lookup");
            // Set Target retraces the user's seven-block ray. Only the decoded head intersects it.
            owner.lookAt(EntityAnchorArgument.Anchor.EYES, picked.getEntity().getBoundingBox().getCenter());
            power.tick();
            var ability = power.getAbility(HarvestAddon.SET_TARGET_NAME);
            var selected = power.updateAvailableMoves().getContextVariationContainer(ability);
            helper.assertTrue(selected != null && AbilityInput.withConditionCheck(selected, owner, InputMethod.CLICK),
                    "Set Target refused the dragon head on the command ray");
            BufferingState press = BufferingState.clickOnly();
            short key = 125;
            try {
                AbilityInput.keyPress(key, selected.ability, owner, null, InputMethod.CLICK, 0, press,
                        selected.ability.getAbilityId());
            }
            finally {
                AbilityInput.keyRelease(key, owner);
            }
            var slot = LivingComponentAction.getComponent(owner, PowerClass.STAND);
            for (int tick = 0; tick < 5 && slot.getAction() != null && !slot.getAction().isOver(); tick++) {
                slot.tick();
            }
            helper.assertTrue(press.isActionSuccess && coordinator.commandMode() == HarvestMemberMode.ATTACK
                            && coordinator.commandTarget().filter(dragon.getUUID()::equals).isPresent()
                            && member.isEngaging(dragon),
                    "Set Target did not dispatch the swarm against the dragon owner");

            // A vanished contact cannot spend the bite. The very next tick it comes back in reach.
            member.setPos(dragon.head.position().add(-0.9, 0, 0));
            float health = dragon.getHealth();
            dragon.head.setPos(dragon.position());
            member.tick();
            helper.assertTrue(dragon.hits == 0 && dragon.getHealth() == health && member.attackTicks() == 0,
                    "Harvest attacked without a reachable part");
            dragon.head.setPos(member.position().add(0.9, 0, 0));
            member.tick();
            helper.assertTrue(dragon.hits == 1 && dragon.contact == dragon.head && dragon.getHealth() < health
                            && dragon.source.is(HarvestMemberEntity.BITE_DAMAGE_TYPE)
                            && dragon.source.getDirectEntity() == member && dragon.source.getEntity() == owner,
                    "Harvest did not bite the reachable dragon head once, hits=" + dragon.hits
                            + ", contact=" + dragon.contact + ", health=" + dragon.getHealth());
            LOGGER.info("R775_HARVEST_MULTIPART_PASS target={} member={} damage={}",
                    dragon.getUUID(), member.getUUID(), health - dragon.getHealth());
        }

        private void run() {
            helper.assertTrue(HarvestAddon.HARVEST_STAND.get().summon(owner, power)
                            && power.getSummonedStandEntity() instanceof HarvestStandEntity,
                    "Production Harvest summon failed");
            HarvestStandEntity coordinator = (HarvestStandEntity) power.getSummonedStandEntity();
            coordinator.tick();

            ServerPlayer creative = player(GameType.CREATIVE, 3.5D);
            retaliate(coordinator, creative);
            helper.assertTrue(coordinator.resolveAutomaticTarget(owner) == null,
                    "1.16's owner-hurt-by goal dropped a Creative attacker (EntityPredicate.DEFAULT, abilities"
                            + ".invulnerable); the swarm chases " + coordinator.resolveAutomaticTarget(owner));

            Zombie invulnerableAttacker = zombie(-3.5D);
            invulnerableAttacker.setInvulnerable(true);
            retaliate(coordinator, invulnerableAttacker);
            helper.assertTrue(coordinator.resolveAutomaticTarget(owner) == null,
                    "1.16's owner-hurt-by goal refused an invulnerable attacker; the swarm chases "
                            + coordinator.resolveAutomaticTarget(owner));

            Zombie invulnerableNear = zombie(2.5D);
            invulnerableNear.setInvulnerable(true);
            Zombie plainFar = zombie(7.5D);
            scan(coordinator);
            helper.assertTrue(coordinator.resolveAutomaticTarget(owner) == plainFar,
                    "1.16's NearestAttackableTargetGoal skipped the nearer invulnerable monster and took the"
                            + " plain one; the swarm scan picked " + coordinator.resolveAutomaticTarget(owner));

            ServerPlayer survival = player(GameType.SURVIVAL, -6.5D);
            retaliate(coordinator, survival);
            helper.assertTrue(coordinator.resolveAutomaticTarget(owner) == survival,
                    "1.16's owner-hurt-by goal chased a Survival attacker; the swarm chases "
                            + coordinator.resolveAutomaticTarget(owner));

            Zombie plainAttacker = zombie(-9.5D);
            retaliate(coordinator, plainAttacker);
            helper.assertTrue(coordinator.resolveAutomaticTarget(owner) == plainAttacker,
                    "1.16's owner-hurt-by goal chased a plain monster; the swarm chases "
                            + coordinator.resolveAutomaticTarget(owner));
            LOGGER.info("R770_HARVEST_AUTO_TARGET_PASS creative={} survival={}", creative.getUUID(),
                    survival.getUUID());
        }

        // The owner is hit by the attacker; the next coordinator tick reads it as a new hurt-by timestamp
        private void retaliate(HarvestStandEntity coordinator, LivingEntity attacker) {
            owner.tickCount += 100;
            owner.setLastHurtByMob(attacker);
            tick(coordinator);
        }

        private void scan(HarvestStandEntity coordinator) {
            tick(coordinator);
        }

        // The scan runs when the coordinator's tick count is a multiple of AUTO_TARGET_SCAN_INTERVAL_TICKS
        private void tick(HarvestStandEntity coordinator) {
            coordinator.tickCount = 0;
            coordinator.tick();
        }

        private Zombie zombie(double dx) {
            Zombie zombie = EntityType.ZOMBIE.create(level);
            zombie.setNoAi(true);
            zombie.setNoGravity(true);
            zombie.setSilent(true);
            zombie.moveTo(ownerPos.getX() + 0.5D + dx, ownerPos.getY(), ownerPos.getZ() + 0.5D, 0.0F, 0.0F);
            level.addFreshEntity(zombie);
            spawned.add(zombie);
            return zombie;
        }

        private ServerPlayer player(GameType mode, double dx) {
            ServerPlayer player = HarvestWallsGameTests.makeServerPlayer(level,
                    ownerPos.offset((int) Math.floor(dx), 0, 0));
            player.setNoGravity(true);
            player.setGameMode(mode);
            spawned.add(player);
            return player;
        }

        private void close() {
            try {
                for (LivingEntity entity : spawned) {
                    entity.discard();
                }
                if (power.isSummoned()) {
                    HarvestAddon.HARVEST_STAND.get().forceUnsummon(owner, power);
                }
            }
            finally {
                owner.discard();
            }
        }
    }
}
