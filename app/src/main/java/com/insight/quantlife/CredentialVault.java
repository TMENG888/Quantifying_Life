package com.insight.quantlife;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Private database with a separate authenticated Android Keystore key. */
final class CredentialVault {
    private static final String KEY_ALIAS = "quantlife-vault-v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String MATCH_REVISION = "id=? AND label=? AND hex(iv)=?";
    static final int LABEL_LIMIT = 80;
    static final int ACCOUNT_LIMIT = 300;
    static final int PASSWORD_LIMIT = 1000;

    static final class Entry {
        final String id;
        final String label;

        Entry(String id, String label) {
            this.id = id;
            this.label = label;
        }

        static Entry create(String label) {
            return new Entry(UUID.randomUUID().toString(), label);
        }

        byte[] associatedData() {
            return ("zhishi-vault-v1\n" + id + "\n" + label).getBytes(StandardCharsets.UTF_8);
        }
    }

    static final class Fields implements AutoCloseable {
        final char[] account;
        final char[] password;

        Fields(char[] account, char[] password) {
            this.account = account;
            this.password = password;
        }

        byte[] encode() {
            if (account.length < 1 || account.length > ACCOUNT_LIMIT
                    || password.length < 1 || password.length > PASSWORD_LIMIT) throw new IllegalArgumentException();
            ByteBuffer output = ByteBuffer.allocate(4 + 2 * (account.length + password.length));
            output.putInt(account.length);
            for (char c : account) output.putChar(c);
            for (char c : password) output.putChar(c);
            return output.array();
        }

        static Fields decode(byte[] data) {
            if (data.length < 8 || data.length % 2 != 0) throw new IllegalArgumentException();
            ByteBuffer input = ByteBuffer.wrap(data);
            int accountLength = input.getInt();
            int passwordLength = input.remaining() / 2 - accountLength;
            if (accountLength < 1 || accountLength > ACCOUNT_LIMIT
                    || passwordLength < 1 || passwordLength > PASSWORD_LIMIT) throw new IllegalArgumentException();
            char[] account = new char[accountLength];
            char[] password = new char[passwordLength];
            for (int i = 0; i < account.length; i++) account[i] = input.getChar();
            for (int i = 0; i < password.length; i++) password[i] = input.getChar();
            return new Fields(account, password);
        }

        @Override public void close() {
            Arrays.fill(account, (char) 0);
            Arrays.fill(password, (char) 0);
        }
    }

    static final class EncryptedEntry {
        final Entry entry;
        final byte[] iv;
        final byte[] ciphertext;

        EncryptedEntry(Entry entry, byte[] iv, byte[] ciphertext) {
            this.entry = entry;
            this.iv = iv;
            this.ciphertext = ciphertext;
        }

        String[] revisionArguments() {
            // Bound SQLite selection values are text, so compare the IV in hex.
            StringBuilder ivHex = new StringBuilder();
            for (byte value : iv) ivHex.append(String.format(java.util.Locale.ROOT, "%02X", value & 0xff));
            return new String[]{entry.id, entry.label, ivHex.toString()};
        }
    }

    private final Context context;

    CredentialVault(Context context) {
        this.context = context.getApplicationContext();
    }

    private SQLiteDatabase open() {
        SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(
                new java.io.File(context.getNoBackupFilesDir(), "credential-vault.db"), null);
        try {
            db.execSQL("CREATE TABLE IF NOT EXISTS credentials "
                    + "(id TEXT PRIMARY KEY, label TEXT NOT NULL, iv BLOB NOT NULL, ciphertext BLOB NOT NULL)");
            return db;
        } catch (RuntimeException error) {
            db.close();
            throw error;
        }
    }

    List<Entry> list() {
        List<Entry> entries = new ArrayList<>();
        try (SQLiteDatabase db = open(); Cursor rows = db.query("credentials",
                new String[]{"id", "label"}, null, null, null, null, "label COLLATE NOCASE, id")) {
            while (rows.moveToNext()) entries.add(new Entry(rows.getString(0), rows.getString(1)));
        }
        return entries;
    }

    EncryptedEntry read(Entry entry) {
        try (SQLiteDatabase db = open(); Cursor row = db.query("credentials", new String[]{"iv", "ciphertext"},
                "id=? AND label=?", new String[]{entry.id, entry.label}, null, null, null)) {
            if (!row.moveToFirst()) throw new IllegalStateException("账号已变化");
            return new EncryptedEntry(entry, row.getBlob(0), row.getBlob(1));
        }
    }

    Cipher prepareEncryption(boolean adding) throws Exception {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, key(adding));
        return cipher;
    }

    Cipher prepareDecryption(EncryptedEntry stored) throws Exception {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, stored.iv));
        return cipher;
    }

    Fields decrypt(EncryptedEntry stored, Cipher authorized) throws Exception {
        authorized.updateAAD(stored.entry.associatedData());
        byte[] data = authorized.doFinal(stored.ciphertext);
        try {
            return Fields.decode(data);
        } finally {
            Arrays.fill(data, (byte) 0);
        }
    }

    void save(Entry entry, Fields fields, Cipher authorized, EncryptedEntry previous) throws Exception {
        authorized.updateAAD(entry.associatedData());
        byte[] data = fields.encode();
        byte[] encrypted;
        try {
            encrypted = authorized.doFinal(data);
        } finally {
            Arrays.fill(data, (byte) 0);
        }
        ContentValues values = new ContentValues();
        values.put("id", entry.id);
        values.put("label", entry.label);
        values.put("iv", authorized.getIV());
        values.put("ciphertext", encrypted);
        try (SQLiteDatabase db = open()) {
            if (previous == null) db.insertOrThrow("credentials", null, values);
            else if (db.update("credentials", values, MATCH_REVISION, previous.revisionArguments()) != 1) {
                throw new IllegalStateException("账号已变化");
            }
        }
    }

    void delete(EncryptedEntry stored, Cipher authorized) throws Exception {
        authorized.updateAAD(stored.entry.associatedData());
        byte[] data = authorized.doFinal(stored.ciphertext);
        Arrays.fill(data, (byte) 0);
        try (SQLiteDatabase db = open()) {
            if (db.delete("credentials", MATCH_REVISION, stored.revisionArguments()) != 1) {
                throw new IllegalStateException("账号已变化");
            }
        }
    }

    private SecretKey key(boolean adding) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY_ALIAS)) {
            if (!adding || !list().isEmpty()) throw new IllegalStateException("账号库密钥不可用");
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(0,
                            KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL)
                    .build());
            generator.generateKey();
        }
        return (SecretKey) store.getKey(KEY_ALIAS, null);
    }
}
