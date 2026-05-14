package com.listenai.localparlor.core.tools

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantToolsTest {
  @Test
  fun lookupRequestContext_returnsShanghaiTimeForChineseQuestion() = runTest {
    val tools =
      AssistantTools(
        clock = Clock.fixed(Instant.parse("2026-05-14T06:30:00Z"), ZoneId.of("UTC")),
        weatherRepository = FakeWeatherRepository,
      )

    val context = tools.lookupRequestContext("现在上海几点")

    assertEquals("当前时间：2026-05-14 14:30:00 CST。", context)
  }

  @Test
  fun lookupRequestContext_returnsWeatherForChineseLocation() = runTest {
    val tools =
      AssistantTools(
        clock = Clock.fixed(Instant.parse("2026-05-14T06:30:00Z"), ZoneId.of("UTC")),
        weatherRepository = FakeWeatherRepository,
      )

    val context = tools.lookupRequestContext("北京天气怎么样？")

    assertTrue(context!!.contains("北京 当前天气：晴"))
  }

  @Test
  fun lookupRequestContext_ignoresGeneralConversation() = runTest {
    val tools =
      AssistantTools(
        clock = Clock.fixed(Instant.parse("2026-05-14T06:30:00Z"), ZoneId.of("UTC")),
        weatherRepository = FakeWeatherRepository,
      )

    assertNull(tools.lookupRequestContext("帮我看看这张图"))
  }

  private object FakeWeatherRepository : WeatherRepository {
    override suspend fun currentWeather(location: String): WeatherReport {
      return WeatherReport(
        place = location,
        weather = "晴",
        temperature = "23C",
        apparentTemperature = "24C",
        humidity = "56%",
        precipitation = "0mm",
        windSpeed = "7km/h",
      )
    }
  }
}
