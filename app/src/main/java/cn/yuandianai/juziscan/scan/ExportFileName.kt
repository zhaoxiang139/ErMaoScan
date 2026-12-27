package cn.yuandianai.juziscan.scan

/** Prevent path separators and control characters from escaping the cache export directory. */
internal fun sanitizeExportFileName(rawName: String): String {
    val cleaned = rawName.trim()
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
        .trim('.', ' ')
        .take(80)
    return cleaned.ifBlank { "二毛扫描_${System.currentTimeMillis()}" }
}
