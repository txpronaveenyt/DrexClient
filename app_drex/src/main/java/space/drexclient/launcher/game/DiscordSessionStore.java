package space.drexclient.launcher.game;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class DiscordSessionStore {
    private static final String ALIAS = "drex-discord-refresh-v1";
    private final AtomicFile file;
    private final File lockFile;

    DiscordSessionStore(Context context) {
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "discord-session"));
        lockFile = new File(context.getNoBackupFilesDir(), "discord-session.lock");
    }

    static final class Lease implements AutoCloseable {
        private final RandomAccessFile owner;
        private final FileLock lock;

        Lease(RandomAccessFile owner, FileLock lock) {
            this.owner = owner;
            this.lock = lock;
        }

        @Override
        public void close() {
            try {
                lock.release();
            } catch (IOException ignored) { }
            try {
                owner.close();
            } catch (IOException ignored) { }
        }
    }

    Lease tryClaim() throws IOException {
        RandomAccessFile owner = new RandomAccessFile(lockFile, "rw");
        boolean claimed = false;
        try {
            FileLock lock = owner.getChannel().tryLock();
            if (lock == null) return null;
            claimed = true;
            return new Lease(owner, lock);
        } catch (OverlappingFileLockException busy) {
            return null;
        } finally {
            if (!claimed) owner.close();
        }
    }

    static final class Session {
        final String refresh;
        final boolean full;
        Session(String refresh, boolean full) {
            this.refresh = refresh;
            this.full = full;
        }
    }

    private SecretKey key(boolean create) throws GeneralSecurityException, IOException {
        if (android.os.Build.VERSION.SDK_INT < 23) throw new GeneralSecurityException("Discord session storage is unavailable");
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
        if (existing != null) return existing;
        if (!create) throw new GeneralSecurityException("No Discord session key");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }

    private Cipher cipher() throws GeneralSecurityException {
        return Cipher.getInstance("AES/GCM/NoPadding");
    }

    boolean hasSavedSession() { return file.getBaseFile().isFile(); }

    Session read() {
        try (DataInputStream input = new DataInputStream(file.openRead())) {
            if (input.readUnsignedByte() != 1) throw new IOException("Unsupported Discord session");
            byte[] nonce = new byte[12];
            input.readFully(nonce);
            int length = input.readUnsignedShort();
            if (length < 18 || length > 4096) throw new IOException("Invalid Discord session");
            byte[] encrypted = new byte[length];
            input.readFully(encrypted);
            Cipher cipher = cipher();
            cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, nonce));
            byte[] plain = cipher.doFinal(encrypted);
            if (plain.length < 2) throw new IOException("Empty Discord session");
            return new Session(new String(plain, 1, plain.length - 1, StandardCharsets.UTF_8), plain[0] == 1);
        } catch (FileNotFoundException noSession) {
            return null;
        } catch (GeneralSecurityException | IOException | RuntimeException invalid) {
            clear();
            return null;
        }
    }

    void write(String refresh, boolean full) throws GeneralSecurityException, IOException {
        byte[] credential = refresh.getBytes(StandardCharsets.UTF_8);
        if (credential.length == 0 || credential.length > 4000) throw new IOException("Invalid Discord session size");
        byte[] plain = new byte[credential.length + 1];
        plain[0] = (byte) (full ? 1 : 0);
        System.arraycopy(credential, 0, plain, 1, credential.length);
        Cipher cipher = cipher();
        cipher.init(Cipher.ENCRYPT_MODE, key(true));
        byte[] encrypted = cipher.doFinal(plain);
        FileOutputStream stream = file.startWrite();
        try {
            DataOutputStream output = new DataOutputStream(stream);
            output.writeByte(1);
            output.write(cipher.getIV());
            output.writeShort(encrypted.length);
            output.write(encrypted);
            output.flush();
            file.finishWrite(stream);
        } catch (IOException failure) {
            file.failWrite(stream);
            throw failure;
        }
    }

    void clear() {
        file.delete();
    }
}
