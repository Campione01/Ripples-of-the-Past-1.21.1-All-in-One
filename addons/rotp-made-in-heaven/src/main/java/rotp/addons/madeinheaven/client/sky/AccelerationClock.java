package rotp.addons.madeinheaven.client.sky;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.item.ItemPropertyFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Vanilla's clock while an acceleration's time runs (PFB-17): its hand follows the day time the sky shows
 * (SkyClock.dial), turning with the day up to a speed that still reads as a turning hand, where vanilla's wobble after
 * the time of day would drift at random once the day turns faster than it follows. Elsewhere, and where there is no
 * day to read, the clock is vanilla's own.
 */
@OnlyIn(Dist.CLIENT)
final class AccelerationClock implements ClampedItemPropertyFunction {
    static final ResourceLocation TIME = ResourceLocation.withDefaultNamespace("time");
    private static final Logger LOGGER = LogUtils.getLogger();

    private final ItemPropertyFunction vanilla;

    private AccelerationClock(ItemPropertyFunction vanilla) {
        this.vanilla = vanilla;
    }

    /** At client setup, on the main thread: the clock's hand, around whatever hand it has now. */
    static void register() {
        ItemPropertyFunction vanilla = ItemProperties.getProperty(new ItemStack(Items.CLOCK), TIME);
        if (vanilla == null) {
            LOGGER.warn("The clock has no hand to follow the accelerating day; it keeps its own.");
            return;
        }
        ItemProperties.register(Items.CLOCK, TIME, (ItemPropertyFunction) new AccelerationClock(vanilla));
    }

    @Override
    public float unclampedCall(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity holder, int seed) {
        Entity entity = holder != null ? holder : stack.getEntityRepresentation();
        ClientLevel shown = level == null && entity != null && entity.level() instanceof ClientLevel client ? client : level;
        if (entity != null && shown != null && shown.dimensionType().natural() && SkyClock.running(shown)) {
            double dial = SkyClock.dial();
            if (Double.isFinite(dial)) {
                return (float) (dial - Math.floor(dial));
            }
        }
        return vanilla.call(stack, level, holder, seed);
    }
}
