package com.aeris.core.model.config

import com.aeris.core.model.layout.LayoutPresetId
import org.junit.Assert.assertEquals
import org.junit.Test

class HindiPresetMigrationTest {

    @Test
    fun testNewInstallDefaultsToHindiTransliteration() {
        val newInstallConfig = RuntimeKeyboardConfigStore.migrateConfig(
            existingConfig = null,
            isNewInstall = true
        )
        assertEquals(LayoutPresetId.HINDI_TRANSLITERATION, newInstallConfig.activeHindiPresetId)
    }

    @Test
    fun testExistingUserPersistedInScriptLayoutIsPreserved() {
        val inscriptUserConfig = RuntimeKeyboardConfig(
            activeHindiPresetId = LayoutPresetId.HINDI_ENHANCED_INSCRIPT
        )
        val migrated = RuntimeKeyboardConfigStore.migrateConfig(
            existingConfig = inscriptUserConfig,
            isNewInstall = false
        )
        assertEquals(
            "Existing InScript user must NOT be migrated to transliteration",
            LayoutPresetId.HINDI_ENHANCED_INSCRIPT,
            migrated.activeHindiPresetId
        )
    }

    @Test
    fun testExistingUserPersistedKrutiDevLayoutIsPreserved() {
        val krutiDevUserConfig = RuntimeKeyboardConfig(
            activeHindiPresetId = LayoutPresetId.HINDI_KRUTIDEV_UNICODE
        )
        val migrated = RuntimeKeyboardConfigStore.migrateConfig(
            existingConfig = krutiDevUserConfig,
            isNewInstall = false
        )
        assertEquals(
            "Existing KrutiDev user must NOT be migrated to transliteration",
            LayoutPresetId.HINDI_KRUTIDEV_UNICODE,
            migrated.activeHindiPresetId
        )
    }

    @Test
    fun testExistingUserPersistedRemingtonLayoutIsPreserved() {
        val remingtonUserConfig = RuntimeKeyboardConfig(
            activeHindiPresetId = LayoutPresetId.HINDI_REMINGTON
        )
        val migrated = RuntimeKeyboardConfigStore.migrateConfig(
            existingConfig = remingtonUserConfig,
            isNewInstall = false
        )
        assertEquals(
            "Existing Remington user must NOT be migrated to transliteration",
            LayoutPresetId.HINDI_REMINGTON,
            migrated.activeHindiPresetId
        )
    }

    @Test
    fun testExistingUserPersistedItransLayoutIsPreserved() {
        val itransUserConfig = RuntimeKeyboardConfig(
            activeHindiPresetId = LayoutPresetId.HINDI_PHONETIC_ITRANS
        )
        val migrated = RuntimeKeyboardConfigStore.migrateConfig(
            existingConfig = itransUserConfig,
            isNewInstall = false
        )
        assertEquals(
            "Existing ITRANS user must NOT be migrated to transliteration",
            LayoutPresetId.HINDI_PHONETIC_ITRANS,
            migrated.activeHindiPresetId
        )
    }
}
