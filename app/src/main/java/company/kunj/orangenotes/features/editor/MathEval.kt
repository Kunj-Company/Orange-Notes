package company.kunj.orangenotes.features.editor

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Small, safe arithmetic evaluator for Math Results (spec §4.10): + - * / ^ %, parentheses, implicit multiplication,
 * a few functions and constants, and named variables. Never throws; returns null for anything it cannot solve.
 */
object MathEval {
    private class Fail : RuntimeException() { override fun fillInStackTrace(): Throwable = this }

    private class Value(val v: Double, val percent: Boolean = false)

    private class Parser(val s: String, val vars: Map<String, Double>) {
        var i = 0
        var depth = 0
        var callDepth = 0

        fun ws() { while (i < s.length && (s[i].isWhitespace() || s[i] == '\u00A0')) i++ }
        fun peek(): Char { ws(); return if (i < s.length) s[i] else '\u0000' }
        fun fail(): Nothing = throw Fail()

        fun parse(): Double {
            val r = expr().v
            ws()
            if (i != s.length) fail()
            if (r.isNaN() || r.isInfinite()) fail()
            return r
        }

        fun expr(): Value {
            if (++depth > 64) fail()
            var left = term()
            while (true) {
                val c = peek()
                if (c == '+' || c == '-' || c == '−' || c == '–') {
                    i++
                    val right = term()
                    val sign = if (c == '+') 1.0 else -1.0
                    // "100 + 10%" means 110, as on a pocket calculator.
                    left = if (right.percent && !left.percent) Value(left.v * (1 + sign * right.v)) else Value(left.v + sign * right.v)
                } else break
            }
            depth--
            return left
        }

        fun term(): Value {
            var left = unary()
            while (true) {
                val c = peek()
                when {
                    c == '*' || c == '×' || c == '·' -> { i++; left = Value(left.v * unary().v) }
                    c == '/' || c == '÷' -> { i++; val d = unary().v; if (d == 0.0) fail(); left = Value(left.v / d) }
                    c == '(' || c.isLetter() || c == '_' || c == '√' -> left = Value(left.v * unary().v) // implicit multiplication
                    else -> return left
                }
            }
        }

        fun unary(): Value {
            val c = peek()
            if (c == '-' || c == '−' || c == '–') { i++; val u = unary(); return Value(-u.v, u.percent) }
            if (c == '+') { i++; return unary() }
            return power()
        }

        fun power(): Value {
            val base = postfix()
            if (peek() == '^') { i++; val e = unary(); return Value(Math.pow(base.v, e.v)) }
            return base
        }

        fun postfix(): Value {
            var p = Value(primary())
            while (true) {
                val c = peek()
                if (c == '%') { i++; p = Value(p.v / 100.0, true) }
                else if (c == '!') { i++; p = Value(factorial(p.v)) }
                else return p
            }
        }

        fun factorial(d: Double): Double {
            if (d < 0 || d > 170 || d != Math.floor(d)) fail()
            var r = 1.0
            for (k in 2..d.toInt()) r *= k
            return r
        }

        fun primary(): Double {
            var c = peek()
            while (c == '$' || c == '€' || c == '£' || c == '₹' || c == '¥') { i++; c = peek() }
            if (c == '(') {
                i++
                val v = expr().v
                if (peek() != ')') fail()
                i++
                return v
            }
            if (c == '√') { i++; val v = unary().v; if (v < 0) fail(); return Math.sqrt(v) }
            if (c.isDigit() || c == '.') return number()
            if (c.isLetter() || c == '_') {
                val st = i
                while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_')) i++
                val name = s.substring(st, i).lowercase()
                if (peek() == '(' && name in functions) {
                    i++
                    callDepth++
                    val args = ArrayList<Double>()
                    if (peek() != ')') {
                        args += expr().v
                        while (peek() == ',' || peek() == ';') { i++; args += expr().v }
                    }
                    if (peek() != ')') fail()
                    i++
                    callDepth--
                    return call(name, args)
                }
                vars[name]?.let { return it }
                return when (name) { "pi", "π" -> Math.PI; "e" -> Math.E; else -> fail() }
            }
            fail()
        }

        fun number(): Double {
            val sb = StringBuilder()
            var seenDot = false
            while (i < s.length) {
                val ch = s[i]
                if (ch.isDigit()) sb.append(ch)
                else if (ch == '.' && !seenDot) { seenDot = true; sb.append(ch) }
                else if (ch == ',' && !seenDot && sb.isNotEmpty() && callDepth == 0 && isThousandsGroup(i)) { /* 1,000 */ }
                else break
                i++
            }
            if (sb.isEmpty() || sb.toString() == ".") fail()
            var v = sb.toString().toDoubleOrNull() ?: fail()
            // scientific notation: 1e3, 2.5E-4
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                var j = i + 1
                if (j < s.length && (s[j] == '+' || s[j] == '-')) j++
                val ds = j
                while (j < s.length && s[j].isDigit()) j++
                if (j > ds && (j == s.length || !(s[j].isLetterOrDigit()))) {
                    v = (sb.toString() + s.substring(i, j)).toDoubleOrNull() ?: fail()
                    i = j
                }
            }
            return v
        }

        /** A comma at [at] followed by exactly three digits and then a non-digit. */
        fun isThousandsGroup(at: Int): Boolean {
            if (at + 3 >= s.length) return false
            for (k in 1..3) if (!s[at + k].isDigit()) return false
            return at + 4 >= s.length || !s[at + 4].isDigit()
        }

        fun call(name: String, a: List<Double>): Double {
            fun one(): Double { if (a.size != 1) fail(); return a[0] }
            return when (name) {
                "sqrt" -> { val v = one(); if (v < 0) fail(); Math.sqrt(v) }
                "abs" -> abs(one())
                "sin" -> Math.sin(one()); "cos" -> Math.cos(one()); "tan" -> Math.tan(one())
                "ln" -> { val v = one(); if (v <= 0) fail(); Math.log(v) }
                "log" -> { val v = one(); if (v <= 0) fail(); Math.log10(v) }
                "exp" -> Math.exp(one())
                "round" -> Math.floor(one() + 0.5)
                "floor" -> Math.floor(one()); "ceil" -> Math.ceil(one())
                "min" -> { if (a.isEmpty()) fail(); a.min() }
                "max" -> { if (a.isEmpty()) fail(); a.max() }
                "sum" -> a.sum()
                "avg", "mean" -> { if (a.isEmpty()) fail(); a.sum() / a.size }
                else -> fail()
            }
        }
    }

    private val functions = setOf("sqrt", "abs", "sin", "cos", "tan", "ln", "log", "exp", "round", "floor", "ceil", "min", "max", "sum", "avg", "mean")

    fun evaluate(expression: String, vars: Map<String, Double> = emptyMap()): Double? {
        val e = expression.trim()
        if (e.isEmpty() || e.length > 500) return null
        return try { Parser(e, vars).parse() } catch (_: Fail) { null } catch (_: RuntimeException) { null }
    }

    fun format(v: Double): String {
        if (abs(v) < 1e15 && abs(v - Math.rint(v)) < 1e-9) return Math.rint(v).toLong().toString()
        if (abs(v) >= 1e15 || abs(v) < 1e-6) return v.toString()
        return BigDecimal(v).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    private val assignRegex = Regex("^\\s*([\\p{L}_][\\p{L}\\p{N}_]*)\\s*=\\s*(.+)$")

    /**
     * Results for a note. [lines] = (blockId, text) in document order. A line `name = expr` defines a variable;
     * a line ending in `=` gets a result (and `name = expr =` does both). Returns blockId -> formatted result.
     */
    fun results(lines: List<Pair<String, String>>): Map<String, String> {
        var out: LinkedHashMap<String, String>? = null
        var vars: HashMap<String, Double>? = null
        for ((id, raw) in lines) {
            if (raw.indexOf('=') < 0) continue
            val t = raw.trim()
            if (t.length < 2) continue
            if (t.endsWith("=")) {
                val body = t.dropLast(1).trim()
                if (body.isEmpty() || body.endsWith("=")) continue
                val m = if (body.indexOf('=') >= 0) assignRegex.find(body) else null
                val expr = m?.groupValues?.get(2) ?: body
                if (expr.indexOf('=') >= 0) continue
                val v = evaluate(expr, vars ?: emptyMap()) ?: continue
                if (m != null) (vars ?: HashMap<String, Double>().also { vars = it })[m.groupValues[1].lowercase()] = v
                (out ?: LinkedHashMap<String, String>().also { out = it })[id] = format(v)
            } else {
                val m = assignRegex.find(t) ?: continue
                val rhs = m.groupValues[2]
                if (rhs.indexOf('=') >= 0) continue
                val v = evaluate(rhs, vars ?: emptyMap()) ?: continue
                (vars ?: HashMap<String, Double>().also { vars = it })[m.groupValues[1].lowercase()] = v
            }
        }
        return out ?: emptyMap()
    }
}
