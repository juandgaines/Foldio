package com.plcoding.foldio.auth.test

import com.plcoding.foldio.core.presentation.util.UiText
import org.jetbrains.compose.resources.StringResource
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * [UiText.Resource] is a plain class (not a data class) so it does not have structural
 * equality. These helpers let tests assert resource identity without relying on
 * reference equality of StringResource singletons.
 */
fun assertResourceEquals(expected: StringResource, actual: UiText?) {
    assertNotNull(actual, "Expected UiText.Resource but was null")
    assertTrue(
        actual is UiText.Resource,
        "Expected UiText.Resource but was ${actual::class.simpleName}",
    )
    assertEquals(expected, actual.id)
}

fun assertDynamicEquals(expected: String, actual: UiText?) {
    assertNotNull(actual, "Expected UiText.DynamicString but was null")
    if (actual !is UiText.DynamicString) {
        fail("Expected UiText.DynamicString but was ${actual::class.simpleName}")
    }
    assertEquals(expected, actual.value)
}
