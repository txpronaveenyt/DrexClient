package space.drexclient.launcher.instances;

import java.net.IDN;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ServerAddress {
    private static final Pattern RELEASE = Pattern.compile("(?:1\\.(\\d+)|([2-9]\\d+))(?:\\.\\d+)*");

    public final String host;
    public final int port;

    private ServerAddress(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public static ServerAddress parse(String input) {
        if (input == null || input.length() > 270) throw new IllegalArgumentException();
        String address = input.trim();
        String host;
        String port = "";
        if (address.startsWith("[")) {
            int end = address.indexOf(']');
            if (end < 0) throw new IllegalArgumentException();
            host = address.substring(1, end);
            if (!host.contains(":")) throw new IllegalArgumentException();
            if (end < address.length() - 1) {
                if (address.charAt(end + 1) != ':' || end + 2 == address.length()) throw new IllegalArgumentException();
                port = address.substring(end + 2);
            }
        } else {
            int colon = address.indexOf(':');
            if (colon >= 0 && colon == address.lastIndexOf(':')) {
                host = address.substring(0, colon);
                port = address.substring(colon + 1);
                if (port.isEmpty()) throw new IllegalArgumentException();
            } else {
                host = address;
            }
        }
        if (host.contains(":")) {
            if (!host.matches("[0-9a-fA-F:.]+")) throw new IllegalArgumentException();
            try {
                if (!(InetAddress.getByName(host) instanceof Inet6Address)) throw new IllegalArgumentException();
            } catch (UnknownHostException invalid) {
                throw new IllegalArgumentException(invalid);
            }
        } else {
            host = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES);
            if (host.isEmpty() || host.length() > 253) throw new IllegalArgumentException();
        }
        int number = -1;
        if (!port.isEmpty()) {
            if (!port.matches("[0-9]{1,5}")) throw new IllegalArgumentException();
            number = Integer.parseInt(port);
            if (number < 1 || number > 65535) throw new IllegalArgumentException();
        }
        return new ServerAddress(host.toLowerCase(Locale.ROOT), number);
    }

    @Override
    public String toString() {
        String address = host.contains(":") ? "[" + host + "]" : host;
        return port < 0 ? address : address + ":" + port;
    }

    public static boolean supportsDirectJoin(String version) {
        return version != null && RELEASE.matcher(version).matches();
    }

    public void addLaunchArguments(String version, List<String> arguments) {
        if (version == null) return;
        Matcher release = RELEASE.matcher(version);
        if (!release.matches()) return;
        if (release.group(2) != null || Integer.parseInt(release.group(1)) >= 20) {
            arguments.add("--quickPlayMultiplayer");
            arguments.add(toString());
        } else {
            arguments.add("--server");
            arguments.add(host);
            if (port >= 0) {
                arguments.add("--port");
                arguments.add(Integer.toString(port));
            }
        }
    }
}
