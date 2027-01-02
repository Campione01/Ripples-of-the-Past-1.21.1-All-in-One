package rotp.core.client.shader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.SequencedMap;
import java.util.function.Consumer;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.client.render.AddonPostEffect;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.ModClientResources;
import rotp.core.client.cosmos.CosmosPictureFade;
import rotp.core.client.entityrender.stand.aura.StandAuraShaders;
import rotp.core.client.shader.core.PrivateTargetShaderInstance;
import rotp.core.client.shader.core.RotpShader;
import rotp.core.client.ui.utils.CoolingIcon;
import rotp.core.core.JojoMod;
import rotp.core.util.reflection.ClientReflection;
import com.google.gson.JsonSyntaxException;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public class ModShaders implements ResourceManagerReloadListener, AutoCloseable {
	private static ModShaders instance;
	private ModShaders() {}

	public static ModShaders getInstance() {
		return instance;
	}

	public StandTranslucencyFramebuffer standTranslucencyFramebuffer;
	public TimeStopPostShader timeStopPostShader;
	public FrozenViewStill frozenViewStill;
	public TimeStopShaderManager timeStopShaderManager;
	public ResolvePostShader resolvePostShader;
	public ResolveShaderManager resolveShaderManager;
	@ApiStatus.Internal public List<RotpShader> _allShaders = new ArrayList<>();
	public ShaderInstance coreStandTranslucent;
	public ShaderInstance coreStandTranslucentUnlit;
	public ShaderInstance coreStandGlow;
	private ShaderInstance privateTargetBlit;
	private ShaderInstance privateTargetEntityMask;
	private ShaderInstance privateTargetSwirl;
	private ShaderInstance privateTargetDepthResolve;
	private ShaderInstance maskOutline;

	private void init() {
		Minecraft mc = Minecraft.getInstance();
		SequencedMap<RenderType, ByteBufferBuilder> fixedRenderBuffers = ClientReflection.getFixedBuffers(mc.renderBuffers().bufferSource());

		_allShaders.add(standTranslucencyFramebuffer = new StandTranslucencyFramebuffer(mc));
		timeStopShaderManager = new TimeStopShaderManager();
		resolveShaderManager = new ResolveShaderManager();
		_allShaders.add(timeStopPostShader = new TimeStopPostShader(mc, fixedRenderBuffers, timeStopShaderManager));
		// after the time-stop post chain at the same stage: a frozen player's still covers whatever was drawn
		_allShaders.add(frozenViewStill = new FrozenViewStill());
		_allShaders.add(resolvePostShader = new ResolvePostShader(mc, fixedRenderBuffers, resolveShaderManager));
	}

	public static void init(RegisterClientReloadListenersEvent event) {
		if (instance == null) {
			instance = new ModShaders();
			instance.init();
			ModClientResources.closeables.add(instance);
			event.registerReloadListener(instance);
			
			listen(NeoForge.EVENT_BUS);
		}
	}

	static void listen(IEventBus bus) {
		bus.addListener((RenderLevelStageEvent renderEvent) -> instance.frameRenderCallback(renderEvent));
		bus.addListener((ClientPlayerNetworkEvent.LoggingOut loggingOut) -> StandParticleBatch.dropLevelParticles());
	}
	
	// (this was written on 1.21.4 at first)
	// static GraphicsResourceAllocator resourcePoolCache;
	// @SubscribeEvent
	// public static void mcInit2(RenderLevelStageEvent.RegisterStageEvent event) {
	// 	resourcePoolCache = ClientReflection.getResourcePool(Minecraft.getInstance().gameRenderer);
	// }



	@Override
	public void close() {
		EntityMaskPostEffect.closeAtShutdown();
		AddonPostEffect.closeAtShutdown();
		for (RotpShader shader : _allShaders) {
			shader.close();
		}
		_allShaders.clear();
		MainTargetDepthKeeper.close();
	}

	@Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
		EntityMaskPostEffect.onResourceManagerReload(resourceManager);
		AddonPostEffect.onResourceManagerReload(resourceManager);
		resolveShaderManager.listManager().reload(resourceManager);
		resolveShaderManager.onResourceReload();
		for (RotpShader shader : _allShaders) {
			shader.loadPostShader(resourceManager);
		}
	}
	
	@SubscribeEvent
	public static void loadCoreShaders(RegisterShadersEvent event) {
		for (RotpShader shader : instance._allShaders) {
			shader.loadCoreShaders(event);
		}
		loadPrivateTargetCoreShader(event, JojoMod.resLoc("stand_translucent"), DefaultVertexFormat.NEW_ENTITY,
				shader -> instance.coreStandTranslucent = shader);
		loadPrivateTargetCoreShader(event, JojoMod.resLoc("stand_translucent_unlit"), DefaultVertexFormat.NEW_ENTITY,
				shader -> instance.coreStandTranslucentUnlit = shader);
		loadPrivateTargetCoreShader(event, JojoMod.resLoc("stand_glow"), DefaultVertexFormat.POSITION_COLOR,
				shader -> instance.coreStandGlow = shader);
		loadPrivateTargetCoreShader(event, ResourceLocation.withDefaultNamespace("position_tex"),
				DefaultVertexFormat.POSITION_TEX, shader -> instance.privateTargetBlit = shader);
		loadPrivateTargetCoreShader(event, JojoMod.resLoc("entity_mask"),
				DefaultVertexFormat.NEW_ENTITY, shader -> instance.privateTargetEntityMask = shader);
		loadPrivateTargetCoreShader(event, ResourceLocation.withDefaultNamespace("rendertype_energy_swirl"),
				DefaultVertexFormat.NEW_ENTITY, shader -> instance.privateTargetSwirl = shader);
		loadPrivateTargetCoreShader(event, JojoMod.resLoc("private_target_depth_resolve"),
				DefaultVertexFormat.POSITION_TEX, shader -> instance.privateTargetDepthResolve = shader);
		loadPrivateTargetCoreShader(event, JojoMod.resLoc("mask_outline"),
				DefaultVertexFormat.POSITION_TEX, shader -> instance.maskOutline = shader);
		StandAuraShaders.loadCoreShader(event);
		CoolingIcon.loadCoreShader(event);
		CosmosPictureFade.loadCoreShader(event);
	}

	/** Writes a private target's depth where it holds one (below 1.0); colour writes are the caller's to mask. */
	public static ShaderInstance privateTargetDepthResolve() {
		return instance != null ? instance.privateTargetDepthResolve : null;
	}

	/** Finds, for every texel, the nearest pixel of an entity mask (EntityMaskCompositeContext.findOutline). */
	public static ShaderInstance maskOutline() {
		return instance != null ? instance.maskOutline : null;
	}

	public static ShaderInstance privateTargetBlit() {
		return instance != null ? instance.privateTargetBlit : null;
	}

	/** Draws an entity's geometry into its mask, cut out by the picture in Sampler0 (EntityMaskPostEffect). */
	public static ShaderInstance privateTargetEntityMask() {
		return instance != null
				? instance.privateTargetEntityMask
				: null;
	}

	/** Light on an entity: its texture, moved by the texture matrix, in the vertex colours alone. */
	public static ShaderInstance privateTargetSwirl() {
		return instance != null ? instance.privateTargetSwirl : null;
	}

	public void resize(int width, int height) {
		EntityMaskPostEffect.resize(width, height);
		AddonPostEffect.resize(width, height);
		for (RotpShader shader : _allShaders) {
			shader.resize(width, height);
		}
	}
	
	private void frameRenderCallback(RenderLevelStageEvent event) {
		for (RotpShader shader : _allShaders) {
			shader.frameRenderCallback(event);
		}
		EntityMaskPostEffect.onFrame(event);
		AddonPostEffect.onFrame(event);
	}

	public void frameRenderCallback(RenderLevelStageEvent.Stage stage) {
		for (RotpShader shader : _allShaders) {
			shader.frameRenderCallback(stage);
		}
	}


	
	public static PostChain loadPostShaderChain(ResourceLocation path, RenderTarget targetBuffer) {
		ResourceLocation actualPath = Minecraft.getInstance().getResourceManager().getResource(path).isPresent()
				? path
				: path.withPath(p -> "shaders/post/" + p + ".json");
		Minecraft mc = Minecraft.getInstance();
		PostChain effect;
		try {
			effect = new PostChain(mc.getTextureManager(), mc.getResourceManager(), targetBuffer, actualPath);
			effect.resize(mc.getWindow().getWidth(), mc.getWindow().getHeight());
		} catch (IOException e) {
			JojoMod.getLogger().error("Failed to load shader: {}", actualPath, e);
			effect = null;
		} catch (JsonSyntaxException e) {
			JojoMod.getLogger().error("Failed to parse shader: {}", actualPath, e);
			effect = null;
		}
		return effect;
	}

	public static void prepareMainTargetPostChain(PostChain postChain) {
		if (postChain != null) {
			postChain.screenTarget = Minecraft.getInstance().getMainRenderTarget();
		}
	}
	
	public static void loadCoreShader(RegisterShadersEvent event, 
			ResourceLocation path, VertexFormat vertexFormat, 
			Consumer<ShaderInstance> init) {
		ResourceProvider resourceProvider = event.getResourceProvider();
		ShaderInstance shader;
		try {
			shader = new ShaderInstance(resourceProvider, path, vertexFormat);
			event.registerShader(shader, init);
		}
		catch (IOException e) {
			JojoMod.getLogger().error("Failed loading a core shader from the mod", e);
			init.accept(null);
		}
	}

	public static void loadPrivateTargetCoreShader(
			RegisterShadersEvent event,
			ResourceLocation path,
			VertexFormat vertexFormat,
			Consumer<ShaderInstance> init) {
		ResourceProvider resourceProvider = event.getResourceProvider();
		ShaderInstance shader;
		try {
			shader = new PrivateTargetShaderInstance(
					resourceProvider, path, vertexFormat);
			event.registerShader(shader, init);
		}
		catch (IOException e) {
			JojoMod.getLogger().error(
					"Failed loading a private-target core shader {}",
					path,
					e);
			init.accept(null);
		}
	}

}
