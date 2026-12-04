package com.nathandsanta.openpres.translation

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveTextTest {
    private fun change(done: Long, vararg lines: String, text: String = "", partial: String = ""): JSONObject =
        JSONObject().put("track", "es").put("done", done).put("lines", org.json.JSONArray(lines.toList())).put("text", text).put("partial", partial)

    @Test
    fun linesAreAddedOnce() {
        // The first message carries the last lines; each change the last few, some known already.
        var t = Transcript().merge(change(2, "Uno.", "Dos.", text = "Tres", partial = " y"))
        assertEquals(listOf("Uno.", "Dos."), t.lines)
        assertEquals("Tres y", t.current)
        t = t.merge(change(3, "Uno.", "Dos.", "Tres y cuatro."))
        assertEquals(listOf("Uno.", "Dos.", "Tres y cuatro."), t.lines)
        assertEquals("", t.current)
        t = t.merge(change(3, "Dos.", "Tres y cuatro.", partial = "Cinco"))
        assertEquals(3, t.lines.size)
        assertEquals("Cinco", t.current)
    }

    @Test
    fun aServerThatStartedOver() {
        val t = Transcript().merge(change(40, "Antes.")).merge(change(1, "Ahora."))
        assertEquals(listOf("Ahora."), t.lines)
        assertEquals(1L, t.done)
    }

    @Test
    fun onlyTheLastLinesAreKept() {
        var t = Transcript()
        for (n in 1..150L) t = t.merge(change(n, "Línea $n."))
        assertEquals(Transcript.KEEP, t.lines.size)
        assertEquals("Línea 150.", t.lines.last())
    }
}
