package com.phoneai.app

/** How much of the width each table column gets: by its longest cell, so a number column stays narrow. */
internal object OrionTableWidths {
    fun weights(header: List<String>, rows: List<List<String>>): List<Float> = header.indices.map { i ->
        val longest = (rows.map { it.getOrElse(i) { "" } } + header[i]).maxOf { it.replace("*", "").replace("`", "").length }
        longest.coerceIn(3, 28).toFloat()
    }
}
