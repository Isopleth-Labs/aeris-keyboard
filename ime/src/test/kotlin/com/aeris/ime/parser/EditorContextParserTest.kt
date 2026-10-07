package com.aeris.ime.parser

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.ImeAction
import com.aeris.core.model.session.InputClass
import com.aeris.core.model.session.InputVariation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorContextParserTest {

    @Test
    fun testNullEditorInfoReturnsDefaults() {
        val context = EditorContextParser.parse(null)
        assertEquals(EditorLayoutMode.TEXT, context.layoutMode)
        assertEquals(InputClass.TEXT, context.inputClass)
        assertEquals(ImeAction.NONE, context.imeAction)
        assertFalse(context.isSensitive)
    }

    @Test
    fun testPhoneFieldDetection() {
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_PHONE
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        val context = EditorContextParser.parse(info)
        assertEquals(EditorLayoutMode.PHONE, context.layoutMode)
        assertEquals(InputClass.PHONE, context.inputClass)
        assertEquals(ImeAction.DONE, context.imeAction)
    }

    @Test
    fun testIntegerNumberDetection() {
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_NEXT
        }
        val context = EditorContextParser.parse(info)
        assertEquals(EditorLayoutMode.NUMBER, context.layoutMode)
        assertEquals(InputClass.NUMBER, context.inputClass)
        assertFalse(context.numericConfig.isDecimal)
        assertFalse(context.numericConfig.isSigned)
        assertEquals(ImeAction.NEXT, context.imeAction)
    }

    @Test
    fun testDecimalNumberDetection() {
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            imeOptions = EditorInfo.IME_ACTION_GO
        }
        val context = EditorContextParser.parse(info)
        assertEquals(EditorLayoutMode.NUMBER, context.layoutMode)
        assertTrue(context.numericConfig.isDecimal)
        assertFalse(context.numericConfig.isSigned)
        assertEquals(ImeAction.GO, context.imeAction)
    }

    @Test
    fun testSignedNumberDetection() {
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        val context = EditorContextParser.parse(info)
        assertEquals(EditorLayoutMode.NUMBER, context.layoutMode)
        assertFalse(context.numericConfig.isDecimal)
        assertTrue(context.numericConfig.isSigned)
        assertEquals(ImeAction.SEARCH, context.imeAction)
    }

    @Test
    fun testSignedAndDecimalNumberDetection() {
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            imeOptions = EditorInfo.IME_ACTION_SEND
        }
        val context = EditorContextParser.parse(info)
        assertEquals(EditorLayoutMode.NUMBER, context.layoutMode)
        assertTrue(context.numericConfig.isDecimal)
        assertTrue(context.numericConfig.isSigned)
        assertEquals(ImeAction.SEND, context.imeAction)
    }

    @Test
    fun testNumericPasswordDetection() {
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        val context = EditorContextParser.parse(info)
        assertEquals(EditorLayoutMode.NUMBER, context.layoutMode)
        assertEquals(InputVariation.PASSWORD, context.variation)
        assertTrue(context.isSensitive)
    }

    @Test
    fun testTextPasswordDetection() {
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val context = EditorContextParser.parse(info)
        assertEquals(EditorLayoutMode.PASSWORD, context.layoutMode)
        assertTrue(context.isSensitive)
    }

    @Test
    fun testEmailAndUriDetection() {
        val emailInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val emailContext = EditorContextParser.parse(emailInfo)
        assertEquals(EditorLayoutMode.EMAIL, emailContext.layoutMode)

        val uriInfo = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val uriContext = EditorContextParser.parse(uriInfo)
        assertEquals(EditorLayoutMode.URI, uriContext.layoutMode)
    }
}
