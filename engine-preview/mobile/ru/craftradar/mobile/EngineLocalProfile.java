package ru.craftradar.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;
import com.tungsten.fcl.setting.Accounts;
import com.tungsten.fclcore.auth.Account;
import com.tungsten.fclcore.auth.offline.OfflineAccount;
import com.tungsten.fclcore.auth.offline.OfflineAccountFactory;

public final class EngineLocalProfile {
    private static SharedPreferences entry(Context context) {
        return context.getSharedPreferences("launcher-entry", Context.MODE_PRIVATE);
    }

    public static String suggested(Context context) {
        SharedPreferences p = entry(context);
        if (p.getBoolean("site", false) && p.getLong("identityId", 0) > 0) {
            return GameNamePolicy.preferred(p.getString("identityGameNick", ""), p.getString("identityName", ""));
        }
        String guest = p.getString("guest", "");
        return GameNamePolicy.valid(guest) ? guest : "";
    }

    public static void onManagerReady(Activity activity, Runnable otherProfiles) {
        SharedPreferences p = entry(activity);
        long id = p.getLong("identityId", 0);
        if (!p.getBoolean("site", false) || id <= 0 || activity.isFinishing()) return;
        String name = suggested(activity);
        String key = id + ":" + name;
        Account selected = Accounts.getSelectedAccount();
        GameNamePolicy.Action action = GameNamePolicy.onEntry(true, Accounts.getAccounts().isEmpty(),
                selected instanceof OfflineAccount, selected == null ? "" : selected.getCharacter(), name,
                key.equals(p.getString("gameNameLastOffered", "")));
        if (action == GameNamePolicy.Action.KEEP) return;
        if (action == GameNamePolicy.Action.CREATE) {
            if (selectLocal(activity, id, name)) p.edit().putString("gameNameLastOffered", key).apply();
            return;
        }
        p.edit().putString("gameNameLastOffered", key).apply();
        offer(activity, id, name, otherProfiles);
    }

    public static void offerFromBadge(Activity activity, Runnable otherProfiles) {
        SharedPreferences p = entry(activity);
        long id = p.getLong("identityId", 0);
        if (id > 0 && p.getBoolean("site", false)) offer(activity, id, suggested(activity), otherProfiles);
        else CrDialogs.builder(activity).setTitle("Аккаунт CraftRadar")
                .setPositiveButton("Войти через сайт", (dialog, button) -> activity.startActivity(
                        new android.content.Intent(activity, EngineIdentityActivity.class).putExtra("onboarding", true)))
                .setNeutralButton("Игровые профили", (dialog, button) -> otherProfiles.run())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    public static void chooseExistingOrCreate(Activity activity, Runnable create, Runnable ready) {
        java.util.List<Account> accounts = new java.util.ArrayList<>(Accounts.getAccounts());
        if (accounts.isEmpty()) {
            create.run();
            return;
        }
        String[] names = new String[accounts.size()];
        for (int i = 0; i < names.length; i++) {
            Account account = accounts.get(i);
            names[i] = account.getCharacter() + " · " +
                    Accounts.getLocalizedLoginTypeName(activity, Accounts.getAccountFactory(account));
        }
        CrDialogs.builder(activity).setTitle("С каким профилем играть?")
                .setItems(names, (dialog, index) -> {
                    Account choice = accounts.get(index);
                    if (Accounts.getAccounts().contains(choice)) {
                        Accounts.setSelectedAccount(choice);
                        ready.run();
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    /** Gameplay callback is reached only with an actual selected FCL game account. */
    public static void ensureForPlay(Activity activity, Runnable otherProfiles, Runnable ready) {
        SharedPreferences p = entry(activity);
        Account selected = Accounts.getSelectedAccount();
        long id = p.getLong("identityId", 0);
        boolean site = id > 0 && p.getBoolean("site", false);
        String name = suggested(activity);
        String key = id + ":" + name;
        GameNamePolicy.Action action = GameNamePolicy.onEntry(site, Accounts.getAccounts().isEmpty(),
                selected instanceof OfflineAccount, selected == null ? "" : selected.getCharacter(), name,
                key.equals(p.getString("gameNameLastOffered", "")));
        if (action == GameNamePolicy.Action.CREATE && selectLocal(activity, id, name)) {
            p.edit().putString("gameNameLastOffered", key).apply();
            ready.run();
        } else if (action == GameNamePolicy.Action.OFFER && selected != null) {
            CrDialogs.builder(activity).setTitle("С каким ником играть?")
                    .setMessage("Для локального профиля CraftRadar предлагает " + name + ". Сейчас выбран " + selected.getCharacter() + ".")
                    .setPositiveButton(name, (d, w) -> {
                        if (selectLocal(activity, id, name)) {
                            p.edit().putString("gameNameLastOffered", key).apply();
                            ready.run();
                        }
                    })
                    .setNeutralButton(selected.getCharacter(), (d, w) -> {
                        if (Accounts.getSelectedAccount() == selected) {
                            p.edit().putString("gameNameLastOffered", key).apply();
                            ready.run();
                        }
                    }).setNegativeButton(android.R.string.cancel, null).show();
        } else if (action == GameNamePolicy.Action.ASK || Accounts.getSelectedAccount() == null) {
            if (action == GameNamePolicy.Action.ASK) offer(activity, id, "", otherProfiles);
            else otherProfiles.run();
        } else {
            ready.run();
        }
    }

    private static void offer(Activity activity, long id, String name, Runnable otherProfiles) {
        AlertDialog.Builder dialog = CrDialogs.builder(activity).setTitle("Локальный профиль Minecraft")
                .setNegativeButton(android.R.string.cancel, null);
        if (name.isEmpty()) {
            dialog.setMessage("Для игры нужен ник из 3–16 латинских букв, цифр или знаков _. Выберите игровой профиль или введите ник.")
                    .setPositiveButton("Выбрать профиль", (d, w) -> otherProfiles.run());
        } else {
            dialog.setMessage("Использовать " + name + " в одиночной игре и на серверах, где разрешён вход по нику?")
                    .setPositiveButton("Использовать " + name, (d, w) -> selectLocal(activity, id, name))
                    .setNeutralButton("Другие профили", (d, w) -> otherProfiles.run());
        }
        dialog.show();
    }

    private static boolean selectLocal(Activity activity, long id, String name) {
        SharedPreferences p = entry(activity);
        if (id != p.getLong("identityId", 0) || !p.getBoolean("site", false)
                || !GameNamePolicy.valid(name) || !name.equals(suggested(activity))) return false;
        for (Account account : Accounts.getAccounts()) {
            if (account instanceof OfflineAccount && name.equals(account.getCharacter())) {
                Accounts.setSelectedAccount(account);
                announce(activity, name);
                return true;
            }
        }
        OfflineAccount local = Accounts.FACTORY_OFFLINE.create(name, OfflineAccountFactory.getUUIDFromUserName(name));
        Accounts.addAccount(local);
        Accounts.setSelectedAccount(local);
        announce(activity, name);
        return true;
    }

    private static void announce(Activity activity, String name) {
        CrNotice.show(activity, "Локальный профиль Minecraft · " + name, Toast.LENGTH_LONG);
    }
}
