package dev.overflight.forge112;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;

import dev.overflight.core.render.MeshBuffer;

/** Draws finished sky geometry with the fixed-function pipeline: textured, blended, no depth, no fog, no culling. */
final class SkyDraw {

    private SkyDraw() {}

    /** The caller keeps the GL attribute stack; this only sets the state the meshes need. */
    static void begin() {
        GlStateManager.disableFog();
        GlStateManager.disableCull();
        GlStateManager.disableLighting();
        GlStateManager.disableAlpha();
        GlStateManager.disableDepth();
        GlStateManager.depthMask(false);
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
            GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE,
            GlStateManager.DestFactor.ZERO);
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
    }

    static void draw(MeshBuffer mesh, ResourceLocation texture) {
        if (mesh == null || mesh.quadCount() == 0) {
            return;
        }
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        float[] positions = mesh.positions();
        float[] uvs = mesh.uvs();
        float[] colours = mesh.colours();
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (int v = 0; v < mesh.vertexCount(); v++) {
            int p = v * 3;
            int u = v * 2;
            int c = v * 4;
            buffer.pos(positions[p], positions[p + 1], positions[p + 2])
                .tex(uvs[u], uvs[u + 1])
                .color(colours[c], colours[c + 1], colours[c + 2], colours[c + 3])
                .endVertex();
        }
        tessellator.draw();
    }
}
