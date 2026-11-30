package dev.overflight.forge16;

import java.util.logging.Level;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraftforge.client.IRenderHandler;

/**
 * Forge 1.6.4 has no mixins, so the hook is a sky renderer of the dimension: it steps aside, lets
 * {@code RenderGlobal.renderSky} draw the vanilla sky, and draws the trails right after, at the point where the
 * newer backends inject at the end of the method.
 */
public final class SkyHook extends IRenderHandler {

    static final SkyHook INSTANCE = new SkyHook();

    private static boolean logged;
    private static boolean failed;

    private SkyHook() {}

    public static boolean seen() {
        return logged;
    }

    @Override
    public void render(float partialTicks, WorldClient world, Minecraft mc) {
        world.provider.setSkyRenderer(null);
        try {
            mc.renderGlobal.renderSky(partialTicks);
        } finally {
            world.provider.setSkyRenderer(this);
        }
        onSkyEnd(mc, partialTicks);
    }

    static void onSkyEnd(Minecraft mc, float partialTicks) {
        if (!logged) {
            logged = true;
            Overflight16.LOG.info("Sky hook seen: true");
        }
        if (failed) {
            return;
        }
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_CURRENT_BIT);
        try {
            SkyRenderer renderer = SkyRenderer.get();
            renderer.extract(mc, partialTicks);
            if (!renderer.config().graphics.drawInSky) {
                return;
            }
            SkyDraw.begin();
            SkyDraw.draw(renderer.aircraft(), SkyRenderer.AIRCRAFT_TEXTURE);
            SkyDraw.draw(renderer.trails(), SkyRenderer.TRAIL_TEXTURE);
            SkyDraw.draw(renderer.puffs(), SkyRenderer.PUFF_TEXTURE);
        } catch (RuntimeException | LinkageError e) {
            // A broken frame must not take the game down; say so once and stop drawing.
            failed = true;
            Overflight16.LOG.log(Level.SEVERE, "Overflight sky rendering failed and is switched off", e);
        } finally {
            GL11.glPopAttrib();
        }
    }

    /**
     * Puts the hook on the world's sky, once per world. A sky some other mod already owns is left alone: the
     * trails simply do not show there.
     */
    static void attach(WorldClient world) {
        if (world == null || world.provider.hasNoSky) {
            return;
        }
        IRenderHandler current = world.provider.getSkyRenderer();
        if (current == INSTANCE) {
            return;
        }
        if (current != null) {
            if (!warnedForeign) {
                warnedForeign = true;
                Overflight16.LOG.warning("Dimension " + world.provider.dimensionId + " already has a sky renderer ("
                    + current.getClass().getName() + "); Overflight stays out of it");
            }
            return;
        }
        world.provider.setSkyRenderer(INSTANCE);
    }

    private static boolean warnedForeign;
}
