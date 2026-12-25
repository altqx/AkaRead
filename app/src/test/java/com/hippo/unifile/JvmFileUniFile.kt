package com.hippo.unifile

import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

class JvmFileUniFile(
    val backingFile: File,
    parent: UniFile? = null,
    private val exposeFilePath: Boolean = true,
) : UniFile(parent) {
    var findFileCalls: Int = 0
    var listFilesCalls: Int = 0

    override fun createFile(displayName: String): UniFile? {
        val child = File(backingFile, displayName)
        if (child.exists()) return if (child.isFile) JvmFileUniFile(child, this, exposeFilePath) else null
        return if (child.createNewFile()) JvmFileUniFile(child, this, exposeFilePath) else null
    }

    override fun createDirectory(displayName: String): UniFile? {
        val child = File(backingFile, displayName)
        if (child.isDirectory || child.mkdirs()) return JvmFileUniFile(child, this, exposeFilePath)
        return null
    }

    override fun getUri(): Uri = throw UnsupportedOperationException("No Android Uri on JVM")

    override fun getName(): String = backingFile.name

    override fun getType(): String? = null

    override fun isDirectory(): Boolean = backingFile.isDirectory

    override fun isFile(): Boolean = backingFile.isFile

    override fun lastModified(): Long = backingFile.lastModified()

    override fun length(): Long = backingFile.length()

    override fun canRead(): Boolean = backingFile.canRead()

    override fun canWrite(): Boolean = backingFile.canWrite()

    override fun delete(): Boolean = if (backingFile.isDirectory) backingFile.deleteRecursively() else backingFile.delete()

    override fun exists(): Boolean = backingFile.exists()

    override fun listFiles(): Array<UniFile>? {
        listFilesCalls++
        return backingFile.listFiles()?.map { JvmFileUniFile(it, this, exposeFilePath) }?.toTypedArray()
    }

    override fun listFiles(filter: FilenameFilter?): Array<UniFile>? {
        listFilesCalls++
        return backingFile
            .listFiles()
            ?.filter { filter == null || filter.accept(this, it.name) }
            ?.map { JvmFileUniFile(it, this, exposeFilePath) }
            ?.toTypedArray()
    }

    override fun findFile(displayName: String): UniFile? {
        findFileCalls++
        return File(backingFile, displayName).takeIf { it.exists() }?.let { JvmFileUniFile(it, this, exposeFilePath) }
    }

    override fun findFile(
        displayName: String,
        ignoreCase: Boolean,
    ): UniFile? {
        findFileCalls++
        if (!ignoreCase) return File(backingFile, displayName).takeIf { it.exists() }?.let { JvmFileUniFile(it, this, exposeFilePath) }
        return backingFile
            .listFiles()
            ?.firstOrNull { it.name.equals(displayName, ignoreCase = true) }
            ?.let { JvmFileUniFile(it, this, exposeFilePath) }
    }

    override fun renameTo(displayName: String): Boolean = backingFile.renameTo(File(backingFile.parentFile, displayName))

    override fun openOutputStream(): OutputStream = backingFile.outputStream()

    override fun openOutputStream(append: Boolean): OutputStream = FileOutputStream(backingFile, append)

    override fun openInputStream(): InputStream = backingFile.inputStream()

    override fun createRandomAccessFile(mode: String): UniRandomAccessFile = throw UnsupportedOperationException()

    override fun getFilePath(): String? = if (exposeFilePath) backingFile.absolutePath else null
}
