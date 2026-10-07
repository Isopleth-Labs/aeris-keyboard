package com.aeris.transliteration.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DjlAerisTransformerBlockCoreTest {

    @Test
    fun testM75ParameterCount() {
        val block = DjlAerisTransformerBlock(TransformerConfig.STUDENT_M75_BASELINE)
        assertEquals(126, block.parameters.size())
        assertEquals(7487616L, block.countTrainableParameters())
    }

    @Test
    fun testStudentSParameterCount() {
        val block = DjlAerisTransformerBlock(TransformerConfig.STUDENT_S)
        assertEquals(96, block.parameters.size())
        assertEquals(1446016L, block.countTrainableParameters())
    }
}
