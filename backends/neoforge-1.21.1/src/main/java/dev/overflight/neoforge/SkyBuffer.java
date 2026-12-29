package dev.overflight.neoforge;

import dev.overflight.core.render.MeshBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * Draws the trails into the buffer where Photon collects the light of the sun and
 * the moon, before it paints its sky.
 *
 * None of Photon's own programs can put a trail there. The one for the sun and moon
 * writes black unless an option is on, the one for eyes writes a material instead of
 * light, and the one that takes a plain colour takes no texture. But the buffer
 * is only waiting for light: the pack later dims what it holds by the air on the way,
 * adds the air's own glow and lays its clouds over it, which is all a trail needs.
 * So this draws with a program of its own, in OpenGL directly, which is also the same
 * on every version of the game. What a mesh takes away from the sky is lost there:
 * the glow of the air comes later, so smoke and the dark side of an aircraft do
 * not show.
 *
 * Everything touched is put back, since the game and Iris both remember what they set.
 */
final class SkyBuffer {
	/**
	 * How bright a white trail in full light is, on the pack's scale. Its sun has a strength of
	 * seven, and a surface that scatters light every way sends back a third of it.
	 */
	private static final float WHITE = 2.5f;

	private static final String VERTEX = "in vec3 Position;\nin vec2 UV;\nin vec4 Colour;\n"
			+ "uniform mat4 ModelView;\nuniform mat4 Projection;\nout vec2 uv;\nout vec4 colour;\n"
			+ "void main() {\n"
			+ "    vec4 clip = Projection * (ModelView * vec4(Position, 1.0));\n"
			// There is no depth to test, and the far plane must not cut anything off.
			+ "    gl_Position = vec4(clip.xy, 0.5 * clip.w, clip.w);\n"
			+ "    uv = UV;\n    colour = Colour;\n}\n";
	private static final String FRAGMENT = "uniform sampler2D Image;\nuniform float White;\n"
			+ "in vec2 uv;\nin vec4 colour;\nout vec4 light;\n"
			+ "void main() {\n"
			+ "    vec4 texel = texture(Image, uv) * colour;\n"
			+ "    light = vec4(pow(texel.rgb, vec3(2.2)) * White * texel.a, texel.a);\n}\n";

	private static final int FLOATS = 9;

	private static int program;
	private static int vertexArray;
	private static int vertexBuffer;
	private static int indexBuffer;
	private static int indexedQuads;
	private static int frameBuffer;
	private static int modelViewAt;
	private static int projectionAt;
	private static FloatBuffer vertices = BufferUtils.createFloatBuffer(FLOATS * 4 * 1024);
	/** Set when the driver or Iris does not play along; the trails then go out the ordinary way. */
	private static boolean failed;

	private SkyBuffer() {}

	/**
	 * @param image the OpenGL name of the texture
	 * @param modelView where the camera looks, column by column
	 * @param projection the game's projection, column by column
	 * @return whether the mesh was drawn
	 */
	static boolean draw(MeshBuffer mesh, int image, float[] modelView, float[] projection) {
		int buffer = failed ? 0 : ShaderPacks.skyBuffer();
		if (buffer == 0) {
			return false;
		}
		try {
			// Throws if the game is not drawing in OpenGL.
			GL.getCapabilities();
		} catch (IllegalStateException e) {
			failed = true;
			return false;
		}
		State before = new State();
		try {
			if (program == 0 && !build()) {
				failed = true;
				return false;
			}
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, frameBuffer);
			// Named anew each time: the pack's buffers are made again when the window changes size.
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, buffer, 0);
			if (GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
				failed = true;
				return false;
			}
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, buffer);
			GL11.glViewport(0, 0, GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH),
					GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT));
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, image);
			if (before.samplers) {
				GL33.glBindSampler(0, 0);
			}
			GL11.glDisable(GL11.GL_DEPTH_TEST);
			GL11.glDisable(GL11.GL_CULL_FACE);
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
			GL11.glColorMask(true, true, true, true);
			GL11.glEnable(GL11.GL_BLEND);
			GL14.glBlendEquation(GL14.GL_FUNC_ADD);
			GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);

			GL20.glUseProgram(program);
			GL20.glUniformMatrix4fv(modelViewAt, false, modelView);
			GL20.glUniformMatrix4fv(projectionAt, false, projection);
			GL30.glBindVertexArray(vertexArray);
			upload(mesh);
			GL11.glDrawElements(GL11.GL_TRIANGLES, mesh.quadCount() * 6, GL11.GL_UNSIGNED_INT, 0L);
			return true;
		} finally {
			before.restore();
		}
	}

	private static boolean build() {
		// A compatibility context may know only the older of the two.
		for (String version : new String[] {"#version 150\n", "#version 130\n"}) {
			int vertex = compile(GL20.GL_VERTEX_SHADER, version + VERTEX);
			int fragment = compile(GL20.GL_FRAGMENT_SHADER, version + FRAGMENT);
			int linked = GL20.glCreateProgram();
			GL20.glAttachShader(linked, vertex);
			GL20.glAttachShader(linked, fragment);
			GL20.glBindAttribLocation(linked, 0, "Position");
			GL20.glBindAttribLocation(linked, 1, "UV");
			GL20.glBindAttribLocation(linked, 2, "Colour");
			GL20.glLinkProgram(linked);
			GL20.glDeleteShader(vertex);
			GL20.glDeleteShader(fragment);
			if (GL20.glGetProgrami(linked, GL20.GL_LINK_STATUS) == GL11.GL_TRUE) {
				program = linked;
				break;
			}
			GL20.glDeleteProgram(linked);
		}
		if (program == 0) {
			return false;
		}
		GL20.glUseProgram(program);
		modelViewAt = GL20.glGetUniformLocation(program, "ModelView");
		projectionAt = GL20.glGetUniformLocation(program, "Projection");
		GL20.glUniform1i(GL20.glGetUniformLocation(program, "Image"), 0);
		GL20.glUniform1f(GL20.glGetUniformLocation(program, "White"), WHITE);

		frameBuffer = GL30.glGenFramebuffers();
		vertexArray = GL30.glGenVertexArrays();
		vertexBuffer = GL15.glGenBuffers();
		indexBuffer = GL15.glGenBuffers();
		GL30.glBindVertexArray(vertexArray);
		GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertexBuffer);
		int[] sizes = {3, 2, 4};
		int offset = 0;
		for (int i = 0; i < sizes.length; i++) {
			GL20.glEnableVertexAttribArray(i);
			GL20.glVertexAttribPointer(i, sizes[i], GL11.GL_FLOAT, false, FLOATS * 4, offset * 4L);
			offset += sizes[i];
		}
		GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, indexBuffer);
		return true;
	}

	private static int compile(int type, String source) {
		int shader = GL20.glCreateShader(type);
		GL20.glShaderSource(shader, source);
		GL20.glCompileShader(shader);
		return shader;
	}

	/** With our vertex array bound, which holds on to the index buffer. */
	private static void upload(MeshBuffer mesh) {
		int count = mesh.vertexCount();
		if (vertices.capacity() < count * FLOATS) {
			vertices = BufferUtils.createFloatBuffer(count * FLOATS * 3 / 2);
		}
		vertices.clear();
		for (int v = 0; v < count; v++) {
			vertices.put(mesh.positions(), v * 3, 3).put(mesh.uvs(), v * 2, 2).put(mesh.colours(), v * 4, 4);
		}
		vertices.flip();
		GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vertexBuffer);
		GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STREAM_DRAW);
		if (indexedQuads < mesh.quadCount()) {
			indexedQuads = Math.max(1024, mesh.quadCount() * 3 / 2);
			IntBuffer indices = BufferUtils.createIntBuffer(indexedQuads * 6);
			for (int q = 0; q < indexedQuads; q++) {
				int first = q * 4;
				indices.put(first).put(first + 1).put(first + 2).put(first + 2).put(first + 3).put(first);
			}
			indices.flip();
			GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, indices, GL15.GL_STATIC_DRAW);
		}
	}

	/** What the game and Iris believe is set. */
	private static final class State {
		private final int frameBuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		private final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
		private final int vertexArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
		private final int arrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
		private final int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		private final int texture;
		private final boolean samplers = GL.getCapabilities().OpenGL33;
		private final int sampler;
		private final int[] viewport = new int[4];
		private final int[] colourMask = new int[4];
		private final boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
		private final boolean depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
		private final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
		private final boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
		private final int equationColour = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
		private final int equationAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
		private final int sourceColour = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
		private final int destinationColour = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
		private final int sourceAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
		private final int destinationAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);

		State() {
			GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
			GL11.glGetIntegerv(GL11.GL_COLOR_WRITEMASK, colourMask);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			sampler = samplers ? GL11.glGetInteger(GL33.GL_SAMPLER_BINDING) : 0;
		}

		void restore() {
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, frameBuffer);
			GL20.glUseProgram(program);
			GL30.glBindVertexArray(vertexArray);
			GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, arrayBuffer);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
			if (samplers) {
				GL33.glBindSampler(0, sampler);
			}
			GL13.glActiveTexture(activeTexture);
			GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
			GL11.glColorMask(colourMask[0] != 0, colourMask[1] != 0, colourMask[2] != 0, colourMask[3] != 0);
			set(GL11.GL_BLEND, blend);
			set(GL11.GL_DEPTH_TEST, depthTest);
			set(GL11.GL_CULL_FACE, cull);
			set(GL11.GL_SCISSOR_TEST, scissor);
			GL20.glBlendEquationSeparate(equationColour, equationAlpha);
			GL14.glBlendFuncSeparate(sourceColour, destinationColour, sourceAlpha, destinationAlpha);
		}

		private static void set(int capability, boolean on) {
			if (on) {
				GL11.glEnable(capability);
			} else {
				GL11.glDisable(capability);
			}
		}
	}
}
