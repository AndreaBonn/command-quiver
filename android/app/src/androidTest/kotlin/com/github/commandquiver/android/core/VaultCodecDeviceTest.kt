package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Sull'org.json di Android, non su quello dei test JVM: optString(null) qui restituisce "null". */
class VaultCodecDeviceTest {

    @Test
    fun jsonNullFieldsBecomeEmptyOnTheDevice() {
        val vault = """
            {"format_version": 1, "sections": [],
             "entries": [{"uuid": "e-1", "name": "Disco", "content": "df -h", "type": "shell", "tags": null,
                          "created_at": null, "updated_at": null, "section_uuid": null}],
             "tombstones": []}
        """.trimIndent()
        val entry = VaultCodec.parseLibrary(vault).entries.single()
        assertEquals("", entry.tags)
        assertEquals("", entry.sectionUuid)
    }
}
