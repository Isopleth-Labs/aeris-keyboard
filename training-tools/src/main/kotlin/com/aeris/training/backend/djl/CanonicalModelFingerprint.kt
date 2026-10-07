package com.aeris.training.backend.djl

import ai.djl.nn.Parameter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Shared authority helper for computing canonical model parameter fingerprints.
 * Preserves the exact parameter ordering, dtype serialization, and little-endian byte representation
 * established in governed audits (SingleStepDeterminismAuditor, BranchBReproducibilityAuditor).
 */
object CanonicalModelFingerprint {

    fun compute(block: DjlAerisTransformerBlock): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val paramList = mutableListOf<Pair<String, Parameter>>()
        for (i in 0 until block.parameters.size()) {
            paramList.add(block.parameters.keyAt(i) to block.parameters.valueAt(i))
        }
        val sortedParams = paramList.sortedBy { it.first }

        for (p in sortedParams) {
            val nameBytes = p.first.toByteArray(Charsets.UTF_8)
            digest.update(nameBytes)

            val shape = p.second.array.shape.shape
            val bb = ByteBuffer.allocate(4 + shape.size * 8).order(ByteOrder.LITTLE_ENDIAN)
            bb.putInt(shape.size)
            for (s in shape) bb.putLong(s)
            digest.update(bb.array())

            val dtypeBytes = p.second.array.dataType.name.toByteArray(Charsets.UTF_8)
            digest.update(dtypeBytes)

            val floatVals = p.second.array.toFloatArray()
            val floatBb = ByteBuffer.allocate(floatVals.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (f in floatVals) floatBb.putFloat(f)
            digest.update(floatBb.array())
        }

        val hashBytes = digest.digest()
        val sb = StringBuilder()
        for (b in hashBytes) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }
}
