package rotp.addons.thefool.client;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.thefool.entity.SandCloneEntity;

/**
 * Draws a clone as what it copies: a client-only stand-in of the copied type (a remote player with the copied skin for a
 * player copy), never added to the level or ticked, posed from the clone each frame.
 */
public final class SandCloneRenderer extends EntityRenderer<SandCloneEntity> {
    private final Map<SandCloneEntity, Entity> proxies = new WeakHashMap<>();

    public SandCloneRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Nullable
    private Entity proxyFor(SandCloneEntity clone) {
        if (!(clone.level() instanceof ClientLevel level)) {
            return null;
        }
        Entity cached = proxies.get(clone);
        if (cached != null && cached.level() == level) {
            return cached;
        }
        if (clone.isPlayerCopy()) {
            UUID id = clone.getSkinOwner() != null ? clone.getSkinOwner() : clone.getUUID();
            cached = new RemotePlayer(level, new GameProfile(id, clone.getSkinName()));
        }
        else {
            EntityType<?> type = EntityType.byString(clone.getCopiedType()).orElse(null);
            cached = type != null ? type.create(level) : null;
            if (cached == null || cached instanceof SandCloneEntity) {
                return null;
            }
        }
        proxies.put(clone, cached);
        return cached;
    }

    @Override
    public void render(SandCloneEntity clone, float yaw, float partialTick, PoseStack ms, MultiBufferSource buf, int light) {
        Entity proxy = proxyFor(clone);
        if (proxy == null) {
            return;
        }
        proxy.setPos(clone.getX(), clone.getY(), clone.getZ());
        proxy.xo = clone.xo;
        proxy.yo = clone.yo;
        proxy.zo = clone.zo;
        proxy.setXRot(clone.getXRot());
        proxy.xRotO = clone.xRotO;
        proxy.setYRot(clone.getYRot());
        proxy.yRotO = clone.yRotO;
        proxy.tickCount = clone.tickCount;
        if (proxy instanceof LivingEntity p) {
            p.yBodyRot = clone.yBodyRot;
            p.yBodyRotO = clone.yBodyRotO;
            p.yHeadRot = clone.yHeadRot;
            p.yHeadRotO = clone.yHeadRotO;
            p.attackAnim = clone.attackAnim;
            p.oAttackAnim = clone.oAttackAnim;
            p.swinging = clone.swinging;
            p.hurtTime = clone.hurtTime;
            p.deathTime = clone.deathTime;
            p.setPose(clone.getPose());
            if (proxy.tickCount != lastAnimTick(p)) {
                p.calculateEntityAnimation(false);
            }
        }
        var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(proxy);
        if (renderer != null) {
            renderer.render(proxy, yaw, partialTick, ms, buf, light);
        }
    }

    private final Map<LivingEntity, Integer> animTicks = new WeakHashMap<>();

    private int lastAnimTick(LivingEntity proxy) {
        Integer last = animTicks.put(proxy, proxy.tickCount);
        return last != null ? last : -1;
    }

    @Override
    public ResourceLocation getTextureLocation(SandCloneEntity entity) {
        return ResourceLocation.withDefaultNamespace("textures/block/sand.png");
    }
}
