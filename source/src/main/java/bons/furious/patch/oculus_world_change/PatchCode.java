package bons.furious.patch.oculus_world_change;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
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
 * so its key holds the digest of the jars with Iris' patcher, with its parser library, with ANTLR below that and with the preprocessor.
 * Two conditions more: the Iris jar is one whose patcher has been read in full, because its inputs are the key (a newer patcher may read
 * one more setting), and no other mod changes a class involved.
 *
 * <p>Ported to 1.21.1: four jars instead of two (Oculus carried the parser library and ANTLR itself, Iris 1.8.12 has glsl-transformer and
 * the preprocessor as jars inside its own and takes ANTLR from the game's libraries). No exception is made for any mod: the one of 1.20.1
 * (Vivecraft while no headset is in use) has not been checked for this version.
 */
final class PatchCode {
    /** SHA-256 of the Iris jars whose patcher has been read: 1.8.12 for NeoForge 1.21.1. */
    private static final Set<String> READ = Set.of("3e3f94d2d5cdcb8145c4385d521974aa2d8669b2cc212351f70cf06488182e83");
    /** The classes the texts come from. */
    private static final String[] INVOLVED = {"net/irisshaders/iris/pipeline/transform/", "net/irisshaders/iris/shaderpack/preprocessor/", "io/github/douira/", "org/antlr/v4/runtime/",
        "org/anarres/cpp/", "net/irisshaders/iris/gl/blending/AlphaTest", "net/irisshaders/iris/gl/shader/ShaderType", "net/irisshaders/iris/gl/state/ShaderAttributeInputs",
        "net/irisshaders/iris/gl/texture/TextureType", "net/irisshaders/iris/helpers/Tri", "net/irisshaders/iris/helpers/StringPair", "net/irisshaders/iris/shaderpack/texture/TextureStage"};

    /** Class (with slashes) -> the mixins aimed at it. A field for the offline proof, where Mixin does not run. */
    static Function<String, Collection<String>> mixins = PatchCode::known;

    /** SHA-256 over these jars, or null: nothing may be kept. */
    final byte[] digest;
    /** Why not (digest == null). */
    final String why;

    private PatchCode(byte[] digest, String why) {
        this.digest = digest;
        this.why = why;
    }

    static PatchCode read() {
        try {
            MessageDigest all = MessageDigest.getInstance("SHA-256");
            List<String> classes = new ArrayList<>();
            byte[] iris = add(jar(net.irisshaders.iris.pipeline.transform.parameter.Parameters.class), classes);
            if (!READ.contains(HexFormat.of().formatHex(iris))) return new PatchCode(null, "this build of Iris has not been checked");
            all.update(iris);
            Class<?> parser = io.github.douira.glsl_transformer.ast.transform.ASTParser.class;
            all.update(add(jar(parser), classes));
            all.update(add(jar(Class.forName("org.antlr.v4.runtime.Parser", false, parser.getClassLoader())), classes));
            all.update(add(jar(org.anarres.cpp.Preprocessor.class), classes));
            Set<String> found = new TreeSet<>();
            for (int i = 0; i < 2; i++) {                              // twice: Mixin's table is written by other threads while classes load
                for (String c : classes) found.addAll(mixins.apply(c));
            }
            for (String m : found) {
                if (!m.startsWith("bons.furious.mixin.")) return new PatchCode(null, "another mod changes how the texts are made (" + m + ")");
            }
            return new PatchCode(all.digest(), null);
        } catch (Exception | LinkageError e) {
            return new PatchCode(null, e.toString());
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
            } else {                                                       // the loader's file system of one file: the jar inside the jar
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

    private static Field perClass;

    /** Mixin's own list of the mixins aimed at a class, applied or not yet; empty for a class nobody aims at. It has no getter for the second kind. */
    private static Collection<String> known(String name) {
        var info = org.spongepowered.asm.mixin.transformer.ClassInfo.fromCache(name);
        if (info == null) return List.of();
        try {
            if (perClass == null) {
                Field f = info.getClass().getDeclaredField("mixins");
                f.setAccessible(true);
                perClass = f;
            }
            List<String> out = new ArrayList<>();
            for (Object m : new ArrayList<Object>((Set<?>) perClass.get(info))) out.add(((org.spongepowered.asm.mixin.extensibility.IMixinInfo) m).getClassName());
            return out;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
