package rotp.core.client.ui.hud_misc;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import rotp.core.client.ModClientResources;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.hud_layout.HudFrameState;
import rotp.core.client.ui.hud_layout.HudLayout;
import rotp.core.client.ui.hud_power.CoreHudSpecs;
import rotp.core.entityattachment.custom_effect.EntityCustomEffect;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectsClass;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectsMap;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.mechanics.standarrow.StandVirusActualEffect;
import rotp.core.mechanics.standarrow.client.StandVirusClientHud;

/** Exercises the HUD handlers with no game window or OpenGL context. Run one named check per JVM. */
public final class StandHudRegressionSmokeTest {
	private static final int COLOR = 0xFFD800;
	private static final ResourceLocation AIR = ResourceLocation.withDefaultNamespace("textures/gui/sprites/hud/air.png");
	private static final ResourceLocation BURSTING = ResourceLocation.withDefaultNamespace("textures/gui/sprites/hud/air_bursting.png");
	private static final ResourceLocation FULL_TEXTURE = ResourceLocation.fromNamespaceAndPath(
			"jojo_ripples", "dynamic/stand_oxygen_tank/ffd800_full");
	private static final ResourceLocation BURSTING_TEXTURE = ResourceLocation.fromNamespaceAndPath(
			"jojo_ripples", "dynamic/stand_oxygen_tank/ffd800_bursting");

	private StandHudRegressionSmokeTest() {}

	public static void main(String[] args) throws Exception {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Minecraft mc = allocate(Minecraft.class);
		setField(Minecraft.class, null, "instance", mc);
		switch (args[0]) {
		case "mount" -> testMountPriority(mc);
		case "oxygen" -> testOxygenReload(mc);
		default -> throw new IllegalArgumentException("Expected mount or oxygen");
		}
		System.out.println("StandHudRegressionSmokeTest " + args[0] + " passed");
	}

	private static void testMountPriority(Minecraft mc) throws ReflectiveOperationException {
		FixturePlayer player = allocate(FixturePlayer.class);
		player.effects = new EntityCustomEffectsMap<>(EntityCustomEffectsClass.STAND_EFFECT, player) {
			@Override
			public Collection<EntityCustomEffect> getEffects() {
				return List.of(new StandVirusActualEffect(null) {
					@Override
					public boolean is(Holder<EntityCustomEffectType<?>> type) {
						return true;
					}

					@Override
					public int getXpLevelsTakenByArrow() {
						return 2;
					}
				});
			}
		};
		mc.player = player;
		mc.gameMode = new MultiPlayerGameMode(mc, null);
		setField(Minecraft.class, mc, "options", allocate(Options.class));
		// the bar draws where the HUD layout gives it the experience bar's place
		HudLayout.register(CoreHudSpecs.standVirusXp());
		HudLayout.beginFrame(HudFrameState.plain(640, 400, 6, text -> 0));

		for (ResourceLocation layer : List.of(VanillaGuiLayers.EXPERIENCE_BAR, VanillaGuiLayers.EXPERIENCE_LEVEL)) {
			player.vehicle = null;
			check(xpOverlayDraws(layer), "Unridden Stand Virus XP should still replace " + layer);
			player.vehicle = new JumpingMount();
			check(!xpOverlayDraws(layer), "Stand Virus XP overrode " + layer + " on a jumpable mount");
		}
	}

	private static boolean xpOverlayDraws(ResourceLocation layer) {
		RenderGuiLayerEvent.Pre event = new RenderGuiLayerEvent.Pre(null, null, layer, null) {
			@Override
			public GuiGraphics getGuiGraphics() {
				throw new DrawRequested();
			}
		};
		try {
			StandVirusClientHud.renderStandVirusXp(event);
			check(!event.isCanceled(), "XP layer was canceled without drawing its replacement: " + layer);
			return false;
		}
		catch (DrawRequested draw) {
			check(event.isCanceled(), "XP layer drew a replacement without canceling the original: " + layer);
			return true;
		}
	}

	private static void testOxygenReload(Minecraft mc) throws Exception {
		FixtureResources resources = new FixtureResources();
		RecordingTextures manager = new RecordingTextures(resources);
		setField(Minecraft.class, mc, "resourceManager", resources);
		setField(Minecraft.class, mc, "textureManager", manager);
		// These unrelated loaders normally allocate renderer state in their initializers.
		setField(ModShaders.class, null, "instance", allocate(ModShaders.class));
		setField(StandSkinsLoader.class, null, "instance", allocate(StandSkinsLoader.class));
		ModClientResources.registerResourceLoaders(new RegisterClientReloadListenersEvent(resources));
		AbstractTexture vanilla = new SimpleTexture(BURSTING);
		manager.register(BURSTING, vanilla);
		resources.sprites.put(AIR, png(0xFF222222));
		Method textures = StandOxygenTankHud.class.getDeclaredMethod("textures", Minecraft.class, int.class);
		textures.setAccessible(true);
		textures.invoke(null, mc, COLOR);
		DynamicTexture oldFull = manager.dynamic(FULL_TEXTURE);
		check(oldFull != null && manager.getTexture(BURSTING_TEXTURE, null) == null,
				"Expected a cached full bubble and a fallback for the missing bursting sprite");
		int oldPixel = oldFull.getPixels().getPixelRGBA(0, 0);
		resources.sprites.put(AIR, png(0xFFDDDDDD));
		resources.sprites.put(BURSTING, png(0xFF777777));
		resources.applyOxygenReload();
		textures.invoke(null, mc, COLOR);
		DynamicTexture newFull = manager.dynamic(FULL_TEXTURE);
		check(newFull != oldFull && newFull.getPixels().getPixelRGBA(0, 0) != oldPixel
				&& manager.dynamic(BURSTING_TEXTURE) != null,
				"Oxygen overlays kept cached art after the replacement pack supplied new bubbles");
		check(manager.released.equals(List.of(FULL_TEXTURE)) && oldFull.getPixels() == null
				&& manager.getTexture(BURSTING, null) == vanilla,
				"Oxygen reload must release only its dynamic bubble, with the fallback left registered");

		// Another owner may have replaced a previously cached ID. Releasing that ID would close its texture.
		AbstractTexture replacement = new SimpleTexture(FULL_TEXTURE);
		manager.register(FULL_TEXTURE, replacement);
		manager.released.clear();
		resources.applyOxygenReload();
		check(Set.copyOf(manager.released).equals(Set.of(BURSTING_TEXTURE))
				&& manager.getTexture(FULL_TEXTURE, null) == replacement,
				"Oxygen reload released a texture after another owner replaced its ID");
	}

	private static byte[] png(int argb) throws IOException {
		BufferedImage img = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, argb);
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(bytes)) {
			ImageIO.write(img, "png", stream);
		}
		return bytes.toByteArray();
	}

	private static final class FixtureResources extends ReloadableResourceManager {
		private final Map<ResourceLocation, byte[]> sprites = new HashMap<>();
		private final List<PreparableReloadListener> listeners = new ArrayList<>();

		private FixtureResources() {
			super(PackType.CLIENT_RESOURCES);
		}

		@Override
		public InputStream open(ResourceLocation sprite) throws IOException {
			byte[] data = sprites.get(sprite);
			return data == null ? super.open(sprite) : new ByteArrayInputStream(data);
		}

		@Override
		public void registerReloadListener(PreparableReloadListener listener) {
			listeners.add(listener);
		}

		private void applyOxygenReload() {
			PreparableReloadListener.PreparationBarrier barrier = new PreparableReloadListener.PreparationBarrier() {
				@Override
				public <T> CompletableFuture<T> wait(T prepared) {
					return CompletableFuture.completedFuture(prepared);
				}
			};
			for (PreparableReloadListener listener : listeners) {
				if (listener.getClass().getEnclosingClass() == StandOxygenTankHud.class) {
					listener.reload(barrier, this, InactiveProfiler.INSTANCE, InactiveProfiler.INSTANCE,
							Runnable::run, Runnable::run).join();
				}
			}
		}
	}

	private static final class RecordingTextures extends TextureManager {
		private final Map<ResourceLocation, AbstractTexture> textures = new HashMap<>();
		private final List<ResourceLocation> released = new ArrayList<>();

		private RecordingTextures(FixtureResources resources) {
			super(resources);
		}

		@Override
		public void register(ResourceLocation id, AbstractTexture texture) {
			AbstractTexture replaced = textures.put(id, texture);
			if (replaced != null && replaced != texture) {
				replaced.close();
			}
		}

		@Override
		public AbstractTexture getTexture(ResourceLocation id, AbstractTexture fallback) {
			return textures.getOrDefault(id, fallback);
		}

		@Override
		public void release(ResourceLocation id) {
			released.add(id);
			AbstractTexture texture = textures.remove(id);
			if (texture != null) {
				texture.close();
			}
		}

		private DynamicTexture dynamic(ResourceLocation id) {
			return (DynamicTexture) textures.get(id);
		}
	}

	private static final class FixturePlayer extends LocalPlayer {
		private EntityCustomEffectsMap<EntityCustomEffect> effects;
		private PlayerRideableJumping vehicle;

		private FixturePlayer() {
			super(null, null, null, null, null, false, false);
		}

		@Override
		public boolean isSpectator() {
			return false;
		}

		@Override
		public PlayerRideableJumping jumpableVehicle() {
			return vehicle;
		}

		@Override
		@SuppressWarnings("unchecked")
		public <T> T getExistingDataOrNull(Supplier<AttachmentType<T>> type) {
			return (Object) type == ModDataAttachmentTypes.ENTITY_CUSTOM_EFFECTS ? (T) effects : null;
		}
	}

	private static final class JumpingMount implements PlayerRideableJumping {
		@Override public boolean canJump() { return true; }
		@Override public void onPlayerJump(int power) {}
		@Override public void handleStartJump(int power) {}
		@Override public void handleStopJump() {}
	}

	private static final class DrawRequested extends RuntimeException {}

	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type));
	}

	private static void setField(Class<?> type, Object target, String name, Object value)
			throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
