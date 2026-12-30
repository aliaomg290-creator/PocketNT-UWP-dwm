package com.example.pocketnt.data

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

data class WindowsAppEntry(
    val path: String,
    val target: String,
    val name: String,
    val icon: Bitmap?,
    val pinnedOrder: Int
)

object WindowsAppsReader {
    fun file(ctx: Context): File = File(ctx.filesDir, "rootfs/ProgramData/PocketNT/programs.txt")

    fun read(ctx: Context): List<WindowsAppEntry> = read(file(ctx))

    fun read(file: File): List<WindowsAppEntry> {
        if (!file.isFile) return emptyList()
        val result = mutableListOf<WindowsAppEntry>()
        return try {
            Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8).use { reader ->
                if (reader.readLine() != "1") return emptyList()
                while (true) {
                    val line = reader.readLine() ?: break
                    val parts = line.split("\t")
                    if (parts.size >= 4) {
                        val pinned = if (parts.size > 4 && parts[4].matches(Regex("[0-9]{1,4}"))) {
                            parts[4].toInt()
                        } else 0
                        result.add(
                            WindowsAppEntry(
                                path = parts[0],
                                target = parts[1],
                                name = parts[2],
                                icon = decodeIcon(parts[3]),
                                pinnedOrder = pinned
                            )
                        )
                    }
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeIcon(raw: String): Bitmap? {
        val space = raw.indexOf(' ')
        if (space <= 0) return null
        return try {
            val size = raw.substring(0, space).toInt()
            if (size <= 0 || size > 256 || raw.length != space + 1 + size * size * 8) return null
            val px = IntArray(size * size)
            var at = space + 1
            for (i in px.indices) {
                px[i] = Integer.parseUnsignedInt(raw, at, at + 8, 16)
                at += 8
            }
            Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
        } catch (_: Exception) {
            null
        }
    }
}
