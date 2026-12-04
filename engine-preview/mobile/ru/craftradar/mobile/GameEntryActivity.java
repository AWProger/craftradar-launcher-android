package ru.craftradar.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.system.Os;
import android.system.OsConstants;
import com.tungsten.fcl.BuildConfig;

/** Entry from the app icon; never forward externally supplied data to the installer. */
public final class GameEntryActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if ("release".equals(BuildConfig.BUILD_TYPE) && Os.sysconf(OsConstants._SC_PAGESIZE) != 4096) {
            new AlertDialog.Builder(this)
                    .setTitle("Устройство не поддерживается")
                    .setMessage("Эта бета CraftRadar работает на устройствах ARM64 с системной страницей памяти 4 КБ.")
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> finish())
                    .setOnCancelListener(dialog -> finish())
                    .show();
            return;
        }
        if (android.content.Intent.ACTION_VIEW.equals(getIntent().getAction())) {
            if (!EngineSiteSelection.remember(this, getIntent().getDataString())) {
                finish();
                return;
            }
        }
        startActivity(EngineHandoff.open(this, null));
        finish();
    }
}
