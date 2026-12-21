package com.aeris.core.model.config

import org.junit.Assert.assertEquals
import org.junit.Test

class RuntimePersistenceTest {
    @Test
    fun settingsAreSavedWithoutAnImeAndReinitializationCannotRevertThem() {
        val store = RuntimeKeyboardConfigStore
        val initial = RuntimeKeyboardConfig(showNumberRow = false)
        var saved = store.serializeConfig(initial)
        val old = saved
        try {
            store.initializePersistence({ saved }, { saved = it })
            assertEquals(initial, store.config.value)
            store.setShowNumberRow(true)
            store.setShowCommaKey(false)
            store.initializePersistence({ old }, { error("second writer") })
            val expected = initial.copy(showNumberRow = true, showCommaKey = false)
            assertEquals(expected, store.config.value)
            assertEquals(expected, store.deserializeConfig(saved))
        } finally {
            store.resetToDefaults()
        }
    }
}
