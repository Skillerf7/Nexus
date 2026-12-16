package com.nexus.lifecontext

import com.nexus.database.entity.ClothingItemEntity
import com.nexus.lifecontext.clothing.OutfitEngine
import com.nexus.lifecontext.clothing.WeatherNeed
import com.nexus.lifecontext.vision.ClothingSuggester
import com.nexus.lifecontext.vision.ColorNamer
import com.nexus.lifecontext.vision.ImageLabelResult
import com.nexus.lifecontext.vision.PixelStats
import com.nexus.lifecontext.vision.TextureLevel
import com.nexus.lifecontext.clothing.ClothingCategory
import com.nexus.lifecontext.weather.BriefingText
import com.nexus.lifecontext.weather.GeoPlace
import com.nexus.lifecontext.weather.OpenMeteoParser
import com.nexus.lifecontext.weather.WeatherSummarizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class LifeContextTest {

    // ---- Open-Meteo-Parser: Beispielantwort im Format der Open-Meteo-Dokumentation ----
    private fun forecastJson(): String {
        val times = (0 until 48).map { i ->
            val t = LocalDateTime.of(2026, 11, 28, 0, 0).plusHours(i.toLong())
            "\"" + t.toString().let { if (it.length == 13) "$it:00" else it } + "\""
        }
        fun arr(f: (Int) -> String) = (0 until 48).joinToString(",", "[", "]") { f(it) }
        return """{
          "current":{"time":"2026-11-28T10:00","temperature_2m":8.0,"apparent_temperature":5.0,"relative_humidity_2m":80,
                     "precipitation":0.0,"weather_code":3,"wind_speed_10m":14.0,"wind_direction_10m":225},
          "hourly":{"time":${times.joinToString(",", "[", "]")},
                    "temperature_2m":${arr { (6 + it % 12).toString() }},
                    "apparent_temperature":${arr { (3 + it % 12).toString() }},
                    "precipitation_probability":${arr { if (it == 5) "null" else "60" }},
                    "precipitation":${arr { "0.1" }},
                    "weather_code":${arr { "3" }},
                    "wind_speed_10m":${arr { "20" }}},
          "daily":{"time":["2026-11-28","2026-11-29"],"weather_code":[3,61],"temperature_2m_max":[11,9],
                   "temperature_2m_min":[5,4],"precipitation_sum":[0.4,3.0],"precipitation_probability_max":[40,80]}
        }"""
    }

    private val place = GeoPlace("Köln", "Deutschland", "Nordrhein-Westfalen", 50.9, 6.9)

    @Test fun parser_reads_current_hourly_and_daily() {
        val f = OpenMeteoParser.parseForecast(forecastJson(), place, 1L)
        assertEquals(8.0, f.current.temperatureC, 0.001)
        assertEquals(225, f.current.windDirectionDeg)
        assertEquals(48, f.hourly.size)
        assertNull(f.hourly[5].precipProbPct) // null bleibt null, wird nicht erfunden
        assertEquals(2, f.daily.size)
    }

    @Test fun parser_rejects_response_without_current_values() {
        val ex = runCatching { OpenMeteoParser.parseForecast("""{"hourly":{}}""", place, 1L) }.exceptionOrNull()
        assertNotNull(ex)
    }

    @Test fun geocoding_parser_handles_empty_result() {
        assertTrue(OpenMeteoParser.parseGeocoding("""{"generationtime_ms":0.5}""").isEmpty())
        val p = OpenMeteoParser.parseGeocoding("""{"results":[{"name":"Hamm","latitude":51.68,"longitude":7.82,"country":"Deutschland","admin1":"Nordrhein-Westfalen"}]}""")
        assertEquals("Hamm (Nordrhein-Westfalen, Deutschland)", p.single().displayName)
    }

    @Test fun summarizer_selects_tomorrow_window_and_never_invents() {
        val f = OpenMeteoParser.parseForecast(forecastJson(), place, 1L)
        val s = WeatherSummarizer.summarize(f, "morgen")!!
        assertEquals("morgen (6–22 Uhr)", s.windowLabel)
        assertEquals(17, s.hoursCovered)
        assertNull(WeatherSummarizer.summarize(f, "übermorgen")) // keine Daten -> null statt Schätzung
    }

    @Test fun formatted_text_names_source_and_warning_limits() {
        val f = OpenMeteoParser.parseForecast(forecastJson(), place, 1L)
        val text = WeatherSummarizer.format(f, WeatherSummarizer.summarize(f, ""), "")
        assertTrue(text.contains("Open-Meteo"))
        assertTrue(text.contains("keine amtlichen Warnungen"))
        assertTrue(text.contains("aus SW"))
    }

    @Test fun cached_data_is_labeled() {
        val f = OpenMeteoParser.parseForecast(forecastJson(), place, 0L, fromCache = true)
        assertTrue(WeatherSummarizer.format(f, null, "").contains("keine aktuelle Verbindung"))
    }

    @Test fun briefing_text_matches_requested_style() {
        val f = OpenMeteoParser.parseForecast(forecastJson(), place, 1L)
        val text = BriefingText.build(f, LocalDateTime.of(2026, 11, 28, 8, 0))
        assertTrue(text.startsWith("Guten Morgen. In Köln haben wir aktuell 8 Grad."))
        assertTrue(text.contains("Heute Nachmittag werden ungefähr"))
        assertTrue(text.contains("Es kann zeitweise regnen."))
    }

    // ---- Farben / Pixel ----
    @Test fun color_names() {
        assertEquals("schwarz", ColorNamer.name(10, 10, 10))
        assertEquals("weiß", ColorNamer.name(250, 250, 250))
        assertEquals("grau", ColorNamer.name(128, 128, 128))
        assertEquals("rot", ColorNamer.name(220, 30, 30))
        assertEquals("dunkelblau", ColorNamer.name(20, 30, 100))
        assertEquals("grün", ColorNamer.name(40, 180, 60))
        assertEquals("braun", ColorNamer.name(120, 75, 40))
    }

    @Test fun pixel_stats_find_dominant_color_and_texture() {
        val w = 20; val h = 20
        val blue = (0xFF shl 24) or (20 shl 16) or (30 shl 8) or 100
        val flat = PixelStats.analyze(IntArray(w * h) { blue }, w, h)
        assertEquals("dunkelblau", flat.colors.first().name)
        assertEquals(TextureLevel.SMOOTH, flat.texture)

        val checker = IntArray(w * h) { i -> if ((i % w + i / w) % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        assertEquals(TextureLevel.STRUCTURED, PixelStats.analyze(checker, w, h).texture)
    }

    @Test fun suggester_maps_labels_but_ignores_weak_ones() {
        val s = ClothingSuggester.suggest(listOf(ImageLabelResult("Jeans", 0.82f), ImageLabelResult("Textile", 0.9f)))!!
        assertEquals(ClothingCategory.PANTS, s.category)
        assertNull(ClothingSuggester.suggest(listOf(ImageLabelResult("Jeans", 0.2f))))
        assertNull(ClothingSuggester.suggest(listOf(ImageLabelResult("Cat", 0.99f))))
    }

    // ---- Outfit ----
    private fun item(id: Long, name: String, cat: ClothingCategory, warmth: Int = 0, wind: String = "UNKNOWN", water: String = "UNKNOWN") =
        ClothingItemEntity(id, name, cat.name, "", null, warmth, wind, water, "", 0, 0)

    private val wardrobe = listOf(
        item(1, "T-Shirt", ClothingCategory.TOP, 1),
        item(2, "Hoodie", ClothingCategory.SWEATER, 3),
        item(3, "Regenjacke", ClothingCategory.JACKET, 3, wind = "YES", water = "YES"),
        item(4, "Daunenjacke", ClothingCategory.JACKET, 5, wind = "YES", water = "NO"),
        item(5, "Jeans", ClothingCategory.PANTS, 2),
        item(6, "Sneaker", ClothingCategory.SHOES, 2, water = "NO"),
        item(7, "Stiefel", ClothingCategory.SHOES, 3, water = "YES")
    )

    @Test fun cold_rainy_windy_prefers_waterproof_layers_and_boots() {
        val need = WeatherNeed(1.0, 5.0, 35.0, 80, 3.0)
        val best = OutfitEngine.recommend(wardrobe, need).suggestions.first()
        val names = best.items.map { it.name }
        assertTrue(names.toString(), "Regenjacke" in names)
        assertTrue("Stiefel" in names)
    }

    @Test fun warm_dry_day_needs_no_jacket() {
        val need = WeatherNeed(24.0, 29.0, 8.0, 5, 0.0)
        val names = OutfitEngine.recommend(wardrobe, need).suggestions.first().items.map { it.name }
        assertTrue("T-Shirt" in names)
        assertTrue("Daunenjacke" !in names && "Hoodie" !in names)
    }

    @Test fun unknown_properties_are_reported_as_uncertainty() {
        val unknown = listOf(item(1, "Shirt", ClothingCategory.TOP), item(2, "Hose", ClothingCategory.PANTS), item(3, "Schuh", ClothingCategory.SHOES))
        val r = OutfitEngine.recommend(unknown, WeatherNeed(10.0, 14.0, 10.0, 10, 0.0))
        assertTrue(r.suggestions.first().uncertainties.any { it.contains("unbekannt") })
    }

    @Test fun empty_or_incomplete_wardrobe_is_reported() {
        assertTrue(OutfitEngine.recommend(emptyList(), WeatherNeed(5.0, 8.0, 5.0, 0, 0.0)).missing.isNotEmpty())
        val onlyShirt = OutfitEngine.recommend(listOf(item(1, "Shirt", ClothingCategory.TOP, 1)), WeatherNeed(5.0, 8.0, 5.0, 0, 0.0))
        assertTrue("Hose" in onlyShirt.missing && "Schuhe" in onlyShirt.missing)
    }
}
