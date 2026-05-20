package com.plcoding.foldio.upload.test

import com.plcoding.foldio.core.presentation.util.UiText
import org.jetbrains.compose.resources.StringResource
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Mirrors `auth/test/UiTextAssertions` for the upload feature. [UiText.Resource]
 * is a plain class (no structural equality), so these helpers compare the
 * underlying [StringResource] id instead of relying on `==` of UiText itself.
 */
fun assertResourceEquals(expected: StringResource, actual: UiText?) {
    assertNotNull(actual, "Expected UiText.Resource but was null")
    assertTrue(
        actual is UiText.Resource,
        "Expected UiText.Resource but was ${actual::class.simpleName}",
    )
    assertEquals(expected, actual.id)
}
