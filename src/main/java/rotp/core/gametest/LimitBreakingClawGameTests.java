package rotp.core.gametest;

import java.util.concurrent.atomic.AtomicBoolean;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.damage.DefencePiercing;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.VampirismState;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LimitBreakingClawGameTests {
	private static final AtomicBoolean REGISTERED = new AtomicBoolean();
	private static final String HOLDER = "limit_breaking_claw_holder";

	static final class CappedEnemy extends Cow implements Enemy {
		CappedEnemy(Level level) {
			super(EntityType.COW, level);
		}

		@Override
		public boolean hurt(DamageSource source, float amount) {
			return super.hurt(source, Math.min(1F, amount));
		}
	}

	static void markHolder(LivingEntity user) {
		if (REGISTERED.compareAndSet(false, true)) {
			DefencePiercing.registerAttackerRule(JojoMod.resLoc("gametest_limit_breaking_claw"),
					(attacker, source, defence) -> defence == DefencePiercing.Defence.DAMAGE_CAPS
							&& attacker.getTags().contains(HOLDER));
		}
		user.addTag(HOLDER);
	}

	@GameTest(template = "empty", batch = "limit_breaking_claw")
	public static void limitBreakingHolderClawLandsInFull(GameTestHelper helper) {
		strikeClaw(helper, false);
	}

	static void strikeClaw(GameTestHelper helper, boolean zombie) {
		var level = helper.getLevel();
		var user = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		var enemy = new CappedEnemy(level);
		var actions = LivingComponentAction.getComponent(user);
		try {
			var pos = helper.absolutePos(BlockPos.ZERO);
			user.moveTo(pos.getX() + 0.5, pos.getY() + 12, pos.getZ() + 0.5, 0, 0);
			enemy.moveTo(user.getX(), user.getY(), user.getZ() + 1, 0, 0);
			enemy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(64);
			enemy.setHealth(enemy.getMaxHealth());
			helper.assertTrue(level.addFreshEntity(user) && level.addFreshEntity(enemy), "Claw setup failed");
			markHolder(user);
			enemy.setTarget(user);
			var power = PowerClass.PLAYER_POWER.attachGet(user);
			if (zombie) {
				power.setPowerType(ModPlayerPowers.ZOMBIE.get());
				PlayerPower.getPowerData(user, ModPlayerPowers.ZOMBIE).orElseThrow().setEnergy(user, 100F);
			}
			else {
				power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
				var data = PlayerPower.getPowerData(user, ModPlayerPowers.VAMPIRISM).orElseThrow();
				data.setVampireFullPower(true, user);
				VampirismState.get(user).blood().setCurrent(100);
				data.setBloodLevel(100);
			}
			var buf = new FriendlyByteBuf(Unpooled.buffer());
			try {
				var codec = ActionTarget.STREAM_CODEC_UNRESOLVED_ENTITY_ID;
				codec.encode(buf, new ActionTarget(enemy));
				actions.entityAim.setTargetFromClient(codec.decode(buf), level);
			}
			finally {
				buf.release();
			}
			float before = enemy.getHealth();
			float expected = (float) user.getAttributeValue(Attributes.ATTACK_DAMAGE) + 4F;
			var ability = (EntityActionAbility) power.getAbility(zombie ? "zombie_claw_lacerate" : "vampirism_claw_lacerate");
			var action = ability.initActionOnAbilityUse(level, user, user, null);
			action.setPhaseStart(ActionPhase.PERFORM);
			actions.setAction(action, user, SyncType.NO_SYNC);
			for (int tick = 0; tick < 6; tick++) {
				user.tickCount++;
				actions.tick();
			}
			float lost = before - enemy.getHealth();
			helper.assertTrue(Math.abs(lost - expected) < 0.001F, "Claw expected " + expected + ", lost " + lost);
		}
		finally {
			actions.setAction(null, user, SyncType.NO_SYNC);
			enemy.discard();
			user.discard();
		}
		helper.succeed();
	}
}
