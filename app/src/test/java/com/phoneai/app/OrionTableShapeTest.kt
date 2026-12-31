package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionTableShapeTest {
    private val long = "After smConvertToDomain every session is a domain and libnx reads the id"

    @Test fun longTextColumnsStack() {
        val header = listOf("#", "Defect", "Fix")
        val rows = listOf(listOf("1", long, "A table"), listOf("**2**", "Short", "Short"))
        assertTrue(OrionTableShape.indexColumn(header, rows))
        assertTrue(OrionTableShape.stacked(header, rows))
    }

    @Test fun shortTablesStayAGrid() {
        assertFalse(OrionTableShape.stacked(listOf("Name", "State"), listOf(listOf("Build", "Passed"))))
        assertFalse(OrionTableShape.stacked(listOf("#", "Note"), listOf(listOf("1", long))))
        assertFalse(OrionTableShape.indexColumn(listOf("Year", "Sales"), listOf(listOf("2026", "4"))))
    }
}
