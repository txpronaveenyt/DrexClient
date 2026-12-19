package space.drexclient.launcher.instances;

import android.net.DnsResolver;
import android.os.Build;
import android.os.CancellationSignal;

import androidx.annotation.RequiresApi;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public final class MinecraftSrv {
    private static final int SRV = 33;

    private MinecraftSrv() {}

    public static ServerAddress resolve(ServerAddress address) throws InterruptedException {
        if (Build.VERSION.SDK_INT < 29 || address.port >= 0 || !address.host.contains(".")
                || address.host.contains(":") || address.host.matches("[0-9.]+")) return address;
        return PlatformResolver.resolve(address);
    }

    @RequiresApi(29)
    private static final class PlatformResolver {
        static ServerAddress resolve(ServerAddress original) throws InterruptedException {
            CountDownLatch done = new CountDownLatch(1);
            CancellationSignal cancellation = new CancellationSignal();
            AtomicReference<byte[]> result = new AtomicReference<>();
            try {
                DnsResolver.getInstance().rawQuery(null, "_minecraft._tcp." + original.host,
                        DnsResolver.CLASS_IN, SRV, DnsResolver.FLAG_EMPTY, Runnable::run, cancellation,
                        new DnsResolver.Callback<byte[]>() {
                            @Override public void onAnswer(byte[] answer, int code) {
                                if (code == 0) result.set(answer);
                                done.countDown();
                            }
                            @Override public void onError(DnsResolver.DnsException error) { done.countDown(); }
                        });
                if (done.await(1500, TimeUnit.MILLISECONDS) && result.get() != null) {
                    ServerAddress target = decode(result.get(), original.host);
                    if (target != null) return target;
                }
            } catch (IOException | RuntimeException invalid) {
                // Connect to the original hostname if the SRV lookup is unavailable.
            } finally {
                cancellation.cancel();
            }
            return original;
        }
    }

    private static final class Record {
        final int weight;
        final ServerAddress target;

        Record(int weight, ServerAddress target) {
            this.weight = weight;
            this.target = target;
        }
    }

    static ServerAddress decode(byte[] response, String host) throws IOException {
        if (response.length < 12) return null;
        ByteBuffer packet = ByteBuffer.wrap(response);
        int questions = u16(packet, 4);
        int answers = u16(packet, 6);
        packet.position(12);
        if (questions > 8 || answers > 256) return null;
        for (int i = 0; i < questions; i++) {
            name(packet);
            advance(packet, 4);
        }
        String expected = "_minecraft._tcp." + host.replaceFirst("\\.$", "");
        int best = Integer.MAX_VALUE;
        List<Record> records = new ArrayList<>();
        for (int i = 0; i < answers; i++) {
            String owner = name(packet);
            int start = packet.position();
            advance(packet, 10);
            int size = u16(packet, start + 8);
            int body = packet.position();
            advance(packet, size);
            int end = packet.position();
            if (size < 7 || !expected.equalsIgnoreCase(owner)
                    || u16(packet, start) != SRV || u16(packet, start + 2) != 1) continue;
            int priority = u16(packet, body);
            int weight = u16(packet, body + 2);
            int port = u16(packet, body + 4);
            if (port == 0 || priority > best) continue;
            packet.position(body + 6);
            String hostname = name(packet);
            if (packet.position() > end) throw new IOException("Invalid SRV record");
            packet.position(end);
            if (hostname.isEmpty()) continue;
            ServerAddress target = ServerAddress.parse(hostname + ":" + port);
            if (priority < best) {
                records.clear();
                best = priority;
            }
            records.add(new Record(weight, target));
        }
        if (records.isEmpty()) return null;
        int total = 0;
        for (Record record : records) total += record.weight;
        if (total == 0) return records.get(ThreadLocalRandom.current().nextInt(records.size())).target;
        int choice = ThreadLocalRandom.current().nextInt(total);
        for (Record record : records) if ((choice -= record.weight) < 0) return record.target;
        throw new AssertionError();
    }

    private static String name(ByteBuffer packet) throws IOException {
        ByteBuffer labels = packet.duplicate();
        StringBuilder host = new StringBuilder();
        boolean compressed = false;
        for (int parts = 0; parts < 128; parts++) {
            if (!labels.hasRemaining()) break;
            int size = labels.get() & 255;
            if (size == 0) {
                if (!compressed) packet.position(labels.position());
                return host.toString();
            }
            if ((size & 192) == 192) {
                if (!labels.hasRemaining()) break;
                int target = ((size & 63) << 8) | (labels.get() & 255);
                if (target >= labels.position() - 2) break;
                if (!compressed) packet.position(labels.position());
                labels.position(target);
                compressed = true;
                continue;
            }
            if (size > 63 || size > labels.remaining() || host.length() + size > 253) break;
            byte[] bytes = new byte[size];
            labels.get(bytes);
            if (host.length() > 0) host.append('.');
            host.append(new String(bytes, StandardCharsets.US_ASCII));
        }
        throw new IOException("Invalid DNS name");
    }

    private static int u16(ByteBuffer packet, int at) {
        return packet.getShort(at) & 65535;
    }

    private static void advance(ByteBuffer packet, int length) throws IOException {
        if (length > packet.remaining()) throw new IOException("Incomplete DNS record");
        packet.position(packet.position() + length);
    }
}
