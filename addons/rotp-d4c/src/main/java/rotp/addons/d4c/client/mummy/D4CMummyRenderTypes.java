package rotp.addons.d4c.client.mummy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.BiFunction;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;

import rotp.core.util.mod.LogOnce;
import rotp.addons.d4c.mummy.D4CMummyRouting;

import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * The texture an entity render type draws with, and the same type over another texture. The texture and the layering sit
 * in fields the access transformer leaves closed (CompositeRenderType#state, CompositeState#textureState and
 * #layeringState, EmptyTextureStateShard#cutoutTexture); they are read by reflection, once per type, so a renamed member
 * costs the dried look (every body takes the tint) and never the client's start. verifyD4CClientMixinTargets checks the
 * names against the development and the pinned NeoForge 21.1.257 client classes.
 */
final class D4CMummyRenderTypes {
    record Info(String name, boolean entityFormat, @Nullable ResourceLocation texture, boolean outline,
            @Nullable RenderStateShard.LayeringStateShard layering) {}

    private static final Map<RenderType, Info> SEEN = new WeakHashMap<>();
    @Nullable private static final Readers READERS = Readers.find();
    private static boolean warned;

    private D4CMummyRenderTypes() {}

    static Info inspect(RenderType type) {
        Info info = SEEN.get(type);
        if (info == null) {
            info = new Info(type.name, type.format() == DefaultVertexFormat.NEW_ENTITY, texture(type),
                    type.outline().isPresent(), D4CMummyRouting.LAYERED.contains(type.name) ? layering(type) : null);
            SEEN.put(type, info);
        }
        return info;
    }

    /** This type over another texture, or null for a type the look does not remake. */
    @Nullable
    static RenderType remake(Info info, ResourceLocation texture) {
        boolean outline = info.outline();
        return switch (info.name()) {
            case "entity_solid" -> RenderType.entitySolid(texture);
            case "entity_cutout" -> RenderType.entityCutout(texture);
            case "entity_cutout_no_cull" -> RenderType.entityCutoutNoCull(texture, outline);
            case "entity_cutout_no_cull_z_offset" -> RenderType.entityCutoutNoCullZOffset(texture, outline);
            case "entity_translucent" -> RenderType.entityTranslucent(texture, outline);
            case "entity_translucent_cull" -> RenderType.entityTranslucentCull(texture);
            case "entity_smooth_cutout" -> RenderType.entitySmoothCutout(texture);
            case "entity_no_outline" -> RenderType.entityNoOutline(texture);
            case "jojo_clothes" -> info.layering() == null ? null : Layered.CLOTHES.apply(texture, info.layering());
            case "jojo_skin_overlay" -> info.layering() == null ? null : Layered.SKIN_OVERLAY.apply(texture, info.layering());
            default -> null;
        };
    }

    static boolean readable() {
        return READERS != null;
    }

    @Nullable
    private static ResourceLocation texture(RenderType type) {
        if (READERS == null || !READERS.composite.isInstance(type)) {
            return null;
        }
        try {
            Object shard = READERS.textureState.get(READERS.state.invoke(type));
            Optional<?> texture = (Optional<?>) READERS.cutout.invoke(shard);
            return texture.orElse(null) instanceof ResourceLocation location ? location : null;
        }
        catch (ReflectiveOperationException | RuntimeException e) {
            if (!warned) {
                warned = true;
                LogUtils.getLogger().warn("D4C could not read the texture of {}; mummified bodies take the tint", type, e);
            }
            return null;
        }
    }

    @Nullable
    private static RenderStateShard.LayeringStateShard layering(RenderType type) {
        if (READERS == null || !READERS.composite.isInstance(type)) {
            return null;
        }
        try {
            return (RenderStateShard.LayeringStateShard) READERS.layeringState.get(READERS.state.invoke(type));
        }
        catch (ReflectiveOperationException | RuntimeException e) {
            LogOnce.debug(LogUtils.getLogger(), type.getClass(), "Mummy render type {} has no readable layering", type, e);
            return null;
        }
    }

    /** The core's clothes and skin overlay types ({@link D4CMummyRouting#LAYERED}) with the layering of the original. */
    private static final class Layered extends RenderType {
        static final BiFunction<ResourceLocation, LayeringStateShard, RenderType> CLOTHES =
                Util.memoize((texture, layering) -> type("jojo_clothes", RENDERTYPE_ENTITY_CUTOUT_NO_CULL_SHADER,
                        NO_TRANSPARENCY, false, texture, layering));
        static final BiFunction<ResourceLocation, LayeringStateShard, RenderType> SKIN_OVERLAY =
                Util.memoize((texture, layering) -> type("jojo_skin_overlay", RENDERTYPE_ENTITY_TRANSLUCENT_SHADER,
                        TRANSLUCENT_TRANSPARENCY, true, texture, layering));

        private Layered() {
            super("rotp_d4c_layered_types", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, false,
                    () -> {}, () -> {});
        }

        private static RenderType type(String name, ShaderStateShard shader, TransparencyStateShard transparency,
                boolean sortOnUpload, ResourceLocation texture, LayeringStateShard layering) {
            return create(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, true, sortOnUpload,
                    CompositeState.builder()
                            .setShaderState(shader)
                            .setTextureState(new TextureStateShard(texture, false, false))
                            .setTransparencyState(transparency)
                            .setCullState(NO_CULL)
                            .setLightmapState(LIGHTMAP)
                            .setOverlayState(OVERLAY)
                            .setLayeringState(layering)
                            .createCompositeState(true));
        }
    }

    private record Readers(Class<?> composite, Method state, Field textureState, Field layeringState, Method cutout) {
        @Nullable
        static Readers find() {
            try {
                Class<?> composite = Class.forName("net.minecraft.client.renderer.RenderType$CompositeRenderType");
                Method state = composite.getDeclaredMethod("state");
                Field textureState = RenderType.CompositeState.class.getDeclaredField("textureState");
                Field layeringState = RenderType.CompositeState.class.getDeclaredField("layeringState");
                Method cutout = RenderStateShard.EmptyTextureStateShard.class.getDeclaredMethod("cutoutTexture");
                state.setAccessible(true);
                textureState.setAccessible(true);
                layeringState.setAccessible(true);
                cutout.setAccessible(true);
                return new Readers(composite, state, textureState, layeringState, cutout);
            }
            catch (ReflectiveOperationException | RuntimeException e) {
                LogUtils.getLogger().warn("D4C cannot read entity render type textures; mummified bodies take the tint",
                        e);
                return null;
            }
        }
    }
}
