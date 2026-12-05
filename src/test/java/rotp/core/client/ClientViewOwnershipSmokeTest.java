package rotp.core.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ClientViewOwnershipSmokeTest {
    private ClientViewOwnershipSmokeTest() {}

    public static void main(String[] args) throws IOException {
        Path source = args.length == 0 ? Path.of("src/main/java/rotp/core") : Path.of(args[0]);
        String tick = read(source.resolve("client/ClientTickHandler.java"));
        String frame = tick.substring(tick.indexOf("voidonFrameRender("), tick.indexOf("voidonLivingRender("));
        String forms = read(source.resolve("client/render/PlayerFormRenderer.java"));
        String turtle = read(source.resolve("mrpresident/client/MrPresidentClientEffects.java"));
        String consciousness = read(source.resolve("impl/stands/goldexperience/client/ControllerConsciousness.java"));
        String detachedHands = consciousness.substring(consciousness.indexOf("voidcancelHandsRender("),
                consciousness.indexOf("voidcancelPlayerRender("));

        int failures = 0;
        failures += check("a34d7014", frame.startsWith("voidonFrameRender(RenderFrameEvent.Preevent){Minecraftmc=Minecraft.getInstance();"
                        + "if(mc.gameMode==null||mc.level==null||mc.player==null||mc.player.level()!=mc.level){return;}"
                        + "ClientTimeStopHandler.applyLockedRotation(mc.player);")
                        && frame.contains("mc.level.entitiesForRendering()") && frame.contains("standEffect.onFrame(tickDelta)"),
                "World frame callbacks must wait for a connected player in the active level");
        failures += check("2f62d353", turtle.contains("PlayerFormRenderer.renderProxyWithNameTag(event,turtle,renderer,yaw,1.3F);")
                        && forms.contains("renderer.render(body,yaw,event.getPartialTick(),poseStack,")
                        && forms.contains("poseStack.popPose();}renderPlayerNameTag(event,event.getEntity(),body,scale);")
                        && forms.contains("((NameTagRenderer)event.getRenderer()).jojo_ripples$renderFormNameTag(player,")
                        && forms.contains("formAnchor.scale(scale).subtract(originalAnchor)"),
                "The scaled turtle proxy must forward the original player name above the body");
        failures += check("8e07df8d", forms.contains("if(local!=null&&mc.getCameraEntity()==local&&PlayerForms.form(local).isPresent())"
                        + "event.setCanceled(true);"),
                "A form may only suppress its own first-person hands");
        failures += check("de2f4894", detachedHands.contains("if(isSplitActive()&&mc.getCameraEntity()==consciousnessEntity){"
                        + "event.setCanceled(true);}"),
                "The detached consciousness must own the active camera when canceling hands");
        if (failures != 0) throw new AssertionError(failures + " client view ownership checks failed");
        System.out.println("ClientViewOwnershipSmokeTest: all 4 checks passed");
    }

    private static String read(Path source) throws IOException {
        return Files.readString(source).replaceAll("\\s+", "");
    }

    private static int check(String row, boolean condition, String message) {
        System.out.println((condition ? "PASS " : "FAIL ") + row + " " + message);
        return condition ? 0 : 1;
    }
}
