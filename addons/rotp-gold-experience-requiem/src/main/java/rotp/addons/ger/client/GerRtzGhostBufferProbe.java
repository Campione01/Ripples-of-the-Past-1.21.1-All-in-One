package rotp.addons.ger.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;

import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;
import rotp.core.impl.stands.goldexperience.client.GEImbuedGlint;

/**
 * The buffers the rewind's ghost copies are drawn into, checked outside the game as
 * java rotp.addons.ger.client.GerRtzGhostBufferProbe. A held enchanted item, a shield, a trident, a compass, an elytra or
 * an item marked by Gold Experience asks for two materials at once (an enchantment glint and its own) and then writes
 * every vertex to both. A private source that serves the glint from its shared batch ends the first consumer's batch when
 * the second is asked for: "Not building!" on the first vertex, which crashed the client on the first frame of a
 * time-erase rewind. The ghost copies carry no glint at all: a glint has no vertex colour to take the copy's fade and
 * gold from, and the blend of the ghosts would draw it at full strength. So every glint material, the game's and the
 * mods', is a position-and-texture material that is asked for, written to and never drawn.
 * There is no GL context here, so no check writes a vertex that a flush would have to draw: a batch with vertices that is
 * ended raises an error of its own, which the check reports as the failure it is. Exit code 1 and every failed case when
 * anything is wrong. NeoForge logs one "Sheets loaded too early" error with a stack trace on the first ghost material
 * outside the game; it is not a failure of the check.
 */
public final class GerRtzGhostBufferProbe {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath("geraddon", "textures/entity/ghost_check.png");
    private static final ResourceLocation OTHER_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("geraddon", "textures/entity/ghost_check_other.png");
    private static final float ALPHA = 0.4F;
    /** The glint types of Scary Monsters' DinosaurGlint, a module this one does not depend on: all POSITION_TEX quads. */
    private static final List<String> DINOSAUR_GLINTS = List.of(
            "scary_monsters_armor_entity_glint",
            "scary_monsters_glint_translucent",
            "scary_monsters_glint",
            "scary_monsters_model_glint",
            "scary_monsters_entity_glint",
            "scary_monsters_entity_glint_direct");

    private static int checks;
    private static final List<String> failures = new ArrayList<>();

    private GerRtzGhostBufferProbe() {}

    public static void main(String[] args) {
        // RenderType's class initialisation reaches the item and block registries, which need a mod list to be bootstrapped
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        RenderSystem.initRenderThread();
        List<Glint> glints = glints();
        everyGlintIsAPositionAndTextureMaterial(glints);
        everyGlintStaysWritableWithItsBase(glints);
        everyGlintIsDroppedNotDrawn(glints);
        aGlintDoesNotFlushTheBaseBatchItAccompanies(glints);
        vanillasOwnFoilBuffersAreWritable();
        goldExperiencesFoilBuffersAreWritable();
        plainMaterialsStillEndEachOther();
        aFrameEndsAndTheNextOneStartsClean();
        aRequestOutsideTheRewindsScopeIsRefused();
        if (!failures.isEmpty()) {
            System.err.println("GerRtzGhostBufferProbe FAILED (" + failures.size() + " of " + checks + " checks):");
            failures.forEach(failure -> System.err.println("  " + failure));
            System.exit(1);
        }
        System.out.println("GerRtzGhostBufferProbe passed (" + checks + " checks)");
    }

    private static Ghost ghost() {
        ByteBufferBuilder shared = new ByteBufferBuilder(8192);
        GerRtzAlphaBlendBufferSource source = GerRtzAlphaBlendBufferSource.over(shared);
        source.setRenderTarget(0, 0, 0, 0, 16, 16);
        return new Ghost(source, GerRtzGhostTrailRenderer.copyBuffer(source, ALPHA));
    }

    /** The glint materials known to be asked for beside another: vanilla's five, Gold Experience's, the mods' kind. */
    private static List<Glint> glints() {
        List<Glint> glints = new ArrayList<>();
        glints.add(new Glint("glint", RenderType.glint()));
        glints.add(new Glint("glintTranslucent", RenderType.glintTranslucent()));
        glints.add(new Glint("entityGlint", RenderType.entityGlint()));
        glints.add(new Glint("entityGlintDirect", RenderType.entityGlintDirect()));
        glints.add(new Glint("armorEntityGlint", RenderType.armorEntityGlint()));
        RenderType goldExperience = goldExperienceGlint();
        if (goldExperience != null) {
            glints.add(new Glint("GE glint", goldExperience));
        }
        // its translucent twin is only asked for by a foilBuffer that needs the game's options
        glints.add(new Glint("stand-in for GE's translucent glint", new ModGlint("jojo_ge_glint_translucent")));
        glints.add(new Glint("a mod's glint", new ModGlint("probe_mod_glint")));
        for (String name : DINOSAUR_GLINTS) {
            glints.add(new Glint(name, new ModGlint(name)));
        }
        return glints;
    }

    /** The material Gold Experience's foilBufferDirect asks for beside the one it is given, as the game's source sees it. */
    private static RenderType goldExperienceGlint() {
        try {
            List<RenderType> asked = new ArrayList<>();
            Ghost ghost = ghost();
            GEImbuedGlint.foilBufferDirect(
                    type -> {
                        asked.add(type);
                        return ghost.copy().getBuffer(type);
                    },
                    RenderType.entityCutout(TEXTURE),
                    new ItemStack(Items.DIAMOND_SWORD),
                    ItemDisplayContext.GROUND,
                    new PoseStack());
            return asked.get(0);
        }
        catch (RuntimeException | LinkageError failure) {
            failed("GEImbuedGlint's glint could not be asked for: " + failure);
            return null;
        }
    }

    /** What the ghosts' drop rule rests on: a glint is the one material of the game with positions and textures only. */
    private static void everyGlintIsAPositionAndTextureMaterial(List<Glint> glints) {
        for (Glint glint : glints) {
            if (glint.type().format() == DefaultVertexFormat.POSITION_TEX) {
                passed();
            }
            else {
                failed(glint.name() + " is not a position-and-texture material");
            }
        }
    }

    /** What vanilla's getFoilBuffer, getFoilBufferDirect and getArmorFoilBuffer make of two materials. */
    private static void everyGlintStaysWritableWithItsBase(List<Glint> glints) {
        for (Glint glint : glints) {
            for (boolean glintFirst : new boolean[] {true, false}) {
                Ghost ghost = ghost();
                writes(
                        glint.name() + (glintFirst ? " asked before its base" : " asked after its base"),
                        () -> {
                            VertexConsumer first = ghost.copy().getBuffer(glintFirst ? glint.type() : RenderType.entityCutout(TEXTURE));
                            VertexConsumer second = ghost.copy().getBuffer(glintFirst ? RenderType.entityCutout(TEXTURE) : glint.type());
                            return VertexMultiConsumer.create(first, second);
                        });
            }
        }
    }

    /** A glint leaves nothing to draw: ending the frame's batch would raise the error of a draw without GL otherwise. */
    private static void everyGlintIsDroppedNotDrawn(List<Glint> glints) {
        for (Glint glint : glints) {
            Ghost ghost = ghost();
            try {
                quad(ghost.copy().getBuffer(glint.type()));
                ghost.source().endBatch();
                passed();
            }
            catch (RuntimeException | Error failure) {
                failed(glint.name() + " was kept for drawing: " + failure);
            }
        }
    }

    /** Asking for a glint must not draw the batch of what it lies on, which still takes vertices. */
    private static void aGlintDoesNotFlushTheBaseBatchItAccompanies(List<Glint> glints) {
        for (Glint glint : glints) {
            Ghost ghost = ghost();
            try {
                VertexConsumer base = ghost.copy().getBuffer(RenderType.entityCutout(TEXTURE));
                quad(base);
                VertexConsumer glintConsumer = ghost.copy().getBuffer(glint.type());
                quad(base);
                quad(glintConsumer);
                passed();
            }
            catch (RuntimeException failure) {
                failed(glint.name() + " asked for after its base has vertices: " + failure);
            }
        }
    }

    /** The same through vanilla's own methods, which are what the item, armor and compass renderers call. */
    private static void vanillasOwnFoilBuffersAreWritable() {
        Ghost armor = ghost();
        writes(
                "getArmorFoilBuffer (an elytra)",
                () -> ItemRenderer.getArmorFoilBuffer(armor.copy(), RenderType.armorCutoutNoCull(TEXTURE), true));
        Ghost held = ghost();
        writes(
                "getFoilBufferDirect without an entity (a held enchanted item, a shield)",
                () -> ItemRenderer.getFoilBufferDirect(held.copy(), RenderType.entityCutout(TEXTURE), true, true));
        Ghost trident = ghost();
        writes(
                "getFoilBufferDirect on an entity (a trident)",
                () -> ItemRenderer.getFoilBufferDirect(trident.copy(), RenderType.entityCutout(TEXTURE), false, true));
        Ghost compass = ghost();
        writes(
                "getCompassFoilBuffer (a compass, a clock)",
                () -> ItemRenderer.getCompassFoilBuffer(
                        compass.copy(), RenderType.entityCutout(TEXTURE), new PoseStack().last()));
    }

    /** What the imbued-with-life glint of a marked item asks for; its foilBuffer needs the game's options and is not run. */
    private static void goldExperiencesFoilBuffersAreWritable() {
        Ghost held = ghost();
        writes(
                "GEImbuedGlint.foilBufferDirect (a marked item held or dropped)",
                () -> GEImbuedGlint.foilBufferDirect(
                        held.copy(), RenderType.entityCutout(TEXTURE), new ItemStack(Items.DIAMOND_SWORD),
                        ItemDisplayContext.GROUND, new PoseStack()));
        Ghost clock = ghost();
        writes(
                "GEImbuedGlint.foilBufferDirect (a marked clock)",
                () -> GEImbuedGlint.foilBufferDirect(
                        clock.copy(), RenderType.entityCutout(TEXTURE), new ItemStack(Items.CLOCK),
                        ItemDisplayContext.GUI, new PoseStack()));
        Ghost compass = ghost();
        writes(
                "GEImbuedGlint.compassFoilBuffer",
                () -> GEImbuedGlint.compassFoilBuffer(
                        compass.copy(), RenderType.entityCutout(TEXTURE), new PoseStack().last()));
    }

    /** Every other material keeps the order it is asked for, which the ghosts' look rests on. */
    private static void plainMaterialsStillEndEachOther() {
        RenderType[] plain = {
                RenderType.entityCutout(TEXTURE),
                RenderType.entityTranslucent(TEXTURE),
                RenderType.armorCutoutNoCull(TEXTURE),
                RenderType.eyes(TEXTURE),
                RenderType.lines()};
        String[] names = {"entityCutout", "entityTranslucent", "armorCutoutNoCull", "eyes", "lines"};
        for (int i = 0; i < plain.length; i++) {
            Ghost ghost = ghost();
            VertexConsumer first = ghost.copy().getBuffer(plain[i]);
            ghost.copy().getBuffer(RenderType.entityCutout(OTHER_TEXTURE));
            if (isOpen(first)) {
                failed(names[i] + " was still open after another material was asked for");
            }
            else {
                passed();
            }
        }
    }

    /** Nothing is left open or stale after the end of a frame's batch: the next frame asks and writes the same way. */
    private static void aFrameEndsAndTheNextOneStartsClean() {
        Ghost ghost = ghost();
        ghost.copy().getBuffer(RenderType.glint());
        VertexConsumer base = ghost.copy().getBuffer(RenderType.entityCutout(TEXTURE));
        ghost.source().endBatch();
        if (isOpen(base)) {
            failed("a batch was still open after the end of the frame");
        }
        else {
            passed();
        }
        writes(
                "the frame after an ended batch",
                () -> VertexMultiConsumer.create(
                        ghost.copy().getBuffer(RenderType.glint()),
                        ghost.copy().getBuffer(RenderType.entityCutout(TEXTURE))));
    }

    /** A source whose render target is not captured serves nothing, a dropped glint included. */
    private static void aRequestOutsideTheRewindsScopeIsRefused() {
        GerRtzAlphaBlendBufferSource source = GerRtzAlphaBlendBufferSource.over(new ByteBufferBuilder(1024));
        refused("before the target is captured", source, RenderType.glint());
        refused("before the target is captured", source, RenderType.entityCutout(TEXTURE));
        source.setRenderTarget(0, 0, 0, 0, 16, 16);
        source.clearRenderTarget();
        refused("after the target is cleared", source, RenderType.glint());
        refused("after the target is cleared", source, RenderType.entityCutout(TEXTURE));
    }

    private static void refused(String when, GerRtzAlphaBlendBufferSource source, RenderType type) {
        try {
            source.getBuffer(type);
            failed("a request was served " + when);
        }
        catch (IllegalStateException refusal) {
            passed();
        }
    }

    private static boolean isOpen(VertexConsumer consumer) {
        try {
            vertex(consumer, 0);
            return true;
        }
        catch (IllegalStateException ended) {
            return false;
        }
    }

    private static void writes(String name, Supplier<VertexConsumer> consumer) {
        try {
            quad(consumer.get());
            passed();
        }
        catch (RuntimeException failure) {
            failed(name + ": " + failure);
        }
    }

    private static void quad(VertexConsumer consumer) {
        for (int corner = 0; corner < 4; corner++) {
            vertex(consumer, corner);
        }
    }

    /** A whole vertex, the call that ended in "Not building!" in the game. */
    private static void vertex(VertexConsumer consumer, int corner) {
        consumer.addVertex(corner & 1, corner >> 1, 0.0F, 0xFFFFFFFF, 0.0F, 0.0F, 0, 0, 0.0F, 1.0F, 0.0F);
    }

    private static void passed() {
        checks++;
    }

    private static void failed(String message) {
        checks++;
        failures.add(message);
    }

    private record Ghost(GerRtzAlphaBlendBufferSource source, MultiBufferSource copy) {}

    private record Glint(String name, RenderType type) {}

    /**
     * A glint of a mod: what its mixins register for the item renderer's foil buffers, in the game's own format. Drawing
     * it is an error: the setup of a material without a client is one for the game's own, and a stand-in that did
     * nothing would go on to call GL, which ends the process without a GL context instead of failing the check.
     */
    private static final class ModGlint extends RenderType {
        @Deprecated
        private ModGlint(String name) {
            super(
                    name,
                    DefaultVertexFormat.POSITION_TEX,
                    VertexFormat.Mode.QUADS,
                    1536,
                    false,
                    false,
                    () -> {
                        throw new IllegalStateException(name + " was drawn");
                    },
                    () -> {});
        }
    }
}
