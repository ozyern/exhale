package com.ozyern.exhale.viewmodels

/** Resolves only generated background filenames from the Android backup format. */
internal object BackupArchiveEntryPolicy {
    private const val BACKGROUND_DIRECTORY = "home_background_files/"
    private const val BACKGROUND_FILE_PREFIX = "home_background_"

    fun backgroundFileName(entryName: String): String? {
        if (!entryName.startsWith(BACKGROUND_DIRECTORY)) return null

        val fileName = entryName.removePrefix(BACKGROUND_DIRECTORY)
        if (fileName.isBlank() || fileName != fileName.substringAfterLast('/')) return null
        if ('\\' in fileName || fileName == "." || fileName == "..") return null
        if (!fileName.startsWith(BACKGROUND_FILE_PREFIX)) return null

        return fileName
    }

    /**
     * How the staged copy of [fileName] ends. It keeps the file's own extension: the settings store
     * refuses to open anything not called .preferences_pb.
     */
    fun stagedSuffix(fileName: String): String {
        val extension = fileName.substringAfterLast('.', missingDelimiterValue = "")
        return if (extension.isEmpty()) ".staged" else ".staged.$extension"
    }
}
