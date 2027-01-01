package com.brothersmartprint.app

import com.brothersmartprint.app.engine.DocumentConverter
import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentConverterHelperTest {

    @Test
    fun convertsSpreadsheetColumnLettersToZeroBasedIndices() {
        assertEquals(0, DocumentConverter.columnIndexFromCellRef("A1"))
        assertEquals(2, DocumentConverter.columnIndexFromCellRef("C15"))
        assertEquals(25, DocumentConverter.columnIndexFromCellRef("Z99"))
        assertEquals(26, DocumentConverter.columnIndexFromCellRef("AA2"))
        assertEquals(27, DocumentConverter.columnIndexFromCellRef("AB10"))
    }
}
