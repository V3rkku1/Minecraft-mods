package dev.firearms;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

/** Client side: trigger, recoil, aiming state and the HUD. The server decides hits, ammo and fire rate. */
public class FirearmsClient implements ClientModInitializer {
    static final KeyBinding RELOAD_KEY = key("reload", GLFW.GLFW_KEY_R), INSPECT_KEY = key("inspect", GLFW.GLFW_KEY_G);
    /** Set by the attack-key mixin: one click = one semi-auto shot. */
    public static boolean clicked;
    static float ads, prevAds, kick, prevKick, slide, prevSlide, flashRoll, kickRoll, sprint, prevSprint;
    /** Recoil still to be applied to the camera, and how much of it will be recovered once you stop shooting. */
    private static float pendingUp, pendingSide, recover;
    private static int burst;
    static long shotTick = -100, nextShot, knifeEquip = -100, knifeInspect = -100;
    private static int lastSeenAmmo = -1, unconfirmed;
    private static Item lastHeld;
    static final String[] PARTS = {"heavy_pistol_body", "heavy_pistol_slide", "heavy_pistol_mag", "ak_rifle_body", "ak_rifle_bolt", "ak_rifle_mag",
            "butterfly_knife_blade", "butterfly_knife_handle_a", "butterfly_knife_handle_b"};

    private static KeyBinding key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding("key.firearms." + name, InputUtil.Type.KEYSYM, code, "key.categories.firearms"));
    }

    @Override
    public void onInitializeClient() {
        ModelLoadingPlugin.register(ctx -> { for (String p : PARTS) ctx.addModels(new Identifier("firearms", "item/" + p)); });
        ClientTickEvents.END_CLIENT_TICK.register(FirearmsClient::tick);
        HudRenderCallback.EVENT.register(FirearmsClient::hud);
    }

    public static boolean holdingGun(ClientPlayerEntity p) { return p != null && p.getMainHandStack().getItem() instanceof GunItem; }
    public static float ads(float td) { return MathHelper.lerp(td, prevAds, ads); }

    /** Ammo as the client should show it: the server's count minus shots it hasn't confirmed yet. */
    static int ammo(ItemStack s) { return GunItem.ammo(s) - unconfirmed; }

    private static void tick(MinecraftClient mc) {
        ClientPlayerEntity p = mc.player;
        if (p == null) return;
        long now = p.getWorld().getTime();
        ItemStack s = p.getMainHandStack();
        prevAds = ads; prevKick = kick; prevSlide = slide; prevSprint = sprint;
        kick *= 0.55f;
        slide *= 0.45f;
        boolean reloadPressed = false, inspectPressed = false, click = clicked;
        while (RELOAD_KEY.wasPressed()) reloadPressed = true;
        while (INSPECT_KEY.wasPressed()) inspectPressed = true;
        clicked = false;
        recoil(p, now);

        if (s.isOf(Firearms.KNIFE)) {
            if (lastHeld != Firearms.KNIFE) { knifeEquip = now; p.playSound(Firearms.KNIFE_FLIP, 0.8f, 1f); }
            else if (inspectPressed && now - knifeInspect > 48 && now - knifeEquip > 16) { knifeInspect = now; p.playSound(Firearms.KNIFE_INSPECT, 0.8f, 1f); }
        }
        lastHeld = s.getItem();
        if (!(s.getItem() instanceof GunItem g)) { ads = Math.max(0, ads - 0.25f); sprint = 0; unconfirmed = 0; lastSeenAmmo = -1; return; }

        int shown = GunItem.ammo(s);
        if (lastSeenAmmo >= 0 && shown < lastSeenAmmo) unconfirmed = Math.max(0, unconfirmed - (lastSeenAmmo - shown));
        else if (shown > lastSeenAmmo) unconfirmed = 0;
        lastSeenAmmo = shown;
        boolean reloading = GunItem.reloadEnd(s) > now;
        boolean aiming = mc.options.useKey.isPressed() && !reloading && mc.currentScreen == null;
        boolean trigger = g.spec.auto() ? mc.options.attackKey.isPressed() && mc.currentScreen == null : click;
        if (aiming || trigger) p.setSprinting(false); // you can't aim or shoot on the run
        sprint = MathHelper.clamp(sprint + (p.isSprinting() ? 0.2f : -0.25f), 0, 1);
        ads = MathHelper.clamp(ads + (aiming ? 0.25f : -0.25f), 0, 1);

        if (reloadPressed && !reloading && ammo(s) < g.spec.mag()) {
            ClientPlayNetworking.send(Firearms.RELOAD, PacketByteBufs.empty());
            p.playSound(g.spec.reload(), 1f, 1f);
        }
        if (!trigger || now < nextShot || reloading) return;
        if (ammo(s) <= 0) { if (click) p.playSound(Firearms.DRY_FIRE, 1f, 1f); return; }

        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeBoolean(ads > 0.5f);
        ClientPlayNetworking.send(Firearms.FIRE, buf);
        unconfirmed++;
        nextShot = now + g.spec.delay();
        p.playSound(g.spec.shot(), 1.5f, 0.95f + p.getRandom().nextFloat() * 0.1f);
        // Full auto climbs harder the longer you hold it, then walks side to side; single shots kick up with a random sideways jitter.
        burst = now - shotTick <= g.spec.delay() + 2 ? burst + 1 : 0;
        float r = g.spec.recoil() * (ads > 0.5f ? 0.7f : 1f) * (g.spec.auto() ? Math.min(1.4f, 0.6f + burst * 0.08f) : 1);
        pendingUp += r;
        pendingSide += g.spec.auto() && burst > 4 ? (burst / 6 % 2 == 0 ? 0.45f : -0.45f) * r : (p.getRandom().nextFloat() - 0.5f) * r * 0.4f;
        kickRoll = (p.getRandom().nextFloat() - 0.5f) * (g.spec.auto() ? 4 : 8);
        kick = 1;
        slide = 1;
        shotTick = now;
        flashRoll = p.getRandom().nextFloat() * 360;
    }

    /** Feeds recoil into the camera over a few ticks (the game smooths between ticks), then eases most of it back down. */
    private static void recoil(ClientPlayerEntity p, long now) {
        float up = pendingUp * 0.5f, side = pendingSide * 0.5f;
        pendingUp -= up;
        pendingSide -= side;
        recover += up * 0.7f;
        if (now - shotTick > 3 && recover > 0.01f) { float back = recover * 0.2f; up -= back; recover -= back; }
        if (up != 0 || side != 0) { p.setPitch(MathHelper.clamp(p.getPitch() - up, -90, 90)); p.setYaw(p.getYaw() + side); }
    }

    private static void hud(DrawContext ctx, float td) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options.hudHidden || !holdingGun(mc.player)) return;
        ItemStack s = mc.player.getMainHandStack();
        boolean reloading = GunItem.reloadEnd(s) > mc.player.getWorld().getTime();
        int ammo = Math.max(0, ammo(s));
        String text = reloading ? "RELOADING" : ammo + " / " + ((GunItem) s.getItem()).spec.mag();
        ctx.getMatrices().push();
        ctx.getMatrices().scale(1.5f, 1.5f, 1);
        int x = (int) ((ctx.getScaledWindowWidth() - 12) / 1.5f) - mc.textRenderer.getWidth(text), y = (int) ((ctx.getScaledWindowHeight() - 22) / 1.5f);
        ctx.drawText(mc.textRenderer, text, x, y, reloading || ammo == 0 ? 0xFF5555 : 0xFFFFFF, true);
        ctx.getMatrices().pop();
    }
}
