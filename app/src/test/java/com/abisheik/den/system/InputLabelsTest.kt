package com.abisheik.den.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InputLabelsTest {
    private fun hdmi(n: Int) = RawInput("com.mediatek.tis/.HdmiInputService/HW${n + 1}", "HDMI $n")
    private fun cec(id: String, name: String, port: RawInput, hidden: Boolean = false) =
        RawInput(id, name, parentId = port.id, hidden = hidden)

    private fun labels(inputs: List<RawInput>) = InputLabels.arrange(inputs).map { it.label }

    @Test fun noChildren_portsOnly() {
        val ports = (1..4).map(::hdmi)
        assertEquals(listOf("HDMI 1", "HDMI 2", "HDMI 3", "HDMI 4"), labels(ports))
        assertEquals(ports.map { it.id }, InputLabels.arrange(ports).map { it.id })
    }

    @Test fun empty() {
        assertTrue(InputLabels.arrange(emptyList()).isEmpty())
    }

    /** The order the BF1's TvInputManager really returns (hash-map order) still lists ports 1 to 4. */
    @Test fun frameworkHashOrder_sortedByPort() {
        val bf1 = listOf(hdmi(4), hdmi(2), hdmi(3), hdmi(1))
        assertEquals(listOf("HDMI 1", "HDMI 2", "HDMI 3", "HDMI 4"), labels(bf1))
    }

    @Test fun numbersComparedByValue() {
        val inputs = listOf(RawInput("x/HW10", "HDMI 10"), RawInput("x/HW9", "HDMI 9"))
        assertEquals(listOf("HDMI 9", "HDMI 10"), labels(inputs))
    }

    @Test fun cecChild_labelledWithPort_parentHidden() {
        val p1 = hdmi(1)
        val p2 = hdmi(2)
        val fire = cec("x/HDMI200008", "Fire TV", p2)
        assertEquals(listOf("HDMI 1", "Fire TV · HDMI 2"), labels(listOf(fire, p2, p1)))
        assertEquals(listOf(p1.id, fire.id), InputLabels.arrange(listOf(fire, p2, p1)).map { it.id })
    }

    @Test fun cecChildren_stayAtTheirPort_inFrameworkOrder() {
        val p1 = hdmi(1)
        val p3 = hdmi(3)
        val avr = cec("x/HDMI300005", "AV Receiver", p3)
        val ps = cec("x/HDMI300004", "PS5", p3)
        assertEquals(listOf("HDMI 1", "AV Receiver · HDMI 3", "PS5 · HDMI 3"), labels(listOf(p3, avr, p1, ps)))
    }

    @Test fun cecChild_withoutOwnName_showsPort() {
        val p2 = hdmi(2)
        assertEquals(listOf("HDMI 2"), labels(listOf(p2, cec("x/c1", "  ", p2))))
        assertEquals(listOf("HDMI 2"), labels(listOf(p2, cec("x/c2", "hdmi 2", p2))))
    }

    @Test fun hiddenChild_keepsItsPort() {
        val p2 = hdmi(2)
        assertEquals(listOf("HDMI 2"), labels(listOf(p2, cec("x/c1", "Fire TV", p2, hidden = true))))
    }

    @Test fun hiddenPort_stillNamesItsDevice() {
        val p2 = hdmi(2).copy(hidden = true)
        assertEquals(listOf("Fire TV · HDMI 2"), labels(listOf(p2, cec("x/c1", "Fire TV", p2))))
        assertEquals(emptyList<String>(), labels(listOf(p2)))
    }

    @Test fun missingParent_showsDeviceAlone() {
        assertEquals(listOf("Fire TV"), labels(listOf(RawInput("x/c1", "Fire TV", parentId = "gone"))))
    }

    @Test fun parentLoop_doesNotHang() {
        val a = RawInput("a", "A", parentId = "b")
        val b = RawInput("b", "B", parentId = "a")
        // Malformed data: each is the other's port, so both count as ports with a device. It must return, not spin.
        assertTrue(InputLabels.arrange(listOf(a, b)).isEmpty())
    }
}
