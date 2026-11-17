package dev.upnplan;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Fake router: serves a device description and answers SOAP calls. */
class UpnpTest {
    @Test
    void talksToRouter() throws Exception {
        List<String> calls = new ArrayList<>();
        boolean[] permanentOnly = {false};
        HttpServer fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext("/desc.xml", ex -> reply(ex, 200, "<root><device><serviceList>"
                + "<service><serviceType>urn:schemas-upnp-org:service:Layer3Forwarding:1</serviceType><controlURL>/wrong</controlURL></service>"
                + "<service><serviceType>urn:schemas-upnp-org:service:WANIPConnection:1</serviceType><controlURL>/ctl/IPConn</controlURL></service>"
                + "</serviceList></device></root>"));
        fake.createContext("/ctl/IPConn", ex -> {
            String action = ex.getRequestHeaders().getFirst("SOAPAction");
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            calls.add(action + " " + body);
            if (action.contains("GetExternalIPAddress")) reply(ex, 200, "<s:Envelope><s:Body><u:R><NewExternalIPAddress>203.0.113.7</NewExternalIPAddress></u:R></s:Body></s:Envelope>");
            else if (action.contains("DeletePortMapping")) reply(ex, 500, "<s:Envelope><s:Body><UPnPError><errorCode>714</errorCode><errorDescription>NoSuchEntryInArray</errorDescription></UPnPError></s:Body></s:Envelope>");
            else if (permanentOnly[0] && !body.contains("<NewLeaseDuration>0<")) reply(ex, 500, "<s:Envelope><s:Body><UPnPError><errorCode>725</errorCode><errorDescription>OnlyPermanentLeasesSupported</errorDescription></UPnPError></s:Body></s:Envelope>");
            else reply(ex, 200, "<ok/>");
        });
        fake.start();
        try {
            Upnp r = Upnp.fromDescription("http://127.0.0.1:" + fake.getAddress().getPort() + "/desc.xml");
            assertTrue(r.controlUrl().endsWith("/ctl/IPConn"));
            assertEquals("urn:schemas-upnp-org:service:WANIPConnection:1", r.service());
            assertEquals("127.0.0.1", r.localIp());

            assertTrue(r.open(25565));
            assertTrue(calls.get(0).startsWith("\"urn:schemas-upnp-org:service:WANIPConnection:1#AddPortMapping\""));
            assertTrue(calls.get(0).contains("<NewExternalPort>25565</NewExternalPort>") && calls.get(0).contains("<NewInternalClient>127.0.0.1</NewInternalClient>")
                    && calls.get(0).contains("<NewLeaseDuration>600</NewLeaseDuration>"));
            assertEquals("203.0.113.7", r.externalIp());
            var e = assertThrows(java.io.IOException.class, () -> r.close(25565));
            assertTrue(e.getMessage().contains("NoSuchEntryInArray"));

            // Router without lease support: falls back to a permanent mapping.
            permanentOnly[0] = true;
            calls.clear();
            assertFalse(r.open(25565));
            assertEquals(2, calls.size());
            assertTrue(calls.get(1).contains("<NewLeaseDuration>0</NewLeaseDuration>"));
        } finally { fake.stop(0); }
    }

    @Test
    void privateAddresses() {
        for (String ip : new String[]{"192.168.1.5", "10.0.0.1", "172.16.3.4", "100.64.0.1", "100.127.255.255"}) assertTrue(Upnp.isPrivate(ip), ip);
        for (String ip : new String[]{"203.0.113.7", "100.128.0.1", "8.8.8.8"}) assertFalse(Upnp.isPrivate(ip), ip);
    }

    private static void reply(com.sun.net.httpserver.HttpExchange ex, int code, String body) throws java.io.IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(code, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }
}
