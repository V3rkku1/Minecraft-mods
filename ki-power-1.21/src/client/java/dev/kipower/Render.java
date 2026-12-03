package dev.kipower;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import org.joml.Matrix4f;

import static dev.kipower.KiPower.*;

/**
 * All 3D effects: flame auras, form lightning, the charging ball, the beam and bursts. Everything is additive glow
 * geometry built per frame (no textures or models), so overlapping layers add up to bright cores.
 */
final class Render {
    static Matrix4f m;
    static VertexConsumer vc;
    static Vec3d cam;

    static void register() {
        // LAST: after Fabulous graphics merged its layers, so the glow shows in every graphics mode
        WorldRenderEvents.LAST.register(Render::world);
    }

    static void world(WorldRenderContext ctx) {
        MinecraftClient c = MinecraftClient.getInstance();
        if (c.world == null || KiClient.STATES.isEmpty() && KiClient.BEAMS.isEmpty() && KiClient.FXS.isEmpty() && KiClient.SHOTS.isEmpty() && KiClient.BOMBS.isEmpty()) return;
        float td = ctx.tickCounter().getTickDelta(false), time = KiClient.ticks + td;
        cam = ctx.camera().getPos();
        m = ctx.matrixStack().peek().getPositionMatrix();
        VertexConsumerProvider.Immediate buffers = c.getBufferBuilders().getEntityVertexConsumers();
        vc = buffers.getBuffer(Glow.GLOW);

        for (var en : KiClient.STATES.entrySet()) {
            if (!(c.world.getEntityById(en.getKey()) instanceof PlayerEntity p) || p.isInvisible()) continue;
            KiClient.St s = en.getValue();
            Vec3d pos = p.getLerpedPos(td);
            if (!KiClient.firstPerson(p)) aura(p.getId(), pos, s, time);
            if ((s.flags() & KAME_CHARGE) != 0) {
                int k = beamKind(s.flags()); // where each beam gathers: hip, chest, outstretched palms, fingertips on the forehead
                Vec3d look = p.getRotationVec(td);
                Vec3d at = switch (k) {
                    case 1 -> pos.add(0, 1.3, 0).add(look.multiply(0.7));
                    case 2 -> pos.add(0, 1.35, 0).add(look.multiply(1.0));
                    case 3 -> p.getLerpedPos(td).add(0, p.getStandingEyeHeight() + 0.25, 0).add(look.multiply(0.35));
                    default -> KiClient.ballPos(p, td);
                };
                float r = (0.12f + 0.4f * s.charge() / KAME_MAX) * (k == 1 ? 1.3f : k == 3 ? 0.4f : 1);
                ball(at, r, time, PAL[k]);
                if (k == 3) { // crackling sparks round the fingertips
                    Random sp = Random.create((long) time * 7 + p.getId());
                    for (int i = 0; i < 2; i++) arc(at, new Vec3d(sp.nextDouble() - 0.5, sp.nextDouble() - 0.5, sp.nextDouble() - 0.5).normalize(), 0.5f, sp, 0xFFFFFF, 0.9f);
                }
            }
            if ((s.flags() & DISC) != 0) disc(pos.add(0, 2.55, 0), 0.5f + 0.9f * s.charge() / (4f * DISC_MAX), time, 0.6f + 0.4f * s.charge() / (4f * DISC_MAX)); // held up over the head
        }
        for (var en : KiClient.BEAMS.entrySet()) {
            Entity e = c.world.getEntityById(en.getKey());
            if (e != null) beam(e, en.getValue(), td, time);
        }
        for (KiClient.Fx f : KiClient.FXS) fx(f, (KiClient.ticks - f.start() + td), time);
        for (KiClient.Shot sh : KiClient.SHOTS.values()) shot(sh, KiClient.ticks - sh.start() + td, time);
        for (var en : KiClient.BOMBS.entrySet()) bomb(en.getValue(), td, time);
        buffers.draw(Glow.GLOW);
    }

    // ---- shapes ----

    static void v(Vec3d p, float r, float g, float b, float a) {
        vc.vertex(m, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z)).color(r, g, b, a);
    }

    static void v(Vec3d p, int rgb, float a) { v(p, (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, a); }

    /** Quad a-b-c-d; a,b get alpha a1, c,d get alpha a2. */
    static void quad(Vec3d a, Vec3d b, Vec3d c, Vec3d d, int rgb, float a1, float a2) { v(a, rgb, a1); v(b, rgb, a1); v(c, rgb, a2); v(d, rgb, a2); }

    static void ellipsoid(Vec3d c, float rx, float ry, int rgb, float a) {
        int lat = rx > 1.5f ? 14 : 8, lon = rx > 1.5f ? 24 : 14; // big spheres need more facets to look round
        for (int i = 0; i < lat; i++) for (int j = 0; j < lon; j++) {
            Vec3d p00 = sph(c, rx, ry, i, j, lat, lon), p10 = sph(c, rx, ry, i + 1, j, lat, lon), p11 = sph(c, rx, ry, i + 1, j + 1, lat, lon), p01 = sph(c, rx, ry, i, j + 1, lat, lon);
            quad(p00, p01, p11, p10, rgb, a, a);
        }
    }

    static Vec3d sph(Vec3d c, float rx, float ry, int i, int j, int lat, int lon) {
        double th = Math.PI * i / lat, ph = Math.PI * 2 * j / lon;
        return c.add(Math.sin(th) * Math.cos(ph) * rx, Math.cos(th) * ry, Math.sin(th) * Math.sin(ph) * rx);
    }

    /** Unit vectors perpendicular to dir. */
    static Vec3d[] basis(Vec3d dir) {
        Vec3d u = dir.crossProduct(Math.abs(dir.y) < 0.9 ? new Vec3d(0, 1, 0) : new Vec3d(1, 0, 0)).normalize();
        return new Vec3d[]{u, dir.crossProduct(u).normalize()};
    }

    /** Tube from a along dir for len, radius r, rippling along its length. */
    static void tube(Vec3d a, Vec3d dir, float len, float r, int rgb, float alpha, float time, float wobble) {
        Vec3d[] b = basis(dir);
        int seg = 14, slices = Math.max(2, (int) (len / 0.8f));
        for (int i = 0; i < slices; i++) {
            float t0 = i / (float) slices, t1 = (i + 1f) / slices;
            float r0 = r * radiusAt(t0 * len, time, wobble), r1 = r * radiusAt(t1 * len, time, wobble);
            for (int j = 0; j < seg; j++) {
                double a0 = Math.PI * 2 * j / seg, a1 = Math.PI * 2 * (j + 1) / seg;
                quad(ring(a, dir, b, t0 * len, a0, r0), ring(a, dir, b, t0 * len, a1, r0), ring(a, dir, b, t1 * len, a1, r1), ring(a, dir, b, t1 * len, a0, r1), rgb, alpha, alpha);
            }
        }
    }

    static float radiusAt(float d, float time, float wobble) {
        return Math.min(1, 0.35f + d * 0.5f) * (1 + wobble * MathHelper.sin(d * 1.7f - time * 1.3f)); // flares out of the hands, ripples forward
    }

    static Vec3d ring(Vec3d a, Vec3d dir, Vec3d[] b, float d, double ang, float r) {
        return a.add(dir.multiply(d)).add(b[0].multiply(Math.cos(ang) * r)).add(b[1].multiply(Math.sin(ang) * r));
    }

    /** Flat glowing band (annulus) around c, facing along normal. */
    static void annulus(Vec3d c, Vec3d normal, float r, float width, int rgb, float a) {
        Vec3d[] b = basis(normal);
        int seg = 32;
        for (int j = 0; j < seg; j++) {
            double a0 = Math.PI * 2 * j / seg, a1 = Math.PI * 2 * (j + 1) / seg;
            quad(ring(c, normal, b, 0, a0, r + width), ring(c, normal, b, 0, a1, r + width), ring(c, normal, b, 0, a1, r), ring(c, normal, b, 0, a0, r), rgb, 0, a);
        }
    }

    // ---- effects ----

    static void aura(int id, Vec3d pos, KiClient.St s, float time) {
        int f = s.flags();
        int fi = Forms.of(f);
        Forms.Form F = Forms.ALL[fi];
        boolean ui = fi == Forms.UI, form = fi > 0;
        if (!form && (f & (CHARGE | FLYING | JUMP_CHARGE | LEAP)) == 0) return;
        int col = F.aura(), tip = F.tip();
        float age = KiClient.ticks - s.since() + (time % 1);
        float scale = form ? 1 + 0.9f * Math.max(0, 1 - age / 10f) : 1; // bursts big when the form starts
        float bright = (f & CHARGE) != 0 && form ? 1.4f : !form && (f & CHARGE) == 0 ? 0.45f : 1; // flight alone: faint aura
        // Two counter-rotating rings of flame tongues that flicker in height.
        int layers = F.auraH() > 1.2f ? 3 : 2; // the big forms get a third, outer ring
        for (int layer = 0; layer < layers; layer++) {
            int k = 13;
            for (int i = 0; i < k; i++) {
                double ang = Math.PI * 2 * i / k + layer * 0.24 + time * (layer % 2 == 0 ? 0.05 : -0.07);
                float flick = 0.5f + 0.5f * MathHelper.sin(time * 0.8f + i * 2.3f + layer * 5);
                float h = (2.0f + 0.8f * flick + layer * 0.35f) * scale * F.auraH(), rad = (0.5f + layer * 0.2f) * scale * F.auraW(), w = 0.22f * scale * F.auraW();
                Vec3d n = new Vec3d(Math.cos(ang), 0, Math.sin(ang)), t = new Vec3d(-Math.sin(ang), 0, Math.cos(ang));
                Vec3d bl = pos.add(n.multiply(rad * 0.8)).subtract(t.multiply(w)), br = pos.add(n.multiply(rad * 0.8)).add(t.multiply(w));
                Vec3d ml = pos.add(n.multiply(rad * 1.1)).subtract(t.multiply(w * 1.2)).add(0, h * 0.45, 0), mr = pos.add(n.multiply(rad * 1.1)).add(t.multiply(w * 1.2)).add(0, h * 0.45, 0);
                Vec3d top = pos.add(n.multiply(rad * 0.3)).add(0, h, 0);
                float a = (layer == 0 ? 0.42f : layer == 1 ? 0.22f : 0.12f) * bright * (ui ? 0.8f : 1);
                quad(bl, br, mr, ml, col, a, a * 0.8f);
                quad(ml, mr, top, top, tip, a * 0.8f, 0);
            }
        }
        ellipsoid(pos.add(0, 0.95, 0), 0.6f * scale, 1.15f * scale, col, 0.07f * bright);
        Vec3d up = new Vec3d(0, 1, 0), feet = pos.add(0, 0.04, 0);
        if ((f & CHARGE) != 0) for (int k = 0; k < 2; k++) { // power pulses rolling out over the ground
            float t = ((time + k * 10) % 20) / 20f;
            annulus(feet, up, 0.5f + 3.5f * t, 0.35f, col, 0.55f * (1 - t));
        }
        if ((f & JUMP_CHARGE) != 0) { // energy coiling into the ground: a spinning disc and glowing cracks that grow
            float c = Math.min(1, s.charge() / 80f), pulse = 0.8f + 0.2f * MathHelper.sin(time * (0.6f + c));
            annulus(feet, up, 0.3f, 0.5f + 1.4f * c, col, 0.35f * pulse);
            annulus(feet, up, 0.6f + 1.4f * c, 0.15f, tip, 0.7f * pulse);
            fissures(feet, 9, 0.6f + 3.2f * c, id * 17L, col, 0.5f + 0.5f * c);
            for (int k = 0; k < 6; k++) { // light pulled down into the feet
                double a = k * 1.047 + time * 0.12;
                float t = ((time * 0.06f + k * 0.37f) % 1);
                Vec3d from = pos.add(Math.cos(a) * 2.5, 2.8, Math.sin(a) * 2.5);
                line(from.lerp(feet, Math.max(0, t - 0.25f)), from.lerp(feet, t), 0.04f, tip, 0.7f * c * (1 - t));
            }
        }
        if ((f & LEAP) != 0) for (int k = 0; k < 10; k++) { // speed lines streaming below
            double a = k * 0.628 + id;
            float off = ((time * 0.25f + k * 0.31f) % 1) * 3;
            Vec3d b = pos.add(Math.cos(a) * 0.7, -off, Math.sin(a) * 0.7);
            line(b, b.add(0, 1.6, 0), 0.03f, tip, 0.55f);
        }
        if (F.bolts() > 0) { // crackling bolts around the body, re-rolled every 2 ticks
            Random r = Random.create(id * 31L + (long) time / 2);
            for (int b = 0; b < F.bolts(); b++) if (r.nextFloat() < 0.55f) bolt(pos, r, F.boltColor(), F.aura());
        }
        if (ui || fi == Forms.EGO) { // wisps spiralling upward: silver for UI, violet for Ego
            for (int k = 0; k < 6; k++) {
                double ang = time * (ui ? 0.09 : -0.07) + k * 1.05;
                float rise = ((time * 0.02f + k * 0.17f) % 1);
                ellipsoid(pos.add(Math.cos(ang) * 0.75, rise * 2.4, Math.sin(ang) * 0.75), 0.06f, 0.06f, ui ? 0xFFFFFF : tip, 0.6f * (1 - rise));
            }
        }
        if (fi == 5) // god: a calm red glow hugging the body
            ellipsoid(pos.add(0, 0.95, 0), 0.42f, 1.05f, 0xFF5030, 0.18f + 0.06f * MathHelper.sin(time * 0.2f));
        if (fi == Forms.KAIOKEN) // kaioken: the whole body flushes red in throbs
            ellipsoid(pos.add(0, 0.95, 0), 0.4f, 1f, 0xFF1010, 0.25f * (0.5f + 0.5f * MathHelper.sin(time * 0.5f)));
    }

    /** Jagged glowing cracks spreading out over the ground from c. */
    static void fissures(Vec3d c, int n, float len, long seed, int rgb, float a) {
        Random r = Random.create(seed);
        int seg = 6;
        for (int i = 0; i < n; i++) {
            double ang = (i + r.nextDouble() * 0.6) / n * Math.PI * 2;
            Vec3d p = c;
            for (int j = 0; j < seg; j++) {
                double aa = ang + (r.nextDouble() - 0.5) * 0.9;
                Vec3d q = p.add(Math.cos(aa) * len / seg, 0, Math.sin(aa) * len / seg);
                float k = 1 - j / (float) seg;
                line(p, q, 0.02f + 0.07f * k, 0xFFFFFF, a * k);
                line(p, q, 0.08f + 0.18f * k, rgb, a * 0.4f * k);
                p = q;
            }
        }
    }

    /** Lightning from high above striking down onto target. */
    static void skyBolt(Vec3d target, Random r, int rgb, float a) {
        Vec3d p = target.add((r.nextDouble() - 0.5) * 8, 28, (r.nextDouble() - 0.5) * 8);
        for (int i = 0; i < 12; i++) {
            Vec3d q = p.lerp(target, 1.0 / (12 - i));
            if (i < 11) q = q.add((r.nextDouble() - 0.5) * 1.4, 0, (r.nextDouble() - 0.5) * 1.4);
            line(p, q, 0.07f, 0xFFFFFF, a);
            line(p, q, 0.35f, rgb, a * 0.3f);
            p = q;
        }
    }

    /** Short jagged arc leaving point p in roughly direction out. */
    static void arc(Vec3d p, Vec3d out, float len, Random r, int rgb, float a) {
        for (int i = 0; i < 4; i++) {
            Vec3d q = p.add(out.multiply(len / 4)).add((r.nextDouble() - 0.5) * len * 0.35, (r.nextDouble() - 0.5) * len * 0.35, (r.nextDouble() - 0.5) * len * 0.35);
            line(p, q, 0.025f, 0xFFFFFF, a);
            line(p, q, 0.09f, rgb, a * 0.35f);
            p = q;
        }
    }

    static void shot(KiClient.Shot sh, float age, float time) {
        Vec3d p = sh.pos().add(sh.vel().multiply(age)), dir = sh.vel().normalize();
        if (sh.disc() > 0) { disc(p, sh.disc(), time, 1); return; }
        float pulse = 1 + 0.15f * MathHelper.sin(time * 2 + sh.start());
        ellipsoid(p, 0.14f, 0.14f, 0xFFFFFF, 0.9f);
        ellipsoid(p, 0.3f * pulse, 0.3f * pulse, sh.color(), 0.45f);
        ellipsoid(p, 0.55f * pulse, 0.55f * pulse, sh.color(), 0.12f);
        float tail = Math.min(age * 1.8f, 3);
        if (tail > 0.1f) { // tapering streak behind it
            line(p.subtract(dir.multiply(tail)), p, 0.05f, 0xFFFFFF, 0.6f);
            line(p.subtract(dir.multiply(tail)), p, 0.18f, sh.color(), 0.25f);
        }
        annulus(p, dir, 0.32f * pulse, 0.08f, 0xFFFFFF, 0.5f); // spinning halo
    }

    static void bomb(KiClient.Bomb b, float td, float time) {
        Vec3d c = b.prev().lerp(b.pos(), Math.min(1, KiClient.ticks - b.seen() + td));
        float r = b.r(), pulse = 1 + 0.04f * MathHelper.sin(time * 0.6f);
        ellipsoid(c, r * 0.55f, r * 0.55f, 0xF0FCFF, 0.85f);
        ellipsoid(c, r * pulse, r * pulse, 0x60C0FF, 0.4f);
        ellipsoid(c, r * 1.35f * pulse, r * 1.35f * pulse, 0x3080FF, 0.14f);
        ellipsoid(c, r * 1.8f, r * 1.8f, 0x2060FF, 0.05f);
        for (int k = 0; k < 3; k++) { // swirling bands
            double a = time * (0.05 + k * 0.02) + k * 2.1;
            annulus(c, new Vec3d(Math.cos(a), 0.6 + k * 0.4, Math.sin(a)).normalize(), r * 1.05f, r * 0.12f, 0xC0F0FF, 0.35f);
        }
        Random arcs = Random.create((long) (time / 2) * 31 + (long) (r * 100)); // lightning crawling over the surface
        for (int i = 0; i < 5; i++) {
            Vec3d d = new Vec3d(arcs.nextDouble() - 0.5, arcs.nextDouble() - 0.5, arcs.nextDouble() - 0.5).normalize();
            arc(c.add(d.multiply(r * 0.95)), d, r * 0.6f, arcs, 0x9AD8FF, 0.8f);
        }
        if (!b.thrown()) { // streams of light rising into the ball from all around
            Random rnd = Random.create(7);
            for (int i = 0; i < 10; i++) {
                double a = rnd.nextDouble() * Math.PI * 2 + time * 0.01, d = 8 + rnd.nextDouble() * 10;
                float t = ((time * 0.03f + rnd.nextFloat()) % 1);
                Vec3d from = c.add(Math.cos(a) * d, -r - 4, Math.sin(a) * d), to = c;
                Vec3d head = from.lerp(to, t), tail = from.lerp(to, Math.max(0, t - 0.2f));
                line(tail, head, 0.06f, 0xC8F4FF, 0.7f * (1 - t));
            }
        }
    }

    static void bolt(Vec3d pos, Random r, int core, int glow) {
        double ang = r.nextDouble() * Math.PI * 2;
        Vec3d p = pos.add(Math.cos(ang) * 0.45, 0.2 + r.nextDouble() * 0.6, Math.sin(ang) * 0.45);
        for (int i = 0; i < 6; i++) {
            Vec3d q = p.add((r.nextDouble() - 0.5) * 0.45, 0.2 + r.nextDouble() * 0.2, (r.nextDouble() - 0.5) * 0.45);
            line(p, q, 0.025f, core, 1f);
            line(p, q, 0.09f, glow, 0.3f);
            p = q;
        }
    }

    /** Thin segment drawn as two crossed quads, so it shows from any angle. */
    static void line(Vec3d a, Vec3d b, float w, int rgb, float alpha) {
        Vec3d[] bs = basis(b.subtract(a).normalize());
        for (Vec3d o : bs) { Vec3d d = o.multiply(w); quad(a.subtract(d), a.add(d), b.add(d), b.subtract(d), rgb, alpha, alpha); }
    }

    // Beam palettes: core glow, outer glow, rings/helix, arcs. Kamehameha blue, Final Flash gold.
    static final int[] KAME = {0x50A8FF, 0x2060FF, 0xA0E0FF, 0x80C8FF}, GOLD = {0xFFE040, 0xFF9C00, 0xFFF4B0, 0xFFE880},
            GALICK = {0xB040FF, 0x6010C0, 0xE0A0FF, 0xC070FF}, CANNON = {0xFFF080, 0xFFC020, 0xB050FF, 0xFFF8C0};
    static final int[][] PAL = {KAME, GOLD, GALICK, CANNON}; // by beam kind

    /** Destructo Disc: a flat spinning saw of light. */
    static void disc(Vec3d c, float r, float time, float a) {
        Vec3d up = new Vec3d(0, 1, 0);
        annulus(c, up, r * 0.15f, r * 0.85f, 0xFFF4A0, 0.18f * a); // faint see-through middle
        annulus(c, up, r, r * 0.12f, 0xFFFFFF, 0.95f * a);
        annulus(c, up, r - r * 0.05f, r * 0.35f, 0xFFD040, 0.4f * a);
        for (int k = 0; k < 12; k++) { // saw teeth spinning fast
            double ang = k * Math.PI / 6 + time * 1.3;
            Vec3d o = new Vec3d(Math.cos(ang), 0, Math.sin(ang)), t = new Vec3d(-Math.sin(ang), 0, Math.cos(ang));
            line(c.add(o.multiply(r)), c.add(o.multiply(r * 1.12)).add(t.multiply(r * 0.28)), 0.03f, 0xFFFFFF, 0.8f * a);
        }
        ellipsoid(c, r * 1.3f, r * 0.25f, 0xFFE060, 0.12f * a);
    }

    static void ball(Vec3d c, float r, float time, int[] pal) {
        float pulse = 1 + 0.12f * MathHelper.sin(time * 1.5f);
        ellipsoid(c, r * 0.5f, r * 0.5f, 0xFFFFFF, 0.9f);
        ellipsoid(c, r * pulse, r * pulse, pal[0], 0.5f);
        ellipsoid(c, r * 1.9f * pulse, r * 1.9f * pulse, pal[1], 0.15f);
        for (int k = 0; k < 2; k++) { // spinning energy rings
            double a = time * 0.3 + k * 1.6;
            annulus(c, new Vec3d(Math.cos(a), Math.sin(a * 0.7 + k), Math.sin(a)).normalize(), r * 1.3f, r * 0.25f, pal[2], 0.7f);
        }
    }

    /** Special Beam Cannon: a thin golden drill with a purple spiral coiled tight around it. */
    static void cannon(Vec3d start, Vec3d dir, float len, float w, float fade, float time) {
        tube(start, dir, len, w * 0.5f, 0xFFFFFF, fade, time, 0.03f);
        tube(start, dir, len, w * 1.2f, CANNON[0], 0.6f * fade, time, 0.05f);
        Vec3d[] bs = basis(dir);
        Vec3d prev = null;
        for (float d = 0; d <= len; d += 0.15f) {
            double a = d * 3.2 - time * 1.4;
            Vec3d q = ring(start, dir, bs, d, a, w * 2.2f);
            if (prev != null) { line(prev, q, 0.05f, CANNON[2], 0.8f * fade); line(prev, q, 0.14f, 0x7020C0, 0.25f * fade); }
            prev = q;
        }
        ellipsoid(start, w * 2, w * 2, 0xFFFFFF, 0.6f * fade);
    }

    static void beam(Entity owner, KiClient.Beam b, float td, float time) {
        Vec3d dir = owner.getRotationVec(td), start = owner.getCameraPosVec(td).add(0, -0.35, 0).add(dir.multiply(0.9));
        float grow = Math.min(1, (b.age() + td) / 3f), fade = Math.min(1, (b.total() - b.age()) / 5f);
        float w = b.width() * grow * (0.6f + 0.4f * fade), len = b.len();
        int kind = beamKind(KiClient.flags(owner.getId()));
        int[] pal = PAL[kind];
        if (kind == 3) { cannon(start, dir, len, w, fade, time); return; }
        tube(start, dir, len, w * 0.4f, 0xFFFFFF, 0.95f * fade, time, 0.05f);
        tube(start, dir, len, w * 0.8f, pal[0], 0.5f * fade, time, 0.12f);
        tube(start, dir, len, w * 1.5f, pal[1], 0.16f * fade, time, 0.2f);
        for (int k = 0; k < 6; k++) { // rings racing down the beam
            float d = ((time * 0.12f + k / 6f) % 1) * len;
            annulus(start.add(dir.multiply(d)), dir, w * 1.1f, w * 0.5f, pal[2], 0.5f * fade);
        }
        ellipsoid(start, w * 0.8f, w * 0.8f, pal[3], 0.35f * fade);
        Vec3d[] bs = basis(dir);
        for (int strand = 0; strand < 2; strand++) { // twin helix twisting around the beam
            Vec3d prev = null;
            for (float d = 0; d <= len; d += 0.4f) {
                double a = d * 1.4 - time * 0.6 + strand * Math.PI;
                float rr = w * 1.15f * Math.min(1, 0.3f + d * 0.5f);
                Vec3d q = ring(start, dir, bs, d, a, rr);
                if (prev != null) line(prev, q, 0.03f + w * 0.05f, pal[2], 0.6f * fade);
                prev = q;
            }
        }
        Random arcs = Random.create((long) (time / 2) * 13 + owner.getId());
        for (int i = 0; i < 4; i++) { // electric arcs snapping off the surface
            float d = arcs.nextFloat() * len;
            double a = arcs.nextDouble() * Math.PI * 2;
            Vec3d out = bs[0].multiply(Math.cos(a)).add(bs[1].multiply(Math.sin(a)));
            arc(start.add(dir.multiply(d)).add(out.multiply(w)), out, 0.6f + w, arcs, pal[3], 0.8f * fade);
        }
        Vec3d end = start.add(dir.multiply(len));
        float flick = 1 + 0.2f * MathHelper.sin(time * 2.1f);
        ellipsoid(end, w * 1.6f * flick, w * 1.6f * flick, 0xFFFFFF, 0.6f * fade);
        ellipsoid(end, w * 3.2f * flick, w * 3.2f * flick, pal[1], 0.2f * fade);
    }

    static void fx(KiClient.Fx f, float age, float time) {
        Vec3d up = new Vec3d(0, 1, 0);
        switch (f.kind()) {
            case FX_BURST -> {
                float t = age / 16f;
                if (t > 1) return;
                float e = 1 - (1 - t) * (1 - t) * (1 - t); // fast out, slow stop
                annulus(f.pos().add(0, 0.1, 0), up, f.size() * e, 1.2f, f.color(), 0.9f * (1 - t));
                annulus(f.pos().add(0, 0.9, 0), up, f.size() * e * 0.7f, 0.6f, 0xFFFFFF, 0.6f * (1 - t));
                ellipsoid(f.pos().add(0, 1, 0), f.size() * 0.45f * e, f.size() * 0.35f * e, f.color(), 0.35f * (1 - t));
                for (int k = 0; k < 10; k++) { // light pillars shooting up
                    double a = k * 0.628 + f.start();
                    Vec3d b = f.pos().add(Math.cos(a) * f.size() * 0.25 * e, 0, Math.sin(a) * f.size() * 0.25 * e);
                    line(b, b.add(0, 6 * e, 0), 0.08f, f.color(), 0.5f * (1 - t));
                }
                if (f.owner() >= 0 && t < 0.5f) { // transformations call down lightning
                    Random r = Random.create(f.start() * 7 + (long) (time / 2));
                    for (int k = 0; k < 2 + (int) (f.size() / 8); k++) skyBolt(f.pos(), r, f.color(), 1 - t * 2); // stronger forms, more lightning
                }
            }
            case FX_TELEPORT -> {
                float t = age / 10f;
                if (t > 1) return;
                Vec3d c = f.pos().add(0, 1, 0);
                ellipsoid(c, 0.7f * (1 - t) + 0.1f, 1.3f * (1 - t) + 0.1f, f.color(), 0.6f * (1 - t));
                line(f.pos().add(0, -0.5, 0), f.pos().add(0, 3.5 * (1 - t) + 0.5, 0), 0.06f + 0.3f * (1 - t), 0xFFFFFF, 0.8f * (1 - t));
                annulus(f.pos().add(0, 0.05, 0), up, 2.5f * t, 0.4f, f.color(), 0.8f * (1 - t));
            }
            case FX_IMPACT -> {
                float t = age / 8f;
                if (t > 1) return;
                ellipsoid(f.pos(), f.size() * (0.4f + t), f.size() * (0.4f + t), f.color(), 0.45f * (1 - t));
                ellipsoid(f.pos(), f.size() * 0.4f * (1 - t), f.size() * 0.4f * (1 - t), 0xFFFFFF, 0.8f * (1 - t));
                annulus(f.pos(), up, f.size() * (0.5f + 2 * t), 0.3f + f.size() * 0.1f, f.color(), 0.6f * (1 - t));
            }
            case FX_CRATER -> {
                float t = age / 18f;
                if (t > 1) return;
                float e = 1 - (1 - t) * (1 - t) * (1 - t);
                Vec3d g = f.pos().add(0, 0.06, 0);
                annulus(g, up, f.size() * e, 0.9f, f.color(), 0.9f * (1 - t));
                annulus(g, up, f.size() * e * 0.6f, 0.4f, 0xFFFFFF, 0.7f * (1 - t));
                fissures(g, 11, f.size() * (0.3f + 0.7f * e), f.start(), f.color(), 0.9f * (1 - t));
                ellipsoid(g, f.size() * e * 0.8f, f.size() * e * 0.3f, f.color(), 0.12f * (1 - t));
            }
            case FX_DOME -> {
                float t = age / 34f;
                if (t > 1) return;
                float e = 1 - (1 - t) * (1 - t);
                ellipsoid(f.pos(), f.size() * e, f.size() * e, 0xFFFFFF, 0.55f * (1 - t) * (1 - t));
                ellipsoid(f.pos(), f.size() * e * 1.15f, f.size() * e * 1.15f, f.color(), 0.25f * (1 - t));
                annulus(f.pos(), up, f.size() * e * 1.5f, 1.5f, f.color(), 0.7f * (1 - t));
                line(f.pos(), f.pos().add(0, 40, 0), f.size() * 0.3f * (1 - t), 0xE0F8FF, 0.6f * (1 - t));
            }
            case FX_STREAK -> {
                float t = age / 10f;
                if (t > 1) return;
                line(f.pos(), f.to(), 0.5f * (1 - t), f.color(), 0.5f * (1 - t));
                line(f.pos(), f.to(), 0.1f * (1 - t), 0xFFFFFF, 0.9f * (1 - t));
                for (int k = 1; k < 5; k++) // afterimages along the path
                    ellipsoid(f.pos().lerp(f.to(), k / 5.0).add(0, -0.05, 0), 0.35f, 0.9f, f.color(), 0.25f * (1 - t) * (1 - k / 6f));
            }
            case FX_AFTERIMAGE -> {
                float t = age / 14f;
                if (t > 1) return;
                ellipsoid(f.pos().add(0, 0.95, 0), 0.38f, 0.98f, f.color(), 0.35f * (1 - t));
                annulus(f.pos().add(0, 1, 0), up, 0.5f + t, 0.15f, 0xFFFFFF, 0.6f * (1 - t));
            }
        }
    }

    /** Like vanilla lightning (additive, no depth write, both sides) but drawn to the main image instead of Fabulous's weather layer. */
    static final class Glow extends RenderLayer {
        static final RenderLayer GLOW = RenderLayer.of("kipower_glow", VertexFormats.POSITION_COLOR, VertexFormat.DrawMode.QUADS, 1536, false, true,
                MultiPhaseParameters.builder().program(LIGHTNING_PROGRAM).transparency(LIGHTNING_TRANSPARENCY).writeMaskState(COLOR_MASK).cull(DISABLE_CULLING).build(false));

        private Glow() { super("", VertexFormats.POSITION_COLOR, VertexFormat.DrawMode.QUADS, 0, false, false, () -> {}, () -> {}); }
    }
}
