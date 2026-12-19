package io.github.barista9409.money.data

/** CSV（RFC 4180。二重引用符・カンマ・改行を含むセルに対応）。先頭の BOM は読み飛ばす */
object Csv {
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val f = StringBuilder()
        var q = false
        var i = if (text.startsWith("﻿")) 1 else 0
        while (i < text.length) {
            val c = text[i]
            if (q) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { f.append('"'); i++ } else q = false
                } else f.append(c)
            } else when (c) {
                '"' -> q = true
                ',' -> { row.add(f.toString()); f.clear() }
                '\n' -> { row.add(f.toString()); f.clear(); rows.add(row); row = mutableListOf() }
                '\r' -> {}
                else -> f.append(c)
            }
            i++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) { row.add(f.toString()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotEmpty() } }
    }

    /** 見出しの行を使って、列名 → 値の行にする */
    fun records(text: String): List<Map<String, String>> {
        val rows = parse(text)
        if (rows.isEmpty()) return emptyList()
        val head = rows[0]
        return rows.drop(1).map { r -> head.indices.associate { head[it] to r.getOrElse(it) { "" } } }
    }

    /** 1つのセルを CSV 用に書く（カンマ・引用符・改行を含むときだけ引用符で囲む） */
    fun cell(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun write(rows: List<List<String>>): String = rows.joinToString("") { r -> r.joinToString(",") { cell(it) } + "\n" }
}
