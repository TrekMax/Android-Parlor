package com.listenai.localparlor.core.tools

import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class WeatherReport(
  val place: String,
  val weather: String,
  val temperature: String,
  val apparentTemperature: String,
  val humidity: String,
  val precipitation: String,
  val windSpeed: String,
)

interface WeatherRepository {
  suspend fun currentWeather(location: String): WeatherReport
}

class AssistantTools(
  private val clock: Clock = Clock.systemDefaultZone(),
  private val weatherRepository: WeatherRepository = OpenMeteoWeatherRepository(),
  private val defaultWeatherLocation: String? = null,
) {
  suspend fun lookupRequestContext(transcription: String?): String? {
    val text = transcription?.trim().orEmpty()
    if (text.isBlank()) return null

    return when {
      isWeatherRequest(text) -> weatherContext(extractWeatherLocation(text))
      isTimeRequest(text) -> timeContext(extractZoneId(text))
      else -> null
    }
  }

  private fun timeContext(zoneId: ZoneId): String {
    val now = clock.instant().atZone(zoneId)
    val formatted = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z").format(now)
    return "当前时间：$formatted。"
  }

  private suspend fun weatherContext(location: String?): String {
    val resolvedLocation = location?.takeIf { it.isNotBlank() } ?: defaultWeatherLocation
    if (resolvedLocation.isNullOrBlank()) {
      return "请先告诉我城市或地点，例如：上海天气怎么样？"
    }

    val report = weatherRepository.currentWeather(resolvedLocation)
    return buildString {
      append("${report.place} 当前天气：${report.weather}，")
      append("气温 ${report.temperature}，")
      append("体感 ${report.apparentTemperature}，")
      append("湿度 ${report.humidity}，")
      append("降水 ${report.precipitation}，")
      append("风速 ${report.windSpeed}。")
    }
  }

  private fun isWeatherRequest(text: String): Boolean {
    val lowered = text.lowercase()
    return "天气" in text || "weather" in lowered
  }

  private fun isTimeRequest(text: String): Boolean {
    val lowered = text.lowercase()
    return listOf("几点", "时间", "日期", "今天几号").any { it in text } ||
      listOf("what time", "current time", "date today", "today's date").any { it in lowered }
  }

  private fun extractZoneId(text: String): ZoneId {
    return when {
      listOf("上海", "北京", "中国").any { it in text } -> ZoneId.of("Asia/Shanghai")
      "东京" in text || "日本" in text -> ZoneId.of("Asia/Tokyo")
      "纽约" in text -> ZoneId.of("America/New_York")
      "洛杉矶" in text -> ZoneId.of("America/Los_Angeles")
      else -> clock.zone
    }
  }

  private fun extractWeatherLocation(text: String): String? {
    val cleaned = text.trim(' ', '\t', '\r', '\n', '。', '！', '？', '!', '?')
    val lowered = cleaned.lowercase()
    Regex("""weather\s+(?:in|for|at)\s+([a-zA-Z][a-zA-Z\s.-]{1,40})""")
      .find(lowered)
      ?.let { return it.groupValues[1].trim(' ', '.', '?') }

    if ("天气" !in cleaned) return defaultWeatherLocation

    var prefix = cleaned.substringBefore("天气")
    listOf("请问", "帮我查一下", "查一下", "看一下", "现在", "当前", "今天", "明天", "的")
      .forEach { prefix = prefix.replace(it, "") }
    return prefix.trim(' ', '，', ',').ifBlank { defaultWeatherLocation }
  }
}

class OpenMeteoWeatherRepository(
  private val json: Json = Json { ignoreUnknownKeys = true },
) : WeatherRepository {
  override suspend fun currentWeather(location: String): WeatherReport =
    withContext(Dispatchers.IO) {
      val place = geocode(location) ?: error("没有找到地点：$location。请换一个更明确的城市名。")
      val weather = fetchWeather(place.latitude, place.longitude)
      val current = weather.current
      val units = weather.currentUnits
      WeatherReport(
        place = listOfNotNull(place.country, place.admin1, place.name).joinToString("，"),
        weather = WEATHER_CODE_TEXT[current.weatherCode] ?: "天气代码 ${current.weatherCode}",
        temperature = "${current.temperature}${units.temperature}",
        apparentTemperature = "${current.apparentTemperature}${units.temperature}",
        humidity = "${current.relativeHumidity}${units.humidity}",
        precipitation = "${current.precipitation}${units.precipitation}",
        windSpeed = "${current.windSpeed}${units.windSpeed}",
      )
    }

  private fun geocode(location: String): Place? {
    val encoded = URLEncoder.encode(location, StandardCharsets.UTF_8.name())
    val data =
      get(
        "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=zh&format=json"
      )
    return json.decodeFromString(GeocodeResponse.serializer(), data).results.firstOrNull()
  }

  private fun fetchWeather(latitude: Double, longitude: Double): WeatherResponse {
    val currentFields =
      listOf(
          "temperature_2m",
          "relative_humidity_2m",
          "apparent_temperature",
          "precipitation",
          "weather_code",
          "wind_speed_10m",
        )
        .joinToString(",")
    val data =
      get(
        "https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=$currentFields&timezone=auto&forecast_days=1"
      )
    return json.decodeFromString(WeatherResponse.serializer(), data)
  }

  private fun get(url: String): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.requestMethod = "GET"
    connection.connectTimeout = 8_000
    connection.readTimeout = 8_000
    return try {
      if (connection.responseCode !in 200..299) {
        error("HTTP ${connection.responseCode}")
      }
      connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
      connection.disconnect()
    }
  }
}

private val WEATHER_CODE_TEXT =
  mapOf(
    0 to "晴",
    1 to "大致晴朗",
    2 to "局部多云",
    3 to "阴",
    45 to "雾",
    48 to "雾凇",
    51 to "小毛毛雨",
    53 to "中等毛毛雨",
    55 to "大毛毛雨",
    61 to "小雨",
    63 to "中雨",
    65 to "大雨",
    71 to "小雪",
    73 to "中雪",
    75 to "大雪",
    80 to "小阵雨",
    81 to "中等阵雨",
    82 to "强阵雨",
    95 to "雷暴",
  )

@Serializable private data class GeocodeResponse(val results: List<Place> = emptyList())

@Serializable
private data class Place(
  val name: String,
  val latitude: Double,
  val longitude: Double,
  val country: String? = null,
  val admin1: String? = null,
)

@Serializable
private data class WeatherResponse(
  val current: CurrentWeather,
  @SerialName("current_units") val currentUnits: CurrentUnits,
)

@Serializable
private data class CurrentWeather(
  @SerialName("temperature_2m") val temperature: Double,
  @SerialName("relative_humidity_2m") val relativeHumidity: Int,
  @SerialName("apparent_temperature") val apparentTemperature: Double,
  val precipitation: Double,
  @SerialName("weather_code") val weatherCode: Int,
  @SerialName("wind_speed_10m") val windSpeed: Double,
)

@Serializable
private data class CurrentUnits(
  @SerialName("temperature_2m") val temperature: String = "C",
  @SerialName("relative_humidity_2m") val humidity: String = "%",
  val precipitation: String = "mm",
  @SerialName("wind_speed_10m") val windSpeed: String = "km/h",
)
