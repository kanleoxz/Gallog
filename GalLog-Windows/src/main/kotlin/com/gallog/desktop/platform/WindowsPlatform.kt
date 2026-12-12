package com.gallog.desktop.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.io.File
import java.util.UUID
import javax.imageio.ImageIO

object WindowsPlatform {

    private fun activeParentFrame(): Frame? =
        Frame.getFrames().firstOrNull { it.isShowing && it.isActive }
            ?: Frame.getFrames().firstOrNull { it.isShowing }

    suspend fun pickOpenFile(
        title: String,
        filterPattern: String = "*.*"
    ): File? = withContext(Dispatchers.Swing) {
        val dialog = FileDialog(activeParentFrame(), title, FileDialog.LOAD).apply {
            file = filterPattern
            isVisible = true
        }
        val dir = dialog.directory
        val name = dialog.file
        dialog.dispose()
        if (dir != null && name != null) File(dir, name) else null
    }

    suspend fun pickSaveFile(
        title: String,
        defaultFileName: String
    ): File? = withContext(Dispatchers.Swing) {
        val dialog = FileDialog(activeParentFrame(), title, FileDialog.SAVE).apply {
            file = defaultFileName
            isVisible = true
        }
        val dir = dialog.directory
        val name = dialog.file
        dialog.dispose()
        if (dir != null && name != null) File(dir, name) else null
    }

    suspend fun pickImageAndCopyToLocal(): String? {
        val picked = pickOpenFile(
            title = "选择本地图片",
            filterPattern = "*.png;*.jpg;*.jpeg;*.webp;*.bmp"
        ) ?: return null
        return copyFileToPrivateImage(picked)
    }

    suspend fun pickExecutableFile(): File? = pickOpenFile(
        title = "选择游戏可执行程序 (.exe / .lnk / .bat)",
        filterPattern = "*.exe;*.lnk;*.bat;*.cmd"
    )

    suspend fun copyFileToPrivateImage(source: File): String? = withContext(Dispatchers.IO) {
        runCatching {
            if (!source.exists() || !source.isFile) return@runCatching null
            val ext = source.extension.lowercase().takeIf {
                it in setOf("png", "jpg", "jpeg", "webp", "bmp", "gif")
            } ?: "jpg"
            val target = File(AppPaths.importedImagesDir, "img_${UUID.randomUUID()}.$ext")
            source.copyTo(target, overwrite = true)
            target.absolutePath
        }.getOrNull()
    }

    suspend fun copyImageFileToClipboard(file: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val buffered = DesktopImageLoader.decodeToBufferedImage(file.readBytes())
                ?: ImageIO.read(file)
                ?: error("无法读取图片文件")
            copyBufferedImageToClipboard(buffered)
        }
    }

    private suspend fun copyBufferedImageToClipboard(image: BufferedImage) = withContext(Dispatchers.Swing) {
        val transferable = object : Transferable {
            override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)
            override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = DataFlavor.imageFlavor.equals(flavor)
            override fun getTransferData(flavor: DataFlavor): Any {
                if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
                return image as Image
            }
        }
        Toolkit.getDefaultToolkit().systemClipboard.setContents(transferable, null)
    }

    fun openFileInSystem(file: File): Result<Unit> = runCatching {
        require(file.exists()) { "文件不存在" }
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(file)
        } else {
            ProcessBuilder("cmd", "/c", "start", "", file.absolutePath).start()
        }
    }

    fun openFolderInExplorer(dir: File): Result<Unit> = runCatching {
        dir.mkdirs()
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(dir)
        } else {
            ProcessBuilder("explorer.exe", dir.absolutePath).start()
        }
    }
}
