package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Al-Anhar Journal", appName)
  }

  @Test
  fun `main activity launches and renders sign in screen`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("google_sign_in_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("auth_language_toggle").assertIsDisplayed()
    composeTestRule.onNodeWithTag("auth_copyright_footer")
      .performScrollTo()
      .assertIsDisplayed()
    composeTestRule.onNodeWithText("«حقوق الطبع والتنسيق محفوظة لدى الدكتور عمار القحوي»")
      .performScrollTo()
      .assertIsDisplayed()
  }
}
