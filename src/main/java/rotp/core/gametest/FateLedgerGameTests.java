package rotp.core.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateCause;
import rotp.core.api.fate.FateClip;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerRecording;
import rotp.core.api.fate.LedgerRequest;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.LedgerSummary;
import rotp.core.api.fate.SettledNode;
import rotp.core.api.history.ChainRequest;
import rotp.core.api.history.ChainSession;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.RewindTransaction;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.phantom.PacketBytes;
import rotp.core.api.phantom.PhantomMoment;
import rotp.core.api.phantom.PhantomMoments;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.HamonUtil;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.network.s2c.PhantomMomentPayload;
import rotp.core.network.s2c.PhantomWithdrawPayload;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandAwakening;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.fate.FateRuntime;
import rotp.core.subsystems.fate.ModDataDiff;
import rotp.core.subsystems.history.HistorySettings;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.CombatTracker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The core's fate ledger: what befell creatures and players from a landing on is recorded as change nodes, and after
 * the rewind to that landing each node comes due at its offset, in its direction, with its cause.
 *
 * <p>A change made in a test's step of the tick that is {@code n} ticks after the landing gets offset {@code n}. A
 * node of offset {@code n} comes due at the end of the tick in which the session's offset is {@code n}: a step that
 * reads that offset still sees the world before the node, the next tick's step sees it after.</p>
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FateLedgerGameTests {
	private static final String BATCH = "jojo_ripples_fate_ledger_";
	private static final ResourceLocation PRESS_BLAST = JojoMod.resLoc("gametest_press_blast");
	private static final ResourceLocation PRESS_ABILITY = JojoMod.resLoc("gametest_press");
	private static final ResourceLocation OVER = JojoMod.resLoc("gametest_over");
	private static final ResourceLocation TYPED_STATE = JojoMod.resLoc("gametest_state");
	/** What the test's own node kinds and cause visual were called with, in order. */
	private static final List<String> BLASTS = new ArrayList<>();
	private static final List<String> STATES = new ArrayList<>();
	private static final List<String> VISUALS = new ArrayList<>();

	static {
		FateLedger.registerSceneKind(PRESS_BLAST, (server, node) -> BLASTS.add("scene:" + node.payload().getInt("Power")));
		FateLedger.registerNodeKind(TYPED_STATE,
				(subject, node) -> STATES.add(subject.getUUID() + ":" + node.payload().getInt("Page")));
		FateLedger.registerCauseVisual(PRESS_ABILITY, (subject, node) -> VISUALS.add(subject.getUUID() + ":" + node.kind().getPath()));
	}

	private FateLedgerGameTests() {}

	// ---- fixtures

	private static LedgerRecording record(WorldHistoryScene scene, String name, @Nullable WholeWorldSession reach) {
		LedgerRecording recording = FateLedger.record(scene.server,
				new LedgerRequest(JojoMod.resLoc("gametest_fate_" + name), null, reach)).orElseThrow();
		scene.afterTest(recording::close);
		return recording;
	}

	private static LedgerSession apply(WorldHistoryScene scene, Ledger ledger, ApplyRequest request) {
		LedgerSession session = FateLedger.apply(scene.server, ledger, request).orElseThrow();
		scene.afterTest(() -> session.end(OVER));
		return session;
	}

	private static Ledger.Builder ledger(String name) {
		return Ledger.builder(JojoMod.resLoc("gametest_fate_" + name));
	}

	// The framework walls a one-block template in with barriers, at x and z up to 1 of its corner: a mob there
	// stands in a wall.
	private static Pig pig(GameTestHelper helper, int x, int z) {
		helper.assertTrue(x > 1 || z > 1, "Fixture: a mob at " + x + ", " + z + " would stand in the cell's barrier");
		Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(x, 2, z));
		pig.setNoGravity(true);
		pig.setNoAi(true);
		return pig;
	}

	private static Cow cow(GameTestHelper helper, int x, int z) {
		helper.assertTrue(x > 1 || z > 1, "Fixture: a mob at " + x + ", " + z + " would stand in the cell's barrier");
		Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(x, 2, z));
		cow.setNoGravity(true);
		cow.setNoAi(true);
		return cow;
	}

	// a hit that is not swallowed by the cooldown of the one before
	private static void hit(LivingEntity target, LivingEntity attacker, float amount) {
		target.invulnerableTime = 0;
		target.hurt(target.damageSources().mobAttack(attacker), amount);
	}

	private static List<FateNode> nodes(Ledger ledger, UUID subject, ResourceLocation kind) {
		return ledger.nodes().stream().filter(node -> subject.equals(node.subject()) && node.kind().equals(kind)).toList();
	}

	private static String key(Component message) {
		return message.getContents() instanceof TranslatableContents text ? text.getKey() : message.getString();
	}

	// what the scene's players were sent of phantom moments, in order
	private static List<PhantomMomentPayload> moments(WorldHistoryScene scene) {
		List<PhantomMomentPayload> found = new ArrayList<>();
		for (Packet<?> packet : scene.sentToPlayers) {
			if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof PhantomMomentPayload sent) {
				found.add(sent);
			}
		}
		return found;
	}

	private static List<PhantomWithdrawPayload> withdrawals(WorldHistoryScene scene) {
		List<PhantomWithdrawPayload> found = new ArrayList<>();
		for (Packet<?> packet : scene.sentToPlayers) {
			if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof PhantomWithdrawPayload taken) {
				found.add(taken);
			}
		}
		return found;
	}

	// ---- tests

	// The whole round: a session's mark, a recording from that landing, injuries and a death, the cut, the rewind, and
	// the ledger applied. Hits within a few ticks are one injury; each result comes again at its moment and only
	// downwards; the death is dealt by fate's own damage with the first death's message, drops what the first one
	// dropped, and sets off nothing; what came due is part of the new loop's record.
	@GameTest(template = "empty", timeoutTicks = 120, batch = BATCH + "results")
	public static void whatBefellCreaturesComesDueAtItsMomentAfterTheRewind(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		Cow attacker = cow(helper, 2, 2);
		attacker.setCustomName(Component.literal("the attacker"));
		UUID attackerId = attacker.getUUID();
		UUID hurtId = pig(helper, 3, 3).getUUID();
		UUID hurtWorseId = pig(helper, 3, 1).getUUID();
		UUID killedId = pig(helper, 1, 3).getUUID();
		WholeWorldSession session = scene.open("fate_results");
		LedgerRecording[] recording = new LedgerRecording[1];
		LedgerSession[] fate = new LedgerSession[1];
		Ledger[] cut = new Ledger[1];
		int[] at = new int[2];
		int[] dropped = new int[1];
		String[] failure = new String[1];
		List<String> deaths = new ArrayList<>();
		Consumer<LivingDeathEvent> listener = event -> {
			if (event.getEntity().getUUID().equals(killedId)) {
				deaths.add((FateLedger.isFate(event.getSource()) ? "fate:" : "real:")
						+ key(event.getSource().getLocalizedDeathMessage(event.getEntity())));
			}
		};
		NeoForge.EVENT_BUS.addListener(listener);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(listener));
		// the landing is the mark: the recording starts in the safe point that follows it
		WorldHistory.runAtSafePoint(scene.server, () -> recording[0] = record(scene, "results", session));

		for (int tick = 2; tick <= 4; tick++) {
			helper.runAfterDelay(tick, () -> hit((LivingEntity) level.getEntity(hurtId), attacker, 1.0F));
		}
		helper.runAfterDelay(4, () -> {
			at[0] = recording[0].offset();
			hit((LivingEntity) level.getEntity(hurtWorseId), attacker, 3.0F);
		});
		helper.runAfterDelay(6, () -> {
			at[1] = recording[0].offset();
			hit((LivingEntity) level.getEntity(killedId), attacker, 100.0F);
		});
		helper.runAfterDelay(8, () -> {
			Ledger ledger = recording[0].cut();
			cut[0] = ledger;
			List<FateNode> injuries = nodes(ledger, hurtId, FateKinds.INJURY);
			helper.assertTrue(injuries.size() == 1 && injuries.get(0).offset() == at[0]
					&& injuries.get(0).payload().getFloat("HealthAfter") == 7.0F
					&& injuries.get(0).payload().getFloat("Lost") == 3.0F,
					"three hits within the window are one injury at the last of them, with the final health: " + injuries);
			FateCause cause = injuries.get(0).cause();
			helper.assertTrue(ResourceLocation.withDefaultNamespace("mob_attack").equals(cause.damageType())
					&& attackerId.equals(cause.attacker()) && "the attacker".equals(cause.attackerName()),
					"the node keeps its cause: the damage type and who dealt it: " + cause);
			List<FateNode> death = nodes(ledger, killedId, FateKinds.DEATH);
			helper.assertTrue(death.size() == 1 && death.get(0).offset() == at[1]
					&& nodes(ledger, killedId, FateKinds.INJURY).isEmpty(), "a death is a node of its own, not an injury");
			ListTag drops = death.get(0).payload().getList("Drops", Tag.TAG_COMPOUND);
			for (int index = 0; index < drops.size(); index++) {
				dropped[0] += ItemStack.parseOptional(level.registryAccess(), drops.getCompound(index)).getCount();
			}
			helper.assertTrue(dropped[0] >= 1, "the creature's drops are recorded with its death: " + drops);
			WorldHistory.runAtSafePoint(scene.server, () -> {
				RewindTransaction rewind = session.prepareRewind(RewindRequest.EVERYTHING);
				if (!rewind.run()) {
					failure[0] = "the rewind did not run: " + rewind.refusal();
					return;
				}
				fate[0] = apply(scene, ledger, ApplyRequest.plain());
			});
		});
		helper.runAfterDelay(9, () -> {
			helper.assertTrue(failure[0] == null && fate[0] != null, String.valueOf(failure[0]));
			helper.assertTrue(recording[0].open() && recording[0].nodes() == 0 && recording[0].offset() <= 1,
					"the recording started again, empty, at the landing: " + recording[0].nodes());
			LivingEntity hurt = (LivingEntity) level.getEntity(hurtId);
			LivingEntity hurtWorse = (LivingEntity) level.getEntity(hurtWorseId);
			LivingEntity killed = (LivingEntity) level.getEntity(killedId);
			helper.assertTrue(hurt.getHealth() == 10.0F && killed != null && killed.isAlive(),
					"Fixture: the rewind put everybody back, the dead one alive");
			// this time something else hurt him worse before his moment
			hurtWorse.setHealth(4.0F);
			scene.when(() -> fate[0].offset() == at[0], 30, "the injuries' moment", () -> {
				helper.assertTrue(hurt.getHealth() == 10.0F, "before its moment nothing has befallen him");
				helper.runAfterDelay(1, () -> {
					helper.assertTrue(hurt.getHealth() == 7.0F, "at its moment the injury leaves him at the recorded health: "
							+ hurt.getHealth());
					helper.assertTrue(hurtWorse.getHealth() == 4.0F, "an injury never raises health: " + hurtWorse.getHealth());
					scene.when(() -> fate[0].offset() == at[1], 30, "the death's moment", () -> {
						helper.assertTrue(killed.isAlive(), "he lives until his moment");
						helper.runAfterDelay(1, () -> afterTheFatedDeath(scene, session, recording[0], fate[0], killed, deaths,
								dropped[0], hurtId, attackerId));
					});
				});
			});
		});
	}

	private static void afterTheFatedDeath(WorldHistoryScene scene, WholeWorldSession session, LedgerRecording recording,
			LedgerSession fate, LivingEntity killed, List<String> deaths, int dropped, UUID hurtId, UUID attackerId) {
		GameTestHelper helper = scene.helper;
		helper.assertTrue(killed.isDeadOrDying(), "at its moment the death comes again");
		helper.assertTrue(deaths.equals(List.of("real:death.attack.mob", "fate:death.attack.mob")),
				"the second death is fate's own damage, told with the first one's message: " + deaths);
		int onTheGround = 0;
		for (ItemEntity item : scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(killed.blockPosition()).inflate(3.0))) {
			onTheGround += item.getItem().getCount();
		}
		helper.assertTrue(onTheGround == dropped, "it drops what the first death dropped, not a new roll: " + onTheGround
				+ " for " + dropped);
		helper.assertTrue(session.state() == WholeWorldSession.State.OPEN && !WorldHistory.isApplying(scene.server),
				"a node sets off no rewind");
		LedgerSummary summary = fate.summary();
		helper.assertTrue(!fate.running() && summary.applied() == 3 && summary.pending() == 0
				&& FateLedger.sessions(scene.server).isEmpty(), "when its last node has come due the fate is over: " + summary);
		Ledger again = recording.cut();
		List<FateNode> injuries = nodes(again, hurtId, FateKinds.INJURY);
		helper.assertTrue(injuries.size() == 1 && attackerId.equals(injuries.get(0).cause().attacker())
				&& injuries.get(0).payload().getFloat("HealthAfter") == 7.0F,
				"what came due is part of this loop's record, as itself: " + injuries);
		List<FateNode> death = nodes(again, killed.getUUID(), FateKinds.DEATH);
		helper.assertTrue(death.size() == 1 && death.get(0).clip() != null && death.get(0).clip().entityId() == killed.getId(),
				"and the death with the clip of this loop's moment: " + death);
		helper.succeed();
	}

	// Effects and help: an effect gained comes again with its strength and its giver, one lost early is taken again,
	// help raises to the recorded health and never lowers. An effect put on again at the same strength, and what a
	// subject's own state does to him, are no nodes.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "effects")
	public static void effectsAndHelpComeAgainInTheirDirection(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		Cow giver = cow(helper, 2, 2);
		Pig glowing = pig(helper, 2, 4);
		Pig helped = pig(helper, 3, 1);
		Pig well = pig(helper, 1, 3);
		Pig starving = pig(helper, 3, 3);
		helped.setHealth(4.0F);
		well.setHealth(4.0F);
		LedgerRecording recording = record(scene, "effects", null);
		int[] at = new int[3];

		helper.runAfterDelay(1, () -> {
			at[0] = recording.offset();
			glowing.addEffect(new MobEffectInstance(MobEffects.GLOWING, 200, 1), giver);
		});
		helper.runAfterDelay(2, () -> {
			glowing.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 1), giver);
			starving.invulnerableTime = 0;
			starving.hurt(level.damageSources().starve(), 1.0F);
		});
		helper.runAfterDelay(3, () -> {
			at[1] = recording.offset();
			glowing.removeEffect(MobEffects.GLOWING);
		});
		helper.runAfterDelay(4, () -> {
			at[2] = recording.offset();
			helped.heal(4.0F);
			well.heal(4.0F);
		});
		helper.runAfterDelay(5, () -> {
			Ledger ledger = recording.cut();
			List<FateNode> gained = nodes(ledger, glowing.getUUID(), FateKinds.EFFECT_GAINED);
			helper.assertTrue(gained.size() == 1 && gained.get(0).offset() == at[0]
					&& gained.get(0).payload().getInt("Amplifier") == 1 && gained.get(0).payload().getInt("Duration") == 200
					&& giver.getUUID().equals(gained.get(0).cause().attacker()),
					"an effect gained is one node with its strength, its time and its giver: " + gained);
			helper.assertTrue(nodes(ledger, glowing.getUUID(), FateKinds.EFFECT_LOST).size() == 1,
					"an effect lost before it ran out is a node");
			helper.assertTrue(nodes(ledger, helped.getUUID(), FateKinds.HELP).size() == 1
					&& nodes(ledger, helped.getUUID(), FateKinds.HELP).get(0).payload().getFloat("HealthAfter") == 8.0F,
					"health given from outside is a node with the health it left");
			helper.assertTrue(nodes(ledger, starving.getUUID(), FateKinds.INJURY).isEmpty() && starving.getHealth() < 10.0F,
					"what his own state does to him is no node");
			// as after a rewind, except that one of them is well this time
			helped.setHealth(4.0F);
			well.setHealth(10.0F);
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> fate.offset() == at[0] + 1, 20, "after the effect's moment", () -> {
				MobEffectInstance effect = glowing.getEffect(MobEffects.GLOWING);
				helper.assertTrue(effect != null && effect.getAmplifier() == 1, "the effect is on him again: " + effect);
				scene.when(() -> fate.offset() == at[1] + 1, 20, "after the effect's early end", () -> {
					helper.assertTrue(!glowing.hasEffect(MobEffects.GLOWING), "and is taken again at the moment it was lost");
					scene.when(() -> fate.offset() == at[2] + 1, 20, "after the help's moment", () -> {
						helper.assertTrue(helped.getHealth() == 8.0F, "help raises to the recorded health: " + helped.getHealth());
						helper.assertTrue(well.getHealth() == 10.0F, "and never lowers: " + well.getHealth());
						helper.succeed();
					});
				});
			});
		});
	}

	// A rewind that took back only some of what has happened says what: what came before its mark, and what it left as it
	// was, stays in the recording.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "taken_back")
	public static void whatARewindOfAPartUndidLeavesTheRecording(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Cow attacker = cow(helper, 2, 2);
		UUID attackerId = attacker.getUUID();
		Pig undone = pig(helper, 3, 3);
		Pig hurt = pig(helper, 3, 1);
		LedgerRecording recording = record(scene, "taken_back", null);
		int[] mark = new int[1];

		helper.runAfterDelay(1, () -> hit(undone, attacker, 1.0F));
		// hits of one creature within ten ticks are one node
		helper.runAfterDelay(20, () -> mark[0] = recording.offset());
		helper.runAfterDelay(21, () -> {
			hit(undone, attacker, 2.0F);
			hit(hurt, attacker, 2.0F);
		});
		helper.runAfterDelay(22, () -> {
			int before = recording.nodes();
			long markGameTime = scene.server.overworld().getGameTime() - (recording.offset() - mark[0]);
			int gone = FateLedger.takeBack(scene.server, markGameTime, node -> undone.getUUID().equals(node.subject()));
			helper.assertTrue(gone > 0 && recording.nodes() == before - gone, gone + " of " + before + " nodes left it");
			Ledger ledger = recording.cut();
			List<FateNode> injuries = nodes(ledger, undone.getUUID(), FateKinds.INJURY);
			helper.assertTrue(injuries.size() == 1 && injuries.getFirst().offset() <= mark[0],
					"of the one who went back only the injury from before the mark is left: " + injuries);
			List<FateNode> left = nodes(ledger, hurt.getUUID(), FateKinds.INJURY);
			helper.assertTrue(left.size() == 1 && attackerId.equals(left.getFirst().cause().attacker()),
					"the injury of the other one is still there: " + left);
			helper.succeed();
		});
	}

	// The ways a node does not come due: its subject is exempt from the start or from some moment on, he died for real
	// earlier in the loop, he is a player in Creative, or the fate was ended. What came due before the end stands.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "ends")
	public static void exemptDeadAndEndedNodesAreVoid(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Pig exempt = pig(helper, 2, 4);
		Pig exemptLater = pig(helper, 2, 1);
		Pig diesEarlier = pig(helper, 3, 1);
		Pig fated = pig(helper, 1, 3);
		Pig later = pig(helper, 3, 3);
		ServerPlayer creative = scene.player(2.5, 2.0, 2.5);
		creative.setGameMode(GameType.CREATIVE);
		Ledger ledger = ledger("ends")
				.injury(creative.getUUID(), 3, 5.0F, 20.0F, null)
				.injury(exempt.getUUID(), 3, 5.0F, 10.0F, null)
				.injury(exemptLater.getUUID(), 3, 5.0F, 10.0F, null)
				.injury(diesEarlier.getUUID(), 3, 5.0F, 10.0F, null)
				.injury(fated.getUUID(), 3, 5.0F, 10.0F, null)
				.injury(fated.getUUID(), 9, 2.0F, 10.0F, null)
				.death(later.getUUID(), 9, null)
				.build();
		LedgerSession fate = apply(scene, ledger, ApplyRequest.plain().exempting(exempt.getUUID()));
		ResourceLocation recall = JojoMod.resLoc("gametest_recall");

		helper.runAfterDelay(1, () -> {
			fate.exempt(exemptLater.getUUID(), JojoMod.resLoc("gametest_erase"));
			diesEarlier.hurt(scene.level.damageSources().generic(), 100.0F);
		});
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(exempt.getHealth() == 10.0F && exemptLater.getHealth() == 10.0F,
					"an exempt subject's node does not come due");
			helper.assertTrue(creative.getHealth() == 20.0F, "nor does an injury of a player in Creative");
			helper.assertTrue(fated.getHealth() == 5.0F, "the others' do");
			LedgerSummary summary = fate.summary();
			helper.assertTrue(summary.applied() == 1 && summary.voided() == 4 && summary.pending() == 2 && fate.running(),
					"one came due, four are void (two exempt, one died for real, one in Creative), two are to come: " + summary);
			fate.end(recall);
			fate.end(JojoMod.resLoc("gametest_second_end"));
			helper.assertTrue(!fate.running() && recall.equals(fate.endCause()) && fate.summary().voided() == 6
					&& fate.summary().pending() == 0, "the end voids every pending node, once: " + fate.summary());
		});
		helper.runAfterDelay(12, () -> {
			helper.assertTrue(fated.getHealth() == 5.0F && later.isAlive(),
					"after the end nothing comes due, and what came due stands");
			helper.succeed();
		});
	}

	// A death that fate brings about is told to nobody in chat (owner, R773 G7), a tamed animal's to its owner neither;
	// the one who dies is shown its cause once, on his death screen. A death of any other kind is announced as ever.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "silent_deaths")
	public static void aFatedDeathIsAnnouncedToNobodyInChat(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer fated = scene.player(1.5, 2.0, 2.5);
		ServerPlayer plain = scene.player(3.5, 2.0, 3.5);
		ServerPlayer watcher = scene.player(2.5, 2.0, 3.5);
		for (ServerPlayer player : List.of(fated, plain, watcher)) {
			player.setGameMode(GameType.SURVIVAL);
		}
		Wolf pet = helper.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(3, 2, 2));
		Wolf otherPet = helper.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(2, 2, 3));
		pet.tame(watcher);
		otherPet.tame(watcher);
		helper.assertTrue(scene.level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_SHOWDEATHMESSAGES),
				"Fixture: death messages are off in this world");
		helper.assertTrue(pet.getOwner() == watcher && otherPet.getOwner() == watcher, "Fixture: the wolves are not tamed");
		apply(scene, ledger("silent").death(fated.getUUID(), 2, null).death(pet.getUUID(), 2, null).build(),
				ApplyRequest.plain());
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(!fated.isAlive() && !pet.isAlive(), "the fated deaths did not come due");
			helper.assertTrue(deathChats(scene) == 0, "a fated death was announced in chat: " + deathChats(scene) + " lines");
			long screens = scene.sentToPlayers.stream().filter(packet -> packet
					instanceof net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket kill
					&& kill.playerId() == fated.getId() && isDeathMessage(kill.message())).count();
			helper.assertTrue(screens == 1, "the dying player is not shown his death's cause once: " + screens);
			otherPet.hurt(scene.level.damageSources().genericKill(), Float.MAX_VALUE);
			helper.assertTrue(!otherPet.isAlive() && deathChats(scene) == 1,
					"a tamed animal's death that is not fate's was not told to its owner: " + deathChats(scene));
			plain.hurt(scene.level.damageSources().genericKill(), Float.MAX_VALUE);
			helper.assertTrue(!plain.isAlive() && deathChats(scene) > 1, "a death that is not fate's was not announced");
			helper.succeed();
		});
	}

	private static long deathChats(WorldHistoryScene scene) {
		return scene.sentToPlayers.stream().filter(packet -> packet
				instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket chat
				&& isDeathMessage(chat.content())).count();
	}

	private static boolean isDeathMessage(Component message) {
		return message.getContents() instanceof TranslatableContents translatable
				&& translatable.getKey().startsWith("death.");
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "joseph_fated_death")
	public static void josephsCheatDeathDoesNotAnnounceFateInChat(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer joseph = scene.player(1.5, 2.0, 2.5);
		ServerPlayer ordinary = scene.player(3.5, 2.0, 3.5);
		grantJosephCheatDeath(helper, joseph);
		grantJosephCheatDeath(helper, ordinary);
		helper.assertTrue(scene.level.getGameRules().getBoolean(GameRules.RULE_SHOWDEATHMESSAGES),
				"Fixture: death messages are off in this world");
		int[] deathAttempts = { 0 };
		Consumer<LivingDeathEvent> countDeaths = event -> {
			if (event.getEntity() == joseph && FateLedger.isFate(event.getSource())) {
				deathAttempts[0]++;
			}
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingDeathEvent.class, countDeaths);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(countDeaths));
		FateCause cause = FateCause.of(scene.level.damageSources().magic(), null);
		apply(scene, ledger("joseph_death").death(joseph.getUUID(), 2, cause).build(), ApplyRequest.plain());
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(joseph.isDeadOrDying(), "fate did not kill Joseph");
			helper.assertTrue(deathAttempts[0] == 1 && !joseph.hasEffect(MobEffects.INVISIBILITY),
					"Cheat Death fired and retried Joseph's fated death: " + deathAttempts[0]);
			helper.assertTrue(deathChats(scene) == 0, "Joseph announced a fated death in chat: " + deathChats(scene) + " lines");
			List<Component> screens = deathScreens(scene, joseph);
			helper.assertTrue(screens.equals(List.of(Component.translatable("death.attack.magic", joseph.getDisplayName()))),
					"Joseph's fated death screen must show its recorded cause once: " + screens);
			ordinary.hurt(scene.level.damageSources().genericKill(), Float.MAX_VALUE);
			helper.assertTrue(ordinary.isAlive() && !ordinary.hasEffect(ModStatusEffects.CHEAT_DEATH)
					&& deathChats(scene) > 0 && deathScreens(scene, ordinary).isEmpty(),
					"an ordinary Joseph Cheat Death should still save him and announce his fake death in chat");
			helper.succeed();
		});
	}

	private static void grantJosephCheatDeath(GameTestHelper helper, ServerPlayer player) {
		player.setGameMode(GameType.SURVIVAL);
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(player);
		power.setPowerType(ModPlayerPowers.HAMON.get());
		HamonData hamon = PlayerPower.getPowerData(player, ModPlayerPowers.HAMON).orElseThrow();
		hamon.setHamonStatPoints(HamonData.HamonStat.STRENGTH, 1000, true, true);
		hamon.setHamonStatPoints(HamonData.HamonStat.CONTROL, 2000, true, true);
		helper.assertTrue(hamon.pickHamonTechnique(player, ModHamonSkills.CHARACTER_JOSEPH.get()),
				"Fixture: could not pick the Joseph Hamon technique");
		helper.assertTrue(hamon.learnSkill(ModHamonSkills.CHEAT_DEATH.get()), "Fixture: could not learn Cheat Death");
		HamonUtil.updateCheatDeathEffect(player);
		helper.assertTrue(player.hasEffect(ModStatusEffects.CHEAT_DEATH), "Fixture: Cheat Death is inactive");
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "friendly_fire_fated_death")
	public static void aFatedDeathBlockedByFriendlyFireShowsItsRecordedCause(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer victim = scene.player(1.5, 2.0, 2.5);
		ServerPlayer killer = scene.login(new GameProfile(UUID.randomUUID(), "FateTeamKiller"));
		BlockPos killerPos = scene.at(3, 2, 3);
		killer.teleportTo(scene.level, killerPos.getX() + 0.5, killerPos.getY(), killerPos.getZ() + 0.5, 0.0F, 0.0F);
		killer.setNoGravity(true);
		victim.setGameMode(GameType.SURVIVAL);
		killer.setGameMode(GameType.SURVIVAL);
		boolean pvp = scene.server.isPvpAllowed();
		scene.afterTest(() -> scene.server.setPvpAllowed(pvp));
		scene.server.setPvpAllowed(true);
		helper.assertTrue(victim.canHarmPlayer(killer), "Fixture: PvP must allow damage before the team is created");
		FateCause cause = FateCause.of(scene.level.damageSources().playerAttack(killer), null);
		Scoreboard scoreboard = scene.level.getScoreboard();
		PlayerTeam team = scoreboard.addPlayerTeam("fate_no_friendly_fire");
		scene.afterTest(() -> scoreboard.removePlayerTeam(team));
		team.setAllowFriendlyFire(false);
		scoreboard.addPlayerToTeam(victim.getScoreboardName(), team);
		scoreboard.addPlayerToTeam(killer.getScoreboardName(), team);
		helper.assertTrue(!victim.canHarmPlayer(killer), "Fixture: the team must block player damage");
		helper.assertTrue(victim.hurt(scene.level.damageSources().genericKill(), 1.0F) && victim.isAlive(),
				"Fixture: an unrelated nonlethal hit must enter the combat tracker");
		helper.assertTrue(key(victim.getCombatTracker().getDeathMessage()).equals("death.attack.genericKill"),
				"Fixture: the tracker must have an unrelated cause before the fate comes due");
		apply(scene, ledger("friendly_fire_death").death(victim.getUUID(), 2, cause).build(), ApplyRequest.plain());
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(victim.isDeadOrDying(), "friendly-fire denial stopped a fated death");
			Component expected = Component.translatable("death.attack.player", victim.getDisplayName(),
					Component.literal(cause.attackerName()));
			List<Component> screens = deathScreens(scene, victim);
			helper.assertTrue(screens.equals(List.of(expected)),
					"friendly-fire fallback must show the recorded player attack once: " + screens);
			helper.assertTrue(deathChats(scene) == 0, "friendly-fire fallback announced a fated death in chat");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "respawn_explosion_fated_death")
	public static void aFatedRespawnExplosionShowsTheVanillaDeathMessageAndLink(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer victim = scene.player(2.5, 2.0, 2.5);
		victim.setGameMode(GameType.SURVIVAL);
		DamageSource explosion = scene.level.damageSources().badRespawnPointExplosion(victim.position());
		apply(scene, ledger("respawn_explosion_death").death(victim.getUUID(), 2, FateCause.of(explosion, null)).build(),
				ApplyRequest.plain());
		helper.runAfterDelay(5, () -> {
			helper.assertTrue(victim.isDeadOrDying(), "the fated respawn explosion did not kill the victim");
			Component link = ComponentUtils.wrapInSquareBrackets(Component.translatable("death.attack.badRespawnPoint.link"))
					.withStyle(CombatTracker.INTENTIONAL_GAME_DESIGN_STYLE);
			Component expected = Component.translatable("death.attack.badRespawnPoint.message", victim.getDisplayName(), link);
			List<Component> screens = deathScreens(scene, victim);
			helper.assertTrue(screens.equals(List.of(expected)),
					"fated respawn explosion must show the vanilla message with its intentional game design link once: " + screens);
			helper.assertTrue(deathChats(scene) == 0, "respawn explosion announced a fated death in chat");
			helper.succeed();
		});
	}

	private static List<Component> deathScreens(WorldHistoryScene scene, ServerPlayer victim) {
		return scene.sentToPlayers.stream().filter(ClientboundPlayerCombatKillPacket.class::isInstance)
				.map(ClientboundPlayerCombatKillPacket.class::cast)
				.filter(packet -> packet.playerId() == victim.getId())
				.map(ClientboundPlayerCombatKillPacket::message).toList();
	}

	// A new detonation in a loop: the next ledger is this loop's record up to its cut, plus what the loop before had
	// fated after that moment. A node that names an ability brings that cause's picture with it.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "splice")
	public static void theSpliceKeepsWhatAnEarlierLoopFatedLater(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Pig pig = pig(helper, 2, 2);
		UUID id = pig.getUUID();
		VISUALS.clear();
		Ledger before = ledger("splice").injury(id, 3, 9.0F, 10.0F, null).injury(id, 9, 6.0F, 10.0F, null).length(12).build();
		Ledger loop = ledger("splice").injury(id, 2, 8.0F, 10.0F, FateCause.ofAbility(PRESS_ABILITY)).length(5).build();
		LedgerRecording recording = record(scene, "splice", null);
		LedgerSession fate = apply(scene, loop, ApplyRequest.plain().withTail(before));
		helper.assertTrue(fate.ledger().nodes().stream().map(FateNode::offset).toList().equals(List.of(2, 9))
				&& fate.ledger().length() == 12,
				"this loop's nodes, then the earlier loop's nodes after this loop's cut: " + fate.ledger().nodes());

		helper.runAfterDelay(4, () -> helper.assertTrue(pig.getHealth() == 8.0F && VISUALS.equals(List.of(id + ":fate/injury")),
				"this loop's node came due, with the picture registered for its cause: " + VISUALS));
		helper.runAfterDelay(11, () -> {
			helper.assertTrue(pig.getHealth() == 6.0F, "what the loop before had fated later came due too: " + pig.getHealth());
			Ledger next = recording.cut();
			List<FateNode> injuries = nodes(next, id, FateKinds.INJURY);
			helper.assertTrue(injuries.size() == 2 && injuries.get(0).offset() == 2 && injuries.get(1).offset() == 9
					&& PRESS_ABILITY.equals(injuries.get(0).cause().ability()),
					"both are in the record of the loop they came due in, with their causes: " + injuries);
			helper.succeed();
		});
	}

	// A subject frozen in a time stop when his node is due: the node waits for his release, however long, then comes due.
	@GameTest(template = "empty", timeoutTicks = 60, batch = GameTestBatches.HELD_TIME_STOP_FATE_LEDGER)
	public static void aFrozenSubjectsNodeWaitsForHisRelease(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Pig pig = pig(helper, 2, 2);
		GameTestTimeStops.Held stop = GameTestTimeStops.hold(helper, new ChunkPos(scene.at(2, 2, 2)), 2, 200);
		LedgerSession[] fate = new LedgerSession[1];

		helper.runAfterDelay(1, () -> {
			helper.assertTrue(TimeStopState.shouldFreezeOnServer(pig), "Fixture: the stop holds the pig");
			fate[0] = apply(scene, ledger("frozen").injury(pig.getUUID(), 2, 5.0F, 10.0F, null).length(4).build(),
					ApplyRequest.plain());
		});
		helper.runAfterDelay(9, () -> {
			helper.assertTrue(pig.getHealth() == 10.0F && fate[0].summary().waiting() == 1 && fate[0].running(),
					"the node of a frozen subject waits, past the end of its span: " + fate[0].summary());
			stop.release();
		});
		helper.runAfterDelay(11, () -> {
			helper.assertTrue(pig.getHealth() == 5.0F && !fate[0].running(), "and comes due at his release: " + pig.getHealth());
			helper.succeed();
		});
	}

	// A player who is offline when his nodes are due gets them at his login, in order, while the span lasts.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "offline")
	public static void anOfflinePlayersNodesComeDueAtHisLogin(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		GameProfile profile = player.getGameProfile();
		UUID id = player.getUUID();
		CompoundTag effect = new CompoundTag();
		effect.putString("Effect", "minecraft:glowing");
		effect.putInt("Amplifier", 0);
		effect.putInt("Duration", 400);
		effect.putBoolean("Visible", true);
		effect.putBoolean("ShowIcon", true);
		Ledger ledger = ledger("offline").injury(id, 2, 12.0F, 20.0F, null).node(FateKinds.EFFECT_GAINED, id, 4, effect, null)
				.length(60).build();
		LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());

		helper.runAfterDelay(1, () -> scene.server.getPlayerList().remove(player));
		helper.runAfterDelay(8, () -> {
			helper.assertTrue(fate.summary().waiting() == 2 && fate.summary().applied() == 0 && fate.running(),
					"the nodes of a player who is offline wait for him: " + fate.summary());
			scene.login(profile);
		});
		helper.runAfterDelay(10, () -> {
			ServerPlayer now = scene.online(id);
			helper.assertTrue(now != null && now.getHealth() == 12.0F && now.hasEffect(MobEffects.GLOWING)
					&& fate.summary().applied() == 2, "both came due at his login: " + fate.summary());
			helper.succeed();
		});
	}

	// A player's items, wear, levels and equipment: what he used up is taken again as far as he has it, a drop is
	// dropped again, the wear is put on what he holds there now, an item put on is put on out of his own inventory.
	// Nothing is created and nothing is owed.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "player")
	public static void aPlayersItemsWearAndLevelsAreTakenAsFarAsHeHasThem(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		UUID id = player.getUUID();
		Inventory inventory = player.getInventory();
		inventory.setItem(0, new ItemStack(Items.BREAD, 5));
		inventory.setItem(1, new ItemStack(Items.ARROW, 4));
		inventory.setItem(5, new ItemStack(Items.IRON_HELMET));
		player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.DIAMOND_PICKAXE));
		player.giveExperienceLevels(10);
		// a scene's player has no connection that ticks him: his own tick is what tells of a change of equipment
		for (int tick = 0; tick < 4; tick++) {
			player.doTick();
		}
		LedgerRecording recording = record(scene, "player", null);
		int[] at = new int[1];

		helper.runAfterDelay(2, () -> {
			// eaten: the game tells of a use it finished, and only that is eaten again when it comes due
			EventHooks.onItemUseFinish(player, new ItemStack(Items.BREAD, 2), 0, ItemStack.EMPTY);
			inventory.getItem(0).shrink(2);
			inventory.setChanged();
			player.getItemBySlot(EquipmentSlot.OFFHAND).setDamageValue(7);
			player.giveExperienceLevels(-3);
		});
		helper.runAfterDelay(4, () -> {
			at[0] = recording.offset();
			player.setItemSlot(EquipmentSlot.HEAD, inventory.removeItemNoUpdate(5));
			player.doTick();
			player.drop(inventory.removeItem(1, 1), false);
		});
		helper.runAfterDelay(6, () -> {
			Ledger ledger = recording.cut();
			List<FateNode> used = nodes(ledger, id, FateKinds.ITEMS_USED);
			helper.assertTrue(used.size() == 2 && used.stream().anyMatch(node -> node.payload().getInt("Count") == 2
					&& "consumed".equals(node.payload().getString("How")) && node.payload().getCompound("Item").toString().contains("bread"))
					&& used.stream().anyMatch(node -> node.payload().getInt("Count") == 1
							&& "dropped".equals(node.payload().getString("How"))),
					"two breads used up and one arrow dropped: " + used);
			List<FateNode> wear = nodes(ledger, id, FateKinds.DURABILITY);
			helper.assertTrue(wear.size() == 1 && wear.get(0).payload().getInt("Damage") == 7
					&& "offhand".equals(wear.get(0).payload().getString("Role")), "the wear of what he holds: " + wear);
			List<FateNode> spent = nodes(ledger, id, FateKinds.EXPERIENCE_SPENT);
			helper.assertTrue(spent.size() == 1 && spent.get(0).payload().getInt("Levels") == 3, "three levels spent: " + spent);
			List<FateNode> equipment = nodes(ledger, id, FateKinds.EQUIPMENT);
			helper.assertTrue(equipment.size() == 1 && "put_on".equals(equipment.get(0).payload().getString("Change"))
					&& "head".equals(equipment.get(0).payload().getString("Slot")), "the helmet put on: " + equipment);

			// the new loop: he has less than he used up then, and the helmet is still in his pack
			inventory.clearContent();
			inventory.setItem(3, new ItemStack(Items.BREAD, 1));
			inventory.setItem(4, new ItemStack(Items.ARROW, 4));
			inventory.setItem(7, new ItemStack(Items.IRON_HELMET));
			player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.DIAMOND_PICKAXE));
			player.giveExperienceLevels(2 - player.experienceLevel);
			player.getFoodData().setFoodLevel(10);
			scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(scene.at(2, 2, 2)).inflate(8.0)).forEach(Entity::discard);
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 20, "every node has come due", () -> {
				helper.assertTrue(inventory.countItem(Items.BREAD) == 0 && player.getFoodData().getFoodLevel() == 15,
						"the one bread he has is taken and eaten, the second is not owed: " + inventory.countItem(Items.BREAD)
								+ ", food " + player.getFoodData().getFoodLevel());
				helper.assertTrue(player.experienceLevel == 0, "two of the three levels are taken, he has no more: "
						+ player.experienceLevel);
				helper.assertTrue(player.getItemBySlot(EquipmentSlot.OFFHAND).getDamageValue() == 7,
						"the wear is on the pickaxe he holds now");
				helper.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
						&& inventory.countItem(Items.IRON_HELMET) == 1,
						"the helmet is put on out of his pack, and there is still one: " + inventory.countItem(Items.IRON_HELMET));
				helper.assertTrue(inventory.countItem(Items.ARROW) == 3 && scene.itemsAround() == 1,
						"the arrow is dropped again: " + inventory.countItem(Items.ARROW) + " kept, " + scene.itemsAround()
								+ " on the ground");
				helper.succeed();
			});
		});
	}

	// Another mod's data on a player: the keys the record changed are set and nothing else of that data; a value that
	// changes at nearly every look is the player's own process and no node.
	@GameTest(template = "empty", timeoutTicks = 160, batch = BATCH + "mod_data")
	public static void anotherModsDataIsSetKeyByKeyAndAValueThatAlwaysChangesIsNoNode(GameTestHelper helper) {
		// the rule itself, on saved forms
		CompoundTag before = tag("{A:1,B:{C:2,D:3},L:[1,2],K:1}");
		CompoundTag after = tag("{A:1,B:{C:5,D:3},L:[1,2,3],E:\"x\"}");
		Set<String> removed = new java.util.LinkedHashSet<>();
		java.util.Map<String, Tag> set = ModDataDiff.changed(before, after, removed);
		CompoundTag payload = new CompoundTag();
		ModDataDiff.write(set, removed, payload);
		helper.assertTrue(set.size() == 3 && removed.size() == 1, "three keys changed and one went: " + set + " " + removed);
		Tag patched = ModDataDiff.patch(tag("{A:7,B:{C:2,D:9},L:[],K:4,Z:1}"), payload.getCompound("Set"),
				payload.getList("Removed", Tag.TAG_STRING));
		helper.assertTrue(tag("{A:7,B:{C:5,D:9},L:[1,2,3],E:\"x\",Z:1}").equals(patched),
				"only the changed keys are set, a nested one among its untouched neighbours: " + patched);

		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		UUID id = player.getUUID();
		String once = "jojo_ripples:stands_got_from_arrow";
		String busy = "jojo_ripples:time_stop_prev_no_ai";
		// the game test has only the core's own attachments: two plain ones stand for another mod's
		FateRuntime.setModDataFilterForTest(attachment -> attachment.equals(once) || attachment.equals(busy));
		scene.afterTest(() -> FateRuntime.setModDataFilterForTest(null));
		player.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 3);
		LedgerRecording recording = record(scene, "mod_data", null);
		boolean[] recordingSpan = { true };
		// a look comes every fifth tick: this value is another one at each
		helper.onEachTick(() -> {
			if (recordingSpan[0]) {
				player.setData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI, helper.getTick() % 2L == 0L);
			}
		});

		helper.runAfterDelay(12, () -> player.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 5));
		helper.runAfterDelay(90, () -> {
			recordingSpan[0] = false;
			Ledger ledger = recording.cut();
			List<FateNode> data = nodes(ledger, id, FateKinds.MOD_DATA);
			helper.assertTrue(data.size() == 1 && once.equals(data.get(0).payload().getString("Attachment"))
					&& IntTag.valueOf(5).equals(data.get(0).payload().getCompound("Set").get(ModDataDiff.encode(ModDataDiff.WHOLE))),
					"the value that changed once is one node; the one that changed at every look is none: " + data);
			player.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 9);
			player.setData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI, true);
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 30, "the node has come due", () -> {
				helper.assertTrue(player.getData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW) == 5,
						"the recorded value is set: " + player.getData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW));
				helper.assertTrue(player.getData(ModDataAttachmentTypes.TIME_STOP_PREV_NO_AI),
						"the value that is his own process is left to him");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 70, batch = BATCH + "mod_data_between_samples")
	public static void injuryDoesNotEraseAnAttachmentChangeBetweenSamples(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		player.setGameMode(GameType.SURVIVAL);
		String attachment = "jojo_ripples:stands_got_from_arrow";
		FateRuntime.setModDataFilterForTest(attachment::equals);
		scene.afterTest(() -> FateRuntime.setModDataFilterForTest(null));
		player.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 3);
		LedgerRecording recording = record(scene, "mod_data_between_samples", null);
		helper.runAfterDelay(8, () -> {
			player.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 5);
			scene.when(() -> recording.nodes() > 0, 10, "the first attachment sample", () -> {
				recording.restart();
				player.setData(ModDataAttachmentTypes.STANDS_GOT_FROM_ARROW, 9);
				LedgerSession fate = apply(scene, ledger("injury_between_samples")
						.injury(player.getUUID(), 2, 5.0F, 20.0F, null).build(), ApplyRequest.plain());
				scene.when(() -> !fate.running(), 15, "the intervening injury", () -> {
					helper.assertTrue(player.getHealth() == 5.0F, "Fixture: the injury did not apply");
					helper.runAfterDelay(6, () -> {
						List<FateNode> data = nodes(recording.cut(), player.getUUID(), FateKinds.MOD_DATA);
						helper.assertTrue(data.size() == 1 && IntTag.valueOf(9).equals(
								data.get(0).payload().getCompound("Set").get(ModDataDiff.encode(ModDataDiff.WHOLE))),
								"The injury erased a pending attachment change: " + data);
						helper.succeed();
					});
				});
			});
		});
	}

	private static CompoundTag tag(String text) {
		try {
			return net.minecraft.nbt.TagParser.parseTag(text);
		}
		catch (com.mojang.brigadier.exceptions.CommandSyntaxException exception) {
			throw new IllegalArgumentException(text, exception);
		}
	}

	// The clip of a moment: taken at a death and at a large injury only, of the 20 ticks before and the 5 after, a
	// player's with his profile. Those who remember are sent each such moment near them a lead before it comes due,
	// as a gold moment of the core's phantom pipeline, and nothing else.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "clips")
	public static void aMomentsClipIsTakenAtADeathAndALargeInjuryAndShownToTheOneWhoRemembers(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		Cow attacker = cow(helper, 2, 2);
		Pig small = pig(helper, 3, 3);
		Pig large = pig(helper, 3, 1);
		Pig killed = pig(helper, 1, 3);
		ServerPlayer player = scene.player(2.5, 2.0, 3.5);
		UUID playerId = player.getUUID();
		int largeEntityId = large.getId();
		LedgerRecording recording = record(scene, "clips", null);
		boolean[] moving = { true };
		// the tracker tells of an entity that moves
		helper.onEachTick(() -> {
			if (moving[0] && large.isAlive()) {
				large.setPos(large.getX() + 0.02, large.getY(), large.getZ());
			}
		});

		helper.runAfterDelay(8, () -> {
			hit(small, attacker, 1.0F);
			hit(large, attacker, 5.0F);
			player.hurt(level.damageSources().fellOutOfWorld(), 6.0F);
		});
		helper.runAfterDelay(10, () -> hit(killed, attacker, 100.0F));
		helper.runAfterDelay(18, () -> {
			moving[0] = false;
			Ledger ledger = recording.cut();
			FateNode smallInjury = nodes(ledger, small.getUUID(), FateKinds.INJURY).get(0);
			FateNode largeInjury = nodes(ledger, large.getUUID(), FateKinds.INJURY).get(0);
			FateNode death = nodes(ledger, killed.getUUID(), FateKinds.DEATH).get(0);
			FateNode playerInjury = nodes(ledger, playerId, FateKinds.INJURY).get(0);
			helper.assertTrue(smallInjury.clip() == null, "a small injury carries no clip");
			helper.assertTrue(largeInjury.clip() != null && death.clip() != null && playerInjury.clip() != null,
					"a large injury and a death carry one");
			FateClip clip = largeInjury.clip();
			helper.assertTrue(clip.complete() && clip.frames().stream().anyMatch(frame -> frame.pose() != null && frame.tick() < 0)
					&& clip.frames().stream().allMatch(frame -> frame.tick() >= -FateClip.TICKS_BEFORE
							&& frame.tick() <= FateClip.TICKS_AFTER),
					"it holds where the subject was in the 20 ticks before and the 5 after: " + clip.frames().size() + " frames");
			helper.assertTrue(clip.profile() == null && playerInjury.clip().profile() != null
					&& playerInjury.clip().profile().getName().equals(player.getGameProfile().getName()),
					"a player's clip carries his profile");
			helper.assertTrue(death.clip().data().stream().noneMatch(value -> value.value() instanceof Float health && health <= 0.0F),
					"a death's clip begins with the subject alive: " + death.clip().data());
			PhantomMoment moment = clip.moment(level.registryAccess());
			List<Packet<? super ClientGamePacketListener>> first = PacketBytes.decode(moment.tick(0), level.registryAccess());
			helper.assertTrue(first.get(0) instanceof ClientboundAddEntityPacket add && add.getId() == largeEntityId
					&& add.getType() == EntityType.PIG && moment.momentTick() == FateClip.TICKS_BEFORE
					&& moment.ticks().size() > FateClip.TICKS_BEFORE && moment.subject().equals(large.getUUID()),
					"as a phantom moment it begins with the subject's add packet under its recorded id, its node at tick 20: "
							+ moment.ticks().size() + " ticks");
			int moves = 0;
			for (int index = 0; index < moment.ticks().size(); index++) {
				for (Packet<?> packet : PacketBytes.decode(moment.tick(index), level.registryAccess())) {
					if (packet instanceof ClientboundTeleportEntityPacket teleport) {
						moves++;
						helper.assertTrue(teleport.getId() == largeEntityId, "every place is the subject's own: " + teleport.getId());
					}
				}
			}
			helper.assertTrue(moves > 0, "and where it moved comes tick by tick");

			scene.sentToPlayers.clear();
			LedgerSession fate = apply(scene, ledger, new ApplyRequest(Set.of(playerId), Set.of(), 3, null));
			scene.when(() -> !fate.running() || fate.offset() > ledger.length(), 40, "the moments have passed", () -> {
				List<String> shown = new ArrayList<>();
				for (Packet<?> packet : scene.sentToPlayers) {
					if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof PhantomMomentPayload sent) {
						shown.add(sent.moment().subject() + ":" + sent.leadTicks() + ":" + sent.look().getPath()
								+ (sent.moment().profile() != null ? ":profile" : ""));
					}
				}
				String gold = ":3:" + PhantomMoments.GOLD.getPath();
				helper.assertTrue(shown.contains(large.getUUID() + gold) && shown.contains(killed.getUUID() + gold)
						&& shown.contains(playerId + gold + ":profile"),
						"each moment with a clip is sent to the one who remembers, in gold, three ticks before it: " + shown);
				helper.assertTrue(shown.size() == 3 && fate.summary().shown() == 3,
						"and nothing else, the small injury not: " + shown);
				helper.assertTrue(withdrawals(scene).isEmpty(), "a moment that came is not taken back: " + withdrawals(scene));
				helper.succeed();
			});
		});
	}

	// The memory cap of the ledgers: over it the clips go first and no node gets one any more; still over it, the
	// recording stops, and the ledger it cuts says that it ends early.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "cap")
	public static void overTheCapTheClipsGoFirstThenTheRecordingStops(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		scene.afterTest(() -> HistorySettings.setFateCapForTest(null));
		Cow attacker = cow(helper, 2, 2);
		Pig first = pig(helper, 3, 3);
		Pig second = pig(helper, 3, 1);
		LedgerRecording recording = record(scene, "cap", null);

		helper.runAfterDelay(2, () -> hit(first, attacker, 5.0F));
		helper.runAfterDelay(9, () -> {
			helper.assertTrue(recording.detail() == LedgerRecording.Detail.FULL && recording.nodes() == 1,
					"Fixture: one node, with its clip");
			// one byte less than it holds: without its clip it fits again
			HistorySettings.setFateCapForTest(FateRuntime.of(scene.server).bytes() - 1L);
		});
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(recording.detail() == LedgerRecording.Detail.NO_CLIPS, "over the cap the clips go first: "
					+ recording.detail());
			hit(second, attacker, 5.0F);
			helper.assertTrue(recording.nodes() == 2, "and the recording goes on without them");
			HistorySettings.setFateCapForTest(1L);
		});
		helper.runAfterDelay(11, () -> {
			helper.assertTrue(recording.detail() == LedgerRecording.Detail.STOPPED, "still over the cap it stops: "
					+ recording.detail());
			hit(second, attacker, 1.0F);
			Ledger ledger = recording.cut();
			helper.assertTrue(ledger.nodes().size() == 2 && ledger.truncated()
					&& ledger.nodes().stream().allMatch(node -> node.clip() == null),
					"nothing more is recorded, no node has a clip, and the ledger says that it ends early: " + ledger.nodes().size());
			helper.succeed();
		});
	}

	// Bites the Dust's second way (owner, G6): the blast is settled at the press and nobody is hurt; the world goes back
	// by the chain, a plain rewind with no fate of its own; the settled results happen when the press's moment comes
	// round again, which is the landing's age after the rewind. One who was not there at the landing is spared, and
	// the recording opened at the landing takes what came due.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "press")
	public static void aSettledSetOfNodesCrossesAPlainRewindAndHappensAtItsMoment(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		Pig first = pig(helper, 2, 2);
		UUID hitId = first.getUUID();
		BLASTS.clear();
		VISUALS.clear();
		ChainSession chain = WorldHistory.openChain(scene.server, ChainRequest.of(JojoMod.resLoc("gametest_fate_press"), 6, 2)
				.withRange(WholeWorldRequest.Range.ALL_LOADED)).session();
		scene.track(chain);
		// the charge before the press: while a ledger records, the tracker tells the ledgers how everybody moves
		LedgerRecording charge = record(scene, "press_charge", null);
		LedgerRecording[] recording = new LedgerRecording[1];
		LedgerSession[] fate = new LedgerSession[1];
		UUID[] bornLater = new UUID[1];
		int[] age = new int[1];
		String[] failure = new String[1];
		helper.onEachTick(() -> {
			if (fate[0] == null && failure[0] == null && first.isAlive()) {
				first.setPos(first.getX() + 0.02, first.getY(), first.getZ());
			}
		});

		helper.runAfterDelay(8, () -> bornLater[0] = pig(helper, 3, 1).getUUID());
		helper.runAfterDelay(9, () -> {
			age[0] = chain.landingAge();
			helper.assertTrue(age[0] >= 6, "Fixture: the chain can rewind: " + age[0]);
			// the press: who is hit and how much is settled now, and happens at this moment of the next loop
			CompoundTag blast = new CompoundTag();
			blast.putInt("Power", 4);
			FateCause cause = FateCause.ofDamageType(ResourceLocation.withDefaultNamespace("explosion"), PRESS_ABILITY);
			Ledger settled = FateLedger.settled(scene.server, JojoMod.resLoc("gametest_fate_press"), List.of(
					SettledNode.injury(hitId, age[0], 3.0F, 10.0F, cause, true),
					SettledNode.death(bornLater[0], age[0], cause, true),
					SettledNode.scene(PRESS_BLAST, age[0], blast, cause)));
			charge.close();
			FateClip clip = nodes(settled, hitId, FateKinds.INJURY).get(0).clip();
			helper.assertTrue(clip != null && clip.complete() && clip.frames().stream().anyMatch(frame -> frame.pose() != null)
					&& clip.frames().stream().allMatch(frame -> frame.tick() <= 0),
					"a settled node's clip is the ticks before the press and none after");
			helper.assertTrue(first.getHealth() == 10.0F, "settled, not dealt");
			WorldHistory.runAtSafePoint(scene.server, () -> {
				RewindTransaction rewind = chain.prepareRewind(RewindRequest.EVERYTHING);
				if (!rewind.run()) {
					failure[0] = "the chain's rewind did not run: " + rewind.refusal();
					return;
				}
				WholeWorldSession landing = chain.takeLanding();
				if (landing == null) {
					failure[0] = "the chain handed over no landing";
					return;
				}
				scene.track(landing);
				// the bomb's later detonations go back to this landing: their record starts here
				recording[0] = record(scene, "press", landing);
				fate[0] = apply(scene, settled, ApplyRequest.plain());
			});
		});
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(failure[0] == null && fate[0] != null, String.valueOf(failure[0]));
			LivingEntity hit = (LivingEntity) level.getEntity(hitId);
			helper.assertTrue(hit.getHealth() == 10.0F && BLASTS.isEmpty() && level.getEntity(bornLater[0]) == null,
					"after the rewind nobody is hurt, and the one born after the landing is gone");
			scene.when(() -> fate[0].offset() == age[0], 30, "the press's moment comes round again", () -> {
				helper.assertTrue(hit.getHealth() == 10.0F && BLASTS.isEmpty(), "not before its moment");
				helper.runAfterDelay(2, () -> {
					helper.assertTrue(hit.getHealth() == 3.0F, "at its moment the settled injury happens: " + hit.getHealth());
					helper.assertTrue(BLASTS.equals(List.of("scene:4")),
							"and the blast itself, a node with no subject, with what was settled: " + BLASTS);
					helper.assertTrue(VISUALS.contains(hitId + ":fate/injury"), "with its cause's picture: " + VISUALS);
					LedgerSummary summary = fate[0].summary();
					helper.assertTrue(!fate[0].running() && summary.applied() == 2 && summary.voided() == 1,
							"the node of the one who was not there at the landing is void: " + summary);
					Ledger next = recording[0].cut();
					List<FateNode> again = nodes(next, hitId, FateKinds.INJURY);
					helper.assertTrue(again.size() == 1 && PRESS_ABILITY.equals(again.get(0).cause().ability())
							&& next.nodes().stream().anyMatch(node -> node.scene() && node.kind().equals(PRESS_BLAST)),
							"the recording opened at the landing took what came due: " + next.nodes());
					helper.succeed();
				});
			});
		});
	}

	// A recording keeps to its session's reach: creatures where the session reaches, players everywhere. It ends with
	// its session.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "reach")
	public static void aRecordingKeepsToItsSessionsReachAndEndsWithIt(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos far = new ChunkPos(GameTestChunkTickets.offGridCell(helper, 25));
		tickets.holdChunk(far);
		Cow attacker = cow(helper, 2, 2);
		Pig near = pig(helper, 3, 3);
		Pig farPig = EntityType.PIG.create(level);
		farPig.setPos(far.getBlockAt(8, helper.absolutePos(BlockPos.ZERO).getY() + 4, 8).getBottomCenter());
		farPig.setNoGravity(true);
		farPig.setNoAi(true);
		level.addFreshEntity(farPig);
		scene.afterTest(farPig::discard);
		ServerPlayer player = scene.player(2.5, 2.0, 3.5);
		WholeWorldSession[] session = new WholeWorldSession[1];
		LedgerRecording[] recording = new LedgerRecording[1];

		// a player's view follows him with the chunk map's next tick: the mark waits for it
		helper.runAfterDelay(2, () -> session[0] = scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_fate_reach"), null)
				.withRange(WholeWorldRequest.Range.NEAR_PLAYERS)));
		helper.runAfterDelay(3, () -> {
			recording[0] = record(scene, "reach", session[0]);
			hit(near, attacker, 3.0F);
			hit(farPig, attacker, 3.0F);
			player.hurt(level.damageSources().fellOutOfWorld(), 2.0F);
		});
		helper.runAfterDelay(4, () -> {
			Ledger ledger = recording[0].cut();
			helper.assertTrue(nodes(ledger, near.getUUID(), FateKinds.INJURY).size() == 1
					&& nodes(ledger, player.getUUID(), FateKinds.INJURY).size() == 1,
					"a creature in reach and a player are recorded: " + ledger.nodes());
			helper.assertTrue(nodes(ledger, farPig.getUUID(), FateKinds.INJURY).isEmpty() && farPig.getHealth() == 7.0F,
					"a creature out of the session's reach is not");
			// a cut recording waits for its rewind; when that does not come it is told to go on, and has lost nothing
			hit(near, attacker, 1.0F);
			recording[0].resume();
			hit(near, attacker, 1.0F);
			List<FateNode> injuries = nodes(recording[0].cut(), near.getUUID(), FateKinds.INJURY);
			helper.assertTrue(injuries.size() == 1 && injuries.get(0).payload().getFloat("Lost") == 4.0F,
					"a hit while it waited is no node, one after it went on joins what it had: " + injuries);
			session[0].close();
			helper.assertTrue(!recording[0].open(), "the recording ends with its session");
			helper.succeed();
		});
	}

	// Typed nodes: a Stand gained and an awakening, which the core writes itself, and a state an add-on writes for
	// its own kind. They come again at their moments with no conditions.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "stand")
	public static void aStandGainedAnAwakeningAndAnAddOnsStateComeAgainWithoutConditions(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Cow user = cow(helper, 2, 2);
		StandType theWorld = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
		StandPower power = PowerClass.STAND.attachGet(user);
		STATES.clear();
		LedgerRecording recording = record(scene, "stand", null);

		helper.runAfterDelay(1, () -> power.setStand(theWorld));
		helper.runAfterDelay(2, () -> {
			power.userStandAwakeningState.setStage(user, StandAwakening.AwakeningStage.PARTIALLY_AWAKENED);
			CompoundTag page = new CompoundTag();
			page.putInt("Page", 7);
			helper.assertTrue(FateLedger.node(scene.server, TYPED_STATE, user.getUUID(), page, FateCause.ofAbility(PRESS_ABILITY)),
					"an add-on's own node is taken by the recording");
		});
		helper.runAfterDelay(3, () -> {
			Ledger ledger = recording.cut();
			List<FateNode> change = nodes(ledger, user.getUUID(), FateKinds.STAND_CHANGE);
			helper.assertTrue(change.size() == 1 && change.get(0).payload().get("Stand").toString().contains("the_world")
					&& nodes(ledger, user.getUUID(), FateKinds.STAND_AWAKENING).size() == 1,
					"the Stand gained and the awakening are nodes: " + ledger.nodes());
			List<FateNode> state = nodes(ledger, user.getUUID(), TYPED_STATE);
			helper.assertTrue(state.size() == 1 && PRESS_ABILITY.equals(state.get(0).cause().ability()) && STATES.isEmpty(),
					"and so is the add-on's state, with its cause: " + state);
			// as after a rewind
			power.setStand(null);
			power.userStandAwakeningState.setStage(user, StandAwakening.AwakeningStage.FULL_CONTROL);
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 20, "both have come due", () -> {
				helper.assertTrue(power.getPowerType() == theWorld, "the Stand is his again");
				helper.assertTrue(power.userStandAwakeningState.stage == StandAwakening.AwakeningStage.PARTIALLY_AWAKENED,
						"and so is the stage of its awakening: " + power.userStandAwakeningState.stage);
				helper.assertTrue(STATES.equals(List.of(user.getUUID() + ":7")),
						"the add-on's handler got its node, once: " + STATES);
				helper.succeed();
			});
		});
	}

	// The owner, room #860: a Stand has one user, by whatever way it comes. Whoever has it by now keeps it.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "stand_taken")
	public static void aFatedStandThatSomebodyElseHasByNowDoesNotCome(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		scene.afterTest(GameTestStandUsers.counted(scene.server)::close);
		StandType theWorld = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
		StandType starPlatinum = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
		Cow user = cow(helper, 2, 2);
		StandPower power = PowerClass.STAND.attachGet(user);
		StandPower other = PowerClass.STAND.attachGet(pig(helper, 3, 3));
		power.setStand(starPlatinum);
		LedgerRecording recording = record(scene, "stand_taken", null);

		helper.runAfterDelay(1, () -> power.setStand(theWorld));
		helper.runAfterDelay(3, () -> {
			Ledger ledger = recording.cut();
			helper.assertTrue(nodes(ledger, user.getUUID(), FateKinds.STAND_CHANGE).size() == 1,
					"Setup: the Stand gained is no node: " + ledger.nodes());
			// as after a rewind, and another one has got it in the meantime
			power.setStand(starPlatinum);
			other.setStand(theWorld);
			helper.assertTrue(other.getPowerType() == theWorld, "Setup: the pig did not get the free Stand");
			LedgerSession fate = apply(scene, ledger, ApplyRequest.plain());
			scene.when(() -> !fate.running(), 20, "it has come due", () -> {
				helper.assertTrue(power.getPowerType() == starPlatinum && other.getPowerType() == theWorld,
						"The cow has " + power.getPowerType() + " and the pig " + other.getPowerType());
				helper.assertTrue(fate.summary().applied() == 0 && fate.summary().voided() == 1,
						"What did not happen counts as happened: " + fate.summary());
				helper.succeed();
			});
		});
	}

	// A creature's conversion comes again at its moment, and what befell the creature it became then befalls the one
	// it becomes now, which is another creature with another id.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "conversion")
	public static void aConversionComesAgainAndTheNewCreatureTakesTheOldOnesNodes(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerLevel level = scene.level;
		scene.floor(2);
		Cow attacker = cow(helper, 2, 2);
		Pig user = pig(helper, 3, 3);
		UUID pigId = user.getUUID();
		StandType theWorld = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("the_world"));
		PowerClass.STAND.attachGet(user).setStand(theWorld);
		WholeWorldSession session = scene.open("fate_conversion");
		LedgerRecording[] recording = new LedgerRecording[1];
		LedgerSession[] fate = new LedgerSession[1];
		UUID[] becameThen = new UUID[1];
		float[] healthThen = new float[1];
		int[] at = new int[1];
		String[] failure = new String[1];
		WorldHistory.runAtSafePoint(scene.server, () -> recording[0] = record(scene, "conversion", session));

		helper.runAfterDelay(2, () -> {
			at[0] = recording[0].offset();
			Pig pig = (Pig) level.getEntity(pigId);
			// as lightning does it
			ZombifiedPiglin piglin = pig.convertTo(EntityType.ZOMBIFIED_PIGLIN, false);
			EventHooks.onLivingConvert(pig, piglin);
			becameThen[0] = piglin.getUUID();
		});
		helper.runAfterDelay(4, () -> {
			LivingEntity piglin = (LivingEntity) level.getEntity(becameThen[0]);
			hit(piglin, attacker, 6.0F);
			healthThen[0] = piglin.getHealth();
		});
		helper.runAfterDelay(6, () -> {
			Ledger ledger = recording[0].cut();
			List<FateNode> conversion = nodes(ledger, pigId, FateKinds.CONVERSION);
			helper.assertTrue(conversion.size() == 1 && conversion.get(0).offset() == at[0]
					&& "minecraft:zombified_piglin".equals(conversion.get(0).payload().getString("To"))
					&& becameThen[0].equals(conversion.get(0).payload().getUUID("Outcome"))
					&& nodes(ledger, becameThen[0], FateKinds.INJURY).size() == 1 && healthThen[0] < 20.0F,
					"the conversion is a node that names what the creature became, whose injury is a node of its own: "
							+ ledger.nodes());
			helper.assertTrue(nodes(ledger, pigId, FateKinds.STAND_CHANGE).isEmpty()
					&& nodes(ledger, becameThen[0], FateKinds.STAND_CHANGE).isEmpty(),
					"its Stand goes on with it, which is neither a loss nor a gain: " + ledger.nodes());
			WorldHistory.runAtSafePoint(scene.server, () -> {
				RewindTransaction rewind = session.prepareRewind(RewindRequest.EVERYTHING);
				if (!rewind.run()) {
					failure[0] = "the rewind did not run: " + rewind.refusal();
					return;
				}
				fate[0] = apply(scene, ledger, ApplyRequest.plain());
			});
		});
		helper.runAfterDelay(7, () -> {
			helper.assertTrue(failure[0] == null && fate[0] != null, String.valueOf(failure[0]));
			helper.assertTrue(level.getEntity(pigId) instanceof Pig && level.getEntity(becameThen[0]) == null,
					"Fixture: the rewind put the pig back and took away what it had become");
			scene.when(() -> !fate[0].running(), 30, "both nodes have come due", () -> {
				List<ZombifiedPiglin> now = level.getEntitiesOfClass(ZombifiedPiglin.class, new AABB(scene.at(2, 2, 2)).inflate(6.0));
				helper.assertTrue(level.getEntity(pigId) == null && now.size() == 1 && !now.get(0).getUUID().equals(becameThen[0]),
						"at its moment the pig is converted again, into a new creature: " + now);
				helper.assertTrue(StandPower.getOptional(now.get(0)).map(StandPower::getPowerType).orElse(null) == theWorld,
						"and the pig's Stand is that one's");
				helper.assertTrue(now.get(0).getHealth() == healthThen[0] && fate[0].summary().applied() == 2,
						"and what befell the creature it became then befalls this one: " + now.get(0).getHealth() + " for "
								+ healthThen[0] + ", " + fate[0].summary());
				Ledger again = recording[0].cut();
				List<FateNode> conversion = nodes(again, pigId, FateKinds.CONVERSION);
				helper.assertTrue(conversion.size() == 1 && now.get(0).getUUID().equals(conversion.get(0).payload().getUUID("Outcome"))
						&& nodes(again, now.get(0).getUUID(), FateKinds.INJURY).size() == 1,
						"this loop's record names the creature of this loop: " + again.nodes());
				helper.succeed();
			});
		});
	}

	// A fate that is ended by a cause takes back the moments it sent: its viewer's phantoms go at once, with one call
	// for the whole session. A fate that sent nothing takes nothing back.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "withdraw_end")
	public static void theEndOfAFateTakesBackTheMomentsItSent(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Pig first = pig(helper, 3, 1);
		Pig second = pig(helper, 1, 3);
		ServerPlayer player = scene.player(2.5, 2.0, 3.5);
		FateCause cause = FateCause.ofDamageType(ResourceLocation.withDefaultNamespace("explosion"), PRESS_ABILITY);
		Ledger ledger = FateLedger.settled(scene.server, JojoMod.resLoc("gametest_fate_withdraw_end"), List.of(
				SettledNode.death(first.getUUID(), 30, cause, true), SettledNode.death(second.getUUID(), 40, cause, true)));
		scene.sentToPlayers.clear();
		LedgerSession fate = apply(scene, ledger, ApplyRequest.plain().rememberedBy(player.getUUID()));
		// its node has no clip, so it sends no moment
		LedgerSession silent = apply(scene, ledger("withdraw_none").death(first.getUUID(), 50, cause).build(),
				ApplyRequest.plain().rememberedBy(player.getUUID()));

		helper.runAfterDelay(3, () -> {
			List<PhantomMomentPayload> sent = moments(scene);
			helper.assertTrue(sent.size() == 2 && sent.stream().allMatch(moment -> moment.source().equals(fate.id()))
					&& !sent.get(0).id().equals(sent.get(1).id()),
					"Fixture: two moments were sent, each under its own id, with the session as their source: " + sent.size());
			helper.assertTrue(withdrawals(scene).isEmpty(), "nothing is taken back while the fate runs");
			silent.end(OVER);
			helper.assertTrue(withdrawals(scene).isEmpty(), "a fate that sent nothing takes nothing back");
			fate.end(JojoMod.resLoc("gametest_recall"));
			fate.end(JojoMod.resLoc("gametest_second_end"));
			List<PhantomWithdrawPayload> back = withdrawals(scene);
			helper.assertTrue(back.size() == 1 && back.get(0).bySource() && back.get(0).id().equals(fate.id()),
					"the end takes every moment of the session back from its viewer, once: " + back);
		});
		helper.runAfterDelay(6, () -> {
			helper.assertTrue(moments(scene).size() == 2 && withdrawals(scene).size() == 1 && first.isAlive(),
					"after the end nothing more is sent");
			helper.succeed();
		});
	}

	// A subject who dies for real before his node, and one who is taken out of the fate, have their moments taken back
	// at once, each by its id. The others' moments stay and their nodes come.
	@GameTest(template = "empty", timeoutTicks = 80, batch = BATCH + "withdraw_subject")
	public static void theMomentOfANodeThatWillNotComeIsTakenBack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Pig dies = pig(helper, 3, 1);
		Pig erased = pig(helper, 1, 3);
		Pig fated = pig(helper, 3, 3);
		ServerPlayer player = scene.player(2.5, 2.0, 2.5);
		FateCause cause = FateCause.ofDamageType(ResourceLocation.withDefaultNamespace("explosion"), PRESS_ABILITY);
		Ledger ledger = FateLedger.settled(scene.server, JojoMod.resLoc("gametest_fate_withdraw_subject"), List.of(
				SettledNode.death(dies.getUUID(), 30, cause, true), SettledNode.death(erased.getUUID(), 30, cause, true),
				SettledNode.death(fated.getUUID(), 30, cause, true)));
		scene.sentToPlayers.clear();
		LedgerSession fate = apply(scene, ledger, ApplyRequest.plain().rememberedBy(player.getUUID()));
		Map<UUID, UUID> idOf = new HashMap<>();

		helper.runAfterDelay(3, () -> {
			for (PhantomMomentPayload sent : moments(scene)) {
				idOf.put(sent.moment().subject(), sent.id());
			}
			helper.assertTrue(idOf.size() == 3 && withdrawals(scene).isEmpty(), "Fixture: three moments sent, none taken back: " + idOf);
			dies.hurt(scene.level.damageSources().generic(), 100.0F);
			List<PhantomWithdrawPayload> back = withdrawals(scene);
			helper.assertTrue(dies.isDeadOrDying() && back.size() == 1 && !back.get(0).bySource()
					&& back.get(0).id().equals(idOf.get(dies.getUUID())),
					"a real death takes the dead one's moment back at once, by its id: " + back);
			fate.exempt(erased.getUUID(), JojoMod.resLoc("gametest_erase"));
			back = withdrawals(scene);
			helper.assertTrue(back.size() == 2 && !back.get(1).bySource() && back.get(1).id().equals(idOf.get(erased.getUUID())),
					"and so does taking a subject out of the fate: " + back);
			scene.when(() -> !fate.running(), 45, "the fate has come due", () -> {
				LedgerSummary summary = fate.summary();
				helper.assertTrue(withdrawals(scene).size() == 2 && moments(scene).size() == 3,
						"the third one's moment is not taken back, and nothing is sent twice: " + withdrawals(scene));
				helper.assertTrue(fated.isDeadOrDying() && erased.isAlive() && summary.applied() == 1 && summary.voided() == 2,
						"his node comes, the other two are void: " + summary);
				helper.succeed();
			});
		});
	}
}
