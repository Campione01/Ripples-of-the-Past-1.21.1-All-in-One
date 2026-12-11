package rotp.addons.d4c.client.mummy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.logging.LogUtils;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * The texture a vanilla entity render type draws with, and the same type over another texture. The texture sits in
 * fields the access transformer leaves closed (CompositeRenderType#state, CompositeState#textureState,
 * EmptyTextureStateShard#cutoutTexture); they are read by reflection, once per type, so a renamed member costs the
 * dried look (every body takes the tint) and never the client's start. verifyD4CClientMixinTargets checks the names
 * against the development and the pinned NeoForge 21.1.257 client classes.
 */
final class D4CMummyRenderTypes {
    record Info(String name, boolean entityFormat, @Nullable ResourceLocation texture, boolean outline) {}

    private static final Map<RenderType, Info> SEEN = new WeakHashMap<>();
    @Nullable private static final Readers READERS = Readers.find();
    private static boolean warned;

    private D4CMummyRenderTypes() {}

    static Info inspect(RenderType type) {
        Info info = SEEN.get(type);
        if (info == null) {
            info = new Info(type.name, type.format() == DefaultVertexFormat.NEW_ENTITY, texture(type),
                    type.outline().isPresent());
            SEEN.put(type, info);
        }
        return info;
    }

    /** The vanilla type of this name over another texture, or null for a type the look does not remake. */
    @Nullable
    static RenderType remake(String name, ResourceLocation texture, boolean outline) {
        return switch (name) {
            case "entity_solid" -> RenderType.entitySolid(texture);
            case "entity_cutout" -> RenderType.entityCutout(texture);
            case "entity_cutout_no_cull" -> RenderType.entityCutoutNoCull(texture, outline);
            case "entity_cutout_no_cull_z_offset" -> RenderType.entityCutoutNoCullZOffset(texture, outline);
            case "entity_translucent" -> RenderType.entityTranslucent(texture, outline);
            case "entity_translucent_cull" -> RenderType.entityTranslucentCull(texture);
            case "entity_smooth_cutout" -> RenderType.entitySmoothCutout(texture);
            case "entity_no_outline" -> RenderType.entityNoOutline(texture);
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

    private record Readers(Class<?> composite, Method state, Field textureState, Method cutout) {
        @Nullable
        static Readers find() {
            try {
                Class<?> composite = Class.forName("net.minecraft.client.renderer.RenderType$CompositeRenderType");
                Method state = composite.getDeclaredMethod("state");
                Field textureState = RenderType.CompositeState.class.getDeclaredField("textureState");
                Method cutout = RenderStateShard.EmptyTextureStateShard.class.getDeclaredMethod("cutoutTexture");
                state.setAccessible(true);
                textureState.setAccessible(true);
                cutout.setAccessible(true);
                return new Readers(composite, state, textureState, cutout);
            }
            catch (ReflectiveOperationException | RuntimeException e) {
                LogUtils.getLogger().warn("D4C cannot read entity render type textures; mummified bodies take the tint",
                        e);
                return null;
            }
        }
    }
}
