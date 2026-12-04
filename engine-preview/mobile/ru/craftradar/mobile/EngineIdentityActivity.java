package ru.craftradar.mobile;

import android.content.Context;
import com.tungsten.fcllibrary.util.LocaleUtils;

/** Keeps existing native-engine entry points on the same account flow as the rest of the app. */
public final class EngineIdentityActivity extends AccountActivity {
    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleUtils.setLanguage(base));
    }
}
