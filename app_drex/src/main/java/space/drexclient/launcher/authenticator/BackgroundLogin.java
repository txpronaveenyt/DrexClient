package space.drexclient.launcher.authenticator;

import androidx.annotation.NonNull;

import space.drexclient.launcher.authenticator.listener.LoginListener;
import space.drexclient.launcher.authenticator.accounts.Account;

public interface BackgroundLogin {
    void createAccount(@NonNull LoginListener loginListener, String code);
    void refreshAccount(@NonNull LoginListener loginListener, Account account);
    interface Creator {
        BackgroundLogin create();
    }
}
