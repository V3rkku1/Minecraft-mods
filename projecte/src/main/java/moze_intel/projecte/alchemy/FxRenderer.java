package moze_intel.projecte.alchemy;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Client: draws alchemy bolts and rings as glowing 3D geometry (additive, like vanilla lightning). */
public final class FxRenderer {
	record Active(Arcs.Fx fx, long start) {}

	static final List<Active> ACTIVE = new ArrayList<>();

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Arcs.Fx.TYPE, (fx, ctx) -> ctx.client().execute(() -> {
			if (ctx.client().level != null) ACTIVE.add(new Active(fx, ctx.client().level.getGameTime()));
		}));
		// LAST: after Fabulous graphics has merged its layers, so the glow lands on the final image in every graphics mode
		WorldRenderEvents.LAST.register(FxRenderer::render);
	}

	static void render(WorldRenderContext ctx) {
		long now = ctx.world().getGameTime();
		ACTIVE.removeIf(a -> now < a.start() || now - a.start() > a.fx().ticks());
		if (ACTIVE.isEmpty()) return;
		float partial = ctx.tickCounter().getGameTimeDeltaPartialTick(false);
		Vec3 cam = ctx.camera().getPosition();
		PoseStack ps = ctx.matrixStack();
		ps.pushPose();
		ps.translate(-cam.x, -cam.y, -cam.z);
		Matrix4f m = ps.last().pose();
		MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
		VertexConsumer vc = buffers.getBuffer(Glow.GLOW);
		for (Active a : ACTIVE) {
			Arcs.Fx fx = a.fx();
			float age = (now - a.start() + partial) / Math.max(1, fx.ticks());
			if (fx.kind() == Arcs.BOLT) bolt(vc, m, fx, now, 1 - age);
			else ring(vc, m, fx, now + partial, age);
		}
		buffers.endBatch(Glow.GLOW);
		ps.popPose();
	}

	/** Like vanilla lightning (additive, no depth write, both sides) but drawn to the main image instead of Fabulous's weather layer. */
	static final class Glow extends RenderType {
		static final RenderType GLOW = create("projecte_alchemy_glow", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, true,
				CompositeState.builder()
						.setShaderState(RENDERTYPE_LIGHTNING_SHADER)
						.setTransparencyState(LIGHTNING_TRANSPARENCY)
						.setWriteMaskState(COLOR_WRITE)
						.setCullState(NO_CULL)
						.createCompositeState(false));

		private Glow() {
			super("", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
		}
	}

	/** Jagged bolt: a wide faint glow around a thin bright core. Its shape re-rolls every 2 ticks so it flickers. */
	static void bolt(VertexConsumer vc, Matrix4f m, Arcs.Fx fx, long now, float fade) {
		RandomSource r = RandomSource.create(fx.seed() + now / 2);
		Vec3 a = fx.a(), b = fx.b();
		double len = a.distanceTo(b);
		int segs = Math.max(3, (int) (len * 2.5));
		double jit = Math.min(0.4, 0.08 + len * 0.04);
		Vec3 prev = a;
		for (int i = 1; i <= segs; i++) {
			Vec3 q = a.lerp(b, (double) i / segs);
			if (i < segs) q = q.add(r.nextGaussian() * jit, r.nextGaussian() * jit, r.nextGaussian() * jit);
			beam(vc, m, prev, q, 0.12f, fx.color(), 0.5f * fade);
			beam(vc, m, prev, q, 0.03f, 0xF0F8FF, fade);
			prev = q;
		}
	}

	/** Two crossed soft strips along p→q (bright center, transparent edges), so the beam looks round from every side. */
	static void beam(VertexConsumer vc, Matrix4f m, Vec3 p, Vec3 q, float width, int rgb, float alpha) {
		Vec3 d = q.subtract(p).normalize();
		Vec3 u = d.cross(Math.abs(d.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(width);
		Vec3 v = d.cross(u).normalize().scale(width);
		for (Vec3 side : new Vec3[]{u, u.reverse(), v, v.reverse()}) quad(vc, m, p, q, q.add(side), p.add(side), rgb, alpha, 0);
	}

	/** Glowing wall around the ring's edge, bright at the ground and fading upward, pulsing; plus a bright line on the ground. */
	static void ring(VertexConsumer vc, Matrix4f m, Arcs.Fx fx, float time, float age) {
		Vec3 c = fx.a();
		float r = fx.size(), pulse = 0.55f + 0.45f * (float) Math.sin(time * 0.9), alpha = pulse * Math.min(1, (1 - age) * 4);
		int n = Math.max(16, (int) (r * 24));
		double y = c.y + 0.03, h = 0.25 + r * 0.25;
		for (int i = 0; i < n; i++) {
			double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
			double x0 = Math.cos(a0) * r, z0 = Math.sin(a0) * r, x1 = Math.cos(a1) * r, z1 = Math.sin(a1) * r;
			quad(vc, m, new Vec3(c.x + x0, y, c.z + z0), new Vec3(c.x + x1, y, c.z + z1),
					new Vec3(c.x + x1, y + h, c.z + z1), new Vec3(c.x + x0, y + h, c.z + z0), fx.color(), alpha * 0.6f, 0);
			double in = (r - 0.07) / r, out = (r + 0.07) / r;
			quad(vc, m, new Vec3(c.x + x0 * in, y, c.z + z0 * in), new Vec3(c.x + x1 * in, y, c.z + z1 * in),
					new Vec3(c.x + x1 * out, y, c.z + z1 * out), new Vec3(c.x + x0 * out, y, c.z + z0 * out), fx.color(), alpha, alpha);
		}
	}

	/** Quad drawn from both sides; a0 is the alpha of the first two corners, a1 of the last two (for gradients). */
	static void quad(VertexConsumer vc, Matrix4f m, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, int rgb, float a0, float a1) {
		float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
		Vec3[] ps = {p0, p1, p2, p3, p3, p2, p1, p0};
		float[] as = {a0, a0, a1, a1, a1, a1, a0, a0};
		// lightning() blends additively (color * alpha is added to the scene), so alpha sets the glow's brightness
		for (int i = 0; i < 8; i++) vc.addVertex(m, (float) ps[i].x, (float) ps[i].y, (float) ps[i].z).setColor(r, g, b, as[i]);
	}
}
