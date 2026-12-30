package dev.overflight.fabric;

import dev.overflight.core.render.MeshBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.PointerBuffer;
import org.lwjgl.egl.EGL;
import org.lwjgl.opengl.ARBDrawBuffersBlend;
import org.lwjgl.opengl.GL;

import java.nio.ByteBuffer;
import java.util.Arrays;

import static org.lwjgl.egl.EGL10.*;
import static org.lwjgl.egl.EGL12.*;
import static org.lwjgl.egl.EGL14.*;
import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL14.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL40.*;

/** Runs the actual SkyBuffer against Mesa, without a game or an Iris pipeline. */
public class SkyBufferStateTest {
    // The only substitute for Iris: supply the real texture name.
    static class Target {
        static int texture;
    }

    private static int texture(boolean white) {
        int tex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, tex);
        ByteBuffer pixels = BufferUtils.createByteBuffer(16 * 16 * 4);
        for (int i = 0; i < pixels.capacity(); i++) {
            pixels.put(i, white ? (byte) 255 : (byte) 0);
        }
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 16, 16, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        return tex;
    }

    private static boolean independent() {
        return GL.getCapabilities().OpenGL40 || GL.getCapabilities().GL_ARB_draw_buffers_blend;
    }

    private static int blendValue(int name, int index) {
        return independent() ? glGetIntegeri(name, index) : glGetInteger(name);
    }

    private static void setBlend(int index, int src, int dst, int equation) {
        if (GL.getCapabilities().OpenGL40) {
            glBlendFuncSeparatei(index, src, dst, GL_ONE, GL_ZERO);
            glBlendEquationSeparatei(index, equation, GL_FUNC_ADD);
        } else if (GL.getCapabilities().GL_ARB_draw_buffers_blend) {
            ARBDrawBuffersBlend.glBlendFuncSeparateiARB(index, src, dst, GL_ONE, GL_ZERO);
            ARBDrawBuffersBlend.glBlendEquationSeparateiARB(index, equation, GL_FUNC_ADD);
        } else if (index == 0) {
            glBlendFuncSeparate(src, dst, GL_ONE, GL_ZERO);
            glBlendEquationSeparate(equation, GL_FUNC_ADD);
        }
    }

    private static int[] state(int index) {
        ByteBuffer mask = BufferUtils.createByteBuffer(4);
        glGetBooleani_v(GL_COLOR_WRITEMASK, index, mask);
        return new int[] {
            glIsEnabledi(GL_BLEND, index) ? 1 : 0,
            blendValue(GL_BLEND_SRC_RGB, index), blendValue(GL_BLEND_DST_RGB, index),
            blendValue(GL_BLEND_EQUATION_RGB, index),
            blendValue(GL_BLEND_SRC_ALPHA, index), blendValue(GL_BLEND_DST_ALPHA, index),
            blendValue(GL_BLEND_EQUATION_ALPHA, index),
            mask.get(0), mask.get(1), mask.get(2), mask.get(3)
        };
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void checkState(int[][] before, int fbo) {
        check(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) == fbo, "draw framebuffer changed");
        for (int i = 0; i < before.length; i++) {
            int[] after = state(i);
            check(Arrays.equals(before[i], after), "draw buffer " + i + ": "
                    + Arrays.toString(before[i]) + " -> " + Arrays.toString(after));
        }
        check(glGetError() == GL_NO_ERROR, "OpenGL error");
    }

    public static void main(String[] args) {
        long display = eglGetDisplay(0);
        check(eglInitialize(display, new int[1], new int[1]), "EGL init");
        EGL.createDisplayCapabilities(display);
        check(eglBindAPI(EGL_OPENGL_API), "EGL bind");
        PointerBuffer config = BufferUtils.createPointerBuffer(1);
        int[] count = new int[1];
        check(eglChooseConfig(display, new int[] {EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
                EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT, EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8,
                EGL_BLUE_SIZE, 8, EGL_NONE}, config, count) && count[0] > 0, "EGL config");
        long surface = eglCreatePbufferSurface(display, config.get(0),
                new int[] {EGL_WIDTH, 16, EGL_HEIGHT, 16, EGL_NONE});
        long context = eglCreateContext(display, config.get(0), 0, new int[] {EGL_NONE});
        check(surface != 0 && context != 0 && eglMakeCurrent(display, surface, surface, context),
                "EGL current");
        GL.createCapabilities();
        System.out.println(glGetString(GL_VERSION) + " / " + glGetString(GL_RENDERER)
                + ", independent blend=" + independent());

        int image = texture(true);
        Target.texture = texture(false);
        int fbo = glGenFramebuffers();
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
        for (int i = 0; i < 3; i++) {
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i,
                    GL_TEXTURE_2D, texture(false), 0);
        }
        glDrawBuffers(new int[] {GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1, GL_COLOR_ATTACHMENT2});
        check(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE, "FBO");
        for (int i = 0; i < 3; i++) {
            setBlend(i, i == 1 ? GL_ONE : GL_SRC_ALPHA, i == 2 ? GL_ONE : GL_ONE_MINUS_SRC_ALPHA,
                    i == 1 ? GL_FUNC_REVERSE_SUBTRACT : GL_FUNC_ADD);
            if (i == 1) {
                glDisablei(GL_BLEND, i);
            } else {
                glEnablei(GL_BLEND, i);
            }
            glColorMaski(i, true, i != 1, i != 2, true);
        }
        int[][] before = {state(0), state(1), state(2)};
        check(glGetError() == GL_NO_ERROR, "fixture OpenGL error");

        MeshBuffer mesh = new MeshBuffer();
        mesh.quad(new float[] {-.5f, -.5f, 0}, new float[] {.5f, -.5f, 0},
                new float[] {.5f, .5f, 0}, new float[] {-.5f, .5f, 0},
                0, 1, 0, 1, 1, 1, 1, 1, 1);
        float[] identity = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        for (int i = 0; i < 2; i++) {
            check(SkyBuffer.draw(mesh, image, identity, identity), "draw " + i);
            checkState(before, fbo);
        }
        int read = glGenFramebuffers();
        glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
        glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0,
                GL_TEXTURE_2D, Target.texture, 0);
        ByteBuffer pixel = BufferUtils.createByteBuffer(4);
        glReadPixels(8, 8, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
        check((pixel.get(0) & 255) > 0, "sky buffer was not drawn");
        check(glGetError() == GL_NO_ERROR, "readback OpenGL error");
        glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);

        // An incomplete framebuffer must also leave the caller's state alone.
        Target.texture = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, Target.texture);
        check(!SkyBuffer.draw(mesh, image, identity, identity), "incomplete FBO accepted");
        checkState(before, fbo);
        System.out.println("PASS: two draws, readback and incomplete framebuffer");
    }
}
