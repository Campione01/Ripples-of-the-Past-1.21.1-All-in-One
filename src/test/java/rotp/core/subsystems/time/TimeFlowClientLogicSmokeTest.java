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
		ownPlayerMotionIsBound();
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
		require(TimeFlowPlayback.entrySteps(0.25F) == 9 && TimeFlowPlayback.entrySteps(0.5F) == 5
				&& TimeFlowPlayback.handBackSteps(5) == 3 && TimeFlowPlayback.handBackSteps(1) == 1
				&& TimeFlowPlayback.handBackSteps(0) == 0, "the ticks a boat glides over when taken over and handed back");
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
		require(vehicles.contains("if(!played&&packet.rate()<1.0F&&level.getEntity(id)instanceofBoatboat&&drivenByLocalPlayer(boat)")
				&& vehicles.contains("boat.getYRot(),boat.getXRot(),TimeFlowPlayback.entrySteps(packet.rate()));"),
				"a boat a slow field takes over from its driver glides on until its first pose");
		require(vehicles.contains("target.jojo_ripples$glideOn(boat.getX()+motion.x,boat.getY()+motion.y,boat.getZ()+motion.z,")
				&& vehicles.contains("booleancovered=target.jojo_ripples$coversNextPose();if(packet.relocated()){")
				&& vehicles.contains("if(covered){"),
				"the pose of the moment a slow field took the boat over does not stop its glide");
		require(vehicles.contains("(playsBack(vehicle)||isHandedBack(vehicle))&&drivenByLocalPlayer(vehicle);")
				&& vehicles.contains("publicstaticvoidhandoffTaken(Boatboat){HANDOFFS.remove(boat.getId());}"),
				"a boat stays the server's until it has taken up what was handed back");

		String boat = compact(source("mixin/client/timeflow/BoatTimeFlowPlaybackMixin.java"));
		require(boat.contains("@WrapOperation(method={\"tick\",\"tickLerp\"}") && boat.contains("require=2")
				&& boat.contains("return!ClientVehicleTimeFlow.isServerDriven(boat)&&original.call(boat);"),
				"a field boat leaves its motion and its interpolation to the server");
		require(boat.contains("deltaRotation=Mth.wrapDegrees(boat.getYRot()-yaw);"), "its rider turns with its shown yaw");
		require(boat.contains("boat.setPos(handoff.x(),handoff.y(),handoff.z());")
				&& boat.contains("boat.setDeltaMovement(handoff.vx(),handoff.vy(),handoff.vz());")
				&& boat.contains("deltaRotation=handoff.turnVelocity();"), "the hand-back sets pose, velocity and turn");
		require(boat.contains("jojo_ripples$lerpToward(handoff.x(),handoff.y(),handoff.z(),handoff.yRot(),boat.getXRot(),"
				+ "TimeFlowPlayback.handBackSteps(lerpSteps));")
				&& boat.contains("if(lerpSteps<=0){jojo_ripples$handingBack=false;ClientVehicleTimeFlow.handoffTaken(boat);"
						+ "jojo_ripples$takeUpMotion(boat,handoff);}"),
				"a handed-back boat covers what its playback had left before it moves itself");
		require(boat.contains("booleancovered=jojo_ripples$glidingOn;jojo_ripples$glidingOn=false;returncovered;")
				&& boat.contains("jojo_ripples$lerpToward(x,y,z,yRot,xRot,steps);jojo_ripples$glidingOn=true;"),
				"a boat that glides on says so once");

		String listener = compact(source("mixin/client/timeflow/ClientPacketListenerTimeFlowVehicleMixin.java"));
		require(listener.contains("minecraft.isSameThread()&&minecraft.player!=null&&ClientVehicleTimeFlow.isServerDriven("
				+ "minecraft.player.getRootVehicle())"), "the vanilla vehicle pose is dropped only for a field boat");
		String player = compact(source("mixin/client/timeflow/LocalPlayerTimeFlowVehicleMixin.java"));
		require(player.contains("return!ClientVehicleTimeFlow.isServerDriven(vehicle)&&original.call(vehicle);"),
				"a field boat's driver sends no boat pose");
		String hand = compact(source("mixin/client/timeflow/ItemInHandRendererTimeFlowMixin.java"));
		require(hand.contains("method=\"renderArmWithItem\"") && hand.contains("isUsingItem()Z") && hand.contains("require=2")
				&& hand.contains("((TimeFlowItemUse)player).jojo_ripples$itemUsePartialTick(ClientUtil.ownPartialTick(player,partialTicks))"),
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
				"index=STEP_INDEX.next(sentTime(ticking),frameTicks,lostTicks);lostTicks=0;",
				"frameTicks=Math.min(10,timerTicks);lostTicks=Math.max(0,timerTicks-10);",
				"longupcoming=STEP_INDEX.upcoming(sentTime(level));",
				"privatestaticlongsentTime(ClientLevellevel){returnTimeFlowStepIndex.sentTime(level.getGameTime(),"
						+ "level.dimension()==Level.OVERWORLD);}",
				"if(packet.fresh()&&entity!=null&&simulatesItsMotion(entity)){clock.holdUntilPlaced();}",
				"booleanslowingFromNormal=clock==null&&!packet.fresh()&&packet.rate()<1.0F;",
				"if(slowingFromNormal&&entity!=null&&!entity.isPassenger()&&!entity.isVehicle()&&simulatesItsMotion(entity)){"
						+ "entry=newTimeFlowSlowEntry(entity,clock,tick);}",
				"returnpaced!=null&&paced.entry()!=null&&paced.entry().keepPrediction(entity,x,y,z,onGround,tick);",
				"if(teleport&&paced.entry()!=null){paced.entry().relocated();}paced.clock().placed();",
				"intsteps=clock.steps(index,tick);if(steps<=0){returnfalse;}clock.stepped(index,tick);",
				"if(steps>1&&TimeFlowEntitySync.tickedInFullByClients(entity)){repeating=entity;repeats=steps-1;}",
				"entity.setOldPosAndRot();entity.tickCount++;",
				"entity.xOld=x;entity.yOld=y;entity.zOld=z;entity.xo=x;entity.yo=y;entity.zo=z;",
				"if(CLOCKS.isEmpty()||entity.isPassenger()||entity.isVehicle()||level==null||entity.level()!=level||TimeStopState.shouldFreezeClientEntity(entity)){returnpartialTick;}",
				"returnclock==null?partialTick:clock.partialTick(tick,partialTick);",
				"if(current!=level){level=current;CLOCKS.clear();repeating=null;STEP_INDEX.forget();}",
				"publicstaticvoidonLoggingOut(ClientPlayerNetworkEvent.LoggingOutevent){level=null;CLOCKS.clear();repeating=null;STEP_INDEX.forget();}",
				"if(event.getLevel().isClientSide())PersonalTime.syncClientRate(event.getEntity(),1.0F);",
				"if(event.getLevel().isClientSide()&&!CLOCKS.isEmpty()){CLOCKS.remove(event.getEntity().getId());}",
				"floatshown=clock==null?partialTick:clock.partialTick(tick,partialTick);",
				"carryOnFrom(entity,shown);",
		}) {
			require(entities.contains(bound), "ClientEntityTimeFlow no longer reads: " + bound);
		}
		String held = compact(source("mixin/client/timestop/ClientLevelTimeStopTickMixin.java"));
		require(held.contains("if(TimeStopState.shouldFreezeClientEntity(entity)){if(jojo_ripples$carriesOneWhoMoves(entity)){")
				&& held.contains("tickPassenger(entity,passenger);}ci.cancel();}elseif(!ClientEntityTimeFlow.beginTick(entity)){ci.cancel();}"),
				"an entity waits for its rate after stopped time");
		require(held.contains("if(TimeStopState.shouldFreezeClientEntity(passenger)){jojo_ripples$endLastStep(passenger);")
				&& held.contains("ci.cancel();}elseif(!ClientEntityTimeFlow.beginPassengerTick(passenger)){"),
				"a rider whom a stop holds stays held beside one who moves");
		require(held.contains("jojo_ripples$endLastStep(entity);for(Entitypassenger:entity.getPassengers())tickPassenger(entity,passenger);}ci.cancel();}")
				&& held.contains("held.setOldPosAndRot();if(heldinstanceofLivingEntityliving){"
						+ "living.yBodyRotO=living.yBodyRot;living.yHeadRotO=living.yHeadRot;}"),
				"who is held on a mount turns neither body nor head to and fro between two last steps");
		String ticked = compact(source("mixin/client/timeflow/ClientLevelTimeFlowMixin.java"));
		require(ticked.contains("@Inject(method=\"tickEntities\",at=@At(\"HEAD\"),require=1)")
				&& ticked.contains("ClientEntityTimeFlow.beginLevelTick((ClientLevel)(Object)this);")
				&& ticked.contains("@Inject(method=\"tickNonPassenger\",at=@At(\"TAIL\"),require=1)")
				&& ticked.contains("ClientEntityTimeFlow.endTick(entity);"), "the client level counts its ticks and runs the further ones");
		String drawnAt = compact(source("mixin/client/timeflow/LevelRendererTimeFlowMixin.java"));
		require(drawnAt.contains("@ModifyVariable(method=\"renderEntity\",at=@At(\"HEAD\"),argsOnly=true,ordinal=0,require=1)")
				&& drawnAt.contains("returnClientEntityTimeFlow.partialTick(entity,partialTick);"),
				"an entity is drawn with the partial tick of its rate");

		String frames = compact(source("mixin/client/timeflow/MinecraftTimeFlowFrameMixin.java"));
		require(frames.contains("@ModifyExpressionValue(method=\"runTick\",at=@At(value=\"INVOKE\",target="
				+ "\"Lnet/minecraft/client/DeltaTracker$Timer;advanceTime(JZ)I\"),require=0)")
				&& frames.contains("ClientEntityTimeFlow.beginFrame(ticks);returnticks;"), "the entity rates hear how many ticks a frame runs");
		String heard = compact(source("mixin/client/timeflow/ClientPacketListenerTimeFlowEntityMixin.java"));
		require(heard.contains("@Inject(method=\"handleMoveEntity\",at=@At(\"TAIL\"),require=1)")
				&& heard.contains("Entityentity=level!=null&&packet.hasPosition()?packet.getEntity(level):null;"
						+ "if(entity!=null){ClientEntityTimeFlow.onTrackerPosition(entity.getId(),false);}")
				&& heard.contains("@Inject(method=\"handleTeleportEntity\",at=@At(\"TAIL\"),require=1)")
				&& heard.contains("ClientEntityTimeFlow.onTrackerPosition(packet.getId(),true);"),
				"the entity rates hear of the positions the server's tracker sends");
		String keeps = "if(ClientEntityTimeFlow.keepPrediction(entity,x,y,z,packet.isOnGround())){"
				+ "original.call(entity,entity.getX(),entity.getY(),entity.getZ(),yRot,xRot,steps);}"
				+ "else{original.call(entity,x,y,z,yRot,xRot,steps);}";
		require(heard.contains("@WrapOperation(method=\"handleMoveEntity\",at=@At(value=\"INVOKE\",ordinal=0,"
				+ "target=\"Lnet/minecraft/world/entity/Entity;lerpTo(DDDFFI)V\"),require=1)"
				+ "privatevoidjojo_ripples$placeRelative(Entityentity,doublex,doubley,doublez,floatyRot,floatxRot,intsteps,"
				+ "Operation<Void>original,ClientboundMoveEntityPacketpacket){"),
				"prediction changes just the first relative lerpTo position, after the codec has been updated");
		require(heard.contains("@WrapOperation(method=\"handleTeleportEntity\",at=@At(value=\"INVOKE\",ordinal=0,"
				+ "target=\"Lnet/minecraft/world/entity/Entity;lerpTo(DDDFFI)V\"),require=1)"
				+ "privatevoidjojo_ripples$placeAbsolute(Entityentity,doublex,doubley,doublez,floatyRot,floatxRot,intsteps,"
				+ "Operation<Void>original,ClientboundTeleportEntityPacketpacket){"),
				"a position the tracker sends whole, as it does for a quick projectile, is wrapped as a relative one is");
		require(heard.indexOf(keeps) >= 0 && heard.indexOf(keeps) != heard.lastIndexOf(keeps),
				"both wraps keep the step the client has taken, or place the tracker's position as before");

		String mixins = compact(resource("jojo_ripples.mixins.json"));
		for (String mixin : new String[] { "BoatTimeFlowPlaybackMixin", "MinecartTimeFlowPlaybackMixin",
				"ClientPacketListenerTimeFlowVehicleMixin", "LocalPlayerTimeFlowVehicleMixin", "ItemInHandRendererTimeFlowMixin",
				"MultiPlayerGameModeTimeFlowMixin", "ClientLevelTimeFlowMixin", "LevelRendererTimeFlowMixin",
				"MinecraftTimeFlowFrameMixin", "ClientPacketListenerTimeFlowEntityMixin" }) {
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

	// What the client's own player adds to its motion at a field rate: creative flight's climb, a sneak down water, a blast
	private static void ownPlayerMotionIsBound() {
		for (float rate : new float[] { 4.0F, 2.0F, 3.0F }) {
			double velocity = 0.3;
			double moved = 0.0;
			for (int tick = 0; tick < rate; tick++) {
				moved += velocity + 0.15;
				velocity = (velocity + 0.15) * MotionTimeScale.FLIGHT_VERTICAL_DRAG;
			}
			double[] film = MotionTimeScale.flightFilm(0.3, 0.15, rate);
			require(Math.abs(film[0] - moved) < 1.0E-12 && Math.abs(film[1] - velocity) < 1.0E-12,
					"a flight tick at " + rate + " is " + rate + " vanilla ticks of climb and drag");
		}
		double[] quarters = { 0.3, 0.0 };
		for (int quarter = 0; quarter < 4; quarter++) {
			double[] part = MotionTimeScale.flightFilm(quarters[0], 0.15, 0.25F);
			quarters = new double[] { part[1], quarters[1] + part[0] };
		}
		double[] whole = MotionTimeScale.flightFilm(0.3, 0.15, 1.0F);
		require(Math.abs(quarters[0] - whole[1]) < 1.0E-12 && Math.abs(quarters[1] - whole[0]) < 1.0E-12,
				"four quarter ticks of flight make a vanilla tick: " + quarters[1] + " of " + whole[0]);
		for (float rate : new float[] { 0.25F, 0.5F, 2.0F, 4.0F, 20.0F }) {
			for (double vanilla : new double[] { -0.5, -0.0784, 0.05, 0.42, 1.5, 3.0 }) {
				double world = MotionTimeScale.verticalToWorld(vanilla, 0.08, rate);
				double back = MotionTimeScale.verticalToVanilla(world, 0.08, rate, false);
				require(Math.abs(back - vanilla) < 1.0E-9, "a blast's lift at " + rate + " reads back as itself: " + vanilla);
				if (vanilla > 0.0) {
					double height = MotionTimeScale.jumpHeight(world, 0.08 * rate * rate, MotionTimeScale.airDrag(rate));
					require(Math.abs(height - MotionTimeScale.jumpHeight(vanilla, 0.08)) < 1.0E-6,
							"a lift at " + rate + " rises as high as vanilla's");
				}
			}
			require(MotionTimeScale.verticalToVanilla(-1.0, 0.08, rate, true) == -0.08 * MotionTimeScale.AIR_DRAG,
					"a player at rest on the ground reads vanilla's rest at " + rate);
		}

		String own = compact(source("mixin/client/timeflow/LocalPlayerTimeFlowMotionMixin.java"));
		require(own.contains("@WrapOperation(method=\"aiStep\",at=@At(value=\"INVOKE\",target="
				+ "\"Lnet/minecraft/client/player/LocalPlayer;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V\"),require=1)")
				&& own.contains("TimeFlowPlayerActions.setFlightMotion(player,motion,set->original.call(player,set));"),
				"creative flight's climb goes to the film steps of travel");
		String turned = compact(source("mixin/client/directional_gravity/LocalPlayerDirectionalGravityMixin.java"));
		require(turned.contains("@WrapOperation(method=\"aiStep\",at=@At(value=\"INVOKE\",target=\"Lnet/minecraft/client/player/\""
				+ "+\"LocalPlayer;setDeltaMovement\"+\"(Lnet/minecraft/world/phys/Vec3;)V\"))")
				&& turned.contains("DirectionalGravityRuntime.setFlightMotion(player,vanillaMovement,"
						+ "motion->original.call(player,motion));"),
				"under a turned gravity creative flight's climb goes to the film steps along the player's own up");
		String bypassing = compact(source("network/s2c/EntitySyncMotionBypassingPacket.java"));
		require(bypassing.contains("Vec3vec=payload.deltaMovement;entity.lerpMotion(vec.x,vec.y,vec.z);"),
				"the player's own velocity sent whole is taken as it is");
		require(own.contains("@WrapOperation(method=\"aiStep\",at=@At(value=\"INVOKE\",target="
				+ "\"Lnet/minecraft/client/player/LocalPlayer;sinkInFluid(Lnet/neoforged/neoforge/fluids/FluidType;)V\"),require=1)")
				&& own.contains("TimeFlowPlayerActions.sinkInFluid(player,fluid,()->original.call(player,fluid));"),
				"a sneak down a fluid is scaled as the kick up it");
		String fov = compact(source("mixin/client/timeflow/AbstractClientPlayerTimeFlowFovMixin.java"));
		require(fov.contains("method=\"getFieldOfViewModifier\"")
				&& fov.contains("TimeFlowPlayerActions.attributeValueWithoutField(player,Attributes.MOVEMENT_SPEED)"),
				"the view widens with the player's own speed, not the field's");
		require(fov.contains("?speed*TimeFlowPlayerActions.attributeValueWithoutField(player,Attributes.MOVEMENT_SPEED)/full"),
				"only the field's share comes off the speed another mod hands on");
		String blast = compact(source("mixin/client/timeflow/ClientPacketListenerTimeFlowImpulseMixin.java"));
		require(blast.contains("@WrapOperation(method=\"handleExplosion\",at=@At(value=\"INVOKE\",target="
				+ "\"Lnet/minecraft/client/player/LocalPlayer;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V\"),require=1)")
				&& blast.contains("original.call(player,TimeFlowPlayerActions.motionWithImpulse(player,player.getDeltaMovement(),motion));"),
				"a blast packet's push is taken into the player's own velocity");
		String custom = compact(source("customobjects/explosion/CustomExplosionPacket.java"));
		require(custom.contains("player.setDeltaMovement(player.getDeltaMovement().add("
				+ "TimeFlowPlayerActions.impulseInMotionUnits(player,knockback)));"), "so is a custom blast's");
		// A GameTest server has no other client's player to show it.
		String foreign = compact(source("subsystems/time/ForeignMotion.java"));
		require(foreign.contains("||!entity.isControlledByLocalInstance()){returnnull;}"),
				"another player's body on a client moves by its packets: no other mod's motion of it goes on the film");
		String mixins = compact(resource("jojo_ripples.mixins.json"));
		for (String mixin : new String[] { "timeflow.LocalPlayerTimeFlowMotionMixin", "timeflow.AbstractClientPlayerTimeFlowFovMixin",
				"timeflow.ClientPacketListenerTimeFlowImpulseMixin", "directional_gravity.LocalPlayerDirectionalGravityMixin" }) {
			require(mixins.indexOf("\"client." + mixin + "\"") > mixins.indexOf("\"client\":["),
					mixin + " is a client mixin");
		}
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
