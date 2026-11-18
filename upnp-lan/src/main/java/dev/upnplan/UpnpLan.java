package dev.upnplan;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

public class UpnpLan implements ClientModInitializer {
    private static Upnp router;
    private static int openPort;

    @Override
    public void onInitializeClient() {
        // Close the port again when the world is closed, so it is not left open to the internet.
        // Off the server thread: a slow router would otherwise freeze leaving the world for seconds.
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> new Thread(UpnpLan::closePort, "UPnP LAN close").start());
        // Also when the game exits or crashes. A hard kill skips this; then the lease runs out instead.
        Runtime.getRuntime().addShutdownHook(new Thread(UpnpLan::closePort, "UPnP LAN close"));
    }

    private static synchronized void closePort() {
        if (router == null) return;
        try { router.close(openPort); } catch (Exception ignored) {} // lease expiry or router reboot clears it anyway
        router = null;
    }

    /** Called after Open to LAN succeeds. Network calls run off the game thread. */
    public static void onLanOpened(int port) {
        Thread t = new Thread(() -> {
            try {
                Upnp r = Upnp.discover();
                boolean leased = r.open(port);
                synchronized (UpnpLan.class) { router = r; openPort = port; }
                String address = r.externalIp() + ":" + port;
                if (Upnp.isPrivate(r.externalIp())) {
                    chat(Text.literal("[UPnP] Port opened, but your router's internet address (" + address + ") is private. "
                            + "Your internet provider or a second router blocks incoming connections; friends can't join this way.").formatted(Formatting.GOLD));
                    return;
                }
                chat(Text.literal("[UPnP] Friends can join at: ").formatted(Formatting.GREEN)
                        .append(Text.literal(address).styled(s -> s.withColor(Formatting.AQUA).withUnderline(true)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, address))
                                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal("Click to copy"))))));
                if (!leased) {
                    chat(Text.literal("[UPnP] Your router only supports permanent port forwards. If the game is force-closed, "
                            + "port " + port + " stays open until the router restarts.").formatted(Formatting.GOLD));
                    return;
                }
                // Renew before the lease runs out, for as long as the world stays open.
                while (true) {
                    Thread.sleep(Upnp.LEASE_SECONDS * 500L);
                    synchronized (UpnpLan.class) {
                        if (router != r) return; // world closed
                        try { r.open(port); } catch (Exception e) {
                            chat(Text.literal("[UPnP] Could not renew port " + port + ": " + e.getMessage() + ". Friends may get disconnected.").formatted(Formatting.RED));
                        }
                    }
                }
            } catch (Exception e) {
                chat(Text.literal("[UPnP] Could not open port " + port + ": " + e.getMessage()
                        + ". Turn on UPnP in your router settings, or forward TCP port " + port + " manually.").formatted(Formatting.RED));
            }
        }, "UPnP LAN");
        t.setDaemon(true);
        t.start();
    }

    private static void chat(Text text) {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.execute(() -> mc.inGameHud.getChatHud().addMessage(text));
    }
}
