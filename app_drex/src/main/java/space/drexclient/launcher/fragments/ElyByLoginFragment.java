package space.drexclient.launcher.fragments;

import android.net.Uri;
import space.drexclient.launcher.BuildConfig;
import space.drexclient.launcher.extra.ExtraConstants;

public class ElyByLoginFragment extends OAuthFragment {
    public static final String TAG = "ELYBY_LOGIN_FRAGMENT";
    public static final String REDIRECT = BuildConfig.DREX_ELY_BASE_URL + "/callback";

    public ElyByLoginFragment() {
        super(REDIRECT, Uri.parse("https://account.ely.by/oauth2/v1").buildUpon()
                        .appendQueryParameter("client_id", BuildConfig.DREX_ELY_CLIENT_ID)
                        .appendQueryParameter("response_type", "code")
                        .appendQueryParameter("scope", "account_info offline_access minecraft_server_session")
                        .appendQueryParameter("redirect_uri", REDIRECT).build().toString(),
                ExtraConstants.ELYBY_LOGIN_TODO);
    }
}
