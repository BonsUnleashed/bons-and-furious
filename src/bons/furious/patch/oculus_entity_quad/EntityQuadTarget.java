package bons.furious.patch.oculus_entity_quad;

/**
 * What a BufferBuilder offers the whole-cube writers of the oculus_entity_quad group (added to it by
 * bons.furious.mixin.oculus_entity_quad.EntityQuadMixin).
 */
public interface EntityQuadTarget {
    /**
     * The address where the next QUADS quads (224 bytes each) may be written directly, with room for them and for the vertex
     * after them, or 0 when the normal path has to run (another format or mode, a quad already begun, a default colour, ...).
     * Nothing of the builder's state has changed yet, except that its buffer may have grown as the normal path would grow it.
     */
    long bons$reserveQuads(int quads);

    /** The QUADS quads at the reserved address are complete: advance the builder as their vertices would have. */
    void bons$commitQuads(int quads);
}
