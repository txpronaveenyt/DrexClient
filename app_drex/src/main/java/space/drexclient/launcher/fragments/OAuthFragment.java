package space.drexclient.launcher.fragments;

import android.content.Context;
import android.net.Uri;
import android.widget.Toast;

import androidx.fragment.app.FragmentActivity;

import space.drexclient.launcher.Tools;
import space.drexclient.launcher.extra.ExtraCore;

import space.drexclient.launcher.R;

public class OAuthFragment extends WebViewCompletionFragment {

    private static final String QUERY_ERROR_NAME = "error";
    private static final String QUERY_ERROR_DECRIPTION = "error_description";
    private static final String QUERY_OAUTH_CODE = "code";
    private static final String ERROR_ACCESS_DENIED = "access_denied";

    private final String mExtraCoreConstant;

    protected OAuthFragment(String mTrackedUrl, String mAuthUrl, String mExtraCoreConstant) {
        super(mTrackedUrl, mAuthUrl);
        this.mExtraCoreConstant = mExtraCoreConstant;
    }

    private String state;
    private String verifier;

    static String randomToken() {
        byte[] bytes = new byte[32];
        new java.security.SecureRandom().nextBytes(bytes);
        return encode(bytes);
    }

    private static String encode(byte[] bytes) {
        return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING | android.util.Base64.URL_SAFE);
    }

    @Override
    public void onCreate(android.os.Bundle saved) {
        super.onCreate(saved);
        state = saved == null ? randomToken() : saved.getString("drex.state", randomToken());
        verifier = saved == null ? randomToken() : saved.getString("drex.verifier", randomToken());
    }

    @Override
    public void onSaveInstanceState(android.os.Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("drex.state", state);
        out.putString("drex.verifier", verifier);
    }

    @Override
    protected String authorizationUrl(String base) {
        Uri.Builder url = Uri.parse(base).buildUpon().appendQueryParameter("state", state);
        if (this instanceof MicrosoftLoginFragment) {
            try {
                byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                url.appendQueryParameter("code_challenge_method", "S256").appendQueryParameter("code_challenge", encode(hash));
            } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        }
        return url.build().toString();
    }

    public static boolean ready(Context context, Class<?> screen) {
        boolean missing = (screen == MicrosoftLoginFragment.class && space.drexclient.launcher.BuildConfig.DREX_MS_CLIENT_ID.isEmpty())
                || (screen == ElyByLoginFragment.class && (space.drexclient.launcher.BuildConfig.DREX_ELY_CLIENT_ID.isEmpty()
                || space.drexclient.launcher.BuildConfig.DREX_ELY_BASE_URL.isEmpty()));
        if (missing) Tools.dialog(context, "DrexClient", "This sign-in provider has not been configured for this DrexClient build.");
        return !missing;
    }

    private void displayError(Context context, Uri uri) {
        String errorMessage = uri.getQueryParameter(QUERY_ERROR_DECRIPTION);
        if(errorMessage == null) errorMessage = uri.getQueryParameter(QUERY_ERROR_NAME);
        if(errorMessage == null) errorMessage = getString(R.string.oauth_unknown_error);
        Tools.dialog(context, getString(R.string.global_error), errorMessage);
    }

    @Override
    protected void signalCompletion(String fullUrl) {
        FragmentActivity activity = getActivity();
        if(activity == null) return;
        Uri uri = Uri.parse(fullUrl);
        String error = uri.getQueryParameter(QUERY_ERROR_NAME);
        String code = uri.getQueryParameter(QUERY_OAUTH_CODE);
        if(code == null) {
            activity.onBackPressed();
            // Access denied - means the user exited out of the oauth dialog. Just leave the fragment
            if(ERROR_ACCESS_DENIED.equals(error)) return;
            // On other unknown errors, show a dialog
            displayError(activity, uri);
            return;
        }
        // Captured by the listener in the mcAccountSpinner
        if (!state.equals(uri.getQueryParameter("state"))) {
            activity.onBackPressed();
            Tools.dialog(activity, getString(R.string.global_error), "Sign-in session expired. Please try again.");
            return;
        }
        if(activity instanceof space.drexclient.launcher.GameAccountsActivity){
            ((space.drexclient.launcher.GameAccountsActivity)activity).authenticate(verifier+":"+code);
            return;
        }
        ExtraCore.setValue(mExtraCoreConstant, this instanceof MicrosoftLoginFragment ? verifier + ":" + code : code);
        Toast.makeText(activity, R.string.oauth_web_complete, Toast.LENGTH_SHORT).show();
        Tools.backToMainMenu(activity);
    }
}
