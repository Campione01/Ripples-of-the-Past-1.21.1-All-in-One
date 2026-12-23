package rotp.core.client.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.world.entity.WalkAnimationState;
import net.minecraft.world.phys.Vec3;

/** Checks the form render handoff and attachment arithmetic without starting a client. */
public final class PlayerFormNameTagSmokeTest {
    private PlayerFormNameTagSmokeTest() {}

    public static void main(String[] args) throws IOException {
        Path root = Path.of("src/main/java/rotp/core");
        Path renderer = args.length == 0 ? root.resolve("client/render/PlayerFormRenderer.java") : Path.of(args[0]);
        String render = compact(renderer);
        String handoff = "renderPlayerNameTag(event,event.getEntity(),body,scale);";
        int proxyRender = render.indexOf("renderer.render(body,");
        int nameRender = render.indexOf(handoff);
        require(proxyRender >= 0 && nameRender > proxyRender && nameRender == render.lastIndexOf(handoff),
                "The proxy draw must be followed by one original-player name tag");
        require(render.contains("finally{drawingProxy=previousProxy;poseStack.popPose();}" + handoff)
                        && render.contains("if(event.getEntity()==drawingProxy)event.setCanRender(TriState.FALSE);"),
                "Only the proxy's name plate must be suppressed during its render");
        require(render.contains("((NameTagRenderer)event.getRenderer()).jojo_ripples$renderFormNameTag(player,partialTick,")
                        && !render.contains("setCustomName(") && !render.contains("setCustomNameVisible("),
                "The original renderer and player must supply the name");
        require(render.contains("player.getAttachments().getNullable(EntityAttachment.NAME_TAG,")
                        && render.contains("body.getAttachments().getNullable(EntityAttachment.NAME_TAG,")
                        && render.contains("poseStack.translate(offset.x,offset.y,offset.z);")
                        && render.contains("finally{poseStack.popPose();}"),
                "The name tag must use the live form attachment with a scoped pose offset");

        String mixin = compact(root.resolve("mixin/client/render/LivingEntityRendererFormNameTagMixin.java"));
        require(mixin.contains("@Mixin(LivingEntityRenderer.class)") && mixin.contains("extendsEntityRenderer<LivingEntity>")
                        && mixin.contains("super.render(player,player.getYRot(),partialTick,poseStack,buffer,packedLight);"),
                "The bridge must use the native name event and the player's virtual name methods");
        String config = compact(Path.of("src/main/resources/jojo_ripples.mixins.json"));
        require(config.contains("\"client\":[") && config.indexOf("\"client.render.LivingEntityRendererFormNameTagMixin\"")
                        > config.indexOf("\"client\":["),
                "The bridge must be installed on the client");

        Vec3 playerAnchor = new Vec3(0.0, 1.8, 0.0);
        for (Vec3 formAnchor : new Vec3[] { new Vec3(0.0, 1.95, 0.0), new Vec3(-0.25, 0.98, 0.5), playerAnchor }) {
            for (float scale : new float[] { 1.0F, 1.3F }) {
                Vec3 offset = PlayerFormRenderer.nameTagOffset(playerAnchor, formAnchor, scale);
                require(playerAnchor.add(offset).distanceToSqr(formAnchor.scale(scale)) < 1.0E-12,
                        "Form attachment mismatch for " + formAnchor + " at scale " + scale);
            }
        }
        require(Vec3.ZERO.equals(PlayerFormRenderer.nameTagOffset(null, playerAnchor, 1.0F))
                        && Vec3.ZERO.equals(PlayerFormRenderer.nameTagOffset(playerAnchor, null, 1.0F)),
                "Missing name attachments must retain the player's original placement");
        verifyTheWalkIsThePlayers();
        System.out.println("PlayerFormNameTagSmokeTest passed");
    }

    private static void verifyTheWalkIsThePlayers() {
        WalkAnimationState player = new WalkAnimationState();
        WalkAnimationState form = new WalkAnimationState();
        for (float speed : new float[] { 0.3F, 1.0F, 1.0F, 0.6F, 0.0F, 0.0F }) {
            player.update(speed, 0.4F);
            for (int frame = 0; frame < 20; frame++) {
                PlayerFormRenderer.copyWalk(player, form);
                float partialTick = frame / 20.0F;
                require(Math.abs(form.position(partialTick) - player.position(partialTick)) < 1.0E-5F
                                && Math.abs(form.speed(partialTick) - player.speed(partialTick)) < 1.0E-6F,
                        "Frame " + frame + " of a tick at walk speed " + speed + ": the form is at " + form.position(partialTick)
                                + " with " + form.speed(partialTick) + ", the player at " + player.position(partialTick)
                                + " with " + player.speed(partialTick));
            }
        }
    }

    private static String compact(Path path) throws IOException {
        return Files.readString(path).replaceAll("\\s+", "");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
