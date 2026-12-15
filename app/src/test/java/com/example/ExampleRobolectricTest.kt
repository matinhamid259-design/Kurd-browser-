package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.adblock.AdBlockerEngine
import com.example.search.SearchEngine
import com.example.search.UrlResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("KURD Browser", appName)
  }

  @Test
  fun `url resolver routes queries to DuckDuckGo by default and keeps domains`() {
    val searchUrl = UrlResolver.resolveInput("kurdish history", SearchEngine.DUCKDUCKGO)
    assertTrue(searchUrl.startsWith("https://duckduckgo.com/?q="))
    val domainUrl = UrlResolver.resolveInput("wikipedia.org", SearchEngine.DUCKDUCKGO)
    assertEquals("https://wikipedia.org", domainUrl)
  }

  @Test
  fun `ad blocker blocks known third party ad hosts without blocking primary page`() {
    assertTrue(AdBlockerEngine.shouldBlock("https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js", "example.com"))
    assertFalse(AdBlockerEngine.shouldBlock("https://example.com/article.html", "example.com"))
  }
}
