package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;

/**
 * What a being is only seen as. In everything else it stays what it is: its size, its strength, what it does, carries and obeys.
 * A look lies on the being as its other overwrites do, so it ends, is undone, dies and comes back with it like those. Both sides.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class Looks {
    /** What whoever sees the being is to draw. Made from its records, so it is not saved. */
    private static final AttachmentType<ConversionResult> SHOWN = AttachmentType.<ConversionResult>builder(() -> null)
            .sync(ConversionResult.STREAM_CODEC).build();

    private Looks() {}

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, TheWorldOverHeavenAddon.id("look"), () -> SHOWN);
    }

    /** What this being is seen as now, or null when it is seen as what it is. Both sides. */
    @Nullable
    public static ConversionResult of(Entity being) {
        return being.getExistingDataOrNull(SHOWN);
    }

    /** Lets a body that stands in for this being on a screen be seen as the being is. Client side: nothing is sent. */
    public static void lend(Entity being, Entity standIn) {
        ConversionResult look = of(being);
        if (look != null) standIn.setData(SHOWN, look);
    }

    /** Whether this overwrite of a being is a look: a real change of form is no state of it, but has a record of its own. */
    public static boolean is(StateRecord record) {
        return record.handler() == Handler.FORM;
    }

    /** What this look shows; empty for one whose mod is gone in a way that not even its name can be read. */
    public static Optional<ConversionResult> shown(StateRecord look) {
        return ConversionResult.read(look.option());
    }

    /** How a list calls a look. */
    public static Component label(ConversionResult shown) {
        return label(shown.name());
    }

    public static Component label(Component shown) {
        return Component.translatable("gui.rotp_twoh.form.look", shown);
    }

    /**
     * What stands against this look, {@link Code#OK} for nothing. Reach, parts and price are the caller's. Server side.
     *
     * @param form    the operation of a change of form
     * @param session the Heaven of the author that the look would end with, or null
     */
    public static Code refusal(ServerPlayer author, LivingEntity being, OverwriteOperationDefinition form, ConversionResult shown,
            @Nullable UUID session) {
        if (!being.isAlive()) return Code.TARGET_LOST;
        if (shown.blockState().filter(block -> !isVisible(block)).isPresent()) return Code.FORM_FORBIDDEN;
        if (shown.kind() == ConversionResult.Kind.CREATURE && shown.entityType().filter(being.getType()::equals).isPresent()
                || OverwriteStates.standing(author, being, form, shown.word(), 0, session) != null) {
            return Code.ALREADY_EXISTS;
        }
        return OverwriteStates.canWrite(author, being, form.id(), Handler.FORM, shown.word()) ? Code.OK : Code.LIMIT_REACHED;
    }

    /** Whether there is anything to see of this block. What has nothing would not change a look but take it away. Both sides. */
    public static boolean isVisible(BlockState block) {
        return block.getRenderShape() != RenderShape.INVISIBLE || !block.getFluidState().isEmpty()
                || block.getBlock() instanceof EntityBlock;
    }

    /**
     * Gives the being this look in place of the one it has. Server side.
     *
     * @param seconds how long it keeps it; 0 = until it is undone
     * @return false if nothing was changed
     */
    public static boolean write(ServerPlayer author, LivingEntity being, OverwriteOperationDefinition form, ConversionResult shown,
            int seconds, long soulsPaid, @Nullable UUID session) {
        return OverwriteStates.write(author, being, form.id(), Handler.FORM, shown.word(), 0, soulsPaid, author != being, List.of(),
                20L * seconds, 0, session);
    }

    /** Tells whoever sees the being what to draw by these records. A newer change of what it really is lies over its look. */
    static void sync(LivingEntity being, List<StateRecord> records) {
        ConversionResult now = null;
        for (StateRecord record : records) {
            if (is(record) && !isCovered(being, record)) now = shown(record).orElse(null);
        }
        if (now == null) {
            if (of(being) != null) being.removeData(SHOWN);
        } else if (!now.equals(of(being))) {
            being.setData(SHOWN, now);
        }
    }

    private static boolean isCovered(LivingEntity being, StateRecord look) {
        return being.level() instanceof ServerLevel level && ConversionService.form(level, being)
                .filter(form -> form.created() > look.createdGameTime()).isPresent();
    }
}
