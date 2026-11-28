package dev.overflight.forge17;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;

import dev.overflight.core.render.MeshBuffer;

/** Draws finished sky geometry with the fixed-function pipeline: textured, blended, no depth, no fog, no culling. */
final class SkyDraw {

    private SkyDraw() {}

    /** The caller keeps the GL attribute stack; this only sets the state the meshes need. */
    static void begin() {
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0f, 1.0f, 1.0f, 1.0f);
    }

    static void draw(MeshBuffer mesh, ResourceLocation texture) {
        if (mesh == null || mesh.quadCount() == 0) {
            return;
        }
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        float[] positions = mesh.positions();
        float[] uvs = mesh.uvs();
        float[] colours = mesh.colours();
        boolean squared = texture != SkyRenderer.AIRCRAFT_TEXTURE && ShaderCompat.squaresSkyColour();
        if (squared) {
            // The pack ignores vertex alpha, so fade by brightness and add: dark means "nothing" here.
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        }
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        for (int v = 0; v < mesh.vertexCount(); v++) {
            if (squared && (v & 3) == 0 && ShaderCompat.quadVanishes(positions, v * 3)) {
                v += 3; // the pack would paint this quad black: draw nothing instead
                continue;
            }
            int p = v * 3;
            int u = v * 2;
            int c = v * 4;
            float r = colours[c];
            float g = colours[c + 1];
            float b = colours[c + 2];
            if (squared) {
                double len = Math.sqrt(positions[p] * positions[p] + positions[p + 1] * positions[p + 1]
                    + positions[p + 2] * positions[p + 2]);
                double sinElevation = len > 1.0e-6 ? positions[p + 1] / len : 0.0;
                float[] soft = ShaderCompat.soften(r, g, b, colours[c + 3]);
                r = ShaderCompat.precompensate(soft[0], sinElevation);
                g = ShaderCompat.precompensate(soft[1], sinElevation);
                b = ShaderCompat.precompensate(soft[2], sinElevation);
            }
            t.setColorRGBA_F(r, g, b, colours[c + 3]);
            t.addVertexWithUV(positions[p], positions[p + 1], positions[p + 2], uvs[u], uvs[u + 1]);
        }
        t.draw();
        if (squared) {
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }
    }
}
