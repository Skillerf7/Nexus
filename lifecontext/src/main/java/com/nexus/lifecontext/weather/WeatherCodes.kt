package com.nexus.lifecontext.weather

/** WMO-Wettercodes (wie von Open-Meteo geliefert) als deutscher Text. Unbekannte Codes werden als solche benannt. */
object WeatherCodes {

    fun describe(code: Int): String = when (code) {
        0 -> "klar"
        1 -> "überwiegend klar"
        2 -> "teils bewölkt"
        3 -> "bedeckt"
        45, 48 -> "Nebel"
        51 -> "leichter Nieselregen"
        53 -> "Nieselregen"
        55 -> "starker Nieselregen"
        56, 57 -> "gefrierender Nieselregen"
        61 -> "leichter Regen"
        63 -> "Regen"
        65 -> "starker Regen"
        66, 67 -> "gefrierender Regen"
        71 -> "leichter Schneefall"
        73 -> "Schneefall"
        75 -> "starker Schneefall"
        77 -> "Schneegriesel"
        80 -> "leichte Regenschauer"
        81 -> "Regenschauer"
        82 -> "heftige Regenschauer"
        85, 86 -> "Schneeschauer"
        95 -> "Gewitter"
        96, 99 -> "Gewitter mit Hagel"
        else -> "Wettercode $code"
    }

    /** Himmelsrichtung, aus der der Wind weht (8 Sektoren). */
    fun windDirection(degrees: Int): String {
        val names = listOf("N", "NO", "O", "SO", "S", "SW", "W", "NW")
        val index = (((degrees % 360) + 360) % 360 + 22) / 45 % 8
        return names[index]
    }
}
