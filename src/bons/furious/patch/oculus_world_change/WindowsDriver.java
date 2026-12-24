package bons.furious.patch.oculus_world_change;

import java.nio.ByteBuffer;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;

/**
 * The real thing behind {@link ProgramsAhead}: windows nobody sees, each with a graphics context of the same kind as the game's, but sharing nothing with it.
 *
 * <p>Measured (RTX 3080, driver 595.79): NVIDIA's driver finds a program again, also from another context, when it was linked with exactly the same texts and exactly the same
 * attribute places (names the program does not even have count too) in a context with the same forward-compatible flag. Compiled shaders without the link are not enough. Whether the
 * context reports its errors, and how, makes no difference.
 */
final class WindowsDriver implements ProgramsAhead.Driver {
    private static final int FORWARD = 1, DEBUG = 2, NO_ERROR = 8;

    private GLCapabilities functions;
    private int major, minor, flags;

    @Override
    public String stamp() {
        if (Platform.get() != Platform.WINDOWS) return null;
        String maker = GL11C.glGetString(GL11C.GL_VENDOR);
        if (maker == null || !maker.startsWith("NVIDIA")) return null;
        flags = GL11C.glGetInteger(GL30C.GL_CONTEXT_FLAGS);
        if ((flags & ~(FORWARD | DEBUG | NO_ERROR)) != 0 || GL11C.glGetInteger(GL32C.GL_CONTEXT_PROFILE_MASK) != GL32C.GL_CONTEXT_CORE_PROFILE_BIT) return null;
        major = GL11C.glGetInteger(GL30C.GL_MAJOR_VERSION);
        minor = GL11C.glGetInteger(GL30C.GL_MINOR_VERSION);
        functions = GL.getCapabilities();
        return maker + " | " + GL11C.glGetString(GL11C.GL_RENDERER) + " | " + GL11C.glGetString(GL11C.GL_VERSION) + " | " + flags;
    }

    @Override
    public long open() {
        long game = GLFW.glfwGetCurrentContext();
        likeTheGames();
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
        try {
            return GLFW.glfwCreateWindow(16, 16, "Bons and Furious shader helper", MemoryUtil.NULL, MemoryUtil.NULL);
        } finally {
            likeTheGames();                                            // what the game's own window left behind, for whoever opens the next one
            // GLFW lends the thread to the new window for a moment. A newer version than the game's (3.4) does not give it back when the new window gets no context.
            if (GLFW.glfwGetCurrentContext() != game) GLFW.glfwMakeContextCurrent(game);
        }
    }

    /** The wishes for a window with the kind of context the game has. */
    private void likeTheGames() {
        GLFW.glfwDefaultWindowHints();
        GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_OPENGL_API);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_CREATION_API, GLFW.GLFW_NATIVE_CONTEXT_API);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, major);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, minor);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_FORWARD_COMPAT, (flags & FORWARD) != 0 ? GLFW.GLFW_TRUE : GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_DEBUG_CONTEXT, (flags & DEBUG) != 0 ? GLFW.GLFW_TRUE : GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_NO_ERROR, (flags & NO_ERROR) != 0 ? GLFW.GLFW_TRUE : GLFW.GLFW_FALSE);
    }

    @Override
    public void enter(long window) {
        GLFW.glfwMakeContextCurrent(window);
        try {
            if (GLFW.glfwGetCurrentContext() != window) throw new IllegalStateException("a helper got no graphics context");
            // The game's own table: the same driver has the same functions. A second table that differs would make LWJGL look functions up per thread, in every call of the game.
            GL.setCapabilities(functions);
        } catch (Throwable e) {
            GLFW.glfwMakeContextCurrent(MemoryUtil.NULL);              // the window is closed by the game's thread, and no thread may work with it then
            throw e;
        }
    }

    @Override
    public long make(ProgramsAhead.Program p) {
        int[] shaders = new int[p.kinds().length];
        int program = 0;
        try {
            for (int i = 0; i < shaders.length; i++) {
                shaders[i] = GL20C.glCreateShader(p.kinds()[i]);
                source(shaders[i], p.texts()[i]);
                GL20C.glCompileShader(shaders[i]);
                if (GL20C.glGetShaderi(shaders[i], GL20C.GL_COMPILE_STATUS) == 0) return -1;
            }
            program = GL20C.glCreateProgram();
            for (int i = 0; i < p.names().length; i++) GL20C.glBindAttribLocation(program, p.places()[i], p.names()[i]);
            for (int s : shaders) GL20C.glAttachShader(program, s);
            long t = System.nanoTime();
            GL20C.glLinkProgram(program);
            return GL20C.glGetProgrami(program, GL20C.GL_LINK_STATUS) == 0 ? -1 : System.nanoTime() - t;       // the question waits for the driver's answer
        } finally {
            if (program != 0) GL20C.glDeleteProgram(program);
            for (int s : shaders) if (s != 0) GL20C.glDeleteShader(s);
        }
    }

    /** One string ending with a zero byte, as Oculus, Embeddium and the game do it. */
    private static void source(int shader, String text) {
        ByteBuffer b = MemoryUtil.memUTF8(text, true);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer one = stack.mallocPointer(1);
            one.put(0, b);
            GL20C.nglShaderSource(shader, 1, one.address0(), MemoryUtil.NULL);
        } finally {
            MemoryUtil.memFree(b);
        }
    }

    @Override
    public void leave() {
        GL.setCapabilities(null);
        GLFW.glfwMakeContextCurrent(MemoryUtil.NULL);
    }

    @Override
    public void close(long window) {
        GLFW.glfwDestroyWindow(window);
    }
}
