// SPDX-License-Identifier: GPL-3.0-or-later
package dev.offlineoffice.app.doc

/** File extensions take precedence over MIME labels supplied by third-party providers. */
enum class DocumentKind(
    val engine: Engine,
    private val formats: Map<String, String>,
    aliases: Set<String> = emptySet(),
) {
    PDF(Engine.PDF, mapOf("application/pdf" to "pdf", "application/x-pdf" to "pdf")),
    WORD(
        Engine.OFFICE,
        mapOf(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.template" to "dotx",
            "application/vnd.ms-word.document.macroenabled.12" to "docm",
            "application/vnd.ms-word.template.macroenabled.12" to "dotm",
            "application/msword" to "doc",
            "application/vnd.ms-word" to "doc",
            "application/x-msword" to "doc",
            "application/vnd.oasis.opendocument.text" to "odt",
            "application/vnd.oasis.opendocument.text-template" to "ott",
            "application/rtf" to "rtf",
            "text/rtf" to "rtf",
            "application/vnd.oasis.opendocument.text-flat-xml" to "fodt",
            "application/vnd.apple.pages" to "pages",
            "application/x-iwork-pages-sffpages" to "pages",
        ),
        setOf("dot"),
    ),
    SPREADSHEET(
        Engine.OFFICE,
        mapOf(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.template" to "xltx",
            "application/vnd.ms-excel.sheet.macroenabled.12" to "xlsm",
            "application/vnd.ms-excel.template.macroenabled.12" to "xltm",
            "application/vnd.ms-excel" to "xls",
            "application/excel" to "xls",
            "application/x-excel" to "xls",
            "application/x-msexcel" to "xls",
            "application/vnd.oasis.opendocument.spreadsheet" to "ods",
            "application/vnd.oasis.opendocument.spreadsheet-template" to "ots",
            "application/vnd.oasis.opendocument.spreadsheet-flat-xml" to "fods",
            "application/vnd.apple.numbers" to "numbers",
            "application/x-iwork-numbers-sffnumbers" to "numbers",
        ),
        setOf("xlt"),
    ),
    PRESENTATION(
        Engine.OFFICE,
        mapOf(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
            "application/vnd.openxmlformats-officedocument.presentationml.slideshow" to "ppsx",
            "application/vnd.openxmlformats-officedocument.presentationml.template" to "potx",
            "application/vnd.ms-powerpoint.presentation.macroenabled.12" to "pptm",
            "application/vnd.ms-powerpoint.slideshow.macroenabled.12" to "ppsm",
            "application/vnd.ms-powerpoint.template.macroenabled.12" to "potm",
            "application/vnd.ms-powerpoint" to "ppt",
            "application/powerpoint" to "ppt",
            "application/x-mspowerpoint" to "ppt",
            "application/vnd.oasis.opendocument.presentation" to "odp",
            "application/vnd.oasis.opendocument.presentation-template" to "otp",
            "application/vnd.oasis.opendocument.presentation-flat-xml" to "fodp",
            "application/vnd.apple.keynote" to "key",
            "application/x-iwork-keynote-sffkey" to "key",
        ),
        setOf("pps", "pot"),
    ),
    MARKDOWN(Engine.TEXT, mapOf("text/markdown" to "md", "text/x-markdown" to "md"), setOf("markdown", "mdown", "mkd")),
    CSV(Engine.TEXT, mapOf("text/csv" to "csv", "text/comma-separated-values" to "csv", "text/tab-separated-values" to "tsv")),
    TEXT(
        Engine.TEXT,
        mapOf(
            "text/plain" to "txt", "application/json" to "json", "application/xml" to "xml",
            "text/xml" to "xml", "application/x-yaml" to "yaml", "text/html" to "html",
        ),
        setOf(
            "text", "log", "nfo", "yml", "ini", "cfg", "conf", "properties", "toml", "env",
            "htm", "xhtml", "css", "svg", "rst", "adoc", "org", "tex", "bib", "srt", "vtt", "sql",
            "js", "jsx", "ts", "tsx", "kt", "kts", "gradle", "java", "py", "rb", "php", "pl", "lua", "go", "rs", "swift",
            "c", "h", "cc", "cpp", "hpp", "cs", "sh", "bat", "ps1",
        ),
    );

    enum class Engine { PDF, OFFICE, TEXT }

    val extensions: Set<String> = formats.values.toSet() + aliases
    val mimeTypes get() = formats.keys

    companion object {
        /** Providers often label Office files as zip or octet-stream and Keynote files as PGP keys. */
        val pickerMimeTypes: Array<String> =
            (entries.flatMap { it.mimeTypes } + listOf("text/*", "application/zip", "application/octet-stream", "application/pgp-keys")).distinct().toTypedArray()

        val IMPORT_ONLY = setOf("pages", "numbers", "key")

        fun isImportOnly(fileName: String): Boolean = fileName.substringAfterLast('.', "").lowercase() in IMPORT_ONLY

        fun detect(displayName: String?, mimeType: String?): DocumentKind? {
            val ext = displayName?.trimEnd()?.substringAfterLast('.', "")?.lowercase().orEmpty()
            entries.firstOrNull { ext in it.extensions }?.let { return it }
            val mime = normalize(mimeType) ?: return null
            entries.firstOrNull { mime in it.mimeTypes }?.let { return it }
            return if (mime.startsWith("text/") && mime != "text/*") TEXT else null
        }

        private fun normalize(type: String?) = type?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        /**
         * Per-file metadata wins over the batch's share type. If a provider reports only
         * a generic type, use the incoming intent. Supply a real Office suffix for the save
         * filter even when the mail client used an opaque ID or .bin for the attachment.
         */
        internal fun resolve(name: String, provider: String?, hint: String?): Pair<String, String?> {
            val label = safeName(name)
            val declared = normalize(provider)
            val mime = if (detect(null, declared) != null) declared else normalize(hint) ?: declared
            if (detect(label, null) != null) return label to mime
            if (mime == null) return label to null
            val kind = detect(null, mime) ?: return label to mime
            if (kind.engine == Engine.TEXT) return label to mime
            val suffix = kind.formats[mime] ?: return label to mime
            return safeName("$label.$suffix") to mime
        }

        // Provider filenames are untrusted. Keep a single component and room for prefixes
        // such as "recovery-" under Android's 255-byte filesystem limit, including for CJK.
        private val invalid = Regex("[\\\\/:*?\"<>|\\u0000-\\u001f\\u202a-\\u202e\\u2066-\\u2069]")
        internal fun safeName(raw: String): String {
            val clean = raw.replace(invalid, "_").trim().trimEnd('.').ifBlank { "Untitled" }
            if (clean.toByteArray().size <= 220) return clean
            val ext = clean.substringAfterLast('.', "")
            val suffix = if (ext.length in 1..12) ".$ext" else ""
            val stem = clean.removeSuffix(suffix)
            var end = minOf(stem.length, 220)
            while ((stem.take(end) + suffix).toByteArray().size > 220) end--
            if (stem[end - 1].isHighSurrogate()) end--
            return stem.take(end) + suffix
        }
    }
}
