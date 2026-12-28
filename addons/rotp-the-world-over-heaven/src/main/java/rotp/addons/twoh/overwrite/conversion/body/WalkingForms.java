package rotp.addons.twoh.overwrite.conversion.body;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.conversion.ConversionSettling;
import rotp.addons.twoh.overwrite.conversion.ConversionWalkers;
import rotp.addons.twoh.overwrite.conversion.portal.PortalPassage;

/** Who walks about as a block. The being stays itself; its form lies on it, is saved with it and comes back with it after a death. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class WalkingForms {
    private static final int RECORD_CHECK_TICKS = 20;
    private static final AttachmentType<WalkingForm> FORM = AttachmentType.<WalkingForm>builder(() -> null)
            .serialize(WalkingForm.CODEC).copyOnDeath().sync(WalkingForm.STREAM_CODEC).build();

    private WalkingForms() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.id("walking_block"), () -> FORM);
    }

    /** What this entity is while it walks about as a block, else null. Both sides. */
    @Nullable
    public static WalkingForm of(Entity entity) {
        return entity.getExistingDataOrNull(FORM);
    }

    /**
     * Makes this being a walking block, or another one than it is, where it stands, and tells everybody who sees it. Whether it
     * has room as that, and its record, are {@link ConversionWalkers}'. Server side.
     */
    public static void wear(LivingEntity being, WalkingForm form) {
        ConversionSettling.liftOff(being);
        BodyContents.fit(being, form.block());
        being.setData(FORM, form);
        if (!form.isPortal()) {
            being.stopRiding();
            being.ejectPassengers();
        }
        being.clearFire();
        Walkers.of(being.level()).see(being);
    }

    /** The same block has settled, walks on, or stands in its cell in another way now. {@link ConversionSettling} says when. Server side. */
    public static void change(LivingEntity being, WalkingForm form) {
        if (form.equals(of(being))) return;
        being.setData(FORM, form);
        Walkers.of(being.level()).see(being);
    }

    /**
     * Takes the form off a being where it stands; {@link ConversionWalkers#end} is the whole way back. Server side.
     *
     * @return false if it was no walking block
     */
    public static boolean end(LivingEntity being) {
        if (being.removeData(FORM) == null) return false;
        BodyContents.empty(being);
        Walkers.of(being.level()).see(being);
        being.clearFire();
        being.setAirSupply(being.getMaxAirSupply());
        // Falling did a block no harm, and the rest of that fall does the being none.
        if (!being.onGround()) being.fallDistance = (float) Math.min(0, being.level().getMinBuildHeight() - being.getY());
        return true;
    }

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity bearer)) return;
        WalkingForm form = of(bearer);
        if (form == null) return;
        // To a client its form comes when it is there already.
        Walkers.of(bearer.level()).see(bearer);
        if (!bearer.level().isClientSide) {
            if (bearer.tickCount == 1) ConversionWalkers.loaded(bearer);
            if (bearer.tickCount % RECORD_CHECK_TICKS == 0 && !ConversionWalkers.isOnRecord(bearer)) {
                ConversionWalkers.end(bearer);
                return;
            }
        }
        bearer.clearFire();
        if (form.isPortal()) PortalPassage.takeAlong(bearer);
        else if (bearer.level() instanceof ServerLevel level) {
            WalkingBody body = Walkers.bodyOf(bearer);
            if (body != null && body.isThere() && !body.isInWorld()) BodyElements.feel(body, level);
        }
    }
}
