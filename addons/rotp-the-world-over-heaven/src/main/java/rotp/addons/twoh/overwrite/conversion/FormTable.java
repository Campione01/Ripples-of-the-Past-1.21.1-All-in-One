package rotp.addons.twoh.overwrite.conversion;

import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;

/**
 * What can become what, what that does by itself, and what he can switch about it. The server asks it before it prices or writes
 * a change of form, and a page asks it what to offer. Which parts of the Saint's Corpse a change takes is not said here. Both
 * sides, pure.
 */
public final class FormTable {
    /** What is changed. */
    public enum Source {
        /** The place in front of the block he looks at. */
        EMPTY,
        BLOCK,
        FLUID,
        /** A thing that stands about: a boat, a cart, a frame, a painting, an armour stand. */
        OBJECT,
        /** A stack on the ground. */
        ITEM,
        /** A stack in one of his hands. */
        HELD,
        LIVING,
        /** Another player. */
        PLAYER,
        SELF,
        /** A cell of a chest, a body or a bag, with or without something in it. */
        CELL;

        boolean isBeing() {
            return this == LIVING || this == PLAYER || this == SELF;
        }
    }

    /** What comes out of it. */
    public enum Into {
        BLOCK, FLUID, FIRE, PORTAL, ITEM, OBJECT, CREATURE;

        public static Into of(Block block) {
            if (PortalForm.Kind.of(block) != null) return PORTAL;
            BlockState state = block.defaultBlockState();
            return state.is(BlockTags.FIRE) ? FIRE : state.getFluidState().isEmpty() ? BLOCK : FLUID;
        }

        /** Empty for a kind that no change of form ends in. Server side: a client's page knows by itself which kinds are alive. */
        public static Optional<Into> of(ServerLevel level, OverwriteWire.ResultRef result) {
            return switch (result.kind()) {
                case ITEM -> Optional.of(ITEM);
                case BLOCK -> Optional.of(of(BuiltInRegistries.BLOCK.byId(result.registryIndex())));
                case ENTITY -> ConversionResult.fromWire(level, result)
                        .map(entity -> entity.kind() == ConversionResult.Kind.CREATURE ? CREATURE : OBJECT);
            };
        }
    }

    /**
     * One change.
     *
     * @param walks    what a being that becomes this block does by itself; see {@link FormAnswers#walks}
     * @param switches what he can switch on, in the order a page shows it
     * @param patch    whether it can be a small portal instead of one block of it
     */
    public record Change(boolean walks, List<FormSwitch> switches, boolean patch) {
        /** With nothing switched on, until it is undone. */
        public FormAnswers natural() {
            return new FormAnswers(0, walks, false, false);
        }

        /** The answers after he has switched this on or off. The time stays. */
        public FormAnswers with(FormAnswers answers, FormSwitch choice, boolean on) {
            return switch (choice) {
                case LOOKS_ONLY -> on ? new FormAnswers(answers.seconds(), false, true, false) : natural().withSeconds(answers.seconds());
                case WALKS, STILL -> new FormAnswers(answers.seconds(), on == (choice == FormSwitch.WALKS), false, answers.patch());
            };
        }

        private boolean takes(FormAnswers answers) {
            if (answers.looksOnly()) return switches.contains(FormSwitch.LOOKS_ONLY) && !answers.walks() && !answers.patch();
            return (patch || !answers.patch())
                    && (answers.walks() == walks || switches.contains(walks ? FormSwitch.STILL : FormSwitch.WALKS));
        }
    }

    private static final Change PLAIN = new Change(false, List.of(), false);
    private static final Change PICTURE = new Change(false, List.of(FormSwitch.LOOKS_ONLY), false);
    private static final Change STANDING = new Change(false, List.of(FormSwitch.WALKS, FormSwitch.LOOKS_ONLY), false);
    /** What takes his own body from him is never done to himself. */
    private static final Change WALKING = new Change(true, List.of(FormSwitch.LOOKS_ONLY), false);
    private static final Change OWN_PORTAL = new Change(true, List.of(), true);
    private static final Change PORTAL = new Change(true, List.of(FormSwitch.STILL), true);

    private FormTable() {}

    /** The one change there is between these two, or null when the first cannot become the second. */
    @Nullable
    public static Change change(Source source, Into into) {
        return switch (into) {
            case PORTAL -> source == Source.SELF ? OWN_PORTAL : source.isBeing() ? PORTAL : null;
            case BLOCK, FLUID, FIRE -> switch (source) {
                case SELF -> WALKING;
                case LIVING, PLAYER -> STANDING;
                case BLOCK -> into == Into.BLOCK ? PICTURE : PLAIN;
                case EMPTY, FLUID, OBJECT, ITEM -> PLAIN;
                case HELD, CELL -> null;
            };
            case ITEM -> source.isBeing() || source == Source.ITEM || source == Source.HELD || source == Source.CELL ? PICTURE : PLAIN;
            case OBJECT -> source == Source.EMPTY || source == Source.CELL ? null : PLAIN;
            case CREATURE -> source.isBeing() ? PICTURE
                    : source == Source.EMPTY || source == Source.FLUID || source == Source.CELL ? null : PLAIN;
        };
    }

    /** Whether a page offers this change. */
    public static boolean makes(Source source, Into into) {
        return change(source, into) != null;
    }

    /** What the change does when he asks for nothing else; {@link FormAnswers#NONE} for one that does not exist. */
    public static FormAnswers natural(Source source, Into into) {
        Change change = change(source, into);
        return change == null ? FormAnswers.NONE : change.natural();
    }

    /** What a page lets him switch while these are his answers. Where only the picture changes nothing else is left to ask. */
    public static List<FormSwitch> switches(Source source, Into into, FormAnswers answers) {
        Change change = change(source, into);
        return change == null ? List.of() : change.switches().stream()
                .filter(choice -> choice == FormSwitch.LOOKS_ONLY || !answers.looksOnly()).toList();
    }

    /** What stands against this order whatever he carries and whoever it is about; {@code OK} for nothing. */
    public static Code refusal(Source source, Into into, FormAnswers answers) {
        Change change = change(source, into);
        if (change == null) return Code.FORM_FORBIDDEN;
        return change.takes(answers) ? Code.OK : Code.WRONG_TARGET;
    }
}
