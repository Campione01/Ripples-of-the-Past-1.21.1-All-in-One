package rotp.addons.twoh.client.overwrite;

import rotp.addons.twoh.client.overwrite.edit.ItemEditModel;

/**
 * The item prices the picker and the editor preview (canon brief 8 and 9), from the shared price code the payload side
 * installs: creating an item, a grant's effects, extra durability. Until it is installed every price is unknown (-1)
 * and nothing is computed here.
 */
public final class ItemPricing {
    /** The shared code's creation price, beside the editor's two. */
    public interface Pricer extends ItemEditModel.Prices {
        long creation(double scarcity, String rarity, int before, int count);

        /** A form change into a block without an item or into an entity: the old formula, from the shared code. */
        long form(int opIndex, String targetKind, int row, String resultKind, int registryIndex);
    }

    private static final Pricer UNKNOWN = new Pricer() {
        @Override
        public long effects(double[] weights, int[] levels, int ticks, int count, int maxSeconds, double permanentFactor) {
            return -1;
        }

        @Override
        public long durability(long unbreakablePrice, int extra, int originalMax, int factor) {
            return -1;
        }

        @Override
        public long creation(double scarcity, String rarity, int before, int count) {
            return -1;
        }

        @Override
        public long form(int opIndex, String targetKind, int row, String resultKind, int registryIndex) {
            return -1;
        }
    };

    private static Pricer pricer = UNKNOWN;

    private ItemPricing() {}

    public static void install(Pricer installed) {
        pricer = installed;
    }

    public static Pricer get() {
        return pricer;
    }

    public static boolean known() {
        return pricer != UNKNOWN;
    }
}
