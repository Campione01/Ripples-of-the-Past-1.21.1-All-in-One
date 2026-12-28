package rotp.core.impl.stands.goldexperience.client;

import java.util.HashSet;
import java.util.Set;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import org.joml.Quaternionf;

import rotp.core.core.JojoMod;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;

/**
 * A lifeform's portrait in the lifeform menu and in Choose Lifeform: the creature itself drawn small, as an inventory
 * draws its player.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class LifeformPortrait {
    // the owner: a lifeform that cannot be reverted from where the user is shows grey
    private static final int GREY_WASH = 0xB88A8F99;
    private static final float FACING = 205.0F;
    private static final float CAMERA_PITCH = 10.0F;
    private static final int LETTERS_WIDTH = 12;
    private static final Set<ResourceLocation> UNDRAWABLE = new HashSet<>();
    // the creature a portrait draws now: its name tag (a Coco Jumbo's shows always) stays out of the frame
    @Nullable private static Entity drawing;

    private LifeformPortrait() {}

    @SubscribeEvent
    public static void hideNameTag(RenderNameTagEvent event) {
        if (drawing != null && event.getEntity() == drawing) {
            event.setCanRender(TriState.FALSE);
        }
    }

    /**
     * @param live the lifeform as this client has it, if it does; else a creature of its kind is drawn
     */
    public static void render(GuiGraphics graphics, @Nullable Entity live, @Nullable ResourceLocation typeId,
            int x, int y, int size, boolean grey, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        EntityType<?> type = typeId != null ? BuiltInRegistries.ENTITY_TYPE.getOptional(typeId).orElse(null) : null;
        Entity entity = live;
        if (entity == null && type != null && mc.level != null && !UNDRAWABLE.contains(typeId)) {
            entity = EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), mc.level);
        }
        graphics.enableScissor(x, y, x + size, y + size);
        boolean drawn = entity != null && draw(graphics, entity, x, y, size, live != null ? partialTick : 1.0F);
        graphics.disableScissor();
        if (!drawn) {
            drawEgg(graphics, type, x, y, size);
        }
        if (grey) {
            graphics.pose().pushPose();
            // over the creature, which the inventory drawing puts in front of the page
            graphics.pose().translate(0, 0, 300);
            graphics.fill(x, y, x + size, y + size, GREY_WASH);
            graphics.pose().popPose();
        }
    }

    /** A lifeform to choose: a creature of its kind and variant, standing still. */
    public static void render(GuiGraphics graphics, EntitySubtype<?> subtype, int x, int y, int size) {
        Minecraft mc = Minecraft.getInstance();
        ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(subtype.vanillaType);
        Entity entity = mc.level != null && !UNDRAWABLE.contains(typeId)
                ? EntityTypeToInstance.getEntityInstance(subtype, mc.level) : null;
        graphics.enableScissor(x, y, x + size, y + size);
        boolean drawn = entity != null && draw(graphics, entity, x, y, size, 1.0F);
        graphics.disableScissor();
        if (!drawn) {
            drawEgg(graphics, subtype.vanillaType, x, y, size);
        }
    }

    /**
     * Only the creature of this kind and variant, as {@link #render(GuiGraphics, EntitySubtype, int, int, int)} draws it;
     * false, with nothing drawn, when it cannot be: no world, an invisible creature, a renderer that draws nothing, or one
     * that failed before.
     */
    public static boolean renderModel(GuiGraphics graphics, EntitySubtype<?> subtype, int x, int y, int size) {
        Minecraft mc = Minecraft.getInstance();
        ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(subtype.vanillaType);
        if (mc.level == null || UNDRAWABLE.contains(typeId)) {
            return false;
        }
        return renderModel(graphics, EntityTypeToInstance.getEntityInstance(subtype, mc.level), x, y, size);
    }

    /** {@link #renderModel(GuiGraphics, EntitySubtype, int, int, int)} for a creature made for the purpose (a variant). */
    public static boolean renderModel(GuiGraphics graphics, @Nullable Entity entity, int x, int y, int size) {
        if (entity == null || entity.isInvisible() || UNDRAWABLE.contains(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))
                || Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity) instanceof NoopRenderer) {
            return false;
        }
        graphics.enableScissor(x, y, x + size, y + size);
        boolean drawn = draw(graphics, entity, x, y, size, 1.0F);
        graphics.disableScissor();
        return drawn;
    }

    private static boolean draw(GuiGraphics graphics, Entity entity, int x, int y, int size, float partialTick) {
        float height = entity.getBbHeight();
        float extent = Math.max(height, entity.getBbWidth() * 1.3F);
        if (extent <= 0.0F) {
            return false;
        }
        float scale = size * 0.8F / extent;
        Quaternionf camera = new Quaternionf().rotateX(CAMERA_PITCH * Mth.DEG_TO_RAD);
        Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI).mul(camera);

        float yRot = entity.getYRot();
        float yRotO = entity.yRotO;
        float xRot = entity.getXRot();
        float xRotO = entity.xRotO;
        LivingEntity living = entity instanceof LivingEntity livingEntity ? livingEntity : null;
        float body = living != null ? living.yBodyRot : 0.0F;
        float bodyO = living != null ? living.yBodyRotO : 0.0F;
        float head = living != null ? living.yHeadRot : 0.0F;
        float headO = living != null ? living.yHeadRotO : 0.0F;
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        graphics.pose().pushPose();
        try {
            entity.setYRot(FACING);
            entity.yRotO = FACING;
            entity.setXRot(0.0F);
            entity.xRotO = 0.0F;
            if (living != null) {
                living.yBodyRot = FACING;
                living.yBodyRotO = FACING;
                living.yHeadRot = FACING;
                living.yHeadRotO = FACING;
            }
            graphics.pose().translate(x + size / 2.0F, y + size / 2.0F, 50.0F);
            graphics.pose().scale(scale, scale, -scale);
            graphics.pose().translate(0.0F, height / 2.0F, 0.0F);
            graphics.pose().mulPose(pose);
            Lighting.setupForEntityInInventory();
            dispatcher.overrideCameraOrientation(camera.conjugate(new Quaternionf()).rotateY((float) Math.PI));
            dispatcher.setRenderShadow(false);
            drawing = entity;
            RenderSystem.runAsFancy(() -> dispatcher.render(entity, 0.0, 0.0, 0.0, 0.0F, partialTick, graphics.pose(),
                    graphics.bufferSource(), LightTexture.FULL_BRIGHT));
            graphics.flush();
            return true;
        }
        catch (RuntimeException e) {
            ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            if (UNDRAWABLE.add(typeId)) {
                JojoMod.getLogger().warn("Could not draw a {} in the Gold Experience lifeform menu; showing its egg.", typeId, e);
            }
            return false;
        }
        finally {
            drawing = null;
            dispatcher.setRenderShadow(true);
            graphics.pose().popPose();
            Lighting.setupFor3DItems();
            entity.setYRot(yRot);
            entity.yRotO = yRotO;
            entity.setXRot(xRot);
            entity.xRotO = xRotO;
            if (living != null) {
                living.yBodyRot = body;
                living.yBodyRotO = bodyO;
                living.yHeadRot = head;
                living.yHeadRotO = headO;
            }
        }
    }

    /** What a portrait shows when the creature itself cannot be drawn. */
    public enum StandIn {
        EGG, TYPE_ICON, LETTERS, UNKNOWN
    }

    /**
     * Its egg first; with a world, the kind's head icon (or its letters); on the title screen the letters of its name
     * ({@link EntityTypeIcon} keeps the answer it finds without a world for good); a kind this game does not know: "?".
     */
    public static StandIn standIn(boolean knownKind, boolean hasEgg, boolean world) {
        if (!knownKind) {
            return StandIn.UNKNOWN;
        }
        if (hasEgg) {
            return StandIn.EGG;
        }
        return world ? StandIn.TYPE_ICON : StandIn.LETTERS;
    }

    /** The first letters of a name that fit in {@link #LETTERS_WIDTH} pixels, at least one; as {@link EntityTypeIcon}. */
    public static String initials(String name, ToIntFunction<String> width) {
        if (name.isEmpty()) {
            return "?";
        }
        int end = name.offsetByCodePoints(0, 1);
        while (end < name.length()) {
            int next = name.offsetByCodePoints(end, 1);
            if (width.applyAsInt(name.substring(0, next)) > LETTERS_WIDTH) {
                break;
            }
            end = next;
        }
        return name.substring(0, end);
    }

    private static void drawEgg(GuiGraphics graphics, @Nullable EntityType<?> type, int x, int y, int size) {
        Minecraft mc = Minecraft.getInstance();
        SpawnEggItem egg = SpawnEggItem.byId(type);
        int itemX = x + (size - 16) / 2;
        int itemY = y + (size - 16) / 2;
        switch (standIn(type != null, egg != null, mc.level != null)) {
            case EGG -> graphics.renderItem(new ItemStack(egg), itemX, itemY);
            case TYPE_ICON -> EntityTypeIcon.renderIcon(type, graphics.pose(), itemX, itemY);
            case LETTERS -> drawLetters(graphics, initials(type.getDescription().getString(), mc.font::width), itemX, itemY);
            case UNKNOWN -> drawLetters(graphics, "?", itemX, itemY);
        }
    }

    private static void drawLetters(GuiGraphics graphics, String letters, int itemX, int itemY) {
        Font font = Minecraft.getInstance().font;
        graphics.pose().pushPose();
        // over the frame a portrait sits in, as an item would be
        graphics.pose().translate(0, 0, 150);
        graphics.drawString(font, letters, itemX + (16 - font.width(letters)) / 2, itemY + (16 - font.lineHeight + 1) / 2,
                0xFFFFFFFF, false);
        graphics.pose().popPose();
    }
}
