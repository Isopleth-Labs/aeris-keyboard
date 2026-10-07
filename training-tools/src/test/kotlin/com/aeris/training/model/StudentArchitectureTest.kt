package com.aeris.training.model

import org.junit.Assert.assertEquals
import org.junit.Test

class StudentArchitectureTest {

    @Test
    fun testStudentSInstantiatedParameterCount() {
        val studentS = StudentModelFactory.createStudentS()
        val totalParams = studentS.parameterCount()
        val breakdown = studentS.parameterBreakdown()

        println("Student S Total Instantiated Parameters: $totalParams")
        println("Student S Components count: ${breakdown.size}")

        // Assert exact invariant required by specification
        assertEquals(1_446_016L, totalParams)

        // Verify layer sums
        val embSum = studentS.srcEmbed.parameterCount() + studentS.tgtEmbed.parameterCount() +
                     studentS.posEncoder.parameterCount() + studentS.posDecoder.parameterCount()
        assertEquals(40_960L, embSum)

        val encSum = studentS.encoderLayers.sumOf { it.parameterCount() }
        assertEquals(594_816L, encSum)

        val decSum = studentS.decoderLayers.sumOf { it.parameterCount() }
        assertEquals(793_728L, decSum)

        val fcSum = studentS.fcOut.parameterCount()
        assertEquals(16_512L, fcSum)

        assertEquals(1_446_016L, embSum + encSum + decSum + fcSum)
    }

    @Test
    fun testStudentMInstantiatedParameterCount() {
        val studentM = StudentModelFactory.createStudentM()
        val totalParams = studentM.parameterCount()
        val breakdown = studentM.parameterBreakdown()

        println("Student M Total Instantiated Parameters: $totalParams")
        println("Student M Components count: ${breakdown.size}")

        // Assert exact invariant required by specification
        assertEquals(7_487_616L, totalParams)

        val embSum = studentM.srcEmbed.parameterCount() + studentM.tgtEmbed.parameterCount() +
                     studentM.posEncoder.parameterCount() + studentM.posDecoder.parameterCount()
        assertEquals(81_920L, embSum)

        val encSum = studentM.encoderLayers.sumOf { it.parameterCount() }
        assertEquals(3_159_040L, encSum)

        val decSum = studentM.decoderLayers.sumOf { it.parameterCount() }
        assertEquals(4_213_760L, decSum)

        val fcSum = studentM.fcOut.parameterCount()
        assertEquals(32_896L, fcSum)

        assertEquals(7_487_616L, embSum + encSum + decSum + fcSum)
    }
}
