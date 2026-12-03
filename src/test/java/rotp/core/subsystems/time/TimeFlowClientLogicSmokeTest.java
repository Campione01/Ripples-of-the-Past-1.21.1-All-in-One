package rotp.core.subsystems.time;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import rotp.core.gametest.TimeFlowPlaybackSimulation;

/**
 * ADDENDUM-62, the client's side of time-flow fields. What a client draws of a field player's item use and how it plays
 * back a field vehicle's poses is plain arithmetic, checked here without the game; the client classes that call it
 * cannot run without one, so their bindings are read from the sources.
 */
public final class TimeFlowClientLogicSmokeTest {
	private TimeFlowClientLogicSmokeTest() {}

	public static void main(String[] args) {
		drawnItemUseRunsOnThroughRateChanges();
		playbackKeepsAnEvenPace();
		breakPausePassesAtTheRate();
		entityClockTakesTheServersSteps();
		clientClassesAreBound();
		System.out.println("Time-flow client arithmetic and bindings hold.");
	}

	// LivingEntityTimeFlowItemUseMixin's count, and what the first-person hand draws of it between two ticks
	private static void drawnItemUseRunsOnThroughRateChanges() {
		float[] rates = { 0.5F, 0.5F, 4.0F, 1.0F / 40.0F, 1.0F / 40.0F, 1.0F, 1.0F, 0.3F, 0.3F, 8.0F, 2.5F, 1.0F, 0.125F };
		int useTicks = 0;
		double fraction = 0.0;
		double drawn = 0.0;
		double total = 0.0;
		for (float rate : rates) {
			if (rate != 1.0F) {
				double elapsed = fraction + rate;
				int steps = (int) elapsed;
				fraction = elapsed - steps;
				useTicks += steps;
			}
			else {
				useTicks++;
			}
			total += rate;
			double first = TimeFlowProgress.drawnUseTicks(useTicks, TimeFlowProgress.usePartialTick(fraction, rate, 0.0F));
			double last = TimeFlowProgress.drawnUseTicks(useTicks, TimeFlowProgress.usePartialTick(fraction, rate, 1.0F));
			require(Math.abs(first - drawn) < 1.0E-4, "the frames after a tick at " + rate + " start at " + first
					+ ", the ones before it ended at " + drawn);
			require(Math.abs(last - total) < 1.0E-4, "the frames after a tick at " + rate + " end at " + last
					+ " of " + total + " use ticks");
			double middle = TimeFlowProgress.drawnUseTicks(useTicks, TimeFlowProgress.usePartialTick(fraction, rate, 0.5F));
			require(Math.abs(middle - (first + last) / 2.0) < 1.0E-4, "the frames of a tick at " + rate + " are uneven");
			drawn = last;
		}
		require(TimeFlowProgress.usePartialTick(0.0, 1.0F, 0.25F) == 0.25F, "at rate 1 a frame is vanilla's");
	}

	private static void playbackKeepsAnEvenPace() {
		require(TimeFlowPlayback.poseInterval(1.0F) == 1 && TimeFlowPlayback.poseInterval(0.2F) == 5
				&& TimeFlowPlayback.poseInterval(1.0F / 40.0F) == 40, "the ticks between two poses");
		require(TimeFlowPlayback.lerpSteps(8.0F, true) == 2 && TimeFlowPlayback.lerpSteps(8.0F, false) == 3
				&& TimeFlowPlayback.lerpSteps(0.125F, true) == 9 && TimeFlowPlayback.lerpSteps(0.125F, false) == 10,
				"the steps a pose is approached over");
		require(TimeFlowPlayback.isFieldRate(1.0F / 40.0F) && TimeFlowPlayback.isFieldRate(64.0F)
				&& !TimeFlowPlayback.isFieldRate(0.02F) && !TimeFlowPlayback.isFieldRate(Float.NaN), "the rates a field has");
		String fault = TimeFlowPlaybackSimulation.check();
		require(fault == null, String.valueOf(fault));
		// With a step less the vehicle stops whenever a pose comes late: the slack is what the steps are for.
		TimeFlowPlaybackSimulation.Pace tight = TimeFlowPlaybackSimulation.run(1.0F, true, 400, 3, -1);
		require(tight.stalls() > 0, "Fixture: one step fewer should stall on a late pose: " + tight);
	}

	// MultiPlayerGameModeTimeFlowMixin's count of the pause between two blocks
	private static void breakPausePassesAtTheRate() {
		String fault = TimeFlowPlaybackSimulation.breakPauseFault();
		require(fault == null, String.valueOf(fault));
		require(TimeFlowPlaybackSimulation.breakPauseTicks(5, 1.0F) == 5 && TimeFlowPlaybackSimulation.breakPauseTicks(5, 4.0F) == 2
				&& TimeFlowPlaybackSimulation.breakPauseTicks(5, 0.25F) == 20, "the pause between two blocks at 1, 4 and a quarter");
	}

	// ClientEntityTimeFlow's clock for an entity whose whole ticks the server runs at a rate
	private static void entityClockTakesTheServersSteps() {
		String fault = TimeFlowPlaybackSimulation.entityClockFault();
		require(fault == null, String.valueOf(fault));
		TimeFlowEntityClock clock = new TimeFlowEntityClock(0.25F, 3, 100, 0.0F);
		require(clock.steps(3, 101) == 1 && clock.steps(3, 102) == 0, "a step is taken once");
		clock.stepped(3, 101);
		require(clock.partialTick(103, 0.0F) == 0.5F && clock.partialTick(105, 0.0F) == 1.0F,
				"a quarter-rate step is drawn over four ticks");
	}

	private static void clientClassesAreBound() {
		String vehicles = compact(source("client/timeflow/ClientVehicleTimeFlow.java"));
		require(vehicles.contains("TimeFlowPlayback.lerpSteps(RATES.get(packet.entityId()),drivenByLocalPlayer(vehicle))"),
				"a pose is approached over the playback's steps for its rate and driver");
		require(vehicles.contains("if(current!=level){level=current;RATES.clear();HANDOFFS.clear();}"),
				"another level starts with no vehicle");
		require(vehicles.contains("publicstaticvoidonLoggingOut(ClientPlayerNetworkEvent.LoggingOutevent){level=null;"
				+ "RATES.clear();HANDOFFS.clear();TimeFlowPlayerActions.forgetSyncedRates();}"), "leaving the server forgets all");
		require(vehicles.contains("RATES.remove(event.getEntity().getId());HANDOFFS.remove(event.getEntity().getId());"),
				"a vehicle that leaves the level is forgotten");

		String boat = compact(source("mixin/client/timeflow/BoatTimeFlowPlaybackMixin.java"));
		require(boat.contains("@WrapOperation(method={\"tick\",\"tickLerp\"}") && boat.contains("require=2")
				&& boat.contains("return!ClientVehicleTimeFlow.isServerDriven(boat)&&original.call(boat);"),
				"a field boat leaves its motion and its interpolation to the server");
		require(boat.contains("deltaRotation=Mth.wrapDegrees(boat.getYRot()-yaw);"), "its rider turns with its shown yaw");
		require(boat.contains("boat.setPos(handoff.x(),handoff.y(),handoff.z());")
				&& boat.contains("boat.setDeltaMovement(handoff.vx(),handoff.vy(),handoff.vz());")
				&& boat.contains("deltaRotation=handoff.turnVelocity();"), "the hand-back sets pose, velocity and turn");

		String listener = compact(source("mixin/client/timeflow/ClientPacketListenerTimeFlowVehicleMixin.java"));
		require(listener.contains("minecraft.isSameThread()&&minecraft.player!=null&&ClientVehicleTimeFlow.isServerDriven("
				+ "minecraft.player.getRootVehicle())"), "the vanilla vehicle pose is dropped only for a field boat");
		String player = compact(source("mixin/client/timeflow/LocalPlayerTimeFlowVehicleMixin.java"));
		require(player.contains("return!ClientVehicleTimeFlow.isServerDriven(vehicle)&&original.call(vehicle);"),
				"a field boat's driver sends no boat pose");
		String hand = compact(source("mixin/client/timeflow/ItemInHandRendererTimeFlowMixin.java"));
		require(hand.contains("method=\"renderArmWithItem\"") && hand.contains("isUsingItem()Z") && hand.contains("require=2")
				&& hand.contains("((TimeFlowItemUse)player).jojo_ripples$itemUsePartialTick(partialTicks)"),
				"the first-person hand draws the use at the entity's rate");

		String mining = compact(source("mixin/client/timeflow/MultiPlayerGameModeTimeFlowMixin.java"));
		require(mining.contains("@Inject(method=\"continueDestroyBlock\",at=@At(\"HEAD\"),require=1)")
				&& mining.contains("floatrate=destroyDelay>0&&minecraft.player!=null"
						+ "?TimeFlowPlayerActions.actionRate(minecraft.player):1.0F;")
				&& mining.contains("doubleelapsed=jojo_ripples$breakPauseFraction+rate;intsteps=(int)elapsed;"
						+ "jojo_ripples$breakPauseFraction=elapsed-steps;"
						+ "destroyDelay=TimeFlowProgress.pauseBeforeVanillaStep(destroyDelay,steps);"),
				"the pause between two blocks passes at the player's action rate");

		String entities = compact(source("client/timeflow/ClientEntityTimeFlow.java"));
		for (String bound : new String[] {
				"returnlevel.getGameTime()+(level.dimension()==Level.OVERWORLD?1L:0L);",
				"intsteps=clock.steps(index,tick);if(steps<=0){returnfalse;}clock.stepped(index,tick);",
				"if(steps>1&&simulatesItsMotion(entity)){repeating=entity;repeats=steps-1;}",
				"entity.setOldPosAndRot();entity.tickCount++;",
				"entity.xOld=x;entity.yOld=y;entity.zOld=z;",
				"if(CLOCKS.isEmpty()||entity.isPassenger()||entity.isVehicle()||level==null||entity.level()!=level||TimeStopState.shouldFreezeClientEntity(entity)){returnpartialTick;}",
				"returnclock==null?partialTick:clock.partialTick(tick,partialTick);",
				"if(current!=level){level=current;CLOCKS.clear();repeating=null;}",
				"publicstaticvoidonLoggingOut(ClientPlayerNetworkEvent.LoggingOutevent){level=null;CLOCKS.clear();repeating=null;}",
				"if(event.getLevel().isClientSide()&&!CLOCKS.isEmpty()){CLOCKS.remove(event.getEntity().getId());}",
				"carryOnFrom(entity,clock==null?partialTick:clock.partialTick(tick,partialTick));",
		}) {
			require(entities.contains(bound), "ClientEntityTimeFlow no longer reads: " + bound);
		}
		String held = compact(source("mixin/client/timestop/ClientLevelTimeStopTickMixin.java"));
		require(held.contains("if(TimeStopState.shouldFreezeClientEntity(entity)||!ClientEntityTimeFlow.beginTick(entity)){ci.cancel();}"),
				"an entity waits for its rate after stopped time");
		String ticked = compact(source("mixin/client/timeflow/ClientLevelTimeFlowMixin.java"));
		require(ticked.contains("@Inject(method=\"tickEntities\",at=@At(\"HEAD\"),require=1)")
				&& ticked.contains("ClientEntityTimeFlow.beginLevelTick((ClientLevel)(Object)this);")
				&& ticked.contains("@Inject(method=\"tickNonPassenger\",at=@At(\"TAIL\"),require=1)")
				&& ticked.contains("ClientEntityTimeFlow.endTick(entity);"), "the client level counts its ticks and runs the further ones");
		String drawnAt = compact(source("mixin/client/timeflow/LevelRendererTimeFlowMixin.java"));
		require(drawnAt.contains("@ModifyVariable(method=\"renderEntity\",at=@At(\"HEAD\"),argsOnly=true,ordinal=0,require=1)")
				&& drawnAt.contains("returnClientEntityTimeFlow.partialTick(entity,partialTick);"),
				"an entity is drawn with the partial tick of its rate");

		String mixins = compact(resource("jojo_ripples.mixins.json"));
		for (String mixin : new String[] { "BoatTimeFlowPlaybackMixin", "MinecartTimeFlowPlaybackMixin",
				"ClientPacketListenerTimeFlowVehicleMixin", "LocalPlayerTimeFlowVehicleMixin", "ItemInHandRendererTimeFlowMixin",
				"MultiPlayerGameModeTimeFlowMixin", "ClientLevelTimeFlowMixin", "LevelRendererTimeFlowMixin" }) {
			String entry = "\"client.timeflow." + mixin + "\"";
			require(mixins.indexOf(entry) > mixins.indexOf("\"client\":["), mixin + " is a client mixin");
		}
		String rates = compact(source("api/time/TimeFlowFields.java"));
		require(rates.contains("return!SERVERS.isEmpty()||TimeFlowPlayerActions.syncedRatesSeen();"),
				"a synced rate makes the rates worth asking on a client that has no field of its own");
		String packets = compact(source("PacketsRegister.java"));
		require(packets.contains("TrTimeFlowVehiclePacket.Handler(JojoMod.resLoc(\"timeflow_vehicle\"))")
				&& packets.contains("TrTimeFlowVehiclePosePacket.Handler(JojoMod.resLoc(\"timeflow_vehicle_pose\"))")
				&& packets.contains("TrTimeFlowEntityPacket.Handler(JojoMod.resLoc(\"timeflow_entity\"))"),
				"the vehicle and entity packets are registered");
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(String file) {
		return read(Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file));
	}

	private static String resource(String file) {
		return read(Path.of(System.getProperty("user.dir")).resolve("src/main/resources").resolve(file));
	}

	private static String read(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("TimeFlowClientLogicSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("TimeFlowClientLogicSmokeTest: " + message);
		}
	}
}
