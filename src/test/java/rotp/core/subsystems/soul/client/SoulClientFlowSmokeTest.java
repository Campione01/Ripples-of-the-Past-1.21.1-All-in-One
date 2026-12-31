package rotp.core.subsystems.soul.client;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.client.ClientPowerCache;
import rotp.core.core.JojoMod;
import rotp.core.network.c2s.ClRemovePlayerSoulEntityPacket;
import rotp.core.network.c2s.ClSoulRotationPacket;
import rotp.core.network.s2c.SoulSpawnPacket;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.soul.SoulEntity;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.SharedConstants;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * The dying player's own client while their soul ascends (owner, 12-22), with a client that has neither a window nor a
 * world: ControllerSoul's own event handlers, called in vanilla's order. First person from the soul's eyes in every
 * frame, whatever view was set and whatever F5 or other code does meanwhile, then the view of before; a skip only by a
 * new press of the jump key, without a screen, and none where the server has switched it off; the death screen only once the soul is gone or let its player go, whoever
 * closed it and however the soul went, and never held for good. Runs in a JVM of its own: it stands in for the client's
 * singleton.
 */
public final class SoulClientFlowSmokeTest {
	// the client's last way out: later than the server's, which ends the soul after 600 ticks without life
	private static final int GIVES_UP_AFTER = 800;
	private static final int LIFE = 60;
	private static final List<String> FAULTS = new ArrayList<>();

	private SoulClientFlowSmokeTest() {}

	public static void main(String[] args) throws Exception {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		set(FMLLoader.class, null, "dist", Dist.CLIENT);
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		scenario("the view", SoulClientFlowSmokeTest::ownViewStaysFirstPerson);
		scenario("a first person view", SoulClientFlowSmokeTest::pressesDuringTheAscensionCountForNothing);
		scenario("leaving the world", SoulClientFlowSmokeTest::theViewComesBackAsTheWorldIsLeft);
		scenario("a skip that is switched off", SoulClientFlowSmokeTest::jumpSkipsNothingWhereItIsSwitchedOff);
		scenario("a skip", SoulClientFlowSmokeTest::aJumpAsksOnceAndTheAnswerLetsThePlayerGo);
		scenario("a jump key held at the death", SoulClientFlowSmokeTest::aKeyHeldAtTheDeathIsNoJump);
		scenario("a short tap", SoulClientFlowSmokeTest::aTapBetweenTwoTicksIsAJump);
		scenario("a jump key in a screen", SoulClientFlowSmokeTest::aKeyPressedInAScreenIsNoJump);
		scenario("a soul that has yet to rise", SoulClientFlowSmokeTest::aSoulThatHasYetToRiseIsNotSkipped);
		scenario("a refused respawn", SoulClientFlowSmokeTest::aRefusedRespawnWaitsAgain);
		scenario("a soul without the camera", SoulClientFlowSmokeTest::theOwnSoulIsFoundWithoutItsCamera);
		scenario("a soul that never comes", SoulClientFlowSmokeTest::theWaitForASoulEnds);
		scenario("a soul that stands still", SoulClientFlowSmokeTest::aSoulThatStandsStillLetsGo);
		scenario("a paused game", SoulClientFlowSmokeTest::aPausedGameKeepsTheSoul);
		scenario("coming back", SoulClientFlowSmokeTest::whoComesBackDeadSeesTheDeathScreen);
		scenario("a respawn by the server", SoulClientFlowSmokeTest::aRespawnThatAsksNobodyEndsIt);
		scenario("a mod that asks every tick", SoulClientFlowSmokeTest::refusalsInEveryTickChangeNothing);
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("The dying player's own client: " + String.join("; ", FAULTS));
		}
		System.out.println("Soul client flow: the own view, F5, the jump key and the death screen's ways out checked");
	}

	private interface Scenario {
		void run(Client client) throws Exception;
	}

	private static void scenario(String name, Scenario scenario) throws Exception {
		try {
			scenario.run(Client.create());
		}
		catch (RuntimeException exception) {
			FAULTS.add(name + ": " + exception + ", " + exception.getCause());
		}
	}

	private static void ownViewStaysFirstPerson(Client client) throws Exception {
		client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		client.passTick();
		check(client.frames.equals(Set.of(CameraType.THIRD_PERSON_BACK)), "a living player's view was changed to "
				+ client.frames);
		client.diesWithItsSoul();
		client.frames.clear();
		client.frame();
		for (int tick = 0; tick < LIFE; tick++) {
			if (tick % 7 == 3) {
				client.press(client.perspective, 1 + tick % 2);
			}
			if (tick == 20) {
				// other code sets a view: a photo taken, the HUD editor closed
				client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			}
			client.passTick();
		}
		check(client.frames.equals(Set.of(CameraType.FIRST_PERSON)),
				"while the soul ascends its player sees " + client.frames + "; first person in every frame");
		check(client.screen == null, "a screen opened while the soul ascended");
		client.soulEnds();
		client.frames.clear();
		client.passTick();
		client.passTick();
		check(client.options.getCameraType() == CameraType.THIRD_PERSON_FRONT
				&& client.getCameraEntity() == client.player,
				"after the ascension the view is " + client.options.getCameraType()
						+ "; the one last set but for the soul, THIRD_PERSON_FRONT, on the player");
		check(client.screen instanceof DeathScreen, "the death screen did not open by itself once the soul was gone");
		client.press(client.perspective, 1);
		client.lives();
		client.passTick();
		check(client.options.getCameraType() == CameraType.FIRST_PERSON, "F5 stays dead after the ascension");
	}

	private static void pressesDuringTheAscensionCountForNothing(Client client) throws Exception {
		client.options.setCameraType(CameraType.FIRST_PERSON);
		client.passTick();
		client.diesWithItsSoul();
		for (int tick = 0; tick < LIFE; tick++) {
			client.press(client.perspective, 1);
			client.passTick();
		}
		client.soulEnds();
		client.passTick();
		client.passTick();
		check(client.frames.equals(Set.of(CameraType.FIRST_PERSON)),
				"F5 pressed on through the ascension showed " + client.frames
				+ "; first person before, during and after");
	}

	private static void theViewComesBackAsTheWorldIsLeft(Client client) throws Exception {
		client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		check(client.options.getCameraType() == CameraType.FIRST_PERSON,
				"the soul's player does not see from its eyes");
		client.disconnects();
		check(client.options.getCameraType() == CameraType.THIRD_PERSON_BACK,
				"after leaving the world during the ascension the view is " + client.options.getCameraType());
	}

	private static void jumpSkipsNothingWhereItIsSwitchedOff(Client client) throws Exception {
		JojoModConfig.ConfigValue<Boolean> allowed = JojoModConfig.getCommonConfigInstance(true).soulAscensionSkip;
		allowed.set(false);
		try {
			client.passTick();
			client.diesWithItsSoul();
			client.passTick();
			client.jump.setDown(true);
			for (int tick = 0; tick < 10; tick++) {
				client.passTick();
			}
			client.jump.setDown(false);
			client.passTick();
			check(client.sent.stream().allMatch(packet -> packet instanceof ClSoulRotationPacket) && !client.sent.isEmpty(),
					"with a jump on the soul the client sent " + client.sent + "; its look alone");
			check(client.getCameraEntity() == client.soul && client.screen == null,
					"the jump key took the camera off the soul");
			check(line(client) == null, "the ascension shows the line " + line(client));
			client.soulEnds();
			client.passTick();
		}
		finally {
			allowed.clearCache();
		}
	}

	private static void aJumpAsksOnceAndTheAnswerLetsThePlayerGo(Client client) throws Exception {
		client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		client.passTick();
		check(line(client) == null, "a living player reads " + line(client));
		client.diesWithItsSoul();
		client.passTick();
		client.passTick();
		check(String.valueOf(line(client)).contains("jojo_ripples.message.skip_soul_ascension"),
				"who may skip their ascension reads " + line(client));
		check(client.asksToSkip() == 0, "a soul was skipped without its player's jump");
		client.jump.setDown(true);
		for (int tick = 0; tick < 10; tick++) {
			client.passTick();
		}
		client.jump.setDown(false);
		client.passTick();
		client.jump.setDown(true);
		client.passTick();
		check(client.asksToSkip() == 1, "two jumps on the soul asked " + client.asksToSkip() + " times; once");
		check(line(client) == null, "the line stays after the jump: " + line(client));
		check(client.screen == null && client.getCameraEntity() == client.soul,
				"the client left the soul before the server let its player go");
		client.isLetGo();
		check(!ControllerSoul.showsSoulTimer(), "the soul's time left still shows to the player it let go");
		for (int tick = 0; tick < 3; tick++) {
			client.passTick();
		}
		check(client.screen instanceof DeathScreen && client.getCameraEntity() == client.player
				&& client.options.getCameraType() == CameraType.THIRD_PERSON_BACK && client.player.deathTime < 20,
				"after the skip the player sees " + client.screen + " from " + client.getCameraEntity() + " in "
						+ client.options.getCameraType() + ", dead for " + client.player.deathTime + " ticks");

		// respawned beside the soul, which rises on and then ends
		FixtureSoul letGo = client.soul;
		client.jump.setDown(false);
		client.joins();
		client.lives();
		client.entities.add(letGo);
		client.passTick();
		client.passTick();
		boolean beside = client.screen == null && client.getCameraEntity() == client.player && line(client) == null;
		letGo.gone = true;
		client.entities.remove(letGo);
		client.passTick();
		client.passTick();
		check(beside && client.screen == null && client.getCameraEntity() == client.player && line(client) == null
				&& client.options.getCameraType() == CameraType.THIRD_PERSON_BACK && client.player.deathTime == 0,
				"who lives beside their soul as it ends sees " + client.screen + " from " + client.getCameraEntity() + " in "
						+ client.options.getCameraType() + " and reads " + line(client));

		client.diesWithItsSoul();
		client.passTick();
		check(client.screen == null && client.getCameraEntity() == client.soul && line(client) != null,
				"the ascension of the death after a skip is not shown, or not to be skipped");
		client.jump.setDown(true);
		client.passTick();
		check(client.asksToSkip() == 2, "the ascension of the death after a skip could not be skipped");
	}

	private static void aKeyHeldAtTheDeathIsNoJump(Client client) throws Exception {
		client.passTick();
		// in the air as the death comes, the key repeating as it is held
		client.jump.setDown(true);
		client.press(client.jump, 3);
		client.passTick();
		client.diesWithItsSoul();
		for (int tick = 0; tick < 10; tick++) {
			client.press(client.jump, 1);
			client.passTick();
		}
		check(client.asksToSkip() == 0 && client.getCameraEntity() == client.soul && line(client) != null,
				"a jump key held since before the death skipped the ascension");
		client.jump.setDown(false);
		client.passTick();
		check(client.asksToSkip() == 0, "letting go of a held jump key skipped the ascension");
		client.jump.setDown(true);
		client.passTick();
		check(client.asksToSkip() == 1, "a jump key let go and pressed again did not skip at once");
	}

	private static void aTapBetweenTwoTicksIsAJump(Client client) throws Exception {
		// what was pressed in life is still counted
		client.press(client.jump, 40);
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		client.passTick();
		check(client.asksToSkip() == 0, "the jumps of the life before skipped the ascension");
		client.press(client.jump, 1);
		client.passTick();
		check(client.asksToSkip() == 1, "a jump key pressed and let go between two ticks did not skip");
	}

	private static void aKeyPressedInAScreenIsNoJump(Client client) throws Exception {
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		client.passTick();
		client.screen = new ChatScreen("");
		client.jump.setDown(true);
		client.passTick();
		client.passTick();
		client.jump.setDown(false);
		client.passTick();
		check(client.asksToSkip() == 0, "a jump key pressed while a screen was open skipped the ascension");
		// the chat is sent with the space bar still down: the game takes up the keys that are down as a screen closes
		client.jump.setDown(true);
		client.passTick();
		client.screen = null;
		client.passTick();
		client.passTick();
		check(client.asksToSkip() == 0, "a jump key still held as a screen closed skipped the ascension");
		client.jump.setDown(false);
		client.passTick();
		client.jump.setDown(true);
		client.passTick();
		check(client.asksToSkip() == 1, "after a screen had closed a new jump did not skip");
	}

	/** Stopped time holds the soul back: a jump does not give up the wait for it. */
	private static void aSoulThatHasYetToRiseIsNotSkipped(Client client) throws Exception {
		client.passTick();
		client.dies();
		client.passTick();
		client.passTick();
		check(line(client) == null, "who waits for their soul to rise reads " + line(client));
		client.jump.setDown(true);
		client.passTick();
		client.passTick();
		check(client.screen == null && client.asksToSkip() == 0,
				"a jump skipped a soul that has yet to rise, or opened its player's death screen");
	}

	private static Object line(Client client) throws ReflectiveOperationException {
		return get(Gui.class, client.gui, "overlayMessageString");
	}

	private static void aRefusedRespawnWaitsAgain(Client client) throws Exception {
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		// the client lost its soul, the server has not: the death screen opened and its button was refused
		client.soulEnds();
		client.passTick();
		client.passTick();
		check(client.screen instanceof DeathScreen, "Fixture: the death screen did not open");
		Screen used = client.screen;
		client.hears(SoulSpawnPacket.spawnFlag(true));
		for (int tick = 0; tick < 20; tick++) {
			client.passTick();
			check(client.screen == null,
					"the death screen stayed, its button used up, although the server refused the respawn");
		}
		client.hears(SoulSpawnPacket.noSoulSpawned());
		client.passTick();
		check(client.screen instanceof DeathScreen && client.screen != used,
				"no new death screen opened once the server said that the soul is gone");
		// the server's word to a living player is only about the next death
		client.lives();
		client.passTick();
		client.hears(SoulSpawnPacket.spawnFlag(true));
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		client.soulEnds();
		client.passTick();
		client.passTick();
		check(client.screen instanceof DeathScreen, "the next death's screen did not open once its soul was gone");
	}

	private static void theOwnSoulIsFoundWithoutItsCamera(Client client) throws Exception {
		client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		client.passTick();
		client.dies();
		client.passTick();
		client.frames.clear();
		// the server's camera came before the client knew the soul: vanilla drops it
		FixtureSoul others = client.soulOf(allocate(FixturePlayer.class));
		client.entities.add(others);
		client.passTick();
		check(client.getCameraEntity() == client.player, "the camera went to the soul of another");
		client.soul = client.soulOf(client.body);
		client.entities.add(client.soul);
		client.passTick();
		client.passTick();
		check(client.getCameraEntity() == client.soul && client.options.getCameraType() == CameraType.FIRST_PERSON,
				"a soul whose camera packet was lost is not followed; the camera is on " + client.getCameraEntity());
		client.soulEnds();
		client.entities.clear();
		client.passTick();
		client.passTick();
		check(client.screen instanceof DeathScreen, "the death screen did not open after that soul");
	}

	private static void theWaitForASoulEnds(Client client) throws Exception {
		client.passTick();
		client.dies();
		int held = 0;
		while (client.screen == null && held < GIVES_UP_AFTER + 50) {
			client.passTick();
			held++;
		}
		check(held >= GIVES_UP_AFTER - 2 && held <= GIVES_UP_AFTER + 5,
				"a player whose soul never came, and whose server"
				+ " never said so, saw the death screen after " + held + " ticks; after " + GIVES_UP_AFTER);
	}

	private static void aSoulThatStandsStillLetsGo(Client client) throws Exception {
		client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		client.passTick();
		client.diesWithItsSoul();
		for (int tick = 0; tick < 30; tick++) {
			client.passTick();
		}
		client.soul.still = true;
		int held = 0;
		while (client.screen == null && held < GIVES_UP_AFTER + 50) {
			client.passTick();
			held++;
		}
		check(held >= GIVES_UP_AFTER - 2 && held <= GIVES_UP_AFTER + 5, "a soul that stands still held its player for "
				+ held + " ticks; for " + GIVES_UP_AFTER);
		client.passTick();
		check(client.screen instanceof DeathScreen && client.getCameraEntity() == client.player
				&& client.options.getCameraType() == CameraType.THIRD_PERSON_BACK,
				"once it let go of a soul that stands still the client shows " + client.screen + " from "
						+ client.getCameraEntity() + " in " + client.options.getCameraType());
		// the next life starts over
		client.lives();
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		client.passTick();
		check(client.screen == null && client.getCameraEntity() == client.soul,
				"the next death's soul is not followed");
	}

	private static void aPausedGameKeepsTheSoul(Client client) throws Exception {
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		client.soul.still = true;
		client.paused = true;
		for (int tick = 0; tick < GIVES_UP_AFTER + 50; tick++) {
			client.passTick();
		}
		client.soul.still = false;
		client.paused = false;
		client.passTick();
		check(client.screen == null && client.getCameraEntity() == client.soul,
				"a game paused for long let go of the soul that ascends in it");
	}

	private static void whoComesBackDeadSeesTheDeathScreen(Client client) throws Exception {
		client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		client.disconnects();
		client.joins();
		client.hears(SoulSpawnPacket.spawnFlag(false));
		// the health of 0 comes a little later
		client.passTick();
		client.body.dying = true;
		client.passTick();
		check(client.screen instanceof DeathScreen && client.getCameraEntity() == client.player
				&& client.options.getCameraType() == CameraType.THIRD_PERSON_BACK,
				"who left during the ascension and came back dead sees " + client.screen + " from "
						+ client.getCameraEntity() + " in " + client.options.getCameraType());
		client.lives();
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		check(client.screen == null && client.getCameraEntity() == client.soul,
				"the soul of the next death after coming back is not followed");
	}

	private static void aRespawnThatAsksNobodyEndsIt(Client client) throws Exception {
		client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		client.passTick();
		// the server puts another player in the dead one's place; the soul goes a tick later
		FixtureSoul soul = client.soul;
		client.joins();
		client.lives();
		client.entities.add(soul);
		client.passTick();
		client.passTick();
		check(client.screen == null && client.getCameraEntity() == client.player
				&& client.options.getCameraType() == CameraType.THIRD_PERSON_BACK,
				"respawned by the server during the ascension the player sees " + client.screen + " from "
						+ client.getCameraEntity() + " in " + client.options.getCameraType());
		client.entities.clear();
		client.diesWithItsSoul();
		client.passTick();
		check(client.screen == null && client.getCameraEntity() == client.soul,
				"the soul of the next death after a respawn by the server is not followed");
	}

	private static void refusalsInEveryTickChangeNothing(Client client) throws Exception {
		client.passTick();
		client.diesWithItsSoul();
		client.passTick();
		for (int tick = 0; tick < LIFE - 5; tick++) {
			client.hears(SoulSpawnPacket.spawnFlag(true));
			client.passTick();
			check(client.screen == null && client.getCameraEntity() == client.soul
					&& client.options.getCameraType() == CameraType.FIRST_PERSON,
					"a respawn refused in every tick took the player off their soul");
		}
		client.soulEnds();
		client.hears(SoulSpawnPacket.noSoulSpawned());
		client.passTick();
		check(client.screen instanceof DeathScreen,
				"after refusals in every tick the soul's end opened no death screen");
	}

	private static void check(boolean condition, String fault) {
		if (!condition && !FAULTS.contains(fault)) {
			FAULTS.add(fault);
		}
	}

	/** Minecraft without its window: vanilla's order of a tick and of a screen's opening, ControllerSoul's handlers. */
	private static final class Client extends Minecraft {
		private Set<CameraType> frames;
		private List<CustomPacketPayload> sent;
		private List<Entity> entities;
		private KeyMapping perspective;
		private KeyMapping jump;
		private FixturePlayer body;
		private FixtureSoul soul;
		private StandPower power;
		private boolean paused;

		private Client() {
			super(null);
		}

		static Client create() throws ReflectiveOperationException {
			Client client = allocate(Client.class);
			set(Minecraft.class, null, "instance", client);
			client.frames = new HashSet<>();
			client.sent = new ArrayList<>();
			client.entities = new ArrayList<>();
			set(Minecraft.class, client, "gameRenderer", allocate(FixtureRenderer.class));
			set(Minecraft.class, client, "gui", allocate(Gui.class));
			Options options = allocate(Options.class);
			set(Minecraft.class, client, "options", options);
			client.perspective = new KeyMapping("test.soul.perspective", InputConstants.KEY_F5, "test");
			client.jump = new KeyMapping("test.soul.jump", InputConstants.KEY_SPACE, "test");
			set(Options.class, options, "keyTogglePerspective", client.perspective);
			set(Options.class, options, "keyJump", client.jump);
			options.setCameraType(CameraType.FIRST_PERSON);
			// what an earlier scenario left behind goes, as in the menu
			client.fire(new ClientTickEvent.Post());
			options.setCameraType(CameraType.FIRST_PERSON);
			client.joins();
			client.lives();
			return client;
		}

		/** A player of its own, as at a login or a respawn. */
		void joins() throws ReflectiveOperationException {
			FixtureListener connection = allocate(FixtureListener.class);
			connection.sent = sent;
			body = allocate(FixturePlayer.class);
			set(LocalPlayer.class, body, "connection", connection);
			player = body;
			FixtureLevel world = allocate(FixtureLevel.class);
			world.entities = entities;
			level = world;
			entities.clear();
			screen = null;
			setCameraEntity(body);
			power = allocate(StandPower.class);
			Power<?>[] powers = (Power<?>[]) get(ClientPowerCache.class, null, "powersCache");
			powers[PowerClass.STAND.ordinal()] = power;
		}

		long asksToSkip() {
			return sent.stream().filter(packet -> packet instanceof ClRemovePlayerSoulEntityPacket).count();
		}

		void press(KeyMapping key, int times) throws ReflectiveOperationException {
			set(KeyMapping.class, key, "clickCount", times);
		}

		/** One client tick and the frame after it, in the order of Minecraft.runTick. */
		void passTick() {
			fire(new ClientTickEvent.Pre());
			if (screen == null && player != null && player.isDeadOrDying()) {
				setScreen(null);
			}
			if (screen == null) {
				while (options.keyTogglePerspective.consumeClick()) {
					options.setCameraType(options.getCameraType().cycle());
				}
			}
			if (soul != null && !soul.still) {
				soul.age++;
			}
			fire(new ClientTickEvent.Post());
			frame();
		}

		void frame() {
			fire(new RenderFrameEvent.Pre(null));
			frames.add(options.getCameraType());
		}

		@Override
		public boolean isPaused() {
			return paused;
		}

		@Override
		public void setScreen(@Nullable Screen next) {
			Screen opened = next == null && player != null && player.isDeadOrDying() ? new DeathScreen(null, false)
					: next;
			if (opened != null) {
				ScreenEvent.Opening opening = new ScreenEvent.Opening(screen, opened);
				fire(opening);
				if (opening.isCanceled()) {
					return;
				}
				opened = opening.getNewScreen();
			}
			screen = opened;
		}

		/** Respawned, or alive from the start: the server says that the next death's soul comes. */
		void lives() {
			body.dying = false;
			screen = null;
			soul = null;
			entities.clear();
			hears(SoulSpawnPacket.spawnFlag(true));
		}

		/** The kill, then the health of 0. */
		void dies() {
			setScreen(new DeathScreen(null, false));
			body.dying = true;
		}

		/** As the server sends it: the soul, the camera on it, the kill. */
		void diesWithItsSoul() throws ReflectiveOperationException {
			soul = soulOf(body);
			entities.add(soul);
			setCameraEntity(soul);
			dies();
		}

		/** The server puts the camera back on the player and takes the soul away. */
		void soulEnds() {
			setCameraEntity(player);
			soul.gone = true;
			entities.remove(soul);
		}

		/** The server's answer to a skip: the soul lets its player go and stays, the camera is theirs, no soul holds them. */
		void isLetGo() {
			soul.origin = null;
			setCameraEntity(player);
			hears(SoulSpawnPacket.noSoulSpawned());
		}

		void disconnects() {
			player = null;
			level = null;
			passTick();
		}

		void hears(SoulSpawnPacket packet) {
			new SoulSpawnPacket.Handler(JojoMod.resLoc("soulspawn")).handle(packet, null);
		}

		FixtureSoul soulOf(FixturePlayer origin) throws ReflectiveOperationException {
			FixtureSoul made = allocate(FixtureSoul.class);
			made.origin = origin;
			return made;
		}

		// ControllerSoul's handlers of an event, by their priority
		private void fire(Event event) {
			Arrays.stream(ControllerSoul.class.getDeclaredMethods())
					.filter(method -> method.isAnnotationPresent(SubscribeEvent.class)
							&& method.getParameterTypes()[0].isInstance(event))
					.sorted(Comparator.comparing(method -> method.getAnnotation(SubscribeEvent.class).priority()))
					.forEach(method -> call(method, event));
		}

		private static void call(Method method, Event event) {
			try {
				method.invoke(null, event);
			}
			catch (InvocationTargetException exception) {
				throw new IllegalStateException(method.getName() + " failed", exception.getCause());
			}
			catch (IllegalAccessException exception) {
				throw new IllegalStateException(exception);
			}
		}
	}

	private static final class FixturePlayer extends LocalPlayer {
		private boolean dying;

		private FixturePlayer() {
			super(null, null, null, null, null, false, false);
		}

		@Override
		public boolean isDeadOrDying() {
			return dying;
		}

		@Override
		public boolean isSpectator() {
			return false;
		}

		@Override
		public String toString() {
			return "the player";
		}
	}

	private static final class FixtureSoul extends SoulEntity {
		private LivingEntity origin;
		private int age;
		private boolean still;
		private boolean gone;

		private FixtureSoul() {
			super(null, null);
		}

		@Override
		public LivingEntity getOriginEntity() {
			return origin;
		}

		@Override
		public boolean isAlive() {
			return !gone;
		}

		@Override
		public int getLifeSpan() {
			return Math.max(LIFE - age, 0);
		}

		@Override
		public int getInitialLifeSpan() {
			return LIFE;
		}

		@Override
		public String toString() {
			return "a soul";
		}
	}

	private static final class FixtureLevel extends ClientLevel {
		private List<Entity> entities;

		private FixtureLevel() {
			super(null, null, null, null, 0, 0, null, null, false, 0L);
		}

		@Override
		public Iterable<Entity> entitiesForRendering() {
			return entities;
		}
	}

	private static final class FixtureRenderer extends GameRenderer {
		private FixtureRenderer() {
			super(null, null, null, null);
		}

		@Override
		public void checkEntityPostEffect(@Nullable Entity entity) {}
	}

	private static final class FixtureListener extends ClientPacketListener {
		private List<CustomPacketPayload> sent;

		private FixtureListener() {
			super(null, null, null);
		}

		@Override
		public void send(Packet<?> packet) {
			throw new AssertionError("The client sent " + packet);
		}

		@Override
		public void send(CustomPacketPayload payload) {
			sent.add(payload);
		}
	}

	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type));
	}

	private static void set(Class<?> type, Object target, String name, Object value)
			throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static Object get(Class<?> type, Object target, String name) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(target);
	}
}
