package rotp.addons.anubis.client.render;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import rotp.addons.anubis.flight.FlightSetup;
import rotp.addons.anubis.ground.GroundKeeper;

/** Everything the painters have to hook into the game before the first frame. */
public final class RenderSetup {
    private RenderSetup() {}

    public static void register(IEventBus modBus) {
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() -> {
            OurModels.register();
            BodyClips.register();
            JackalPass.register();
            FitFace.register();
            HipScabbard.register();
            LentSword.register();
            LedBody.register();
        }));
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerEntityRenderer(FlightSetup.FLYING_BLADE.get(), FlyingSword::new);
            event.registerEntityRenderer(GroundKeeper.LOOSE_BLADE.get(), LooseSword::new);
        });
        modBus.addListener((ModelEvent.BakingCompleted event) -> {
            BladeShapes.forgetAll();
            BladeCoats.forgetAll();
            Contour.forgetAll();
            SelfDrawnShapes.forgetAll();
            ShadePainter.forgetAll();
            SlashBladeLight.forgetAll();
            Slits.forgetAll();
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            // In singleplayer the server's levels come by here too, on its own thread.
            if (event.getLevel().isClientSide()) {
                BladeCoats.forgetAll();
                SelfDrawnShapes.forgetAll();
                ShadePainter.forgetAll();
                SelfDrawnSword.forgetAll();
                SlashBladeLight.forgetAll();
                Slits.forgetAll();
                JackalPass.forgetAll();
            }
        });
        SlashBladeLight.registerIfThere();
        LentSlashBlade.registerIfThere();
    }
}
