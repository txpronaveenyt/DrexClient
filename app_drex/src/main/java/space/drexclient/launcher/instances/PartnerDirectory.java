package space.drexclient.launcher.instances;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.HttpsURLConnection;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class PartnerDirectory {
    private static final String ENDPOINT = "https://api.drexclient.fun/v1/partner-servers";
    private static final int MAX_RESPONSE = 64 * 1024;

    private PartnerDirectory() {}

    public static JSONArray fetch() throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(ENDPOINT).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setRequestProperty("Accept", "application/json");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Partner directory unavailable");
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int n; (n = input.read(buffer)) >= 0;) {
                    if (body.size() + n > MAX_RESPONSE) throw new IOException("Partner directory is too large");
                    body.write(buffer, 0, n);
                }
                JSONArray entries = new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8)).getJSONArray("servers");
                if (entries.length() > 100) throw new IOException("Too many partner entries");
                return entries;
            }
        } catch (JSONException invalid) {
            throw new IOException("Invalid partner directory", invalid);
        } finally {
            connection.disconnect();
        }
    }
}
