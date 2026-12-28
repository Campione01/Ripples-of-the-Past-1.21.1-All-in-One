package rotp.addons.twoh.client.overwrite.looks;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.body.WalkingBodyRenderer;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;

/** The life of the pictures, and what the one who only looks like something sees of himself. */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class LookClient {
    /** The beings of the level that have a look, by their number in it. */
    private static final Int2ObjectMap<LivingEntity> ORIGINALS = new Int2ObjectOpenHashMap<>();

    private LookClient() {}

    /** The look of the being of the level that this one has the number and the name of; null for that being itself. */
    @Nullable
    static ConversionResult lookOfOriginal(Entity phantom) {
        LivingEntity original = ORIGINALS.get(phantom.getId());
        return original != null && original != phantom && original.getUUID().equals(phantom.getUUID()) ? Looks.of(original) : null;
    }

    @SubscribeEvent
    public static void animate(EntityTickEvent.Post event) {
        if (!event.getEntity().level().isClientSide || !(event.getEntity() instanceof LivingEntity being)) return;
        if (Looks.of(being) != null) ORIGINALS.put(being.getId(), being);
        else forgetOriginal(being);
        if (!LookRenderer.replaces(being)) {
            LookBody.forget(being);
            return;
        }
        if (isUnseen(being)) return;
        ConversionResult look = LookRenderer.lookOf(being);
        LookBody body = LookBody.of(being, look);
        if (body != null) body.tick(being);
        else if (being.isAlive() && !being.isInvisible()) WalkingBodyRenderer.animateAs(being, look.blockState().orElseThrow());
    }

    /** Its phantoms are equal to it by their number. */
    private static void forgetOriginal(LivingEntity being) {
        if (ORIGINALS.get(being.getId()) == being) ORIGINALS.remove(being.getId());
    }

    /** Whoever looks out of his own eyes would have his picture's smoke in them. On a screen he sees himself. */
    private static boolean isUnseen(LivingEntity being) {
        Minecraft minecraft = Minecraft.getInstance();
        return being == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson() && minecraft.screen == null;
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() || !(event.getEntity() instanceof LivingEntity being)) return;
        LookBody.forget(being);
        forgetOriginal(being);
    }

    @SubscribeEvent
    public static void onLevelLeft(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        LookBody.forgetAll();
        ORIGINALS.clear();
    }

    /** The name is the being's, and drawn as such. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hideName(RenderNameTagEvent event) {
        if (LookRenderer.isPicture(event.getEntity())) event.setCanRender(TriState.FALSE);
    }

    /** His own arm would give him away to himself. What he holds is still to be seen. */
    @SubscribeEvent
    public static void hideArm(RenderArmEvent event) {
        if (event.getPlayer() == Minecraft.getInstance().getCameraEntity() && LookRenderer.replaces(event.getPlayer())) event.setCanceled(true);
    }
}
