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
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (router == null) return;
            try { router.close(openPort); } catch (Exception ignored) {} // router reboot clears it anyway
            router = null;
        });
    }

    /** Called after Open to LAN succeeds. Network calls run off the game thread. */
    public static void onLanOpened(int port) {
        Thread t = new Thread(() -> {
            try {
                Upnp r = Upnp.discover();
                r.open(port);
                router = r;
                openPort = port;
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
