package com.github.commandquiver.android.core

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Vector condivisi col desktop: tests/core/test_section_name_vectors.py li esegue con `str.casefold`,
 * qui `SectionRules.foldCase` deve dare lo stesso verdetto su ogni coppia.
 */
@RunWith(Parameterized::class)
class SectionNameVectorTest(private val label: String, private val a: String, private val b: String, private val same: Boolean) {

    @Test
    fun foldCase_agreesWithDesktopCasefold() {
        assertEquals(label, same, SectionRules.foldCase(a) == SectionRules.foldCase(b))
    }

    companion object {
        private val vector = File("../../tests/fixtures/section_names/casefold.json")

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> {
            val cases = JSONObject(vector.readText()).getJSONArray("cases")
            return (0 until cases.length()).map { cases.getJSONObject(it) }.map {
                arrayOf(it.getString("a") + "|" + it.getString("b"), it.getString("a"), it.getString("b"), it.getBoolean("same"))
            }
        }
    }
}
