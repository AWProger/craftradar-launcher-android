package ru.craftradar.mobile;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;

import java.text.DateFormat;
import java.util.Date;
import java.util.UUID;

/** Stores one local launch result per engine installation across the launcher and game processes. */
public final class InstallLaunchHistory extends SQLiteOpenHelper {
    public static final String EXTRA = "ru.craftradar.mobile.launchAttempt";
    private static InstallLaunchHistory instance;

    private InstallLaunchHistory(Context context) {
        super(context.getApplicationContext(), "install-launch-history.db", null, 1);
    }

    private static synchronized SQLiteDatabase database(Context context) {
        if (instance == null) instance = new InstallLaunchHistory(context);
        return instance.getWritableDatabase();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE launches (directory TEXT, version TEXT, attempt TEXT UNIQUE, " +
                "started INTEGER, updated INTEGER, state TEXT, exit_code INTEGER, PRIMARY KEY(directory, version))");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unknown launch history version");
    }

    public static String begin(Context context, String directory, String version) {
        String attempt = UUID.randomUUID().toString();
        ContentValues row = new ContentValues();
        row.put("directory", directory);
        row.put("version", version);
        row.put("attempt", attempt);
        row.put("started", System.currentTimeMillis());
        row.put("updated", row.getAsLong("started"));
        row.put("state", "preparing");
        try {
            database(context).insertWithOnConflict("launches", null, row, SQLiteDatabase.CONFLICT_REPLACE);
        } catch (SQLiteException ignored) { /* Launching Minecraft does not require writable history. */ }
        return attempt;
    }

    public static void record(Context context, String attempt, String state, Integer exitCode) {
        if (attempt == null) return;
        ContentValues row = new ContentValues();
        row.put("updated", System.currentTimeMillis());
        row.put("state", state);
        if (exitCode != null) row.put("exit_code", exitCode);
        try {
            database(context).update("launches", row, "attempt=? AND state IN ('preparing','opened')", new String[]{attempt});
        } catch (SQLiteException ignored) { /* Reporting cannot prevent a game exit. */ }
    }

    public static String describe(Context context, String directory, String version) {
        try (Cursor row = database(context).query("launches", new String[]{"started","updated","state","exit_code"},
                "directory=? AND version=?", new String[]{directory, version}, null, null, null)) {
            if (!row.moveToFirst()) return "Для этой сборки пока нет записанного запуска.";
            DateFormat time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
            String opened = "Начало: " + time.format(new Date(row.getLong(0)));
            String last = time.format(new Date(row.getLong(1)));
            return opened + "\n" + switch (row.getString(2)) {
                case "ended" -> row.getInt(3) == 0 ? "Игра завершилась штатно · " + last
                        : "Игра завершилась с ошибкой. Код " + row.getInt(3) + " · " + last;
                case "failed" -> "Ошибка подготовки · " + last;
                case "cancelled" -> "Запуск отменён · " + last;
                case "opened" -> "Открыт игровой экран · " + last + "\nСведений о завершении пока нет.";
                default -> "Подготовка началась. Результат пока не записан.";
            };
        } catch (SQLiteException unavailable) {
            return "Журнал запуска временно недоступен.";
        }
    }
}
