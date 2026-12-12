package com.novai.app

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Entry(val ts: Long, val kind: String, val who: String, val text: String, val me: Boolean, val deletedAt: Long = 0L)

/** Son 30 günün mesajları telefonda (uygulamanın özel belleğinde) tutulur. Silinenler 1 gün saklanır. */
object History {
    private const val DAY = 86_400_000L
    private var file: File? = null
    val items = mutableStateListOf<Entry>()

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "gecmis.json")
        val out = ArrayList<Entry>()
        try {
            val a = JSONArray(file!!.readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Entry(o.getLong("t"), o.getString("k"), o.getString("w"), o.getString("x"), o.getBoolean("m"), o.optLong("d", 0L)))
            }
        } catch (e: Exception) { }
        items.clear(); items.addAll(out); purge()
    }

    private fun purge() {
        val now = System.currentTimeMillis()
        val n = items.size
        items.removeAll { it.ts < now - 30 * DAY || (it.deletedAt > 0 && now - it.deletedAt > DAY) }
        if (items.size != n) save()
    }

    private fun save() {
        try {
            val a = JSONArray()
            items.forEach { a.put(JSONObject().put("t", it.ts).put("k", it.kind).put("w", it.who).put("x", it.text).put("m", it.me).put("d", it.deletedAt)) }
            file?.writeText(a.toString())
        } catch (e: Exception) { }
    }

    fun log(kind: String, who: String, text: String, me: Boolean) {
        if (text.isBlank()) return
        items.add(Entry(System.currentTimeMillis(), kind, who, text, me)); purge(); save()
    }

    fun live(): List<Entry> = items.filter { it.deletedAt == 0L }
    fun trash(): List<Entry> = items.filter { it.deletedAt > 0L }

    fun deleteAll() {
        val now = System.currentTimeMillis()
        val l = items.map { if (it.deletedAt == 0L) it.copy(deletedAt = now) else it }
        items.clear(); items.addAll(l); save()
    }

    fun restoreAll() {
        val l = items.map { if (it.deletedAt > 0L) it.copy(deletedAt = 0L) else it }
        items.clear(); items.addAll(l); save()
    }

    fun wipeAll() { items.clear(); save() }
}

/** Yapay zekânın senin hakkında öğrendiği kişisel bilgiler. */
object Mem {
    val facts = mutableStateListOf<String>()
    private var file: File? = null
    private val re = Regex("""\[\[HAFIZA:\s*(.+?)]]""")

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "kisisel.json")
        facts.clear()
        try {
            val a = JSONArray(file!!.readText())
            for (i in 0 until a.length()) facts.add(a.getString(i))
        } catch (e: Exception) { }
    }

    private fun save() {
        try { val a = JSONArray(); facts.forEach { a.put(it) }; file?.writeText(a.toString()) } catch (e: Exception) { }
    }

    /** Cevaptaki [[HAFIZA: ...]] etiketlerini kaydeder, etiketsiz temiz metni döndürür. */
    fun absorb(t: String): String {
        re.findAll(t).forEach { add(it.groupValues[1].trim()) }
        return t.substringBefore("[[").trim()
    }

    fun add(f: String) {
        if (f.isEmpty() || facts.any { it.equals(f, true) }) return
        facts.add(f)
        if (facts.size > 40) facts.removeAt(0)
        save()
    }

    fun remove(f: String) { facts.remove(f); save() }
    fun wipe() { facts.clear(); save() }
}
