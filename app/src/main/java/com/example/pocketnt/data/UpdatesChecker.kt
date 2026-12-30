package com.example.pocketnt.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern

data class UpdateResult(
    val currentVersion: String,
    val latestVersion: String?,
    val isNewer: Boolean,
    val releaseNotes: String?
)

object UpdatesChecker {
    const val REPO = "everettjf/PocketNT"
    const val SITE_URL = "https://pocketnt.com"
    const val SOURCE_URL = "https://github.com/$REPO"
    const val RELEASES_PAGE = "$SOURCE_URL/releases/latest"
    const val DISCORD_URL = "https://discord.gg/GJquA7AbEs"
    const val TELEGRAM_URL = "https://t.me/pocketnt"
    const val KEPT_DOCS_URL = "$SITE_URL/docs/use#when-android-ends-windows"
    const val TERMS_URL = "https://www.microsoft.com/useterms"

    private val TAG_PATTERN = Pattern.compile("/releases/tag/v(\\d+(?:\\.\\d+)*)$")

    fun currentVersion(ctx: Context): String {
        return ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0.3.3"
    }

    fun currentVersionCode(ctx: Context): Long {
        return ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode
    }

    fun downloadApkUrl(version: String): String =
        "$SOURCE_URL/releases/download/v$version/PocketNT-$version.apk"

    suspend fun check(ctx: Context): UpdateResult = withContext(Dispatchers.IO) {
        val current = currentVersion(ctx)
        val latest = fetchLatestTag()
        val isNewer = latest != null && isNewerVersion(latest, current)
        val notes = if (isNewer && latest != null) fetchNotes(latest, current) else null
        UpdateResult(
            currentVersion = current,
            latestVersion = latest,
            isNewer = isNewer,
            releaseNotes = notes
        )
    }

    private fun fetchLatestTag(): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(RELEASES_PAGE).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "HEAD"
                setRequestProperty("User-Agent", "PocketNT")
                connectTimeout = 10000
                readTimeout = 10000
            }
            conn.responseCode
            val loc = conn.getHeaderField("Location") ?: return null
            val matcher = TAG_PATTERN.matcher(loc)
            if (matcher.find()) matcher.group(1) else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchNotes(latest: String, current: String): String? {
        try {
            val changelog = ProgramsCatalog.readHttpText(
                "https://raw.githubusercontent.com/$REPO/v$latest/CHANGELOG.md"
            )
            val sb = StringBuilder()
            var include = false
            for (line in changelog.lineSequence()) {
                if (line.startsWith("## ")) {
                    include = isNewerVersion(line.removePrefix("## ").trim(), current)
                }
                if (include) sb.append(line).append('\n')
            }
            val parsed = sb.toString().trim()
            if (parsed.isNotEmpty()) return stripMarkdown(parsed)
        } catch (_: Exception) {
            // fallback to GitHub release API
        }
        return try {
            val json = ProgramsCatalog.readHttpText(
                "https://api.github.com/repos/$REPO/releases/tags/v$latest"
            )
            stripMarkdown(JSONObject(json).getString("body"))
        } catch (_: Exception) {
            null
        }
    }

    private fun stripMarkdown(md: String): String {
        return md.replace("\r", "")
            .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1")
            .replace("`", "")
            .replace("**", "")
            .lines()
            .joinToString("\n") { line ->
                when {
                    line.startsWith("- ") -> "• ${line.removePrefix("- ")}"
                    line.startsWith("#") -> line.trimStart('#', ' ')
                    else -> line
                }
            }
            .trim()
    }

    fun isNewerVersion(a: String, b: String): Boolean {
        val x = a.split(".")
        val y = b.split(".")
        val len = maxOf(x.size, y.size)
        for (i in 0 until len) {
            val ax = x.getOrNull(i)?.toIntOrNull() ?: 0
            val by = y.getOrNull(i)?.toIntOrNull() ?: 0
            if (ax != by) return ax > by
        }
        return false
    }
}
