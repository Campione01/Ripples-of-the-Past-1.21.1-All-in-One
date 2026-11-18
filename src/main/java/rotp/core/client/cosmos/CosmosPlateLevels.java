package rotp.core.client.cosmos;

/**
 * The emissive level a plate quad carries for a pack that lights an effect's plates by their entity ids: one byte per quad, read
 * by the plate renderer's presentation ({@link CosmosPlatePresentation#plateId}). The law is the effect's, as its pack's is. Pure.
 */
public interface CosmosPlateLevels {
    /** No levels: every quad takes 0, and nothing of a texture is read for them. */
    CosmosPlateLevels NONE = new CosmosPlateLevels() {
        @Override
        public float radiance(int argb) {
            return 0.0F;
        }

        @Override
        public int code(float radiance, int lightEmission) {
            return 0;
        }
    };

    /** A texture's or vertex colour's radiance as the pack's emissive law weighs it. */
    float radiance(int argb);

    /**
     * The level code of a quad.
     *
     * @param radiance what the block's pixels average to, weighted by themselves as the law weighs them, tint included
     * @param lightEmission the block's own light
     */
    int code(float radiance, int lightEmission);
}
