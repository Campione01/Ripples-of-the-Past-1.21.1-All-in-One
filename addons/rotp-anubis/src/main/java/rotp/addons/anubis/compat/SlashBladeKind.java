package rotp.addons.anubis.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.mojang.logging.LogUtils;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;
import rotp.addons.anubis.api.HandTime;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.host.Hosts;

/**
 * The blades of SlashBlade: at the waist in their own scabbard, and out only while one of their combos runs. The mod is asked by
 * name, so it need not be there, and it is only asked: its buttons, its combos and what stands on its stacks stay its own.
 */
public final class SlashBladeKind implements HostKind {
    private static final String MOD_ID = "slashblade";
    private static final String PACKAGE = "mods.flammpfeil.slashblade.";
    private static final Set<ResourceLocation> AT_THE_WAIST = Set.of(id("none"), id("standby"));
    private static final ResourceLocation COMBO_STATE = id("blade_runtime_state");
    /** Longer than the pauses between the blows of one fight. */
    private static final int REST_TICKS = 60;
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Class<?> blade;
    /** {@code BladeStateAccess.of(ItemStack)}: an Optional of the blade's state. */
    private final MethodHandle stateOf;
    /** {@code ISlashBladeState.peekCurrentComboStateTicks(LivingEntity)}: how long, and which combo; the way of asking that changes nothing. */
    private final MethodHandle comboNow;
    /** It has answered in a way we do not know: from then on its blades count as ordinary swords. */
    private boolean silent;

    private SlashBladeKind() throws ReflectiveOperationException {
        ClassLoader loader = SlashBladeKind.class.getClassLoader();
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        blade = Class.forName(PACKAGE + "item.ItemSlashBlade", false, loader);
        stateOf = lookup.unreflect(Class.forName(PACKAGE + "capability.slashblade.BladeStateAccess", false, loader)
                .getMethod("of", ItemStack.class));
        comboNow = lookup.unreflect(Class.forName(PACKAGE + "capability.slashblade.ISlashBladeState", false, loader)
                .getMethod("peekCurrentComboStateTicks", LivingEntity.class));
    }

    /** Called once while the mod is built. If SlashBlade has another shape than we know, the log says so and its blades count as ordinary swords. */
    public static void registerIfThere() {
        if (!ModList.get().isLoaded(MOD_ID)) {
            return;
        }
        try {
            Hosts.register(new SlashBladeKind());
        } catch (ReflectiveOperationException | LinkageError unknown) {
            LOGGER.warn("This SlashBlade is not the one Anubis knows; its blades count as ordinary swords", unknown);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public boolean includes(ItemStack stack) {
        return blade.isInstance(stack.getItem());
    }

    @Override
    public boolean isDrawn(LivingEntity holder, InteractionHand hand, ItemStack stack, HandTime time) {
        if (silent) {
            return Hosts.ORDINARY.isDrawn(holder, hand, stack, time);
        }
        try {
            // Its combos run in the main hand only. A blade that has never run one lacks the state, and asking would write it there.
            return hand == InteractionHand.MAIN_HAND && stack.has(comboState()) && !AT_THE_WAIST.contains(combo(holder, stack));
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable unknown) {
            silent = true;
            LOGGER.error("SlashBlade cannot say which combo runs; its blades count as ordinary swords from now on", unknown);
            return false;
        }
    }

    private static DataComponentType<?> comboState() {
        return BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(COMBO_STATE)
                .orElseThrow(() -> new IllegalStateException("There is no component " + COMBO_STATE));
    }

    private ResourceLocation combo(LivingEntity holder, ItemStack stack) throws Throwable {
        Optional<?> state = (Optional<?>) stateOf.invoke(stack);
        Map.Entry<?, ?> now = (Map.Entry<?, ?>) comboNow.invoke(state.orElseThrow(), holder);
        return (ResourceLocation) now.getValue();
    }

    @Override
    public int restTicks() {
        return REST_TICKS;
    }

    @Override
    public boolean hasScabbardOfItsOwn() {
        return !silent;
    }
}
