package space.drexclient.launcher.instances;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import org.json.JSONException;
import org.json.JSONObject;

/** The Java Edition status exchange, without starting a Minecraft session. */
public final class ServerListPing {
    public static final int DEFAULT_PORT = 25565;
    private static final int TIMEOUT_MS = 3000;
    private static final int MAX_PACKET = 256 * 1024;
    // The status protocol is stable across Java 1.7+; a real protocol ID helps strict proxies.
    private static final int PROTOCOL_1_21_11 = 774;

    public static final class Status {
        public final Object description;
        public final int players;
        public final int capacity;
        public final String icon;
        public final long ping;

        Status(JSONObject json, long ping) {
            description = json.opt("description");
            JSONObject counts = json.optJSONObject("players");
            players = counts == null ? -1 : counts.optInt("online", -1);
            capacity = counts == null ? -1 : counts.optInt("max", -1);
            icon = json.optString("favicon", "");
            this.ping = ping;
        }
    }

    private ServerListPing() {}

    public static Status query(String host, int port) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), TIMEOUT_MS);
            socket.setSoTimeout(TIMEOUT_MS);
            socket.setTcpNoDelay(true);
            ByteArrayOutputStream request = new ByteArrayOutputStream();
            DataOutputStream output = new DataOutputStream(request);
            ByteArrayOutputStream handshake = new ByteArrayOutputStream();
            DataOutputStream fields = new DataOutputStream(handshake);
            writeVarInt(fields, 0);
            writeVarInt(fields, PROTOCOL_1_21_11);
            byte[] hostname = host.getBytes(StandardCharsets.UTF_8);
            writeVarInt(fields, hostname.length);
            fields.write(hostname);
            fields.writeShort(port);
            writeVarInt(fields, 1);
            frame(output, handshake.toByteArray());
            frame(output, new byte[]{0});

            long token = System.nanoTime();
            ByteArrayOutputStream ping = new ByteArrayOutputStream();
            DataOutputStream pingFields = new DataOutputStream(ping);
            pingFields.writeByte(1);
            pingFields.writeLong(token);
            frame(output, ping.toByteArray());
            long started = System.nanoTime();
            request.writeTo(socket.getOutputStream());

            long deadline = started + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);
            DataInputStream response = new DataInputStream(socket.getInputStream());
            DataInputStream status = packet(socket, response, deadline);
            if (readVarInt(status) != 0) throw new IOException("Unexpected status packet");
            int length = readVarInt(status);
            if (length < 2 || length != status.available()) throw new IOException("Invalid status length");
            byte[] json = new byte[length];
            status.readFully(json);
            JSONObject document = new JSONObject(new String(json, StandardCharsets.UTF_8));

            long latency = -1;
            try {
                DataInputStream pong = packet(socket, response, deadline);
                if (readVarInt(pong) == 1 && pong.available() == 8 && pong.readLong() == token) {
                    latency = Math.max(1, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
                }
            } catch (IOException unavailable) {
                // The status can still be displayed if a proxy omits the pong.
            }
            return new Status(document, latency);
        } catch (JSONException invalid) {
            throw new IOException("Invalid server status JSON", invalid);
        }
    }

    private static DataInputStream packet(Socket socket, DataInputStream input, long deadline) throws IOException {
        setRemainingTimeout(socket, deadline);
        int length = readVarInt(input);
        if (length < 1 || length > MAX_PACKET) throw new IOException("Invalid packet size");
        byte[] bytes = new byte[length];
        for (int offset = 0; offset < length; ) {
            setRemainingTimeout(socket, deadline);
            int read = input.read(bytes, offset, length - offset);
            if (read < 0) throw new IOException("Incomplete status packet");
            offset += read;
        }
        return new DataInputStream(new ByteArrayInputStream(bytes));
    }

    private static void setRemainingTimeout(Socket socket, long deadline) throws IOException {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) throw new java.net.SocketTimeoutException();
        socket.setSoTimeout((int) Math.max(1, TimeUnit.NANOSECONDS.toMillis(remaining)));
    }

    private static void frame(DataOutputStream output, byte[] bytes) throws IOException {
        writeVarInt(output, bytes.length);
        output.write(bytes);
    }

    static int readVarInt(DataInputStream input) throws IOException {
        int value = 0;
        for (int i = 0; i < 5; i++) {
            int next = input.readUnsignedByte();
            if (i == 4 && (next & 0xf0) != 0) throw new IOException("Invalid VarInt");
            value |= (next & 127) << (i * 7);
            if ((next & 128) == 0) return value;
        }
        throw new IOException("Invalid VarInt");
    }

    static void writeVarInt(DataOutputStream output, int value) throws IOException {
        while ((value & ~127) != 0) {
            output.writeByte((value & 127) | 128);
            value >>>= 7;
        }
        output.writeByte(value);
    }
}
