package dev.bennett.codexmeter;

import java.io.IOException;
import java.net.URI;
import javax.net.ssl.HttpsURLConnection;

/** The application's outbound HTTP entry point. Browser sign-in runs separately. */
final class OpenAiConnection {
    private OpenAiConnection() {}

    static HttpsURLConnection open(String method, String endpoint) throws IOException {
        if (!permits(method, endpoint)) {
            throw new IOException("This network request is outside the app's allowed routes.");
        }
        HttpsURLConnection connection =
                (HttpsURLConnection) URI.create(endpoint).toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod(method);
        return connection;
    }

    static boolean permits(String method, String endpoint) {
        if ("GET".equals(method)) {
            return AppConstants.USAGE_URL.equals(endpoint)
                    || AppConstants.RESET_CREDITS_URL.equals(endpoint);
        }
        return "POST".equals(method)
                && (AppConstants.TOKEN_URL.equals(endpoint)
                || AppConstants.REVOKE_URL.equals(endpoint));
    }
}
