package rotp.addons.bdth.ghost;

import java.util.Locale;

public enum GhostObjectType {
    PIANO("ghost_piano", Size.HUGE, 2.0F, 1.25F, false, GhostShapes.piano()),
    PIANO_BENCH("ghost_piano_bench", Size.MEDIUM, 1.0F, 0.55F, false, GhostShapes.pianoBench()),
    BOOKSHELF("ghost_bookshelf", Size.HUGE, 1.2F, 2.05F, false, GhostShapes.bookshelf()),
    ARMCHAIR("ghost_armchair", Size.LARGE, 1.0F, 1.0F, false, GhostShapes.armchair()),
    LAMP("ghost_lamp", Size.LARGE, 0.5F, 1.7F, false, GhostShapes.lamp()),
    PAINTING("ghost_painting", Size.LARGE, 1.2F, 0.95F, false, GhostShapes.painting()),
    DESK("ghost_desk", Size.HUGE, 1.3F, 0.8F, false, GhostShapes.desk()),
    CHOCOLATE("ghost_chocolate", Size.SMALL, 0.5F, 0.3F, true, GhostShapes.chocolate()),
    JUICE("ghost_juice", Size.SMALL, 0.4F, 0.35F, true, GhostShapes.juice()),
    BOOK("ghost_book", Size.SMALL, 0.5F, 0.3F, true, GhostShapes.book()),
    COMPUTER("ghost_computer", Size.MEDIUM, 0.6F, 0.5F, true, GhostShapes.computer()),
    PISTOL("ghost_pistol", Size.SMALL, 0.4F, 0.3F, true, GhostShapes.pistol());

    private final String itemId;
    private final Size size;
    private final float width;
    private final float height;
    private final boolean looseInRoom;
    private final GhostShape shape;

    GhostObjectType(String itemId, Size size, float width, float height, boolean looseInRoom, GhostShape shape) {
        this.itemId = itemId;
        this.size = size;
        this.width = width;
        this.height = height;
        this.looseInRoom = looseInRoom;
        this.shape = shape;
    }

    public String getItemId() {
        return itemId;
    }

    public Size getSize() {
        return size;
    }

    public float getWidth() {
        return width;
    }

    public float getHeight() {
        return height;
    }

    public boolean isLooseInRoom() {
        return looseInRoom;
    }

    public GhostShape getShape() {
        return shape;
    }

    public enum Size {
        SMALL,
        MEDIUM,
        LARGE,
        HUGE;

        public String translationKey() {
            return "tooltip.burningdownthehouse.size." + name().toLowerCase(Locale.ROOT);
        }
    }
}
