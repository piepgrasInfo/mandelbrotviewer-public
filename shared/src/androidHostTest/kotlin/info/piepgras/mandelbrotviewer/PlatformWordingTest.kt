package info.piepgras.mandelbrotviewer

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The App Store refuses an app that names another platform, and the iPhone app must not
 * promise what only Android does (a notification, Android's own settings). The shared
 * strings and documents serve both apps, so this holds the line:
 *
 * - a string whose text names Android, Google or a notification may be *used* only by
 *   Android code (androidMain); the iPhone gets a twin of its own, chosen through an
 *   expect/actual (see ui/PlatformStrings.kt);
 * - no string the shared or iPhone code uses, and no shared document, says any of it.
 *
 * A new string or a new use that breaks this fails here, before App Review sees it.
 */
class PlatformWordingTest {

    private val src = File(System.getProperty("shared.src") ?: error("shared.src is not set"))
    private val resources = File(src, "commonMain/composeResources")

    /** Words that are Android's in all three languages; "Android" itself is spelled the same in each. */
    private val androidOnly = Regex(
        "android|google|play store|google play|notification|benachrichtigung|уведомлен|андроид|гугл|" +
            // Android's guarantee that an app without the permission cannot reach the network;
            // iOS has no such permission, so the iPhone must not lean on it.
            "internet permission|internet-berechtigung|разрешени[яе] на доступ в интернет",
        RegexOption.IGNORE_CASE,
    )

    private fun strings(): Map<String, List<String>> {
        val byName = mutableMapOf<String, MutableList<String>>()
        val pattern = Regex("""<(string|plurals) name="([a-z0-9_]+)"[^>]*>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL)
        resources.listFiles { f -> f.name.startsWith("values") }!!.forEach { dir ->
            val xml = File(dir, "strings.xml").takeIf { it.exists() }?.readText() ?: return@forEach
            pattern.findAll(xml).forEach { byName.getOrPut(it.groupValues[2]) { mutableListOf() } += it.groupValues[3] }
        }
        return byName
    }

    private fun usedIn(vararg sourceSets: String): Set<String> {
        val use = Regex("""Res\.(?:string|plurals)\.([a-z0-9_]+)""")
        return sourceSets.flatMap { set ->
            File(src, "$set/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }
                .flatMap { file -> use.findAll(file.readText()).map { it.groupValues[1] } }.toList()
        }.toSet()
    }

    @Test
    fun `no string the iPhone can show names another platform or a notification`() {
        val strings = strings()
        val shown = usedIn("commonMain", "iosMain")
        val offending = shown.filter { name -> strings[name].orEmpty().any { androidOnly.containsMatchIn(it) } }
        assertTrue(
            "these strings are shown by shared or iPhone code but speak of Android: $offending - " +
                "give the iPhone a twin and choose between them in an expect/actual",
            offending.isEmpty(),
        )
    }

    @Test
    fun `the strings that do name Android are used by Android code`() {
        // A sanity check on the test itself: it must be finding the Android strings, or the
        // test above passes by finding nothing.
        val strings = strings()
        val androidWords = strings.filterValues { texts -> texts.any { androidOnly.containsMatchIn(it) } }.keys
        assertTrue("expected some Android-only strings", androidWords.size >= 5)
        val androidUse = usedIn("androidMain")
        assertTrue("animation_cost_hint should still be Android's", "animation_cost_hint" in androidUse)
    }

    @Test
    fun `the iPhone's Permissions entry is the bundled Permissions document`() {
        // The App Store privacy policy sends its reader to "the Permissions entry in the app's
        // About screen" for the full Permissions document; that entry must open it.
        val screen = File(src, "iosMain/kotlin/info/piepgras/mandelbrotviewer/ui/PermissionsScreen.ios.kt").readText()
        assertTrue("the iPhone's PermissionsScreen does not show PERMISSIONS_ASSET", "PERMISSIONS_ASSET" in screen)
    }

    @Test
    fun `the shared documents name no other platform`() {
        val documents = File(resources, "files").walkTopDown().filter { it.isFile && it.extension == "md" }.toList()
        assertTrue("no shared documents found", documents.isNotEmpty())
        val offending = documents.filter { androidOnly.containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("shared documents naming Android: $offending", offending.isEmpty())
    }

    @Test
    fun `the iPhone bundles the App Store set - current - and no Android document`() {
        val repo = File(System.getProperty("app.repoRoot") ?: error("app.repoRoot is not set"))
        val bundle = File(src, "iosMain/composeResources/files/legal")
        val bundled = bundle.listFiles()!!.map { it.name }.sorted()
        assertTrue("iPhone bundle: $bundled", bundled == listOf("license.md", "permissions.md", "privacy-policy.md", "terms-of-service.md"))
        for (name in listOf("permissions.md", "privacy-policy.md", "terms-of-service.md")) {
            val source = File(repo, "legal/ios/$name").readText()
            assertTrue("$name in the iPhone bundle is stale: run scripts/render_legal_docs.py", File(bundle, name).readText() == source)
        }
        // "Google" alone may stand in the licence document, as Skia's copyright holder; the
        // platform and its store may not stand anywhere the iPhone app shows.
        val platform = Regex("android|google play|play store|google's", RegexOption.IGNORE_CASE)
        val offending = bundle.listFiles()!!.filter { platform.containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("iPhone documents naming another platform: $offending", offending.isEmpty())
    }
}
