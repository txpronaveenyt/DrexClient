# DrexClient sign-in

In the build user's ~/.gradle/gradle.properties add the public settings below, then run ./gradlew :app_drex:assembleFullSideload. The build also accepts environment variables of the same names. Configure either provider independently. A blank provider displays a setup message. Local accounts work without these settings.

    DREX_MS_CLIENT_ID=your-application-client-id
    DREX_ELY_CLIENT_ID=your-ely-app-id
    DREX_ELY_BASE_URL=https://auth.example.com

Microsoft: Register DrexClient for personal Microsoft accounts. Under Mobile and desktop applications enable the redirect https://login.microsoftonline.com/common/oauth2/nativeclient and request Minecraft Services access for the app ID. The app uses authorization code + PKCE and XboxLive.signin offline_access. No Microsoft client secret is needed.

Ely.by: Register DrexClient as a Website at https://account.ely.by/dev/applications with the exact redirect https://auth.example.com/callback. Replace the example hostname with your own. Set DREX_ELY_CLIENT_ID and DREX_ELY_BASE_URL on the server as well. Set DREX_ELY_CLIENT_SECRET only in the server service environment. Run python3 oauth/ely_server.py on the VPS. Reverse-proxy HTTPS POST /token to http://127.0.0.1:8788/token. If using a path prefix in the public base URL, strip it at the proxy. The launcher handles /callback in its sign-in window. Disable callback query logging on the proxy and apply rate limiting to /token. Users enter credentials at the provider. The server exchanges authorization codes and refresh tokens.

Existing online accounts created with another app registration may require signing in again after switching client IDs.
