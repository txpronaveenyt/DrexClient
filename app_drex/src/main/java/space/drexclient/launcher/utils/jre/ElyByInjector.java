package space.drexclient.launcher.utils.jre;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class ElyByInjector {
    // This is the API location advertised by https://ely.by/.
    static final String API = "https://account.ely.by/api/authlib-injector";
    private static final int MAX_METADATA_BYTES = 64 * 1024;

    private ElyByInjector() {}

    static byte[] fetchMetadata(URL api) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) api.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(6000);
        connection.setRequestProperty("Accept", "application/json");
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IOException("Ely.by metadata returned HTTP " + status);
            }
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                int count;
                while ((count = input.read(chunk)) != -1) {
                    if (count + output.size() > MAX_METADATA_BYTES) {
                        throw new IOException("Ely.by metadata is too large");
                    }
                    output.write(chunk, 0, count);
                }
                byte[] body = output.toByteArray();
                validateMetadata(body);
                return body;
            }
        } finally {
            connection.disconnect();
        }
    }

    private static void validateMetadata(byte[] body) throws IOException {
        try {
            JsonElement payload = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
            if (payload.isJsonObject()) {
                JsonObject metadata = payload.getAsJsonObject();
                JsonElement publicKey = metadata.get("signaturePublickey");
                if (metadata.has("meta") && metadata.get("meta").isJsonObject()
                        && metadata.has("skinDomains") && metadata.get("skinDomains").isJsonArray()
                        && publicKey != null && publicKey.isJsonPrimitive()
                        && publicKey.getAsJsonPrimitive().isString() && !publicKey.getAsString().isEmpty()) return;
            }
        } catch (JsonParseException exception) {
            throw new IOException("Ely.by returned invalid authentication metadata", exception);
        }
        throw new IOException("Ely.by authentication metadata is incomplete");
    }
}
