package com.music.violence.desktop

import java.awt.Desktop
import java.net.URI
import java.util.concurrent.TimeUnit

object DesktopExternalLinks {
    /** Puts [text] on the system clipboard. */
    fun copy(text: String): Result<Unit> = runCatching {
        java.awt.Toolkit.getDefaultToolkit().systemClipboard
            .setContents(java.awt.datatransfer.StringSelection(text), null)
    }

    fun open(uri: String): Result<Unit> = runCatching {
        val target = URI(uri.trim())
        require(!target.scheme.isNullOrBlank()) { "URI must include a scheme" }
        val desktopSupported = Desktop.isDesktopSupported() &&
            Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)
        if (desktopSupported && runCatching { Desktop.getDesktop().browse(target) }.isSuccess) {
            return@runCatching
        }
        val command = when {
            DesktopPlatform.isMac -> listOf("open", target.toString())
            DesktopPlatform.isLinux -> listOf("xdg-open", target.toString())
            else -> error("This desktop environment cannot open links")
        }
        val process = ProcessBuilder(command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        process.outputStream.close()
        if (process.waitFor(200, TimeUnit.MILLISECONDS) && process.exitValue() != 0) {
            error("${command.first()} exited with status ${process.exitValue()}")
        }
    }
}
