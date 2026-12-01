package space.drexclient.launcher.fragments;

import android.net.Uri;
import space.drexclient.launcher.BuildConfig;
import space.drexclient.launcher.extra.ExtraConstants;

public class MicrosoftLoginFragment extends OAuthFragment {
    public static final String TAG = "MICROSOFT_LOGIN_FRAGMENT";
    public static final String REDIRECT = "https://login.microsoftonline.com/common/oauth2/nativeclient";

    public MicrosoftLoginFragment() {
        super(REDIRECT, Uri.parse("https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize").buildUpon()
                        .appendQueryParameter("client_id", BuildConfig.DREX_MS_CLIENT_ID)
                        .appendQueryParameter("response_type", "code")
                        .appendQueryParameter("scope", "XboxLive.signin offline_access")
                        .appendQueryParameter("redirect_uri", REDIRECT).build().toString(),
                ExtraConstants.MICROSOFT_LOGIN_TODO);
    }
}
