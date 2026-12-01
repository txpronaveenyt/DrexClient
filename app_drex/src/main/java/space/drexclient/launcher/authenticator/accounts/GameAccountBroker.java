package space.drexclient.launcher.authenticator.accounts;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import space.drexclient.launcher.authenticator.AuthType;
import space.drexclient.launcher.authenticator.listener.LoginListener;

/** A loopback channel shared only with the game launched by this process. */
public final class GameAccountBroker implements Closeable {
    private final ServerSocket listener;
    private final String key = UUID.randomUUID().toString();
    private final File channel;
    private final File result;
    public GameAccountBroker(File privateCache) throws IOException {
        listener = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
        channel = File.createTempFile("drex-session-", ".port", privateCache);
        result = new File(channel.getPath()+".result");
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(channel))) {
            out.writeUTF(listener.getLocalPort() + "/" + key);
        } catch (IOException e) { listener.close(); channel.delete(); throw e; }
        Thread server = new Thread(this::serve, "Drex account channel");
        server.setDaemon(true);
        server.start();
    }
    public String address() { return channel.getAbsolutePath(); }
    public void close() throws IOException { listener.close(); channel.delete(); result.delete(); }
    public void microsoftResult(String id) throws IOException {
        File tmp = new File(result.getPath() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(tmp))) { out.writeUTF(id); }
        if (!tmp.renameTo(result)) { tmp.delete(); throw new IOException("Account result unavailable"); }
    }
    private void serve() {
        while (!listener.isClosed()) {
            try (Socket peer = listener.accept()) {
                peer.setSoTimeout(4000);
                DataInputStream in = new DataInputStream(peer.getInputStream());
                DataOutputStream out = new DataOutputStream(peer.getOutputStream());
                if (!key.equals(in.readUTF())) continue;
                try { handle(in, out); }
                catch (Exception error) { out.writeUTF("Account unavailable. Try signing in again."); }
            } catch (IOException ignored) { }
        }
    }
    private void handle(DataInputStream in, DataOutputStream out) throws Exception {
        String operation = in.readUTF();
        List<Account> available = new ArrayList<>();
        for (Account a : Accounts.load().accounts) {
            if (a.authType == AuthType.LOCAL || a.authType == AuthType.MICROSOFT) available.add(a);
        }
        if ("remove".equals(operation)) {
            String id=in.readUTF();
            Account target=null;
            for(Account a:available)if(a.storageId().equals(id))target=a;
            if(target!=null){Accounts.forget(target);available.remove(target);}
        }
        if ("list".equals(operation) || "remove".equals(operation)) {
            out.writeUTF(""); out.writeInt(available.size());
            for (Account a : available) {
                out.writeUTF(a.mSaveLocation.getName()); out.writeUTF(a.launcherName());
                out.writeBoolean(a.authType == AuthType.MICROSOFT); out.writeUTF(a.username);
            }
            return;
        }
        String id = in.readUTF();
        Account account = null;
        if ("local".equals(operation)) {
            if (!id.matches("[A-Za-z0-9_]{3,16}")) throw new IOException();
            for (Account a : available) if (a.authType == AuthType.LOCAL && id.equalsIgnoreCase(a.username)) account = a;
            if (account == null) account = Accounts.create(a -> a.username = id);
        } else if ("use".equals(operation)) {
            for (Account a : available) if (a.mSaveLocation.getName().equals(id)) account = a;
        }
        if (account == null) throw new IOException();
        boolean online = account.authType == AuthType.MICROSOFT;
        if (online && account.expiresAt <= System.currentTimeMillis()) {
            CountDownLatch done = new CountDownLatch(1);
            Account[] result = {null};
            account.authType.createAuth().refreshAccount(new LoginListener() {
                public void onLoginDone(Account a) { result[0] = a; done.countDown(); }
                public void onLoginError(Throwable e) { done.countDown(); }
                public void onLoginProgress(int n) {}
                public void setMaxLoginProgress(int n) {}
            }, account);
            if (!done.await(60, TimeUnit.SECONDS) || result[0] == null) throw new IOException();
            account = result[0];
        }
        if (online && ("0".equals(account.accessToken) || account.accessToken.isEmpty() || account.expiresAt <= System.currentTimeMillis())) throw new IOException();
        out.writeUTF(""); out.writeUTF(account.username); out.writeBoolean(online);
        out.writeUTF(online ? account.profileId : UUID.nameUUIDFromBytes(("OfflinePlayer:" + account.username).getBytes("UTF-8")).toString());
        out.writeUTF(online ? account.accessToken : "0");
    }
}
