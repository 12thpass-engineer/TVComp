package com.example.tvremote

/**
 * Keeps Android from seeing unmatched releases after a captured press while preventing
 * stuck consumed entries across lost key-ups or focus/session transitions.
 */
internal class KeyCapturePolicy {
    data class Decision(val consume: Boolean, val forward: Boolean)

    private val consumed = mutableSetOf<Pair<Int, Int>>()

    fun decide(device: Int, code: Int, down: Boolean, repeat: Int, eligible: Boolean): Decision {
        val key = device to code
        if (key in consumed) {
            if (!down) {
                consumed.remove(key)
                return Decision(consume = true, forward = eligible)
            }
            // If an UP was dropped and a fresh DOWN arrives outside an eligible session,
            // release the stale tracking immediately instead of swallowing future typing.
            if (repeat == 0 && !eligible) {
                consumed.remove(key)
                return Decision(consume = false, forward = false)
            }
            return Decision(consume = true, forward = eligible)
        }
        if (!eligible || !down || repeat != 0) return Decision(consume = false, forward = false)
        consumed.add(key)
        return Decision(consume = true, forward = true)
    }

    fun isConsumed(device: Int, code: Int): Boolean = (device to code) in consumed

    fun rollback(device: Int, code: Int) {
        consumed.remove(device to code)
    }

    fun removeDevice(device: Int) {
        consumed.removeAll { it.first == device }
    }

    fun snapshotAndClear(): Set<Pair<Int, Int>> {
        val snapshot = consumed.toSet()
        consumed.clear()
        return snapshot
    }

    fun clear() = consumed.clear()
}
