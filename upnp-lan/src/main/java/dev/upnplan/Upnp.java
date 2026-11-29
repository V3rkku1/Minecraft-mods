package dev.upnplan;

import java.io.IOException;
import java.io.InputStream;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Minimal UPnP Internet Gateway Device client: SSDP discovery + WANIPConnection SOAP calls. Stdlib only (skipped: weupnp/cling). */
public record Upnp(String controlUrl, String service, String localIp) {
    private static final int TIMEOUT_MS = 3000;

    /** Finds the router on the local network via SSDP multicast. */
    public static Upnp discover() throws IOException {
        String search = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\n"
                + "ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n";
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(TIMEOUT_MS);
            byte[] out = search.getBytes(StandardCharsets.US_ASCII);
            socket.send(new DatagramPacket(out, out.length, InetAddress.getByName("239.255.255.250"), 1900));
            byte[] buf = new byte[2048];
            IOException last = null;
            while (true) { // every responder gets a try; the timeout ends the loop
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try { socket.receive(p); } catch (SocketTimeoutException e) { throw last != null ? last : new IOException("No UPnP router found (is UPnP enabled on your router?)"); }
                Matcher m = Pattern.compile("(?im)^location:\\s*(\\S+)").matcher(new String(buf, 0, p.getLength(), StandardCharsets.US_ASCII));
                if (!m.find()) continue;
                try { return fromDescription(m.group(1)); } catch (IOException e) { last = e; }
            }
        }
    }

    /** Reads the router's device description XML and picks its WAN connection service. */
    static Upnp fromDescription(String location) throws IOException {
        String xml = http(location, null, null);
        Matcher s = Pattern.compile("(?s)<service>(.*?)</service>").matcher(xml);
        while (s.find()) {
            String type = tag(s.group(1), "serviceType");
            if (type != null && (type.contains(":WANIPConnection:") || type.contains(":WANPPPConnection:"))) {
                URL base = new URL(location);
                String control = new URL(base, tag(s.group(1), "controlURL").trim()).toString();
                try (DatagramSocket probe = new DatagramSocket()) { // local address of the interface that reaches the router
                    probe.connect(InetAddress.getByName(base.getHost()), 1900);
                    return new Upnp(control, type.trim(), probe.getLocalAddress().getHostAddress());
                }
            }
        }
        throw new IOException("Router does not offer port forwarding over UPnP");
    }

    public String externalIp() throws IOException {
        return tag(soap("GetExternalIPAddress", ""), "NewExternalIPAddress");
    }

    /** Seconds the router keeps the port open unless renewed, so a crashed game can't leave it open for good. */
    public static final int LEASE_SECONDS = 600;

    /** Opens the port with a lease. Returns false if the router only supports permanent mappings and that was used instead. */
    public boolean open(int port) throws IOException {
        try {
            addMapping(port, LEASE_SECONDS);
            return true;
        } catch (IOException e) {
            if (e.getMessage() == null || !e.getMessage().contains("OnlyPermanentLeasesSupported")) throw e;
            addMapping(port, 0);
            return false;
        }
    }

    private void addMapping(int port, int lease) throws IOException {
        soap("AddPortMapping", "<NewRemoteHost></NewRemoteHost><NewExternalPort>" + port + "</NewExternalPort><NewProtocol>TCP</NewProtocol>"
                + "<NewInternalPort>" + port + "</NewInternalPort><NewInternalClient>" + localIp + "</NewInternalClient><NewEnabled>1</NewEnabled>"
                + "<NewPortMappingDescription>Minecraft LAN</NewPortMappingDescription><NewLeaseDuration>" + lease + "</NewLeaseDuration>");
    }

    public void close(int port) throws IOException {
        soap("DeletePortMapping", "<NewRemoteHost></NewRemoteHost><NewExternalPort>" + port + "</NewExternalPort><NewProtocol>TCP</NewProtocol>");
    }

    /** True for addresses friends can't reach: means the ISP shares one public IP (CGNAT) or there is a second router. */
    public static boolean isPrivate(String ip) {
        try {
            InetAddress a = InetAddress.getByName(ip);
            byte[] b = a.getAddress();
            return a.isSiteLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress()
                    || b.length == 4 && (b[0] & 0xff) == 100 && (b[1] & 0xc0) == 64; // 100.64.0.0/10
        } catch (UnknownHostException e) { return true; }
    }

    private String soap(String action, String args) throws IOException {
        String body = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                + "<s:Body><u:" + action + " xmlns:u=\"" + service + "\">" + args + "</u:" + action + "></s:Body></s:Envelope>";
        return http(controlUrl, "\"" + service + "#" + action + "\"", body);
    }

    private static String http(String url, String soapAction, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(Proxy.NO_PROXY);
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        if (body != null) {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
            c.setRequestProperty("SOAPAction", soapAction);
            c.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        try (InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream()) {
            String res = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
            if (code >= 400) {
                String err = tag(res, "errorDescription");
                throw new IOException("Router refused (" + code + (err != null ? ": " + err : "") + ")");
            }
            return res;
        }
    }

    private static String tag(String xml, String name) {
        Matcher m = Pattern.compile("(?s)<(?:\\w+:)?" + name + ">(.*?)</(?:\\w+:)?" + name + ">").matcher(xml);
        return m.find() ? m.group(1) : null;
    }
}
