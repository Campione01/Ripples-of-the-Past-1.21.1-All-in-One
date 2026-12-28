package rotp.addons.tomboftheboom.client;

import java.util.OptionalInt;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import rotp.addons.tomboftheboom.TombAbility;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.core.api.client.render.AbilitySelectionVisualPolicies;

@Mod(value = TombOfTheBoomAddon.MOD_ID, dist = Dist.CLIENT)
public final class TombClient {
    public TombClient(IEventBus bus) {
        bus.addListener(TombClient::renderer);
        bus.addListener(TombClient::particles);
        bus.addListener(TombClient::setup);
    }

    private static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            TombRenderer.registerAnimations();
            // 1.16 greenSelection: a switch that is on is framed green
            AbilitySelectionVisualPolicies.register(TombOfTheBoomAddon.id("switch_on"),
                    query -> query.ability() instanceof TombAbility ability && ability.isOn(query.power())
                            ? OptionalInt.of(0xFF00FF00) : OptionalInt.empty());
        });
    }

    private static void renderer(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TombOfTheBoomAddon.STAND_ENTITY.get(), TombRenderer::new);
    }

    private static void particles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(TombOfTheBoomAddon.IRON_SAND.get(), sprites ->
                (type, level, x, y, z, dx, dy, dz) -> new Shaving(sprites, level, x, y, z, dx, dy, dz, false));
        event.registerSpriteSet(TombOfTheBoomAddon.BLOOD_FLECK.get(), sprites ->
                (type, level, x, y, z, dx, dy, dz) -> new Shaving(sprites, level, x, y, z, dx, dy, dz, true));
    }

    private static final class Shaving extends TextureSheetParticle {
        Shaving(SpriteSet sprites, ClientLevel level, double x, double y, double z,
                double dx, double dy, double dz, boolean blood) {
            super(level, x, y, z);
            xd = dx;
            yd = dy;
            zd = dz;
            lifetime = 6;
            // World light and the sprite's own colors apply to both materials.
            quadSize = blood ? 0.0675F : 0.09F;
            gravity = blood ? 0.09F : 0.025F;
            pickSprite(sprites);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }
}
