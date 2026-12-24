package bons.furious.patch.oculus_world_change;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Which code makes the texts {@link ShaderTexts} keeps. A text on disk may only be used while exactly the same code would make it again,
 * so its key holds the digest of the jars with Oculus' patcher (its parser library is inside) and with the preprocessor. Two conditions
 * more: the Oculus jar is one whose patcher has been read in full, because its inputs are the key (a newer patcher may read one more
 * setting), and no other mod changes a class involved, except in the two ways that have been read.
 */
final class PatchCode {
    /** SHA-256 of the Oculus jars whose patcher has been read: 1.8.0. */
    private static final Set<String> READ = Set.of("0945df0cba0f62b3901dd80c3268e5311b770ece78c78037a45db12ac0425fef");
    /** The classes the texts come from. */
    private static final String[] INVOLVED = {"net/irisshaders/iris/pipeline/transform/", "net/irisshaders/iris/shaderpack/preprocessor/", "io/github/douira/", "oculus/org/antlr/",
        "org/anarres/cpp/", "net/irisshaders/iris/gl/blending/AlphaTest", "net/irisshaders/iris/gl/shader/ShaderType", "net/irisshaders/iris/gl/state/ShaderAttributeInputs",
        "net/irisshaders/iris/gl/texture/TextureType", "net/irisshaders/iris/helpers/Tri", "net/irisshaders/iris/helpers/StringPair", "net/irisshaders/iris/shaderpack/texture/TextureStage"};
    /** Repairs Oculus' own cache of patched programs (Bons Space Program); the texts stay the same. */
    private static final String PATCH_CACHE = "bons.spaceprogram.compat.mixin.client.OculusPatchCacheMixin";
    /** Changes the sources while a headset is in use (Vivecraft). */
    static final String VR = "org.vivecraft.mod_compat_vr.iris.mixin.JcppProcessorVRMixin";

    /** Class (with slashes) -> the mixins aimed at it. A field for the offline proof, where Mixin does not run. */
    static Function<String, Collection<String>> mixins = PatchCode::known;

    /** SHA-256 over both jars, or null: nothing may be kept on disk. */
    final byte[] digest;
    /** Why not (digest == null). */
    final String why;
    /** Vivecraft's "a headset is in use", or null. */
    final Field headset;

    private PatchCode(byte[] digest, String why, Field headset) {
        this.digest = digest;
        this.why = why;
        this.headset = headset;
    }

    static PatchCode read() {
        try {
            MessageDigest all = MessageDigest.getInstance("SHA-256");
            List<String> classes = new ArrayList<>();
            byte[] oculus = add(jar(net.irisshaders.iris.pipeline.transform.parameter.Parameters.class), classes);
            if (!READ.contains(HexFormat.of().formatHex(oculus))) return new PatchCode(null, "this build of Oculus has not been checked", null);
            all.update(oculus);
            all.update(add(jar(org.anarres.cpp.Preprocessor.class), classes));
            Set<String> found = new TreeSet<>();
            for (int i = 0; i < 2; i++) {                              // twice: Mixin's table is written by other threads while classes load
                for (String c : classes) found.addAll(mixins.apply(c));
            }
            Field headset = null;
            for (String m : found) {
                if (m.startsWith("bons.furious.mixin.") || m.equals(PATCH_CACHE)) continue;
                if (!m.equals(VR)) return new PatchCode(null, "another mod changes how the texts are made (" + m + ")", null);
                headset = Class.forName("org.vivecraft.client_vr.VRState", false, PatchCode.class.getClassLoader()).getField("VR_INITIALIZED");
            }
            return new PatchCode(all.digest(), null, headset);
        } catch (Exception | LinkageError e) {
            return new PatchCode(null, e.toString(), null);
        }
    }

    /** True while Vivecraft changes the sources, or when that cannot be told. */
    boolean headsetInUse() {
        if (headset == null) return false;
        try {
            return headset.getBoolean(null);
        } catch (ReflectiveOperationException e) {
            return true;
        }
    }

    /** The jar a class was loaded from: in the game the file behind its module, offline its code source. */
    private static Path jar(Class<?> type) throws Exception {
        Module m = type.getModule();
        URI at = m.isNamed() && m.getLayer() != null ? m.getLayer().configuration().findModule(m.getName()).orElseThrow().reference().location().orElseThrow()
                : type.getProtectionDomain().getCodeSource().getLocation().toURI();
        Path p = Path.of(at);
        return p.getFileSystem() instanceof cpw.mods.niofs.union.UnionFileSystem u ? u.getPrimaryPath() : p;
    }

    /** SHA-256 of the jar, also of a jar inside a jar (or, for an unpacked one, of its files in order of their names); lists the classes the texts come from. */
    private static byte[] add(Path jar, List<String> classes) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        int before = classes.size();
        if (Files.isDirectory(jar)) {
            List<Path> files;
            try (Stream<Path> walk = Files.walk(jar)) {
                files = walk.filter(Files::isRegularFile).sorted(Comparator.comparing(Path::toString)).toList();
            }
            for (Path f : files) {
                String name = jar.relativize(f).toString().replace('\\', '/');
                byte[] b = Files.readAllBytes(f);
                d.update(name.getBytes(StandardCharsets.UTF_8));
                d.update(new byte[] {0, (byte) (b.length >>> 24), (byte) (b.length >>> 16), (byte) (b.length >>> 8), (byte) b.length});
                d.update(b);
                list(name, classes);
            }
        } else {
            byte[] all = Files.readAllBytes(jar);
            d.update(all);
            if (jar.getFileSystem() == FileSystems.getDefault()) {
                try (ZipFile z = new ZipFile(jar.toFile())) {
                    z.stream().forEach(e -> list(e.getName(), classes));
                }
            } else {                                                       // Forge's file system of one file: the jar inside the jar
                try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(all))) {
                    for (ZipEntry e; (e = z.getNextEntry()) != null; ) list(e.getName(), classes);
                }
            }
        }
        if (classes.size() == before) throw new IOException("none of the classes in " + jar.toUri());
        return d.digest();
    }

    private static void list(String name, List<String> classes) {
        if (!name.endsWith(".class")) return;
        for (String p : INVOLVED) {
            if (name.startsWith(p)) {
                classes.add(name.substring(0, name.length() - 6));
                return;
            }
        }
    }

    private static Method perClass;

    /** Mixin's own list of the mixins aimed at a class; empty for a class nobody aims at. */
    private static Collection<String> known(String name) {
        var info = org.spongepowered.asm.mixin.transformer.ClassInfo.fromCache(name);
        if (info == null) return List.of();
        try {
            if (perClass == null) {
                Method m = info.getClass().getDeclaredMethod("getMixins");
                m.setAccessible(true);
                perClass = m;
            }
            List<String> out = new ArrayList<>();
            for (Object m : (Set<?>) perClass.invoke(info)) out.add(((org.spongepowered.asm.mixin.extensibility.IMixinInfo) m).getClassName());
            return out;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
