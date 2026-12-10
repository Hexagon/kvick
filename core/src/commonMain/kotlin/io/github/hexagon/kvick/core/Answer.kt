package io.github.hexagon.kvick.core

import kotlin.math.PI
import kotlin.math.E
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Answers shown right in the list, without opening anything: arithmetic (`23*1.25`, `= 2^10`, `15% of 80`) and units
 * (`72f c`, `5 km to mi`, `3 cups`). Enter copies the answer. Everything is computed on the device; no currencies,
 * since rates need the network.
 */
object Answer {
    fun candidates(text: String): List<Candidate> = conversions(text) + listOfNotNull(calculation(text))

    // ---- Arithmetic -------------------------------------------------------------------------------------------

    private fun calculation(text: String): Candidate? {
        val explicit = text.startsWith("=")
        val expr = text.removePrefix("=").trim()
        if (expr.isEmpty()) return null
        if (!explicit && !looksLikeMath(expr)) return null
        val value = Calc.eval(expr) ?: return null
        if (!value.isFinite()) return null
        val shown = format(value)
        return Candidate("= $shown", "$expr · Enter copies", Target.Copy(shown), if (explicit) 99.0 else 97.0, Candidate.Source.COMMAND)
    }

    /** Typed without `=`: an operator between numbers, or a function call; not a phone number or a date. */
    private fun looksLikeMath(expr: String): Boolean {
        if (PHONE.matches(expr) || DATE.matches(expr)) return false
        val hasOperator = OPERATOR.containsMatchIn(expr)
        val hasCall = Calc.functions.keys.any { expr.lowercase().contains("$it(") }
        return (hasOperator || hasCall) && expr.any { it.isDigit() }
    }

    private val OPERATOR = Regex("[\\d)%.,]\\s*([-+*/×÷^x]|of)\\s*[-\\d(.a-z]|[\\d)]\\s*%\\s*(of\\b|$)")
    private val PHONE = Regex("^\\+?[0-9][0-9 -]{5,}$")
    private val DATE = Regex("^\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{1,4}$|^\\d{4}-\\d{1,2}$")

    /** A small recursive-descent calculator: + − × ÷ ^, parentheses, `%`, `x of y`, constants and functions. */
    object Calc {
        val functions: Map<String, (Double) -> Double> = mapOf(
            "sqrt" to ::sqrt, "sin" to ::sin, "cos" to ::cos, "tan" to ::tan,
            "ln" to ::ln, "log" to ::log10, "abs" to ::abs, "round" to { x -> round(x) },
            "floor" to ::floor, "ceil" to ::ceil,
        )
        private val constants = mapOf("pi" to PI, "π" to PI, "e" to E)

        fun eval(expr: String): Double? = try {
            Parser(normalize(expr)).run { val v = sum(); if (pos != s.length) null else v }
        } catch (_: IllegalArgumentException) {
            null
        }

        /** `,` is a decimal point (`1,5`), `x` between numbers is times, `**` is a power, spaces go. */
        private fun normalize(expr: String) = expr.lowercase()
            .replace("**", "^").replace('×', '*').replace('÷', '/').replace('−', '-')
            .replace(Regex("(?<=[\\d)])\\s*x\\s*(?=[\\d(])"), "*")
            .replace(Regex("(\\d),(\\d)"), "$1.$2")
            .replace(Regex("\\s+"), " ").trim()

        private class Parser(val s: String) {
            var pos = 0

            private fun skip() { while (pos < s.length && s[pos] == ' ') pos++ }
            private fun peek(): Char? { skip(); return s.getOrNull(pos) }
            private fun eat(c: Char): Boolean = if (peek() == c) { pos++; true } else false
            private fun eatWord(w: String): Boolean {
                skip()
                if (!s.startsWith(w, pos)) return false
                val after = s.getOrNull(pos + w.length)
                if (after != null && after.isLetter()) return false
                pos += w.length
                return true
            }

            fun sum(): Double {
                var v = product()
                while (true) {
                    v = when {
                        eat('+') -> v + percentOf(v, product())
                        eat('-') -> v - percentOf(v, product())
                        else -> return v
                    }
                }
            }

            /** `200 + 10%` is 220, as on a pocket calculator: a bare percentage after + or − is of the left side. */
            private var lastWasPercent = false
            private fun percentOf(left: Double, right: Double) = if (lastWasPercent) left * right else right

            fun product(): Double {
                var v = power()
                while (true) {
                    v = when {
                        eat('*') -> v * power()
                        eat('/') -> v / power()
                        eatWord("of") -> v * power()
                        else -> return v
                    }
                    lastWasPercent = false
                }
            }

            fun power(): Double {
                val base = unary()
                return if (eat('^')) { lastWasPercent = false; base.pow(power()) } else base
            }

            fun unary(): Double = when {
                eat('-') -> -unary()
                eat('+') -> unary()
                else -> postfix()
            }

            fun postfix(): Double {
                var v = atom()
                lastWasPercent = false
                if (eat('%')) { v /= 100; lastWasPercent = true }
                return v
            }

            fun atom(): Double {
                if (eat('(')) {
                    val v = sum()
                    require(eat(')'))
                    return v
                }
                skip()
                val start = pos
                if (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) {
                    while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                    if (pos < s.length && s[pos] == 'e' && s.getOrNull(pos + 1)?.let { it.isDigit() || it == '-' } == true) {
                        pos += 2
                        while (pos < s.length && s[pos].isDigit()) pos++
                    }
                    return s.substring(start, pos).toDoubleOrNull() ?: throw IllegalArgumentException()
                }
                while (pos < s.length && (s[pos].isLetter())) pos++
                val name = s.substring(start, pos)
                functions[name]?.let { f ->
                    require(eat('('))
                    val v = sum()
                    require(eat(')'))
                    return f(v)
                }
                return constants[name] ?: throw IllegalArgumentException(name)
            }
        }
    }

    // ---- Units ------------------------------------------------------------------------------------------------

    private class Unit(val kind: String, val symbol: String, val factor: Double, val names: List<String>, val partner: String? = null)

    private const val LENGTH = "length"
    private const val MASS = "mass"
    private const val VOLUME = "volume"
    private const val TEMP = "temperature"
    private const val SPEED = "speed"
    private const val AREA = "area"
    private const val DATA = "data"
    private const val TIME = "time"
    private const val ENERGY = "energy"

    private val units = listOf(
        Unit(LENGTH, "mm", 0.001, listOf("mm", "millimeter", "millimeters", "millimetre", "millimetres"), "in"),
        Unit(LENGTH, "cm", 0.01, listOf("cm", "centimeter", "centimeters", "centimetre", "centimetres"), "in"),
        Unit(LENGTH, "m", 1.0, listOf("m", "meter", "meters", "metre", "metres"), "ft"),
        Unit(LENGTH, "km", 1000.0, listOf("km", "kilometer", "kilometers", "kilometre", "kilometres"), "mi"),
        Unit(LENGTH, "in", 0.0254, listOf("in", "inch", "inches", "\""), "cm"),
        Unit(LENGTH, "ft", 0.3048, listOf("ft", "foot", "feet", "'"), "m"),
        Unit(LENGTH, "yd", 0.9144, listOf("yd", "yard", "yards"), "m"),
        Unit(LENGTH, "mi", 1609.344, listOf("mi", "mile", "miles"), "km"),
        Unit(LENGTH, "nmi", 1852.0, listOf("nmi", "nm", "nautical mile", "nautical miles"), "km"),
        Unit(MASS, "mg", 1e-6, listOf("mg", "milligram", "milligrams")),
        Unit(MASS, "g", 0.001, listOf("g", "gram", "grams", "gramme", "grammes"), "oz"),
        Unit(MASS, "kg", 1.0, listOf("kg", "kilo", "kilos", "kilogram", "kilograms"), "lb"),
        Unit(MASS, "t", 1000.0, listOf("t", "tonne", "tonnes", "ton", "tons")),
        Unit(MASS, "oz", 0.028349523125, listOf("oz", "ounce", "ounces"), "g"),
        Unit(MASS, "lb", 0.45359237, listOf("lb", "lbs", "pound", "pounds"), "kg"),
        Unit(MASS, "st", 6.35029318, listOf("st", "stone", "stones"), "kg"),
        Unit(VOLUME, "ml", 0.001, listOf("ml", "milliliter", "milliliters", "millilitre", "millilitres"), "fl oz"),
        Unit(VOLUME, "cl", 0.01, listOf("cl", "centiliter", "centiliters"), "fl oz"),
        Unit(VOLUME, "dl", 0.1, listOf("dl", "deciliter", "deciliters"), "cup"),
        Unit(VOLUME, "l", 1.0, listOf("l", "liter", "liters", "litre", "litres"), "gal"),
        Unit(VOLUME, "tsp", 0.00492892159375, listOf("tsp", "teaspoon", "teaspoons"), "ml"),
        Unit(VOLUME, "tbsp", 0.01478676478125, listOf("tbsp", "tablespoon", "tablespoons"), "ml"),
        Unit(VOLUME, "fl oz", 0.0295735295625, listOf("floz", "fl oz", "fluid ounce", "fluid ounces"), "ml"),
        Unit(VOLUME, "cup", 0.2365882365, listOf("cup", "cups"), "dl"),
        Unit(VOLUME, "pt", 0.473176473, listOf("pt", "pint", "pints"), "l"),
        Unit(VOLUME, "qt", 0.946352946, listOf("qt", "quart", "quarts"), "l"),
        Unit(VOLUME, "gal", 3.785411784, listOf("gal", "gallon", "gallons"), "l"),
        Unit(TEMP, "°C", 1.0, listOf("c", "°c", "celsius", "degc"), "°F"),
        Unit(TEMP, "°F", 1.0, listOf("f", "°f", "fahrenheit", "degf"), "°C"),
        Unit(TEMP, "K", 1.0, listOf("k", "kelvin")),
        Unit(SPEED, "km/h", 1 / 3.6, listOf("km/h", "kmh", "kph", "kmph"), "mph"),
        Unit(SPEED, "m/s", 1.0, listOf("m/s", "mps"), "km/h"),
        Unit(SPEED, "mph", 0.44704, listOf("mph"), "km/h"),
        Unit(SPEED, "kn", 0.514444444, listOf("kn", "kt", "knot", "knots"), "km/h"),
        Unit(AREA, "m²", 1.0, listOf("m2", "m²", "sqm", "square meter", "square meters"), "ft²"),
        Unit(AREA, "km²", 1e6, listOf("km2", "km²"), "mi²"),
        Unit(AREA, "ft²", 0.09290304, listOf("ft2", "ft²", "sqft", "square foot", "square feet"), "m²"),
        Unit(AREA, "mi²", 2589988.110336, listOf("mi2", "mi²"), "km²"),
        Unit(AREA, "ha", 10000.0, listOf("ha", "hectare", "hectares"), "acre"),
        Unit(AREA, "acre", 4046.8564224, listOf("acre", "acres", "ac"), "ha"),
        Unit(DATA, "B", 1.0, listOf("b", "byte", "bytes")),
        Unit(DATA, "kB", 1e3, listOf("kb", "kilobyte", "kilobytes"), "KiB"),
        Unit(DATA, "MB", 1e6, listOf("mb", "megabyte", "megabytes"), "MiB"),
        Unit(DATA, "GB", 1e9, listOf("gb", "gigabyte", "gigabytes"), "GiB"),
        Unit(DATA, "TB", 1e12, listOf("tb", "terabyte", "terabytes"), "TiB"),
        Unit(DATA, "KiB", 1024.0, listOf("kib"), "kB"),
        Unit(DATA, "MiB", 1024.0 * 1024, listOf("mib"), "MB"),
        Unit(DATA, "GiB", 1024.0 * 1024 * 1024, listOf("gib"), "GB"),
        Unit(DATA, "TiB", 1024.0 * 1024 * 1024 * 1024, listOf("tib"), "TB"),
        Unit(TIME, "s", 1.0, listOf("s", "sec", "secs", "second", "seconds")),
        Unit(TIME, "min", 60.0, listOf("min", "mins", "minute", "minutes")),
        Unit(TIME, "h", 3600.0, listOf("h", "hr", "hrs", "hour", "hours"), "min"),
        Unit(TIME, "d", 86400.0, listOf("d", "day", "days"), "h"),
        Unit(TIME, "wk", 604800.0, listOf("wk", "week", "weeks"), "d"),
        Unit(TIME, "yr", 31557600.0, listOf("yr", "year", "years"), "d"),
        Unit(ENERGY, "kcal", 4184.0, listOf("kcal", "cal", "calorie", "calories"), "kJ"),
        Unit(ENERGY, "kJ", 1000.0, listOf("kj", "kilojoule", "kilojoules"), "kcal"),
        Unit(ENERGY, "kWh", 3.6e6, listOf("kwh"), "MJ"),
        Unit(ENERGY, "MJ", 1e6, listOf("mj"), "kWh"),
    )

    private val byName: Map<String, Unit> = units.flatMap { u -> u.names.map { it to u } }.toMap()
    private val bySymbol: Map<String, Unit> = units.associateBy { it.symbol }

    private val AMOUNT = Regex("^(-?[0-9]+(?:[.,][0-9]+)?)\\s*(\\S.*)$")
    private val CONNECTORS = setOf("to", "in", "into", "as", "i", "till", "=", "->", "→")

    /** `72f c`, `5 km to mi`, `100 kmh mph`; a unit alone (`3 cups`) converts to its usual counterpart. */
    private fun conversions(text: String): List<Candidate> {
        val t = text.lowercase().trim().replace(Regex("\\s+"), " ")
        val m = AMOUNT.matchEntire(t) ?: return emptyList()
        val amount = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return emptyList()
        val (from, to) = units(m.groupValues[2]) ?: return emptyList()
        val targets = if (to != null) listOf(to) else listOfNotNull(from.partner?.let { bySymbol[it] })
        return targets.filter { it.kind == from.kind && it !== from }.map { target ->
            val shown = "${format(convert(amount, from, target))} ${target.symbol}"
            Candidate(
                shown,
                "${format(amount)} ${from.symbol} · Enter copies",
                Target.Copy(shown),
                // A unit alone ranks below rules and history: "5 m" may be something else.
                if (to != null) 97.0 else 55.0,
                Candidate.Source.COMMAND,
            )
        }
    }

    /** "km to mi" → km, mi; "fl oz" → fl oz, null. Names may have spaces, so every split is tried. */
    private fun units(tail: String): Pair<Unit, Unit?>? {
        val words = tail.trim().split(' ')
        for (i in words.size downTo 1) {
            val a = byName[words.take(i).joinToString(" ")] ?: continue
            if (i == words.size) return a to null
            var rest = words.drop(i)
            if (rest.size > 1 && rest.first() in CONNECTORS) rest = rest.drop(1)
            val b = byName[rest.joinToString(" ")] ?: continue
            return a to b
        }
        return null
    }

    private fun convert(amount: Double, from: Unit, to: Unit): Double {
        if (from.kind != TEMP) return amount * from.factor / to.factor
        val celsius = when (from.symbol) {
            "°F" -> (amount - 32) * 5 / 9
            "K" -> amount - 273.15
            else -> amount
        }
        return when (to.symbol) {
            "°F" -> celsius * 9 / 5 + 32
            "K" -> celsius + 273.15
            else -> celsius
        }
    }

    // ---- Numbers ----------------------------------------------------------------------------------------------

    /** Up to 10 significant digits, no trailing zeros, the same on every platform: `28.75`, `0.333333333`, `1e-12`. */
    fun format(x: Double): String {
        if (x == 0.0) return "0"
        if (abs(x) < 1e15 && x == floor(x)) return x.toLong().toString()
        val digits = 10 - ceil(log10(abs(x))).toInt()
        val scale = 10.0.pow(digits)
        val r = if (digits in -300..300) round(x * scale) / scale else x
        if (abs(r) < 1e15 && r == floor(r)) return r.toLong().toString()
        val s = r.toString().replace('E', 'e').replace(".0e", "e").replace("e+", "e")
        return s
    }
}
