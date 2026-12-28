package rotp.addons.metallica.client;

/** The six sheets from 1.16 have a power-of-two width and are either square or half as tall. */
public final class LackOfIronCanvas {
    private LackOfIronCanvas() {}

    public static String canvasFor(int width, int height) {
        int sheetWidth = width <= 64 ? 64 : width <= 128 ? 128 : 256;
        // 1.16 sized the sheet by the model, never wider than 256: a wider picture is a resource pack's, in its shape
        int sheetHeight = height <= Math.max(width, sheetWidth) / 2 ? sheetWidth / 2 : sheetWidth;
        return "t" + sheetWidth + "x" + sheetHeight;
    }
}
