package com.example.markdowntextcleaner

/** The working text is separate from both the source text and an open file-picker export. */
internal data class CleanedTextDraft(
    val text: String? = null,
    val pendingSave: String? = null
) {
    val textForExport: String?
        get() = text?.takeIf { it.isNotEmpty() }

    fun clean(source: String) = copy(text = cleanMarkdownText(source))

    fun edit(value: String) = copy(text = value)

    fun clear() = copy(text = null)

    /** Capture exactly what was visible when the user tapped Save. */
    fun beginSave() = copy(pendingSave = textForExport)

    fun endSave() = copy(pendingSave = null)
}
