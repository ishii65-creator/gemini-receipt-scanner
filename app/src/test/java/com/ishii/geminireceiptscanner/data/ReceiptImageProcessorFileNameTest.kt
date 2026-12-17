package com.ishii.geminireceiptscanner.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptImageProcessorFileNameTest {

    @Test
    fun buildUniqueReceiptFileName_appendsSequenceIndexForBatch() {
        val name1 = ReceiptImageProcessor.buildUniqueReceiptFileName(
            prefix = "receipt_",
            timestamp = "20261217_123045",
            sequenceIndex = 1
        )
        val name2 = ReceiptImageProcessor.buildUniqueReceiptFileName(
            prefix = "receipt_",
            timestamp = "20261217_123045",
            sequenceIndex = 2
        )
        assertEquals("receipt_20261217_123045_01.jpg", name1)
        assertEquals("receipt_20261217_123045_02.jpg", name2)
    }

    @Test
    fun buildUniqueReceiptFileName_avoidsCollisionWhenFileAlreadyExists() {
        val existing = setOf("receipt_20261217_123045.jpg", "receipt_20261217_123045_01.jpg")
        val next = ReceiptImageProcessor.buildUniqueReceiptFileName(
            prefix = "receipt_",
            timestamp = "20261217_123045",
            sequenceIndex = null,
            exists = { it in existing }
        )
        assertEquals("receipt_20261217_123045_02.jpg", next)
    }
}
