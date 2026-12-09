package com.github.commandquiver.android.ui

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Gate di parità: le stringhe inglesi seguono quelle italiane (chiavi, segnaposto, quantità dei plurali). */
class StringsParityTest {

    private val resDir = File("src/main/res")

    private data class Resources(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

    private fun load(folder: String): Resources {
        val file = File(resDir, "$folder/strings.xml")
        assertTrue("manca ${file.path}", file.isFile)
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val strings = mutableMapOf<String, String>()
        val plurals = mutableMapOf<String, Map<String, String>>()
        val nodes = root.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i) as? Element ?: continue
            when (node.tagName) {
                "string" -> strings[node.getAttribute("name")] = node.textContent
                "plurals" -> {
                    val items = node.getElementsByTagName("item")
                    plurals[node.getAttribute("name")] = (0 until items.length)
                        .map { items.item(it) as Element }
                        .associate { it.getAttribute("quantity") to it.textContent }
                }
            }
        }
        return Resources(strings = strings, plurals = plurals)
    }

    private fun placeholders(text: String): List<String> =
        Regex("%\\d+\\$[sd]").findAll(text).map { it.value }.sorted().toList()

    private val base get() = load("values")
    private val english get() = load("values-en")

    @Test
    fun english_hasTheSameStringKeysAsItalian() {
        assertEquals(base.strings.keys.sorted(), english.strings.keys.sorted())
    }

    @Test
    fun english_hasTheSamePluralKeysAsItalian() {
        assertEquals(base.plurals.keys.sorted(), english.plurals.keys.sorted())
    }

    @Test
    fun english_keepsThePlaceholdersOfEveryString() {
        val en = english.strings
        for ((key, text) in base.strings) {
            assertEquals("segnaposto di $key", placeholders(text), placeholders(en.getValue(key)))
        }
    }

    @Test
    fun english_keepsQuantitiesAndPlaceholdersOfEveryPlural() {
        val en = english.plurals
        for ((key, items) in base.plurals) {
            val translated = en.getValue(key)
            assertEquals("quantità di $key", items.keys.sorted(), translated.keys.sorted())
            for ((quantity, text) in items) {
                assertEquals("segnaposto di $key/$quantity", placeholders(text), placeholders(translated.getValue(quantity)))
            }
        }
    }

    @Test
    fun english_hasNoEmptyText() {
        val empty = english.strings.filterValues { it.isBlank() }.keys
        assertTrue("voci vuote: $empty", empty.isEmpty())
    }
}
