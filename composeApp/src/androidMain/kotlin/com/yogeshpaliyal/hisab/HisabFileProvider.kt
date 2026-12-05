package com.yogeshpaliyal.hisab

import android.net.Uri
import androidx.core.content.FileProvider

/** MIME type of Hisab sync files. Only Hisab handles it, so tapping one in WhatsApp opens Hisab. */
const val HISAB_MIME = "application/vnd.yogeshpaliyal.hisab"

/**
 * Same as FileProvider, but reports `.hisab` files as [HISAB_MIME] instead of a generic type.
 * WhatsApp and other apps read the type from here and keep it on the document they send, so
 * the receiving phone knows to open it with Hisab.
 */
class HisabFileProvider : FileProvider() {
    override fun getType(uri: Uri): String? =
        if (uri.lastPathSegment?.endsWith(".hisab") == true) HISAB_MIME else super.getType(uri)
}
