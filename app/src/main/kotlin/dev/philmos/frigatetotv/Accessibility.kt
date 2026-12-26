package dev.philmos.frigatetotv

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings

/** Explique à quoi sert [RemoteService] et mène au réglage qui l'active. */
fun Activity.askAccessibility() {
    AlertDialog.Builder(this)
        .setTitle(R.string.permission_title)
        .setMessage(R.string.permission_help)
        .setPositiveButton(R.string.permission_open) { _, _ -> openAccessibility() }
        .setNegativeButton(R.string.permission_later, null)
        .show()
}

private fun Activity.openAccessibility() {
    for (action in listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS, Settings.ACTION_SETTINGS)) {
        try {
            startActivity(Intent(action))
            return
        } catch (_: ActivityNotFoundException) {
            // Certaines télévisions n'ont pas ce raccourci : les réglages généraux y mènent aussi.
        }
    }
}
