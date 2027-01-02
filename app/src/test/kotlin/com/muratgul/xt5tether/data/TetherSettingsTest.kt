package com.muratgul.xt5tether.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TetherSettingsTest {
    @Test
    fun `empty session name uses root FujiDeck directories`() {
        val settings = TetherSettings(sessionName = "   ")
        assertEquals("Pictures/FujiDeck", settings.relativePicturesDir())
        assertEquals("Documents/FujiDeck", settings.relativeDocumentsDir())
    }

    @Test
    fun `session name sanitizes invalid path characters`() {
        val settings = TetherSettings(sessionName = "Stüdyo:Portre/2027*?")
        assertEquals("Pictures/FujiDeck/Stüdyo_Portre_2027__", settings.relativePicturesDir())
        assertEquals("Documents/FujiDeck/Stüdyo_Portre_2027__", settings.relativeDocumentsDir())
    }
}
