package dev.philmos.frigatetotv.core

object GridColumns {
    const val AUTO = 0
    private const val MAX = 6

    fun resolve(choice: Int, cameraCount: Int): Int = when {
        choice != AUTO -> choice
        cameraCount <= 1 -> 1
        cameraCount <= 4 -> 2
        cameraCount <= 9 -> 3
        else -> 4
    }

    /** Auto → 1 → 2 → … → 6 → Auto. */
    fun next(choice: Int): Int = if (choice >= MAX) AUTO else choice + 1
}
