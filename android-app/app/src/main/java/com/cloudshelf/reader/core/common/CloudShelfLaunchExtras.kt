package com.cloudshelf.reader.core.common

/**
 * Shared Intent extra keys used by QuickPreviewActivity, Home-Screen Widgets, and MainActivity
 * to deep-link directly into documents, notes, or top-level tabs.
 */
object CloudShelfLaunchExtras {
    const val EXTRA_STAGED_PATH = "com.cloudshelf.reader.extra.STAGED_PATH"
    const val EXTRA_DOC_KIND = "com.cloudshelf.reader.extra.DOC_KIND"
    const val EXTRA_DOC_TITLE = "com.cloudshelf.reader.extra.DOC_TITLE"
    const val EXTRA_URI_KEY = "com.cloudshelf.reader.extra.URI_KEY"
    const val EXTRA_TARGET_TAB = "com.cloudshelf.reader.extra.TARGET_TAB"
    const val EXTRA_NOTE_ID = "com.cloudshelf.reader.extra.NOTE_ID"
}
