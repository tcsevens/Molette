// SPDX-License-Identifier: MIT
package app.molette.tv.speaker;

import app.molette.tv.Journal;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds the speakers on the home network, and opens them in the way they allow. */
public final class Speakers {
    /** Finds the addresses of Sonos players when UPnP is turned off. */
    public interface Finder { List<String> find(); }

    public static volatile Finder finder;
    public static int sonosPort = 1400; // changed by the tests only

    private static final int NOTHING_PLUGGED_IN = 21, SEARCH_MS = 2500;
    private static final Pattern SERVICE = Pattern.compile("<service>(.*?)</service>", Pattern.DOTALL);
    private static final Pattern VOLUME = Pattern.compile("<name>\\s*Volume\\s*</name>(.*?)</stateVariable>", Pattern.DOTALL);

    private Speakers() {}

    // Searching

    /** The Sonos player a TV is plugged into, or the only one there is, or null. Never another brand by itself. */
    public static Speaker find() {
        List<Speaker> all = list(false);
        return !all.isEmpty() && (all.get(0).forTv() || all.size() == 1) ? all.get(0) : null;
    }

    /** Everyone who answers: Sonos players for a TV first, then other Sonos, then other brands if wanted. */
    public static List<Speaker> list(boolean others) {
        List<Speaker> playing = new ArrayList<>(), idle = new ArrayList<>(), rest = new ArrayList<>(), other = new ArrayList<>();
        for (String address : search(others)) {
            try {
                Speaker s = open(address);
                if (!s.sonos) {
                    other.add(s);
                    continue;
                }
                if (s instanceof UpnpSpeaker) readInput((UpnpSpeaker) s);
                (s.input == 0 ? rest : s.input == NOTHING_PLUGGED_IN ? idle : playing).add(s);
            } catch (IOException notOne) {
                // Not something with a volume.
            }
        }
        playing.addAll(idle);
        playing.addAll(rest);
        playing.addAll(other);
        return playing;
    }

    private static List<String> search(boolean others) {
        List<String> found = Discovery.ssdp(others, SEARCH_MS);
        for (String address : found) if (isAddress(address)) return found;
        // No Sonos: UPnP may be turned off.
        if (finder != null) for (String host : finder.find()) if (!found.contains(host)) found.add(host);
        return found;
    }

    private static void readInput(UpnpSpeaker s) {
        try {
            String zone = Upnp.soap(new URL(s.control, "/DeviceProperties/Control"),
                    "urn:schemas-upnp-org:service:DeviceProperties:1", "GetZoneInfo", "");
            s.input = Upnp.number(zone, "HTAudioIn");
        } catch (IOException unknown) {
            // It's still listed, just not as one for a TV.
        }
    }

    public static boolean isAddress(String s) {
        return s.matches("((25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(?!$)|$)){4}");
    }

    // Opening

    /** Opens the one that was saved. */
    public static Speaker open(String address) throws IOException {
        return address.startsWith("http://") ? openOther(address) : openSonos(address);
    }

    private static Speaker openSonos(String host) throws IOException {
        try {
            return openUpnp(host);
        } catch (IOException off) {
            Speaker other;
            try {
                other = openLocal(host);
            } catch (IOException neither) {
                throw new IOException(off + ", then " + neither);
            }
            try { // it does more, and may only have been slow to wake up
                Speaker s = openUpnp(host);
                other.close();
                return s;
            } catch (IOException still) {
                Journal.add("UPnP doesn't answer (" + still + "), using the local API");
                return other;
            }
        }
    }

    /** The same speaker with UPnP, if it has been turned on since, or null. */
    public static Speaker withUpnp(Speaker now) {
        try {
            Speaker s = openUpnp(now.address);
            s.input = now.input;
            return s;
        } catch (IOException still) {
            return null;
        }
    }

    private static Speaker openUpnp(String host) throws IOException {
        URL base = new URL("http", host, sonosPort, "/");
        String page = Upnp.page(new URL(base, "/xml/device_description.xml"));
        String room = Upnp.tag(page, "roomName"), model = Upnp.tag(page, "modelName");
        if (room == null && model == null) throw new IOException("not a Sonos player");
        model = shortModel(model);
        Speaker s = new UpnpSpeaker(host, true, name(room, model), "Sonos " + model,
                new URL(base, "/MediaRenderer/RenderingControl/Control"), new URL(base, "/MediaRenderer/RenderingControl/Event"),
                "urn:schemas-upnp-org:service:RenderingControl:1", 100);
        s.volume(); // with UPnP turned off, the description may still be there
        return s;
    }

    private static Speaker openLocal(String host) throws IOException {
        String about = Local.info(host), id = LocalLink.player(about), room = null;
        Local open = null;
        try {
            open = new Local(host);
            room = Local.field(open.call("settings", "getPlayerSettings", id, "{}"), "roomName");
        } catch (Local.Refused no) {
            // Not on every model. The name is elsewhere too.
        } catch (IOException e) {
            if (open != null) open.close();
            open = null;
        }
        if (room == null || room.isEmpty()) room = room(host, Local.within(about, "device"));
        String model = shortModel(Local.field(about, "modelDisplayName"));
        Speaker s = new LocalSpeaker(host, name(room, model), "Sonos " + model, new LocalLink(host, id, open));
        s.input = about.contains("\"HT_PLAYBACK\"") ? 1 : 0;
        return s;
    }

    /** The room's name. The speaker's inputs have names too, such as HDMI_EARC. */
    private static String room(String host, String device) {
        String name = Local.field(device, "name");
        if (name != null && !name.isEmpty() && !name.matches("[A-Z0-9]+(_[A-Z0-9]+)+")) return name;
        try { // often still there with UPnP turned off
            return Upnp.tag(Upnp.page(new URL("http", host, sonosPort, "/xml/device_description.xml")), "roomName");
        } catch (IOException none) {
            return null;
        }
    }

    private static String shortModel(String model) {
        if (model == null) return "Sonos";
        return model.startsWith("Sonos ") ? model.substring(6) : model;
    }

    private static String name(String room, String model) { return room == null ? model : room + " · " + model; }

    private static Speaker openOther(String location) throws IOException {
        URL base = new URL(location);
        String page = Upnp.page(base);
        Matcher services = SERVICE.matcher(page);
        while (services.find()) {
            String service = services.group(1), type = Upnp.tag(service, "serviceType"), control = Upnp.tag(service, "controlURL");
            if (type == null || control == null || !type.contains(":RenderingControl:")) continue;
            URL to = own(base, control);
            String link = Upnp.tag(service, "eventSubURL"), details = Upnp.tag(service, "SCPDURL");
            String name = Upnp.tag(page, "friendlyName"), model = Upnp.tag(page, "modelName");
            if (model == null) model = "UPnP";
            int max = details == null ? 100 : max(Upnp.page(own(base, details)));
            URL events = link == null ? null : own(base, link);
            return new UpnpSpeaker(location, false, name == null ? model : name, model, to, events, type, max);
        }
        throw new IOException("no volume control");
    }

    /** The highest volume in a service's description. */
    private static int max(String details) {
        Matcher volume = VOLUME.matcher(details);
        String most = volume.find() ? Upnp.tag(volume.group(1), "maximum") : null;
        return most != null && most.matches("\\d{1,5}") && Integer.parseInt(most) > 0 ? Integer.parseInt(most) : 100;
    }

    /** A link in a description, which has to stay on that device. */
    private static URL own(URL base, String link) throws IOException {
        URL url = new URL(base, link);
        if (!url.getProtocol().equals("http") || !url.getHost().equals(base.getHost())) throw new IOException("link to elsewhere");
        return url;
    }
}
