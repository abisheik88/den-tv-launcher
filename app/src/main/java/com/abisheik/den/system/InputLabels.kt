package com.abisheik.den.system

/** A passthrough input as the framework reports it: [parentId] is set for a CEC device behind an HDMI port. */
data class RawInput(val id: String, val label: String, val parentId: String? = null, val hidden: Boolean = false)

/** One row of the Inputs panel before Live TV is added. */
data class LabeledInput(val id: String, val label: String)

/**
 * How the Inputs panel names and orders the TV's inputs.
 *
 * - A CEC device shows as "<device> · <port>", e.g. "Fire TV · HDMI 2". If the device has no name of its own, or
 *   the same name as its port, it shows as the port alone.
 * - A port with at least one visible CEC device is left out, so each port appears once. A port whose only devices
 *   are hidden still shows.
 * - Hidden inputs are left out, but a hidden port still names its devices.
 * - Rows are ordered by port. TvInputManager returns inputs in hash-map order (on the BRAVIA BF1: HW5, HW3, HW4, HW2),
 *   so the framework's order isn't the port order. Ports sort by their input id with numbers compared by value
 *   (".../HW2" < ".../HW10"); a CEC device sorts with its port, and devices on one port keep the framework's order.
 */
object InputLabels {
    const val SEPARATOR = " · "

    fun arrange(inputs: List<RawInput>): List<LabeledInput> {
        val byId = inputs.associateBy { it.id }
        val visible = inputs.filter { !it.hidden }
        val portsWithDevices = visible.mapNotNull { it.parentId?.takeIf { p -> p != it.id && p in byId } }.toSet()
        return visible
            .filter { it.id !in portsWithDevices }
            .sortedWith(compareBy(NaturalOrder) { root(it, byId) })
            .map { LabeledInput(it.id, label(it, byId)) }
    }

    private fun label(input: RawInput, byId: Map<String, RawInput>): String {
        val device = input.label.trim()
        val port = input.parentId?.let { byId[it] }?.takeIf { it.id != input.id }?.label?.trim().orEmpty()
        return when {
            port.isEmpty() -> device
            device.isEmpty() || device.equals(port, ignoreCase = true) -> port
            else -> device + SEPARATOR + port
        }
    }

    /** The port an input sits behind: follows parents up (a device behind a receiver), guarding against loops. */
    private fun root(input: RawInput, byId: Map<String, RawInput>): String {
        var current = input
        val seen = HashSet<String>()
        while (seen.add(current.id)) {
            current = current.parentId?.let { byId[it] } ?: break
        }
        return current.id
    }

    /** Compares strings with runs of digits compared by value, so "HDMI 2" < "HDMI 10". */
    internal object NaturalOrder : Comparator<String> {
        override fun compare(a: String, b: String): Int {
            var i = 0
            var j = 0
            while (i < a.length && j < b.length) {
                if (a[i].isDigit() && b[j].isDigit()) {
                    val si = i
                    val sj = j
                    while (i < a.length && a[i].isDigit()) i++
                    while (j < b.length && b[j].isDigit()) j++
                    val na = a.substring(si, i).trimStart('0')
                    val nb = b.substring(sj, j).trimStart('0')
                    if (na.length != nb.length) return na.length - nb.length
                    val c = na.compareTo(nb)
                    if (c != 0) return c
                } else {
                    val c = a[i].compareTo(b[j])
                    if (c != 0) return c
                    i++
                    j++
                }
            }
            return (a.length - i) - (b.length - j)
        }
    }
}
