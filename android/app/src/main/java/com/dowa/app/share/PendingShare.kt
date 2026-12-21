package com.dowa.app.share

/**
 * Contract between the trampoline and MainActivity: when setup is incomplete,
 * the shared URL rides along as this extra and the download auto-starts the
 * moment the user finishes configuration (folder pick / server / key).
 */
object PendingShare {
    const val EXTRA_URL = "com.dowa.app.extra.PENDING_SHARE_URL"
}