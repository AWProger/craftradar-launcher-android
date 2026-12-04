package ru.craftradar.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Access is serialized by the account worker. No credentials in activity saved state. */
final class AccountVault implements LauncherSession.GrantStore {
    private final String alias;
    private final SharedPreferences preferences;

    AccountVault(Context context) { this(context, "device_account", "craftradar.mobile.account.v1"); }

    static AccountVault mobile(Context context) {
        return new AccountVault(context, "device_mobile_session", "craftradar.mobile.session.v1");
    }

    static AccountVault chat(Context context) {
        return new AccountVault(context, "device_chat", "craftradar.mobile.chat.v1");
    }

    static AccountVault shop(Context context) {
        return new AccountVault(context, "device_shop", "craftradar.mobile.shop.v1");
    }

    private AccountVault(Context context, String file, String alias) {
        this.alias = alias;
        preferences = context.getSharedPreferences(file, Context.MODE_PRIVATE);
    }

    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(alias, null);
        if (existing != null) return existing;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    JSONObject read() throws Exception {
        java.util.Map<String, ?> snapshot = preferences.getAll();
        String blob = (String) snapshot.get("ciphertext");
        if (blob == null) return new JSONObject();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128,
                Base64.decode((String) snapshot.get("iv"), Base64.NO_WRAP)));
        return new JSONObject(new String(cipher.doFinal(Base64.decode(blob, Base64.NO_WRAP)), StandardCharsets.UTF_8));
    }

    @Override public void save(JSONObject state) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] ciphertext = cipher.doFinal(state.toString().getBytes(StandardCharsets.UTF_8));
        if (!preferences.edit().putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .putString("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP)).commit()) throw new IOException();
    }

    @Override public void clear() throws IOException {
        if (!preferences.edit().clear().commit()) throw new IOException();
    }
}
