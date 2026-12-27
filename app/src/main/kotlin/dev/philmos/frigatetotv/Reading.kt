package dev.philmos.frigatetotv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import java.io.IOException

/**
 * Fait un appel réseau bloquant hors du fil principal. Une lecture abandonnée, par exemple parce qu'on a changé de
 * caméra, échoue souvent avec une erreur de réseau : elle s'arrête ici, sans passer pour une panne de Frigate.
 */
suspend fun <T> reading(call: () -> T): T = try {
    runInterruptible(Dispatchers.IO, call)
} catch (e: IOException) {
    currentCoroutineContext().ensureActive()
    throw e
}
