package bons.furious.patch.embeddium_hidden_blocks;

import bons.furious.mixin.embeddium_hidden_blocks.BlockRendererOcclusionAccessor;
import bons.furious.mixin.embeddium_hidden_blocks.BlockRendererRegistryAccessor;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;
import org.embeddedt.embeddium.impl.render.chunk.compile.pipeline.BlockOcclusionCache;
import org.embeddedt.embeddium.impl.render.chunk.compile.pipeline.BlockRenderCache;
import org.embeddedt.embeddium.api.render.chunk.BlockRenderContext;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SingleThreadedRandomSource;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.embeddedt.embeddium.api.BlockRendererRegistry;
import org.embeddedt.embeddium.impl.model.UnwrappableBakedModel;
import org.embeddedt.embeddium.impl.render.frapi.FRAPIModelUtils;
import org.embeddedt.embeddium.impl.world.WorldSlice;
import org.slf4j.Logger;

/**
 * Bons and Furious switch embeddium_hidden_block_skip (Embeddium 1.0.15+mc1.21.1, ported from the Forge 1.20.1 switch
 * for Embeddium 0.3.31: Mojang member names, the logic is unchanged).
 *
 * For every block of a section whose render shape is MODEL, Embeddium's meshing task asks the model for its model
 * data, then for its render layers, and renders the model once per layer; only inside that, face by face, does it ask
 * whether the face can be seen (BlockRenderer.isFaceVisible -> BlockOcclusionCache.shouldDrawSide). In generated
 * terrain most blocks have no face that can be seen (88 to 96 % of the model blocks of our world), and for models with
 * connected textures the model data alone is a scan of the block's neighbours.
 *
 * A block emits nothing when (1) none of its six faces is drawn, by the same shouldDrawSide calls with the same
 * arguments the renderer would make (its own occlusion cache, the context's local slice, the block's state and
 * position; a mod that changes shouldDrawSide changes these answers with it), and (2) its model can only produce quads
 * that belong to a face: {@link CulledOnly}, answered by the model classes that are known (vanilla simple models whose
 * unculled list is empty, weighted models of those; Fusion's models through fusion_hidden_block_models), none of them a
 * model of Fabric's rendering API (those are drawn by their own emitBlockQuads through Indigo), and (3) no
 * custom block renderer is registered with Embeddium (BlockRendererRegistry): such a renderer draws whatever it likes
 * for a block, hidden faces or not. For such a block the meshing task's second getRenderShape() answer is replaced by
 * INVISIBLE, which is the game's own way to say "no model here": the model branch is not entered, while the fluid, the
 * block entity and the occlusion graph of the block are handled as before. Every other block gets the original answer.
 *
 * Nothing the skipped calls do reaches past the block. Model data, render layers and quads of the known model classes
 * only read (and fill private memos of fixed values); no vertex means no sprite and no buffer is touched; the task's
 * own random source is re-seeded before each use. The block renderer's random source is left as the last rendered
 * block left it instead of as this block would have: its own geometry calls re-seed it before every use, and the only
 * other readers are custom block renderers (none registered, by rule 3) and Fabric's Indigo renderer, which hands
 * models a supplier that re-seeds it first. Mods that cancel a block's rendering at the head of renderModel (A Good
 * Place while a block is animated, Cull Leaves for buried leaves) only remove geometry. Oculus sets its block id before
 * the model is drawn and clears it after the block: a block that draws nothing needs neither.
 * Whether a model is face-only is fixed when the model is baked: the answer is made of final fields and of lists that are
 * complete before the model exists (Fusion copies its override and append lists with List.copyOf), of the classes of the
 * parts, and of Fabric's vanilla-adapter mark, which is decided in the constructor. It is therefore worked out once per
 * model object and kept in the model. Asking it anew for every block walked every part of a block-model modifier and was a
 * third to two fifths of the meshing threads' time in our pack. A resource reload bakes new model objects, which start
 * without an answer. Two meshing threads may work out the same answer at the same time; both write the same byte.
 * -Dbons_and_furious.hiddenBlocks=false keeps the original answer; .remember=false asks every model anew for every block;
 * .metrics=true prints a summary when the JVM exits; .verify=true (rigs) draws every block as shipped, asks each block the
 * switch would skip for its quads without a face, the task's way (one such quad is counted and logged as an error), and
 * compares every kept answer with a fresh one.
 *
 * Ported to 1.21.1: Embeddium's classes moved to org.embeddedt.embeddium.impl and .api; the meshing task, renderModel,
 * isFaceVisible, getGeometry, shouldDrawSide, the registry and FRAPIModelUtils are unchanged where this switch reads them.
 * The task keeps no model data map there: the model data comes from its world slice (WorldSlice.getModelData), which
 * the verify flag asks the same way. Of the mods the Forge switch was checked against, the 1.21.1 jars read for the
 * port (287, every mixin into an Embeddium class listed) hold: Fusion 1.3.15b (its Embeddium renderer and weighted
 * model data, as on Forge); Cull Leaves 4.1.1 and More Culling 1.0.10, whose mixins target no Embeddium class; no
 * build of A Good Place; Iris 1.8.12, which runs on Sodium only (no Oculus for 1.21.1); Indigo only inside Distant
 * Horizons' jar for the Fabric loader, which NeoForge does not load. With Sodium instead of Embeddium this switch does
 * not apply.
 */
public final class HiddenBlocks {
    private static final Logger LOGGER = LogUtils.getLogger();
    /**
     * Runtime switch (the config switch acts when classes are transformed): false keeps the original answer for every
     * block. A rig flips it between full rebuilds of the same sections to compare the meshes byte for byte.
     */
    public static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.hiddenBlocks", "true"));
    /** Runtime switch for rigs: false works the face-only answer out anew for every block, as 1.0.50 to 1.1.2 did. */
    public static volatile boolean remember = !"false".equalsIgnoreCase(System.getProperty("bons_and_furious.hiddenBlocks.remember", "true"));
    /** Rigs: every block is drawn as shipped, and a block the switch would skip is asked for its quads without a face. */
    static final boolean VERIFY = Boolean.getBoolean("bons_and_furious.hiddenBlocks.verify");
    static final boolean METRICS = VERIFY || Boolean.getBoolean("bons_and_furious.hiddenBlocks.metrics");
    public static final LongAdder SKIPPED = new LongAdder(), VISIBLE = new LongAdder(), OTHER_MODEL = new LongAdder(), CUSTOM = new LongAdder(),
            WRONG = new LongAdder();
    private static final Direction[] FACES = Direction.values();
    /** Embeddium's list of custom block renderer sources (one object for the registry's lifetime), read on first use. */
    private static volatile List<?> populators;
    private static volatile boolean customSaid;

    static {
        if (METRICS) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("Bons and Furious embeddium_hidden_block_skip: model blocks "
                    + (VERIFY ? "the switch would skip (drawn as shipped and checked) " : "skipped ") + SKIPPED.sum() + ", with a visible face " + VISIBLE.sum()
                    + ", models not known to be face-only " + OTHER_MODEL.sum() + ", left alone because custom block renderers are registered " + CUSTOM.sum()
                    + (VERIFY ? ", of the checked ones with a quad that belongs to no face " + WRONG.sum() : "")),
                    "Bons and Furious hidden blocks summary"));
        }
    }

    private HiddenBlocks() {
    }

    /** Implemented (through mixins) by the baked model classes whose quads are known. */
    public interface CulledOnly {
        /** True when this model can only ever return quads for a face (a non-null side): never an unculled quad. */
        boolean bons$culledOnly();

        /** The kept answer of {@link HiddenBlocks#culledOnly} for this model: 0 = not worked out yet, FACE_ONLY or OTHER. */
        byte bons$answer();

        void bons$answer(byte answer);
    }

    private static final byte FACE_ONLY = 1, OTHER = 2;

    /**
     * True when the model can only produce face quads and Embeddium draws it with its own face loop: a model that
     * Fabric's rendering API marks as its own (FRAPIModelUtils.isFRAPIModel: not a vanilla adapter) is drawn through
     * the Indigo renderer by whatever its emitBlockQuads does, and is never called face-only here.
     */
    public static boolean culledOnly(BakedModel model) {
        if (!(model instanceof CulledOnly c)) return false;
        if (!remember) return workOut(c, model);
        byte answer = c.bons$answer();
        if (answer == 0) {
            answer = workOut(c, model) ? FACE_ONLY : OTHER;
            c.bons$answer(answer);
        } else if (VERIFY && workOut(c, model) != (answer == FACE_ONLY)) {
            WRONG.increment();
            LOGGER.error("Bons and Furious: embeddium_hidden_block_skip kept a wrong answer for the model {}", model.getClass().getName());
        }
        return answer == FACE_ONLY;
    }

    private static boolean workOut(CulledOnly c, BakedModel model) {
        return c.bons$culledOnly() && !FRAPIModelUtils.isFRAPIModel(model);
    }

    /** True while a mod has registered a source of custom block renderers with Embeddium. */
    private static boolean customRenderers() {
        List<?> list = populators;
        if (list == null) {
            list = ((BlockRendererRegistryAccessor) BlockRendererRegistry.instance()).bons$renderPopulators();
            populators = list;
        }
        if (list.isEmpty()) return false;
        if (!customSaid) {
            customSaid = true;
            LOGGER.info("Bons and Furious: embeddium_hidden_block_skip leaves every block to Embeddium: {} source(s) of custom block renderers "
                    + "are registered with it, and such a renderer may draw a block whose faces are all hidden", list.size());
        }
        return true;
    }

    /**
     * The verify flag: what the meshing task would draw for a block the switch calls hidden, asked the task's way (model
     * data, the block's seed, Embeddium's unwrapping of a weighted model, one pass per render layer). Its faces are not
     * drawn by the same test the renderer uses, so all that could reach the mesh is a quad that belongs to no face:
     * there must be none.
     */
    private static void verify(BakedModel model, BlockState state, BlockPos pos, BlockAndTintGetter view, WorldSlice slice) {
        try {
            ModelData data = model.getModelData(view, pos, state, slice.getModelData(pos));
            long seed = state.getSeed(pos);
            RandomSource random = new SingleThreadedRandomSource(seed);
            BakedModel drawn = UnwrappableBakedModel.unwrapIfPossible(model, random);
            random.setSeed(seed);
            for (RenderType layer : drawn.getRenderTypes(state, random, data)) {
                random.setSeed(seed);
                int free = drawn.getQuads(state, null, random, data, layer).size();
                if (free != 0) {
                    WRONG.increment();
                    LOGGER.error("Bons and Furious: embeddium_hidden_block_skip would have skipped {} at {}, but its model {} has {} quad(s) without a face "
                            + "in layer {}", state, pos.immutable(), drawn.getClass().getName(), free, layer);
                    return;
                }
            }
        } catch (Throwable t) {
            WRONG.increment();
            LOGGER.error("Bons and Furious: embeddium_hidden_block_skip could not check {} at {}", state, pos.immutable(), t);
        }
    }

    /** ChunkBuilderMeshingTask.execute: the render shape the model branch tests. */
    public static RenderShape shape(RenderShape shape, BlockRenderCache cache, BlockRenderContext context, BlockState state, BlockPos pos,
                                    WorldSlice slice) {
        if (shape != RenderShape.MODEL || !enabled) return shape;
        if (state.hasBlockEntity()) return shape;          // sweep 5: hasBlockEntity(): its renderer may track this block's mesh (Fancy World Animations)
        if (customRenderers()) {
            if (METRICS) CUSTOM.increment();
            return shape;
        }
        BakedModel model = cache.getBlockModels().getBlockModel(state);
        if (!culledOnly(model)) {
            if (METRICS) OTHER_MODEL.increment();
            return shape;
        }
        BlockOcclusionCache occlusion = ((BlockRendererOcclusionAccessor) cache.getBlockRenderer()).bons$occlusionCache();
        BlockAndTintGetter view = context.localSlice();
        for (Direction face : FACES) {
            if (occlusion.shouldDrawSide(state, view, pos, face)) {
                if (METRICS) VISIBLE.increment();
                return shape;
            }
        }
        if (METRICS) SKIPPED.increment();
        if (VERIFY) {
            verify(model, state, pos, view, slice);
            return shape;                                  // drawn as shipped
        }
        return RenderShape.INVISIBLE;
    }
}
