package rotp.core.gametest;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;

import rotp.core.api.soul.SoulDescent;
import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A soul's descent onto its body (SoulDescent): while it comes down the body, mob or player, takes no damage but what
 * bypasses invulnerability, is never taken as a target, has no AI, motion or gravity, and a player can neither attack,
 * use items nor interact; it lands on time and is then itself again; its death, its chunk's unloading and its player's
 * logout end the descent at once, and nothing of it is saved with the body. The players are real ones whose packets go
 * nowhere: a connection without a negotiated client refuses this mod's payloads.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulDescentGameTests {
	private static final String BATCH = "soul_descent";
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_soul_descent");

	private SoulDescentGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void descendingBodiesTakeNoDamage(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Cow cow = helper.spawn(EntityType.COW, new Vec3(1.5D, 2.0D, 1.5D));
		ServerPlayer player = player(helper, new Vec3(3.5D, 2.0D, 3.5D));
		try {
			check(helper, SoulDescent.begin(cow, SOURCE) && SoulDescent.begin(player, SOURCE),
					"A living cow and player did not begin to descend");
			check(helper, !SoulDescent.begin(cow, SOURCE), "A body already descending began again");
			DamageSource generic = level.damageSources().generic();
			float cowHealth = cow.getHealth();
			float playerHealth = player.getHealth();
			check(helper, cow.isInvulnerableTo(generic) && player.isInvulnerableTo(generic),
					"Descending bodies are invulnerable: cow " + cow.isInvulnerableTo(generic) + ", player "
							+ player.isInvulnerableTo(generic));
			boolean cowHurt = cow.hurt(generic, 4.0F);
			boolean playerHurt = player.hurt(generic, 4.0F);
			check(helper, !cowHurt && !playerHurt && cow.getHealth() == cowHealth && player.getHealth() == playerHealth,
					"Descending bodies were hurt: cow " + cowHurt + " (" + cow.getHealth() + "), player " + playerHurt + " ("
							+ player.getHealth() + ")");
			check(helper, !cow.isInvulnerableTo(level.damageSources().fellOutOfWorld()),
					"The void, which bypasses invulnerability, does not reach a descending cow");
			check(helper, SoulDescent.isDescending(cow) && SoulDescent.ticksLeft(cow) == SoulDescent.DEFAULT_TICKS,
					"Fixture: the cow is not descending with " + SoulDescent.DEFAULT_TICKS + " ticks left: "
							+ SoulDescent.ticksLeft(cow));
		}
		finally {
			SoulDescent.end(cow);
			release(player);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH)
	public static void descendingBodiesAreNeverTargeted(GameTestHelper helper) {
		Cow cow = helper.spawn(EntityType.COW, new Vec3(1.5D, 2.0D, 1.5D));
		Husk husk = helper.spawnWithNoFreeWill(EntityType.HUSK, new Vec3(3.5D, 2.0D, 3.5D));
		husk.setTarget(cow);
		helper.assertTrue(husk.getTarget() == cow, "Fixture: the husk does not target the cow");
		SoulDescent.begin(cow, SOURCE, SoulDescent.MIN_TICKS);
		check(helper, husk.getTarget() == null, "A husk kept its target, the cow, as the cow began to descend");
		husk.setTarget(cow);
		check(helper, husk.getTarget() == null, "A husk took a descending cow as its target");
		helper.runAfterDelay(SoulDescent.MIN_TICKS + 4, () -> {
			check(helper, !SoulDescent.isDescending(cow), "Fixture: the cow did not land");
			husk.setTarget(cow);
			check(helper, husk.getTarget() == cow, "A husk cannot target the cow after it landed");
			husk.setTarget(null);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH)
	public static void descendingMobsHaveNoAiAndLandOnTime(GameTestHelper helper) {
		Cow cow = helper.spawn(EntityType.COW, new Vec3(1.5D, 5.0D, 1.5D));
		AtomicInteger thoughts = new AtomicInteger();
		cow.goalSelector.addGoal(0, new Goal() {
			@Override
			public boolean canUse() {
				thoughts.incrementAndGet();
				return false;
			}
		});
		double startY = cow.getY();
		int idle = cow.getNoActionTime();
		check(helper, SoulDescent.begin(cow, SOURCE, SoulDescent.MIN_TICKS), "A cow in the air did not begin to descend");
		helper.runAfterDelay(SoulDescent.MIN_TICKS - 4, () -> {
			check(helper, SoulDescent.isDescending(cow), "The cow landed before its " + SoulDescent.MIN_TICKS + " ticks");
			check(helper, cow.getY() == startY && cow.getDeltaMovement().equals(Vec3.ZERO),
					"A descending cow in the air moved: from " + startY + " to " + cow.getY() + ", moving "
							+ cow.getDeltaMovement());
			check(helper, thoughts.get() == 0 && cow.getNoActionTime() == idle,
					"A descending cow thought: its goals were asked " + thoughts.get() + " times, idle " + idle + " -> "
							+ cow.getNoActionTime());
		});
		helper.runAfterDelay(SoulDescent.MIN_TICKS + 2, () -> check(helper,
				!SoulDescent.isDescending(cow) && SoulDescent.ticksLeft(cow) == 0,
				"The cow is still descending " + (SoulDescent.MIN_TICKS + 2) + " ticks into a descent of "
						+ SoulDescent.MIN_TICKS));
		helper.runAfterDelay(SoulDescent.MIN_TICKS + 20, () -> {
			check(helper, cow.getY() <= startY - 1.0D && thoughts.get() > 0,
					"The landed cow is not itself again: it stays at " + cow.getY() + " (from " + startY
							+ "), its goals were asked " + thoughts.get() + " times");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void descendingPlayersCannotAttackUseOrInteract(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Cow cow = helper.spawn(EntityType.COW, new Vec3(1.5D, 2.0D, 1.5D));
		Cow descending = helper.spawn(EntityType.COW, new Vec3(3.5D, 2.0D, 1.5D));
		ServerPlayer player = player(helper, new Vec3(1.5D, 2.0D, 3.5D));
		ServerPlayer other = player(helper, new Vec3(3.5D, 2.0D, 3.5D));
		try {
			SoulDescent.begin(player, SOURCE);
			SoulDescent.begin(descending, SOURCE);
			float health = cow.getHealth();
			player.attack(cow);
			check(helper, !CommonHooks.onPlayerAttackTarget(player, cow) && cow.getHealth() == health,
					"A descending player attacked a cow: its health " + health + " -> " + cow.getHealth());
			check(helper, !cow.hurt(level.damageSources().playerAttack(player), 4.0F) && cow.getHealth() == health,
					"A descending player's damage reached a cow: its health " + health + " -> " + cow.getHealth());
			float descendingHealth = descending.getHealth();
			other.attack(descending);
			check(helper, !CommonHooks.onPlayerAttackTarget(other, descending)
					&& descending.getHealth() == descendingHealth,
					"A player attacked a descending cow: its health " + descendingHealth + " -> " + descending.getHealth());

			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SNOWBALL, 4));
			InteractionResult used = player.gameMode.useItem(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND);
			check(helper, !used.consumesAction() && player.getMainHandItem().getCount() == 4,
					"A descending player used an item: " + used + ", snowballs left " + player.getMainHandItem().getCount());
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
			InteractionResult interacted = player.interactOn(cow, InteractionHand.MAIN_HAND);
			check(helper, !interacted.consumesAction() && player.getMainHandItem().is(Items.BUCKET),
					"A descending player milked a cow: " + interacted + ", holding " + player.getMainHandItem());
		}
		finally {
			SoulDescent.end(descending);
			release(player);
			release(other);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void descentEndsWhenTheBodyDies(GameTestHelper helper) {
		Cow cow = helper.spawn(EntityType.COW, new Vec3(1.5D, 2.0D, 1.5D));
		SoulDescent.begin(cow, SOURCE);
		cow.kill();
		check(helper, cow.isDeadOrDying(), "Fixture: the descending cow did not die of what bypasses invulnerability");
		check(helper, !SoulDescent.isDescending(cow), "A cow that died is still descending");
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void descentEndsWhenTheChunkUnloads(GameTestHelper helper) {
		Cow cow = helper.spawn(EntityType.COW, new Vec3(1.5D, 3.5D, 1.5D));
		SoulDescent.begin(cow, SOURCE);
		// what the chunk's unloading saves of the cow, then its removal
		CompoundTag saved = cow.saveWithoutId(new CompoundTag());
		cow.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
		check(helper, !SoulDescent.isDescending(cow), "A cow whose chunk unloaded is still descending");
		check(helper, !saved.getBoolean("NoAI") && !saved.getBoolean("Invulnerable") && !saved.getBoolean("NoGravity"),
				"A descending cow is saved without AI " + saved.getBoolean("NoAI") + ", invulnerable "
						+ saved.getBoolean("Invulnerable") + " or without gravity " + saved.getBoolean("NoGravity"));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void descentEndsWhenThePlayerLogsOut(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = player(helper, new Vec3(1.5D, 2.0D, 1.5D));
		level.addNewPlayer(player);
		try {
			check(helper, SoulDescent.begin(player, SOURCE), "A player in the level did not begin to descend");
			level.getServer().getPlayerList().remove(player);
			check(helper, !SoulDescent.isDescending(player), "A player who logged out is still descending");
		}
		finally {
			if (!player.isRemoved()) {
				player.discard();
			}
		}
		helper.succeed();
	}

	private static ServerPlayer player(GameTestHelper helper, Vec3 at) {
		ServerPlayer player = new RealPlayer(helper.getLevel());
		Vec3 pos = helper.absoluteVec(at);
		player.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	private static void release(ServerPlayer player) {
		SoulDescent.end(player);
		player.getAdvancements().stopListening();
		player.discard();
	}

	private static void check(GameTestHelper helper, boolean ok, String message) {
		helper.assertTrue(ok, message);
	}

	private static final class RealPlayer extends ServerPlayer {
		RealPlayer(ServerLevel level) {
			super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "SoulDescent"), ClientInformation.createDefault());
			this.connection = new SilentConnection(level, this);
		}
	}

	private static final class SilentConnection extends ServerGamePacketListenerImpl {
		SilentConnection(ServerLevel level, ServerPlayer player) {
			super(level.getServer(), openConnection(), player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		// as GameTestHelper.makeMockServerPlayerInLevel: a live channel, so channel lookups do not fail
		private static Connection openConnection() {
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			return connection;
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
		}
	}
}
