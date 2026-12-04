"""Open the first Minecraft profile chooser directly from the account card."""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def apply(src: Path) -> None:
    form = src / "java/com/tungsten/fcl/ui/account/CreateAccountDialog.kt"
    form_code = form.read_text(encoding="utf-8")
    form_error = "Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()"
    if form_code.count(form_error) != 1:
        raise ValueError("Unexpected FCL account form validation")
    form.write_text(form_code.replace(form_error, "ru.craftradar.mobile.CrNotice.show(this, "
                                      "e.message ?: context.getString(R.string.account_create_alert), Toast.LENGTH_SHORT)"),
                    encoding="utf-8")
    activity = src / "java/com/tungsten/fcl/activity/MainActivity.kt"
    code = activity.read_text(encoding="utf-8")
    card = "            if (view === account && uiManager.currentUI !== uiManager.accountUI) {"
    method = "    override fun onClick(view: View) {"
    if code.count(card) != 1 or code.count(method) != 1:
        raise ValueError("Unexpected FCL account card handler")
    code = code.replace(card, """            if (view === account && Accounts.getAccounts().isEmpty()) {
                showFirstGameProfileChooser()
                return
            }
""" + card)
    start = "            if (view === start) {\n                launchVersion(Profiles.getSelectedVersion())"
    if code.count(start) != 1:
        raise ValueError("Unexpected FCL home launch button")
    code = code.replace(start, """            if (view === start) {
                val target = Profiles.getSelectedProfile()
                val version = target.selectedVersion
                if (version != null && target.repository.isLoaded && target.repository.hasVersion(version)
                        && Accounts.getSelectedAccount() == null) {
                    val ready = Runnable {
                        if (!isFinishing && !isDestroyed && Accounts.getSelectedAccount() != null
                                && Profiles.getSelectedProfile() === target && target.selectedVersion == version
                                && target.repository.hasVersion(version)) launchVersion(version)
                    }
                    ru.craftradar.mobile.EngineLocalProfile.ensureForPlay(this@MainActivity, {
                        ru.craftradar.mobile.EngineLocalProfile.chooseExistingOrCreate(this@MainActivity, {
                            showFirstGameProfileChooser(ready)
                        }, ready)
                    }, ready)
                    return
                }
                launchVersion(Profiles.getSelectedVersion())""")
    initialized = "                setupAccountDisplay()"
    resume = "        binding.craftradarSiteBadge.refresh()"
    if code.count(initialized) != 1 or code.count(resume) != 1:
        raise ValueError("Unexpected FCL account lifecycle")
    code = code.replace(initialized, initialized + """
                craftAccountsReady = true
                craftradarSiteBadge.setOnClickListener {
                    ru.craftradar.mobile.EngineLocalProfile.offerFromBadge(this@MainActivity) { account.performClick() }
                }
                syncSiteGameName()""")
    code = code.replace(resume, resume + "\n        if (craftAccountsReady) syncSiteGameName()")
    code = code.replace(method, """    private var craftAccountsReady = false

    private fun syncSiteGameName() {
        ru.craftradar.mobile.EngineLocalProfile.onManagerReady(this) { binding.account.performClick() }
    }

    private fun showFirstGameProfileChooser() {
        val content = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val spacing = (20 * resources.displayMetrics.density + 0.5f).toInt()
            setPadding(spacing, spacing / 2, spacing, 0)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(content) }
        val chooser = ru.craftradar.mobile.CrDialogs.builder(this)
            .setTitle(R.string.cr_profile_question)
            .setView(scroll)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        fun action(label: Int, note: Int, available: Boolean, open: () -> Unit) {
            val button = android.widget.Button(chooser.context).apply {
                ru.craftradar.mobile.ButtonArt.apply(this, false)
                setText(label)
                isAllCaps = false
                isSingleLine = false
                isEnabled = available
                setOnClickListener {
                    chooser.dismiss()
                    open()
                }
            }
            content.addView(button, -1, -2)
            content.addView(android.widget.TextView(chooser.context).apply {
                setText(note)
                setPadding(button.paddingLeft, 0, button.paddingRight, button.paddingBottom)
            }, -1, -2)
        }
        action(R.string.cr_profile_nickname, R.string.cr_profile_local_note, true) {
            com.tungsten.fcl.ui.account.CreateAccountDialog(this, Accounts.FACTORY_OFFLINE).show()
        }
        val microsoft = getString(R.string.oauth_api_key).isNotBlank()
        val microsoftNote = if (microsoft) R.string.cr_profile_microsoft_note else R.string.craftradar_microsoft_unconfigured
        action(R.string.cr_profile_microsoft, microsoftNote, microsoft) {
            com.tungsten.fcl.ui.account.CreateAccountDialog(this, Accounts.FACTORY_MICROSOFT).show()
        }
        chooser.show()
    }

""" + method)
    for folder, labels in (
        ("values", ("How would you like to sign in to Minecraft?", "Play with a nickname",
                    "Choose a local name for servers that accept it.", "Sign in with Microsoft",
                    "Use the Microsoft account that owns Minecraft: Java Edition.")),
        ("values-ru", ("Как войти в Minecraft?", "Играть с ником",
                       "Выберите ник для серверов, которые принимают вход по нику.", "Войти через Microsoft",
                       "Используйте аккаунт Microsoft, на котором есть Minecraft: Java Edition.")),
    ):
        strings = ET.Element("resources")
        for key, value in zip(("question", "nickname", "local_note", "microsoft", "microsoft_note"), labels):
            ET.SubElement(strings, "string", name="cr_profile_" + key).text = value
        ET.ElementTree(strings).write(src / "res" / folder / "craftradar_profile_chooser.xml", encoding="utf-8")
    activity.write_text(code, encoding="utf-8")


if __name__ == "__main__":
    apply(Path(sys.argv[1]))
