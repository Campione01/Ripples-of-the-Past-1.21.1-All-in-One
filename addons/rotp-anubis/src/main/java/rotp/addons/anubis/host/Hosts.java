package rotp.addons.anubis.host;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.HandTime;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.SwordStacks;

/** Which swords the spirit can live in, and of what kind each is. Both sides. */
public final class Hosts {
    /** For packs: things that are no swords to the game and can hold it all the same. */
    public static final TagKey<Item> CAN_HOST = TagKey.create(Registries.ITEM, AnubisAddon.id("can_host"));
    /** For packs, and for what belongs to another Stand. Goes before everything else. */
    public static final TagKey<Item> CANNOT_HOST = TagKey.create(Registries.ITEM, AnubisAddon.id("cannot_host"));

    private static final List<HostKind> KINDS = new CopyOnWriteArrayList<>();
    /** Whatever has no scabbard and no moves of its own that we could ask: held on purpose, it is out. */
    public static final HostKind ORDINARY = new OrdinarySword();

    private Hosts() {}

    /** While mods are built: the first kind that includes a stack counts for it, before the ordinary sword. */
    public static void register(HostKind kind) {
        KINDS.add(kind);
    }

    /** Never null; whatever no other kind includes is an ordinary sword. */
    public static HostKind kindOf(ItemStack stack) {
        for (HostKind kind : KINDS) {
            if (kind.includes(stack)) {
                return kind;
            }
        }
        return ORDINARY;
    }

    /** {@link HostKind#part}. */
    public static SwordPart partOf(ItemStack stack) {
        return kindOf(stack).part(stack);
    }

    /** Whether the spirit could move into this stack: a whole sword that is not its home already. */
    public static boolean canHost(ItemStack stack) {
        return Dwelling.of(stack) == null && canBeHome(stack) && partOf(stack) == SwordPart.WHOLE;
    }

    /** Whether this is a sword it can live in at all, or half of one, and only one of them, no mere copy to look at. */
    public static boolean canBeHome(ItemStack stack) {
        return stack.getCount() == 1 && stack.getMaxStackSize() == 1 && !SwordStacks.isDisplay(stack) && !stack.is(CANNOT_HOST)
                && (kindOf(stack) != ORDINARY || stack.getItem() instanceof SwordItem || stack.is(ItemTags.SWORDS) || stack.is(CAN_HOST));
    }

    private static final class OrdinarySword implements HostKind {
        private static final int HELD_ON_PURPOSE_TICKS = 30;

        @Override
        public boolean includes(ItemStack stack) {
            return true;
        }

        @Override
        public boolean isDrawn(LivingEntity holder, InteractionHand hand, ItemStack stack, HandTime time) {
            return time.awake() || time.used() || time.ticksInHand() >= HELD_ON_PURPOSE_TICKS;
        }
    }
}
