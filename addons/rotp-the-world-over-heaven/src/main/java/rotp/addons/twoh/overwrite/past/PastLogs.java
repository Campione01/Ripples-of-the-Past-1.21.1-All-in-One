package rotp.addons.twoh.overwrite.past;

import java.util.Optional;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.OverwriteMarks;

/**
 * Keeps every past on its being: saved with it, taken along when it turns into another being, and by a player through
 * death. A being that nothing happened to has none.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class PastLogs {
    static final ResourceLocation ID = TheWorldOverHeavenAddon.id("past");
    private static final AttachmentType<Kept> LOG = AttachmentType.builder(Kept::new).serialize(new Saved()).copyOnDeath().build();
    /** The one that the body being saved goes without. */
    @Nullable private static Kept leftOut;

    /** A log, or one as it was saved, which is read when somebody asks for it. */
    private static final class Kept {
        private PastLog log = new PastLog();
        @Nullable private CompoundTag unread;
        @Nullable private HolderLookup.Provider registries;

        PastLog log() {
            if (unread != null) {
                log = PastLog.load(unread, registries);
                unread = null;
                registries = null;
            }
            return log;
        }

        boolean isRewritten() {
            return unread == null ? !log.rewrites().isEmpty() : unread.contains(PastLog.REWRITES);
        }
    }

    private static final class Saved implements IAttachmentSerializer<CompoundTag, Kept> {
        @Override
        public Kept read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider registries) {
            var kept = new Kept();
            kept.unread = tag;
            kept.registries = registries;
            return kept;
        }

        @Nullable
        @Override
        public CompoundTag write(Kept kept, HolderLookup.Provider registries) {
            if (kept == leftOut) return null;
            if (kept.unread != null) return kept.unread.copy();
            return kept.log.isEmpty() ? null : kept.log.save(registries);
        }
    }

    private PastLogs() {}

    @SubscribeEvent
    static void register(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ID, () -> LOG);
    }

    /** Null when nothing is remembered of it. */
    @Nullable
    public static PastLog of(LivingEntity being) {
        Kept kept = being.getExistingDataOrNull(LOG);
        return kept == null ? null : kept.log();
    }

    /** Null when nothing in its past was written anew. For whoever asks all the time: a past without that is not even read. */
    @Nullable
    static PastLog rewritten(LivingEntity being) {
        Kept kept = being.getExistingDataOrNull(LOG);
        return kept == null || !kept.isRewritten() ? null : kept.log();
    }

    static PastLog orNew(LivingEntity being) {
        return being.getData(LOG).log();
    }

    /** The being as the game saves it, without its past. */
    static CompoundTag saveWithout(LivingEntity being) {
        leftOut = being.getExistingDataOrNull(LOG);
        try {
            return being.saveWithoutId(new CompoundTag());
        } finally {
            leftOut = null;
        }
    }

    static PastEntry add(LivingEntity being, Optional<PastBeing> other, PastDeed deed) {
        return add(being, PastEntry.at(PastWatch.now(being), other, deed));
    }

    static PastEntry add(LivingEntity being, PastEntry entry) {
        PastRules rules = PastRules.current();
        boolean dear = being instanceof Player || OverwriteMarks.hasPositionHistoryMark(being);
        return orNew(being).add(entry, rules, dear ? rules.log().entriesLong() : rules.log().entries());
    }

    static void tidy(LivingEntity being) {
        PastLog log = of(being);
        if (log != null && log.isEmpty()) being.removeData(LOG);
    }
}
