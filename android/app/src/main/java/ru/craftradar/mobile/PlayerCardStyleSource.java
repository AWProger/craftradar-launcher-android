package ru.craftradar.mobile;

import android.content.Context;
import org.json.JSONObject;

final class PlayerCardStyleSource {
    static PlayerCardStyle own(Context context, long id) throws Exception {
        AccountVault vault = new AccountVault(context);
        JSONObject session = vault.read();
        String token = session.optString("token");
        if (id <= 0 || session.optLong("id") != id || token.isEmpty()
                || session.optLong("expires") <= System.currentTimeMillis()) return null;
        PlayerCardStyle style = PlayerCardStyle.fromMe(id, DeviceAccount.me(token));
        JSONObject still = vault.read();
        return still.optLong("id") == id && token.equals(still.optString("token")) ? style : null;
    }
}
