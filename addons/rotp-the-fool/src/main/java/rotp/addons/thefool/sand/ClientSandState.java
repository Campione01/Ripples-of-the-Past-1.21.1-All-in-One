package rotp.addons.thefool.sand;

/** The owner's last sand snapshot from the server, for the HUD, the client-side input gates and the glide. */
public final class ClientSandState {
    public static int reservoir;
    public static int reservoirMax = 100;
    public static int inventoryBlocks;
    public static int worldBlocks;
    public static int unitsPerBlock = 100;
    public static boolean gliding;
    public static boolean glideImproved;
    public static boolean armorActive;
    public static int armorTicks;

    private ClientSandState() {}

    public static void reset() {
        reservoir = 0;
        inventoryBlocks = 0;
        worldBlocks = 0;
        gliding = false;
        armorActive = false;
        armorTicks = 0;
    }
}
