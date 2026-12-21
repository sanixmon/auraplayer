package com.auraplayer.app.desktop

import com.auraplayer.app.data.model.AudioFormat
import java.io.File
import java.util.concurrent.TimeUnit
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.UIManager
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * Native OS folder & audio file pickers for Windows and Linux.
 * - On Linux, uses `zenity` or `kdialog` when available for authentic GTK/KDE native dialogs,
 *   falling back to Swing `JFileChooser`.
 * - On Windows, uses Swing `JFileChooser` with the native Windows Look & Feel.
 */
object DesktopFileDialogs {

    @Volatile
    private var lookAndFeelInitialized = false

    private fun ensureSystemLookAndFeel() {
        if (!lookAndFeelInitialized) {
            lookAndFeelInitialized = true
            runCatching {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
            }
        }
    }

    fun pickDirectoryAsync(onPicked: (String) -> Unit) {
        Thread({
            val picked = if (DesktopPaths.isLinux) {
                pickLinuxDirectory() ?: pickSwingDirectory()
            } else {
                pickSwingDirectory()
            }
            if (picked != null && picked.isDirectory) {
                onPicked(DesktopPaths.fileToCanonicalUri(picked))
            }
        }, "aura-folder-picker").apply { isDaemon = true }.start()
    }

    fun pickAudioFilesAsync(multiSelect: Boolean, onPicked: (List<String>) -> Unit) {
        Thread({
            val files = if (DesktopPaths.isLinux) {
                pickLinuxAudioFiles(multiSelect) ?: pickSwingAudioFiles(multiSelect)
            } else {
                pickSwingAudioFiles(multiSelect)
            }
            val uris = files.filter { it.isFile }.map { DesktopPaths.fileToCanonicalUri(it) }
            if (uris.isNotEmpty()) {
                onPicked(uris)
            }
        }, "aura-file-picker").apply { isDaemon = true }.start()
    }

    private fun pickLinuxDirectory(): File? {
        if (commandExists("zenity")) {
            val out = runDialogCommand(
                listOf("zenity", "--file-selection", "--directory", "--title=Select Music Folder")
            )
            return out?.trim()?.takeIf { it.isNotEmpty() }?.let(::File)
        }
        if (commandExists("kdialog")) {
            val start = DesktopPaths.defaultMusicDir()?.absolutePath ?: System.getProperty("user.home", "/")
            val out = runDialogCommand(
                listOf("kdialog", "--getexistingdirectory", start, "--title", "Select Music Folder")
            )
            return out?.trim()?.takeIf { it.isNotEmpty() }?.let(::File)
        }
        return null
    }

    private fun pickLinuxAudioFiles(multiSelect: Boolean): List<File>? {
        val extGlob = AudioFormat.supportedExtensions.joinToString(" ") { "*.$it" }
        if (commandExists("zenity")) {
            val cmd = buildList {
                add("zenity")
                add("--file-selection")
                add("--title=Select Audio Files")
                if (multiSelect) {
                    add("--multiple")
                    add("--separator=\n")
                }
                add("--file-filter=Audio Files | $extGlob")
                add("--file-filter=All Files | *")
            }
            val out = runDialogCommand(cmd) ?: return emptyList()
            return out.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map(::File)
                .toList()
        }
        if (commandExists("kdialog")) {
            val start = DesktopPaths.defaultMusicDir()?.absolutePath ?: System.getProperty("user.home", "/")
            val cmd = buildList {
                add("kdialog")
                add("--getopenfilename")
                if (multiSelect) {
                    add("--multiple")
                    add("--separate-output")
                }
                add(start)
                add("Audio Files ($extGlob)")
                add("--title")
                add("Select Audio Files")
            }
            val out = runDialogCommand(cmd) ?: return emptyList()
            return out.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map(::File)
                .toList()
        }
        return null
    }

    private fun pickSwingDirectory(): File? {
        var result: File? = null
        SwingUtilities.invokeAndWait {
            ensureSystemLookAndFeel()
            val chooser = JFileChooser(DesktopPaths.defaultMusicDir() ?: File(System.getProperty("user.home", "."))).apply {
                dialogTitle = "Select Music Folder"
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                isAcceptAllFileFilterUsed = false
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                result = chooser.selectedFile
            }
        }
        return result
    }

    private fun pickSwingAudioFiles(multiSelect: Boolean): List<File> {
        var result: List<File> = emptyList()
        SwingUtilities.invokeAndWait {
            ensureSystemLookAndFeel()
            val exts = AudioFormat.supportedExtensions.sorted().toTypedArray()
            val chooser = JFileChooser(DesktopPaths.defaultMusicDir() ?: File(System.getProperty("user.home", "."))).apply {
                dialogTitle = if (multiSelect) "Select Audio Files" else "Locate Audio File"
                fileSelectionMode = JFileChooser.FILES_ONLY
                isMultiSelectionEnabled = multiSelect
                fileFilter = FileNameExtensionFilter("Audio Files", *exts)
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                result = if (multiSelect) {
                    chooser.selectedFiles.toList()
                } else {
                    listOfNotNull(chooser.selectedFile)
                }
            }
        }
        return result
    }

    private fun commandExists(name: String): Boolean {
        val pathEnv = System.getenv("PATH").orEmpty()
        return pathEnv.split(File.pathSeparatorChar).any { dir ->
            val candidate = File(dir, name)
            candidate.isFile && candidate.canExecute()
        }
    }

    private fun runDialogCommand(cmd: List<String>): String? {
        return runCatching {
            val proc = ProcessBuilder(cmd).redirectErrorStream(false).start()
            val text = proc.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val finished = proc.waitFor(5, TimeUnit.MINUTES)
            if (!finished) {
                proc.destroyForcibly()
                return null
            }
            if (proc.exitValue() == 0) text else null
        }.getOrNull()
    }
}
