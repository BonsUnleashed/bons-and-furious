package bons.furious.patch.create_part_quads;

/** What a BufferBuilder offers the writer of whole Create parts (added to it by PartBufferMixin). */
public interface PartTarget {
    /** Bytes per vertex of the shader layout this buffer is filled in: 52 (terrain), 56 (entity), 0 when the normal path has to run. */
    int bons$partLayout();

    /** The address for the next BYTES bytes, with room for them and one vertex more. Only after bons$partLayout() was not 0. */
    long bons$reservePart(int bytes);

    /** The vertices at the reserved address are complete: go on behind them, as after the last of their endVertex calls. */
    void bons$commitPart(int bytes, int vertices);
}
