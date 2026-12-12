package indevo.utils.helper;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ViewportAPI;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.EXTFramebufferObject;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

// one offscreen target for the whole application, sized gl viewport / divisor: draw premultiplied colour between begin and end, never nested
public final class ReducedTarget {

    private static final int UNCHECKED = -1, NONE = 0, CORE = 1, EXT = 2;
    private static int api = UNCHECKED;
    private static int buffer = 0;
    private static int texture = 0;
    private static int width, height;
    private static final IntBuffer VIEWPORT = BufferUtils.createIntBuffer(16);

    private ReducedTarget() {
    }

    // binds the target with the same projection and a smaller gl viewport; returns the buffer for end, -1 to draw full size
    public static int begin(int divisor) {
        if (divisor <= 1) return -1;
        GL11.glGetInteger(GL11.GL_VIEWPORT, VIEWPORT);
        int w = Math.max(1, VIEWPORT.get(2) / divisor), h = Math.max(1, VIEWPORT.get(3) / divisor);
        if (!ensure(w, h)) return -1;

        // the game or graphicslib may be drawing into a framebuffer of its own
        int screenBuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        GL11.glPushAttrib(GL11.GL_VIEWPORT_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT | GL11.GL_SCISSOR_BIT);
        bind(buffer);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glViewport(0, 0, w, h);
        GL11.glClearColor(0f, 0f, 0f, 0f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        return screenBuffer;
    }

    // stretches the target over the world rectangle, clipped to the view; texture coordinates from the viewport since the target holds the whole view
    public static void end(int screenBuffer, ViewportAPI viewport, float x0, float y0, float x1, float y1) {
        bind(screenBuffer);
        GL11.glPopAttrib();

        float llx = viewport.getLLX(), lly = viewport.getLLY(), vw = viewport.getVisibleWidth(), vh = viewport.getVisibleHeight();
        x0 = Math.max(x0, llx);
        y0 = Math.max(y0, lly);
        x1 = Math.min(x1, llx + vw);
        y1 = Math.min(y1, lly + vh);
        if (x0 >= x1 || y0 >= y1) return;

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glColor4f(1f, 1f, 1f, 1f);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f((x0 - llx) / vw, (y0 - lly) / vh);
        GL11.glVertex2f(x0, y0);
        GL11.glTexCoord2f((x1 - llx) / vw, (y0 - lly) / vh);
        GL11.glVertex2f(x1, y0);
        GL11.glTexCoord2f((x1 - llx) / vw, (y1 - lly) / vh);
        GL11.glVertex2f(x1, y1);
        GL11.glTexCoord2f((x0 - llx) / vw, (y1 - lly) / vh);
        GL11.glVertex2f(x0, y1);
        GL11.glEnd();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL11.glPopAttrib();
    }

    // false when the gpu has no framebuffers or the buffer is incomplete, the caller then draws full size
    private static boolean ensure(int w, int h) {
        if (api == UNCHECKED) {
            if (GLContext.getCapabilities().OpenGL30) api = CORE;
            else if (GLContext.getCapabilities().GL_EXT_framebuffer_object) api = EXT;
            else {
                api = NONE;
                Global.getLogger(ReducedTarget.class).warn("IndEvo: no framebuffer support, drawing fog and plasma fire at full resolution");
            }
        }
        if (api == NONE) return false;
        if (buffer != 0 && width == w && height == h) return true;

        // the caller may have a texture bound for its own shader
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        if (texture == 0) texture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);

        int screenBuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        boolean complete;
        if (api == CORE) {
            if (buffer == 0) buffer = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, buffer);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
            complete = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
        } else {
            if (buffer == 0) buffer = EXTFramebufferObject.glGenFramebuffersEXT();
            EXTFramebufferObject.glBindFramebufferEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT, buffer);
            EXTFramebufferObject.glFramebufferTexture2DEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT, EXTFramebufferObject.GL_COLOR_ATTACHMENT0_EXT,
                    GL11.GL_TEXTURE_2D, texture, 0);
            complete = EXTFramebufferObject.glCheckFramebufferStatusEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT) == EXTFramebufferObject.GL_FRAMEBUFFER_COMPLETE_EXT;
        }
        bind(screenBuffer);
        width = w;
        height = h;
        if (!complete) {
            api = NONE;
            Global.getLogger(ReducedTarget.class).warn("IndEvo: framebuffer incomplete, drawing fog and plasma fire at full resolution");
        }
        return complete;
    }

    private static void bind(int id) {
        if (api == CORE) GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, id);
        else EXTFramebufferObject.glBindFramebufferEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT, id);
    }
}
