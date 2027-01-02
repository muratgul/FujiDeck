package com.muratgul.xt5tether.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class Lut3DTest {
    @Test
    fun `parseCube parses valid 2x2x2 cube file`() {
        val cubeText = """
            # Sample identity 2x2x2 LUT
            TITLE "IdentityTest"
            LUT_3D_SIZE 2
            0.0 0.0 0.0
            1.0 0.0 0.0
            0.0 1.0 0.0
            1.0 1.0 0.0
            0.0 0.0 1.0
            1.0 0.0 1.0
            0.0 1.0 1.0
            1.0 1.0 1.0
        """.trimIndent()

        val lut = Lut3D.parseCube(ByteArrayInputStream(cubeText.toByteArray()))
        assertEquals("IdentityTest", lut.name)
        assertEquals(2, lut.size)
        assertEquals(2 * 2 * 2 * 3, lut.table.size)
        assertEquals(1.0f, lut.table.last(), 0.0001f)
    }

    @Test
    fun `builtInPresets produce valid 17x17x17 tables`() {
        val presets = Lut3D.builtInPresets()
        assertTrue(presets.size >= 4)
        presets.forEach { lut ->
            assertEquals(17, lut.size)
            assertEquals(17 * 17 * 17 * 3, lut.table.size)
        }
    }
}
