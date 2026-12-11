package bons.furious.patch.distanthorizons_texture_reads;

/**
 * Bons and Furious switch distanthorizons_texture_registry_reads: what Distant Horizons' BlockTextureRegistry publishes for
 * readers that do not take its monitor (implemented on the registry by TextureRegistryPublishMixin).
 */
public interface PublishedTextureRegistry {
    /** tilePixelsById.size() as of the last completed change of that list. */
    int bons$publishedTileCount();

    /** faceTileIdsBySetId.get(setId) as of the last completed change of that list, or null when it is not in the published table. */
    short[] bons$publishedFaceTileIds(int setId);
}
