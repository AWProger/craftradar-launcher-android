"""Use the site's public skin for the main preview while preserving the game account."""
from pathlib import Path
import sys


def patch(path, *replacements):
    code = path.read_text(encoding="utf-8")
    for original, updated in replacements:
        if code.count(original) != 1:
            sys.exit("Unexpected FCL skin UI: " + original[:80])
        code = code.replace(original, updated, 1)
    path.write_text(code, encoding="utf-8")


java = Path(sys.argv[1]) / "java"
patch(java / "com/mio/skin/SkinTextureLoader.kt",
      ("import com.tungsten.fcl.game.TexturesLoader",
       "import android.graphics.Bitmap\nimport com.tungsten.fcl.game.TexturesLoader"),
      ("    private var generation = 0", """    private var generation = 0
    private var siteSkin: Bitmap? = null
    private var siteSlim = false
    private var hoodEquipped = false
    private var gameSkin: Bitmap? = TexturesLoader.getDefaultSkin(TextureModel.ALEX).image()
    private var gameCape: Bitmap? = null
    private var gameSlim: Boolean? = true

    fun setSiteSkin(skin: Bitmap?, slim: Boolean) {
        if (siteSkin === skin && (skin == null || siteSlim == slim)) return
        siteSkin = skin
        siteSlim = slim
        showModel()
    }

    fun setHoodEquipped(enabled: Boolean) {
        if (hoodEquipped == enabled) return
        hoodEquipped = enabled
        showModel()
    }

    private fun showModel() {
        val source = siteSkin ?: gameSkin ?: TexturesLoader.getDefaultSkin(TextureModel.ALEX).image()
        val preview = if (hoodEquipped) ru.craftradar.mobile.ScoutHood.overlay(source) else source
        renderer.updateTexture(preview, if (siteSkin == null) gameCape else null,
            if (siteSkin == null) gameSlim else siteSlim)
    }

    private fun updateGameSkin(skin: Bitmap?, cape: Bitmap?, slim: Boolean?) {
        gameSkin = skin
        gameCape = cape
        gameSlim = slim
        if (siteSkin == null) showModel()
    }"""),
      ("            renderer.updateTexture(TexturesLoader.getDefaultSkin(TextureModel.ALEX).image(), null, true)",
       "            updateGameSkin(TexturesLoader.getDefaultSkin(TextureModel.ALEX).image(), null, true)"),
      ("                renderer.updateTexture(result.skin(), result.cape(), result.model()?.let { it == TextureModel.ALEX })",
       "                updateGameSkin(result.skin(), result.cape(), result.model()?.let { it == TextureModel.ALEX })"),
      ("        if (account === lastAccount && !force) {",
       "        if (account != null && account === lastAccount && !force) {"),
      ("    fun release() {\n        generation++", "    fun release() {\n        generation++\n        lastAccount = null"))
patch(java / "com/tungsten/fcl/ui/main/MainUI.java",
      ("import com.mio.skin.SkinViewer;", "import com.mio.skin.SkinViewer;\nimport ru.craftradar.mobile.EngineHomeSkin;"),
      ("    private SkinTextureLoader skinLoader;", "    private SkinTextureLoader skinLoader;\n    private EngineHomeSkin siteSkin;"),
      ("        skinLoader = new SkinTextureLoader(renderer);",
       "        skinLoader = new SkinTextureLoader(renderer);\n        siteSkin = new EngineHomeSkin(skinViewer, skinLoader::setSiteSkin, skinLoader::setHoodEquipped);"),
      ("        super.onResume();", "        super.onResume();\n        if (siteSkin != null) siteSkin.refresh();"))
