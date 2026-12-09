package rotp.core.subsystems.time;

import java.lang.invoke.MethodType;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;

import rotp.core.core.JojoMod;
import rotp.core.gametest.SimulatedMover;

/**
 * How {@link ForeignMotion} tells another mod's motion of a player from the core's and vanilla's: the caller it finds
 * on a stack past what only hands a call on, the mods it counts as knowing the film, and what a push's second tick
 * makes up of the first.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ForeignMotionGameTests {
	private static final String BATCH = "foreign_motion_rules";
	private static final String SET = "setDeltaMovement";
	private static final double EXACT = 1.0E-12;
	// Above the structure and its neighbours, as the time-flow arenas stand.
	private static final BlockPos PROBE_AREA = new BlockPos(1, 12, 1);

	private ForeignMotionGameTests() {}

	/** A frame of a made-up stack: the class and method a caller would show. */
	private record Frame(Class<?> type, String name) implements StackWalker.StackFrame {
		@Override
		public String getClassName() {
			return type.getName();
		}

		@Override
		public String getMethodName() {
			return name;
		}

		@Override
		public Class<?> getDeclaringClass() {
			return type;
		}

		@Override
		public MethodType getMethodType() {
			return MethodType.methodType(void.class);
		}

		@Override
		public String getDescriptor() {
			return "()V";
		}

		@Override
		public int getByteCodeIndex() {
			return 0;
		}

		@Override
		public String getFileName() {
			return null;
		}

		@Override
		public int getLineNumber() {
			return -1;
		}

		@Override
		public boolean isNativeMethod() {
			return false;
		}

		@Override
		public StackTraceElement toStackTraceElement() {
			return new StackTraceElement(getClassName(), name, null, -1);
		}
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void foreignMotionFindsTheCallerPastWhatHandsTheCallOn(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		Frame core = new Frame(ForeignMotion.class, "set");
		Frame ownHandler = new Frame(Entity.class, "modify$zza000$jojo_ripples$foreignWrite");
		Frame target = new Frame(Entity.class, SET);
		Frame mover = new Frame(SimulatedMover.foreignClass(), "dash");
		Frame knockback = new Frame(LivingEntity.class, "knockback");
		Frame wrapped = new Frame(Entity.class, SET + "$mixinextras$wrapped$0");
		Frame bridge = new Frame(LivingEntity.class, "mixinextras$bridge$" + SET + "$3");
		Frame operation = new Frame(Operation.class, "call");
		Frame thread = new Frame(Thread.class, "run");

		expect(faults, "another mod's class", true, SET, core, ownHandler, target, mover, thread);
		expect(faults, "the core's class", false, SET, core, ownHandler, target,
				new Frame(TimeFlowPlayerActions.class, "sinkInFluid"), thread);
		expect(faults, "vanilla's method", false, SET, core, target, knockback);
		expect(faults, "vanilla's lambda", false, SET, core, target, new Frame(LivingEntity.class, "lambda$tick$0"));
		expect(faults, "a vanilla class of another place", false, SET, core, target,
				new Frame(TridentItem.class, "releaseUsing"));
		expect(faults, "the core's handler in a vanilla class", false, SET, core, target,
				new Frame(LivingEntity.class, "wrapOperation$zzb000$jojo_ripples$knockUpAtRate"));
		expect(faults, "another mod's handler that writes for itself", true, SET, core, target,
				new Frame(LivingEntity.class, "wrapOperation$zzb000$othermod$knockHarder"));
		expect(faults, "another mod's handler in a class of another place", true, SET, core, target,
				new Frame(TridentItem.class, "inject$zzc000$othermod$launch"));
		expect(faults, "the core's method merged into a vanilla class", false, SET, core, target,
				new Frame(Player.class, JojoMod.MOD_ID + "$liftFlight"));
		expect(faults, "a loaded mod's method merged into a vanilla class", true, SET, core, target,
				new Frame(Player.class, "neoforge$push"));
		expect(faults, "an overload that forwards", true, SET, core, target, new Frame(Entity.class, SET), mover);
		expect(faults, "another mod's wrapper of the method, from another mod", true, SET, core, ownHandler, wrapped,
				new Frame(Entity.class, "mixinextras$bridge$" + SET + "$1"), operation,
				new Frame(Entity.class, "wrapMethod$zzd000$othermod$hold"), target, mover);
		expect(faults, "another mod's wrapper of the method, from vanilla", false, SET, core, ownHandler, wrapped,
				new Frame(Entity.class, "mixinextras$bridge$" + SET + "$1"), operation,
				new Frame(Entity.class, "wrapMethod$zzd000$othermod$hold"), target, knockback);
		expect(faults, "another mod's wrapper of vanilla's call", false, SET, core, target, bridge, operation,
				new Frame(LivingEntity.class, "wrapOperation$zze000$othermod$knockHarder"), knockback);
		expect(faults, "two mods' wrappers of vanilla's call", false, SET, core, target, bridge, operation,
				new Frame(LivingEntity.class, "wrapOperation$zze000$othermod$knockHarder"), operation,
				new Frame(LivingEntity.class, "wrapOperation$zzf000$thirdmod$knockSofter"), knockback);
		expect(faults, "another mod's redirect of vanilla's call", false, SET, core, target,
				new Frame(LivingEntity.class, "redirect$zzg000$othermod$knock"), knockback);
		expect(faults, "a stack without the method", false, SET, core, mover, thread);
		expect(faults, "the push the method wraps", true, "push", core, new Frame(Entity.class, "push$mixinextras$wrapped$2"),
				new Frame(Entity.class, "mixinextras$bridge$push$5"), operation,
				new Frame(Entity.class, "wrapMethod$zzh000$othermod$hold"), new Frame(Entity.class, "push"), mover);
		// Who sent a player's connection a packet: the caller of its send, past the core's handler at the send's return.
		Frame sendHandler = new Frame(ServerCommonPacketListenerImpl.class, "localvar$zza000$jojo_ripples$sendWholeMotion");
		Frame send = new Frame(ServerCommonPacketListenerImpl.class, "send");
		expectSender(faults, "another mod's class sending a packet", true, core, sendHandler, send, mover, thread);
		expectSender(faults, "the core's class sending a packet", false, core, sendHandler, send,
				new Frame(TimeFlowPlayerActions.class, "updateMotionAttributes"), thread);
		expectSender(faults, "vanilla sending a packet", false, core, sendHandler, send,
				new Frame(ServerGamePacketListenerImpl.class, "teleport"));
		expectSender(faults, "another mod's handler sending from a vanilla class", true, core, sendHandler, send,
				new Frame(ServerGamePacketListenerImpl.class, "inject$zzc000$othermod$kick"));
		expectSender(faults, "a stack without the send", false, core, mover, thread);
		// Vanilla's methods that only hand a packet on to the players' connections: judged past them.
		Frame toAll = new Frame(PlayerList.class, "broadcastAll");
		expectSender(faults, "another mod's class sending to all players", true, core, sendHandler, send, toAll, mover,
				thread);
		expectSender(faults, "vanilla's entity sending to all players", false, core, sendHandler, send, toAll,
				new Frame(ServerEntity.class, "sendChanges"));
		expectSender(faults, "another mod's class sending through the entity tracker", true, core, sendHandler, send,
				new Frame(ChunkMap.TrackedEntity.class, "broadcastAndSend"), new Frame(ChunkMap.class, "broadcastAndSend"),
				new Frame(ServerChunkCache.class, "broadcastAndSend"), mover, thread);
		expectSender(faults, "vanilla's entity sending to itself", false, core, sendHandler, send,
				new Frame(ServerEntity.class, "broadcastAndSend"), new Frame(ServerEntity.class, "sendChanges"));
		expectSender(faults, "the player list sending of its own, called by another mod", false, core, sendHandler, send,
				new Frame(PlayerList.class, "placeNewPlayer"), mover);
		// Mixin's names: past 4096 mixins the mixin's part of a handler's uid runs to four letters, past the 4095th
		// handler of a name the method's part to four hex digits, and its hex digits run past 9.
		expect(faults, "another mod's handler of a mixin past the 4096th", true, SET, core, target,
				new Frame(LivingEntity.class, "handler$bfje000$othermod$minVelocity"));
		expect(faults, "another mod's handler with a method uid past 9", true, SET, core, target,
				new Frame(LivingEntity.class, "wrapOperation$zzb00a$othermod$knockHarder"));
		expect(faults, "another mod's handler with a method uid past 4095", true, SET, core, target,
				new Frame(LivingEntity.class, "inject$zzc1000$othermod$launch"));
		expect(faults, "the core's handler of a mixin past the 4096th", false, SET, core, target,
				new Frame(LivingEntity.class, "wrapOperation$bfjea0f$jojo_ripples$knockUpAtRate"));
		expect(faults, "another mod's handler under its whole mod id", true, SET, core, target,
				new Frame(LivingEntity.class, "inject$zzc000$a_mod_with_a_long_id$launch"));
		expect(faults, "a mixin handler of no mod", false, SET, core, target,
				new Frame(LivingEntity.class, "handler$zza000$minVelocity"));
		expect(faults, "another mod's lambda merged into a vanilla class", true, SET, core, target,
				new Frame(LivingEntity.class, "md1a2b3c$othermod$lambda$knock$0$1f"));
		expect(faults, "another mod's lambda of a session of letters", true, SET, core, target,
				new Frame(LivingEntity.class, "mdabcdef$othermod$lambda$knock$0$1f"));
		expect(faults, "the core's lambda merged into a vanilla class", false, SET, core, target,
				new Frame(LivingEntity.class, "md1a2b3c$" + JojoMod.MOD_ID + "$lambda$knock$0$1f"));
		expect(faults, "another mod's method renamed with its prefix kept", true, SET, core, target,
				new Frame(LivingEntity.class, "invokeKnock$othermod_$md$1a2b3c$0"));
		expect(faults, "the core's method renamed with its prefix kept", false, SET, core, target,
				new Frame(LivingEntity.class, "invokeKnock$" + JojoMod.MOD_ID + "_$md$1a2b3c$0"));
		// A name that reads two ways: a lambda's session of letters as a handler's kind, a mod id or a method name as a
		// uid. Only a mod that knows the film tells them apart on a stack, and the core's id never reads as a uid.
		expectMod(faults, "a lambda of a session of letters, of a mod whose id reads as a uid",
				"mdabcdef$arcade$lambda$knock$0$1f", "arcade");
		expectMod(faults, "the core's merged method, its name read as a uid", JojoMod.MOD_ID + "$facade$0",
				JojoMod.MOD_ID);
		helper.assertTrue(faults.isEmpty(), "Callers taken wrongly: " + faults);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void foreignMotionKnowsTheModsThatKnowTheFilm(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		IModInfo addon = mod("some_addon", "minecraft", JojoMod.MOD_ID);
		IModInfo other = mod("some_jetpack", "minecraft", "neoforge");
		IModInfo self = mod(JojoMod.MOD_ID, "minecraft", "neoforge");
		check(faults, "an add-on depends on the core", ForeignMotion.dependsOnCore(addon));
		check(faults, "another mod does not depend on the core", !ForeignMotion.dependsOnCore(other));
		List<IModFileInfo> files = List.of(file("addon.module", addon), file("jetpack.module", other),
				file("core.module", self, addon), file("shared.module", other, addon));
		check(faults, "an add-on's file knows the film", ForeignMotion.awareModule("addon.module", files));
		check(faults, "another mod's file does not", !ForeignMotion.awareModule("jetpack.module", files));
		check(faults, "the core's own file counts only its rotp packages, whatever it holds",
				!ForeignMotion.awareModule("core.module", files));
		check(faults, "a file with an add-on among its mods knows the film", ForeignMotion.awareModule("shared.module", files));
		check(faults, "a module of no mod does not", !ForeignMotion.awareModule("library.module", files));
		check(faults, "a class of no module does not", !ForeignMotion.awareModule(null, files));
		helper.assertTrue(faults.isEmpty(), "Mods taken wrongly: " + faults);
		helper.succeed();
	}

	/**
	 * A push's first tick at rate r pushes once: its second tick makes up what each later vanilla tick of the first
	 * would have left by its end, kept each vanilla tick as a glide, the air or the ground under the player keep it.
	 */
	@GameTest(template = "empty", batch = BATCH)
	public static void foreignMotionMakesUpAFirstTicksPushes(GameTestHelper helper) {
		List<String> faults = new ArrayList<>();
		double ground = (double) 0.6F * (double) 0.91F;
		for (double keep : new double[] { 0.99, (double) 0.91F, ground }) {
			for (int rate : new int[] { 2, 4, 20 }) {
				double expected = 0.0;
				for (int tick = 1; tick < rate; tick++) {
					expected += Math.pow(keep, tick);
				}
				near(faults, "the pushes missed at x" + rate + " keeping " + keep, ForeignMotion.missedPushes(keep, rate),
						expected);
			}
			double between = ForeignMotion.missedPushes(keep, 2.5F);
			check(faults, "a part of a tick misses a part of a push keeping " + keep,
					between > ForeignMotion.missedPushes(keep, 2.0F) && between < ForeignMotion.missedPushes(keep, 3.0F));
		}
		near(faults, "a push nothing slows", ForeignMotion.missedPushes(1.0, 4.0F), 3.0);
		near(faults, "a push in a fluid", ForeignMotion.missedPushes(0.0, 4.0F), 0.0);
		near(faults, "a push at vanilla's rate", ForeignMotion.missedPushes(0.91, 1.0F), 0.0);
		near(faults, "a push slower than vanilla", ForeignMotion.missedPushes(0.91, 0.5F), 0.0);

		ServerLevel level = helper.getLevel();
		BlockPos base = helper.absolutePos(PROBE_AREA);
		Map<BlockPos, BlockState> replaced = new LinkedHashMap<>();
		ServerPlayer probe = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "fm-keep-probe"),
				ClientInformation.createDefault());
		try {
			place(helper, replaced, base, Blocks.STONE);
			place(helper, replaced, base.east(2), Blocks.ICE);
			place(helper, replaced, base.south(2).above(), Blocks.WATER);
			stand(probe, Vec3.atBottomCenterOf(base.above()), true);
			near(faults, "on stone", ForeignMotion.horizontalKeep(probe), ground);
			stand(probe, Vec3.atBottomCenterOf(base.east(2).above()), true);
			near(faults, "on ice", ForeignMotion.horizontalKeep(probe), (double) 0.98F * (double) 0.91F);
			stand(probe, Vec3.atBottomCenterOf(base.above(3)), false);
			near(faults, "in the air", ForeignMotion.horizontalKeep(probe), (double) 0.91F);
			stand(probe, Vec3.atBottomCenterOf(base.south(2).above()), false);
			probe.updateFluidHeightAndDoFluidPushing();
			check(faults, "Fixture: the probe is not in the water", MotionTimeScale.usesFluidTravel(probe, true));
			near(faults, "in water", ForeignMotion.horizontalKeep(probe), 0.0);
			stand(probe, Vec3.atBottomCenterOf(base.above(3)), false);
			probe.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
			probe.startFallFlying();
			check(faults, "Fixture: the probe does not glide", probe.isFallFlying());
			near(faults, "in a glide", ForeignMotion.horizontalKeep(probe), 0.99);
		}
		finally {
			probe.discard();
			List<Map.Entry<BlockPos, BlockState>> back = new ArrayList<>(replaced.entrySet());
			for (int i = back.size() - 1; i >= 0; i--) {
				level.setBlock(back.get(i).getKey(), back.get(i).getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE
						| Block.UPDATE_SUPPRESS_DROPS);
			}
		}
		helper.assertTrue(faults.isEmpty(), "Made up wrongly: " + faults);
		helper.succeed();
	}

	private static void expect(List<String> faults, String caller, boolean foreign, String method, Frame... frames) {
		if (ForeignMotion.foreignCaller(Stream.of(frames), method) != foreign) {
			faults.add(caller + (foreign ? " was not taken for another mod's" : " was taken for another mod's"));
		}
	}

	private static void expectSender(List<String> faults, String caller, boolean foreign, Frame... frames) {
		if (ForeignMotion.foreignSender(Stream.of(frames)) != foreign) {
			faults.add(caller + (foreign ? " was not taken for another mod's" : " was taken for another mod's"));
		}
	}

	private static void expectMod(List<String> faults, String what, String name, String mod) {
		String read = ForeignMotion.handlerMod(name);
		if (!mod.equals(read)) {
			faults.add(what + " was read as " + read + ", not " + mod);
		}
	}

	private static void check(List<String> faults, String what, boolean holds) {
		if (!holds) {
			faults.add(what);
		}
	}

	private static void near(List<String> faults, String what, double actual, double expected) {
		if (!(Math.abs(actual - expected) <= EXACT)) {
			faults.add(what + ": " + actual + ", expected " + expected);
		}
	}

	private static void place(GameTestHelper helper, Map<BlockPos, BlockState> replaced, BlockPos at, Block block) {
		BlockState before = helper.getLevel().getBlockState(at);
		helper.assertTrue(before.isAir(), "Fixture: the probe would overwrite " + before + " at " + at);
		replaced.putIfAbsent(at, before);
		helper.getLevel().setBlock(at, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE
				| Block.UPDATE_SUPPRESS_DROPS);
	}

	private static void stand(ServerPlayer probe, Vec3 at, boolean grounded) {
		probe.stopFallFlying();
		probe.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
		probe.setOnGround(grounded);
	}

	private static IModInfo mod(String id, String... dependencies) {
		List<IModInfo.ModVersion> versions = new ArrayList<>();
		for (String dependency : dependencies) {
			versions.add(stub(IModInfo.ModVersion.class, Map.of("getModId", dependency)));
		}
		return stub(IModInfo.class, Map.of("getModId", id, "getDependencies", versions));
	}

	private static IModFileInfo file(String module, IModInfo... mods) {
		return stub(IModFileInfo.class, Map.of("moduleName", module, "getMods", List.of(mods)));
	}

	// An interface answering only the methods named, as the parts of a mod list the rules read
	private static <T> T stub(Class<T> type, Map<String, Object> answers) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, (proxy, method, args) -> {
			Object answer = answers.get(method.getName());
			if (answer != null) {
				return answer;
			}
			return switch (method.getName()) {
				case "toString" -> type.getSimpleName() + answers;
				case "hashCode" -> System.identityHashCode(proxy);
				case "equals" -> proxy == args[0];
				default -> throw new UnsupportedOperationException(type.getSimpleName() + "." + method.getName());
			};
		}));
	}
}
