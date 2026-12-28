package dev.neffly.gesturelauncher.search

import com.ezylang.evalex.Expression
import com.ezylang.evalex.config.ExpressionConfiguration
import com.ezylang.evalex.operators.OperatorIfc
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.Normalizer
import java.util.Locale

/**
 * Turns a search query into a calculation, when it is one.
 *
 * Evaluation itself is [EvalEx][Expression]'s job — precedence, parentheses, the function library
 * and the constants all come from there, over BigDecimal so that `0.1 + 0.2` answers `0.3`. What
 * lives here is the two things a launcher needs on top of an evaluator: deciding whether a query is
 * a sum at all, and reading percentages the way people write them.
 *
 * **Deciding.** This runs on every keystroke against text that is usually an app name, so a false
 * positive is worse than a missed sum: a "CALCULATOR" row on top of a search for a contact would be
 * noise on every screen. Four things must hold, cheapest first — a digit, an operator, no
 * identifier the evaluator doesn't recognise, and a numeric result. The undefined-identifier check
 * is what does most of the work, and it is deliberately delegated rather than reimplemented as a
 * whitelist here: `getUndefinedVariables` knows the function and constant tables, so "e-mail" and
 * "3-in-1" are rejected for naming things that aren't maths, while `sqrt(16)` and `pi*2` are not.
 *
 * **Percentages.** `%` means percent, as it does in Raycast and Spotlight, not the modulo the
 * evaluator would otherwise make of it. Three shapes are rewritten into plain arithmetic before
 * parsing; see [expandPercentages].
 *
 * **Input.** A sum counts whether it was typed on an English keyboard or a CJK one, which emits
 * fullwidth punctuation for the very characters arithmetic is made of; see [toAsciiMath]. It also
 * counts in words, which are easier to reach on a phone keyboard than symbols and are what a speech
 * recognizer may write; see [wordsToOperators].
 *
 * Not included: unit and currency conversion, and date arithmetic. Both need reference data this
 * app doesn't have and shouldn't fetch on a keystroke, so they are absent rather than approximated.
 * Time zones are the exception, and live in [TimeZones]: the platform's tz database is that data.
 */
object Calculator {

    /**
     * The formatted result of [query], or null when it isn't a calculation.
     *
     * Never throws: every failure mode — a syntax error, an unknown name, division by zero, a
     * result that isn't a number — means the same thing to the caller, which is "no calculator row".
     */
    fun evaluate(query: String): String? {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_LENGTH) return null
        // Has to happen before the checks below, or none of them can see the arithmetic in a sum
        // typed on a CJK keyboard — see [toAsciiMath].
        val math = wordsToOperators(toAsciiMath(trimmed))
        // A bare number is not a calculation — "12" is far more likely to be someone looking for an
        // app — so something has to be done to it. '(' counts, for `sqrt(16)` and friends.
        if (OPERATORS.none { it in math }) return null
        if (math.none { it.isDigit() }) return null

        return try {
            val expression = Expression(expandPercentages(groupNegativeExponents(math)), CONFIG)
            // Anything the evaluator can't name is a word, not a variable — this is the check that
            // keeps ordinary searches out of the calculator.
            if (expression.undefinedVariables.isNotEmpty()) return null
            val value = expression.evaluate()
            if (!value.isNumberValue) return null
            format(value.numberValue)
        } catch (e: Exception) {
            // Parse errors, unknown functions, division by zero and arithmetic overflow all land
            // here, and all mean "not a calculation" to the one caller. Deliberately broad: the
            // input is arbitrary text typed by a person, and the library's failure modes span both
            // its own exception types and plain java.lang.ArithmeticException.
            null
        }
    }

    /**
     * Folds the arithmetic a CJK keyboard produces onto the ASCII the evaluator reads.
     *
     * A pinyin keyboard in Chinese mode emits fullwidth punctuation, so `12*12` arrives as `12＊12`
     * (U+FF0A) and every sum typed without first switching to English input was silently not a sum
     * at all — the operator check below never matched. NFKC is the standard fold for that whole
     * block, fullwidth digits and the ideographic space included, and delegating to it rather than
     * writing a table means the mapping stays right for forms nobody here thought to list.
     *
     * The rest are added by hand because they have no compatibility decomposition: the
     * multiplication and division signs, the true minus, and the ideographic full stop — which is what the decimal
     * point key produces on that keyboard, so `3。5` has to read as `3.5`.
     *
     * None of this can turn an ordinary search into a false calculator row: a folded query still
     * has to clear the digit, operator and undefined-identifier gates in [evaluate], and CJK text
     * fails the last of those the same way "e-mail" does.
     */
    private fun toAsciiMath(query: String): String =
        // Superscript digits first: NFKC folds them into plain ones, and "3²+1" would read as 32+1.
        Normalizer.normalize(SUPERSCRIPT.replace(query) { "^" + it.value.map(SUPERSCRIPT_DIGITS::indexOf).joinToString("") }, Normalizer.Form.NFKC)
            .map { CJK_OPERATORS[it] ?: it }
            .joinToString("")

    /**
     * `12 times 3` -> `12 * 3`, and likewise for the other operations.
     *
     * An `x` is a multiplication sign too: it is how a speech recognizer writes "multiply". One
     * followed by "by" loses it, since "5 multiplied by 3" can be heard as "5 x by 3".
     *
     * A word at the very start is left alone, as there is nothing before it to operate on: read as
     * a sign, it would turn a search for the app "Plus 500" into a sum. Anywhere else, the words
     * around it still have to be arithmetic for [evaluate] to answer.
     */
    private fun wordsToOperators(expression: String): String {
        val symbols = OPERATOR_WORDS.fold(expression) { s, (word, symbol) -> word.replace(s, symbol) }
        return BY.replace(symbols, "")
    }

    /**
     * `2^-1` -> `2^(-1)`. [CONFIG] makes `^` bind tighter than a leading minus, so that `-2^2` is
     * `-4` as written on paper rather than `4` — and with that precedence the evaluator no longer
     * reads a minus straight after `^` as the exponent's sign, so the sign is bracketed onto it.
     */
    private fun groupNegativeExponents(expression: String): String =
        NEGATIVE_EXPONENT.replace(expression, "^(-$1)")

    /**
     * Rewrites the three ways people write a percentage into arithmetic the evaluator understands.
     *
     *  - `20% of 50`  -> `(20/100)*50`
     *  - `50 + 10%`   -> `(50)+((50)*10/100)`, and the same for `-`
     *  - `15%`        -> `(15/100)`
     *
     * The second is anchored to the end of the whole expression, which is both simpler and more
     * faithful than matching a pair of numbers anywhere: `1+2+10%` then adds 10% of `1+2`, the way
     * a person reading it would, rather than 10% of the `2` that happens to sit next to the sign.
     *
     * The cost of `%` meaning percent is that it no longer means modulo. That is the right trade
     * for a search bar — percentages of a number are asked for constantly and remainders almost
     * never — and it matches what the launchers this is modelled on do.
     */
    private fun expandPercentages(expression: String): String {
        var result = PERCENT_OF.replace(expression, "($1/100)*")
        result = PERCENT_ADJUST.replace(result) { match ->
            val (left, sign, percent) = match.destructured
            "($left)$sign(($left)*$percent/100)"
        }
        return PERCENT_BARE.replace(result, "($1/100)")
    }

    /**
     * A number as someone would write it down: grouped thousands, no trailing zeros, and the
     * separators of the reader's own locale.
     *
     * Rounding to [MAX_DECIMALS] is what stops `1/3` filling the row with the 34 digits the
     * evaluator's default precision produces. Beyond [SCIENTIFIC_ABOVE] it switches to exponent
     * form, because the alternative for something like `9^99` is a row of ninety-odd digits that
     * tells the reader nothing.
     */
    private fun format(value: BigDecimal): String {
        val abs = value.abs()
        // Below SCIENTIFIC_BELOW, rounding to MAX_DECIMALS leaves a misleading 0 or -0.
        val scientific = abs >= SCIENTIFIC_ABOVE || (value.signum() != 0 && abs < SCIENTIFIC_BELOW)
        val pattern = if (scientific) SCIENTIFIC_PATTERN else PLAIN_PATTERN
        val format = DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.getDefault()))
        format.roundingMode = RoundingMode.HALF_UP
        return format.format(value)
    }

    /** Guards against pasting an essay into the search box: past this, it is not a sum. */
    private const val MAX_LENGTH = 200

    private const val PRECISION = 34
    private const val MAX_DECIMALS = 10

    private val OPERATORS = charArrayOf('+', '-', '*', '/', '^', '%', '(')

    /** The arithmetic NFKC leaves alone — see [toAsciiMath]. */
    private val CJK_OPERATORS = mapOf('×' to '*', '✕' to '*', '✖' to '*', '÷' to '/', '−' to '-', '。' to '.')

    /** See [wordsToOperators]. */
    private val OPERATOR_WORDS = listOf(
        operatorWord("plus|add") to "+",
        operatorWord("minus|subtract") to "-",
        // Not the x of a hexadecimal number, which the evaluator reads itself: 0x10.
        operatorWord("""times|multiply|multiplied|(?<!^0)(?<![^\d.]0)x""") to "*",
        operatorWord("divide|divided") to "/",
        operatorWord("""to\s+the\s+power\s+of""") to "^",
        operatorWord("squared") to "^2",
        operatorWord("cubed") to "^3",
        operatorWord("""percent|per\s+cent""") to "%"
    )
    private val BY = Regex("""(?<=[*/])\s*by(?!\p{L})""", RegexOption.IGNORE_CASE)

    /** Any of [words] as a whole word, with something before it. Digits may touch it: `5x3`. */
    private fun operatorWord(words: String) = Regex("""(?<=\P{L})(?:$words)(?!\p{L})""", RegexOption.IGNORE_CASE)

    private val SCIENTIFIC_ABOVE = BigDecimal("1E15")
    private val SCIENTIFIC_BELOW = BigDecimal("1E-10")

    private const val SUPERSCRIPT_DIGITS = "⁰¹²³⁴⁵⁶⁷⁸⁹"
    private val SUPERSCRIPT = Regex("[$SUPERSCRIPT_DIGITS]+")
    // Built from MAX_DECIMALS rather than written out, so the two can't drift apart.
    private val PLAIN_PATTERN = "#,##0." + "#".repeat(MAX_DECIMALS)
    private val SCIENTIFIC_PATTERN = "0." + "#".repeat(MAX_DECIMALS) + "E0"

    private val NEGATIVE_EXPONENT = Regex("""\^\s*-\s*(\d+(?:\.\d+)?)""")
    private val PERCENT_OF = Regex("""(\d+(?:\.\d+)?)\s*%\s*of\s+""", RegexOption.IGNORE_CASE)
    // The left side has to end in an operand: in "5*-10%" the minus is the percent's sign, not an
    // adjustment of "5*".
    private val PERCENT_ADJUST = Regex("""^(.*[\d)])\s*([+\-])\s*(\d+(?:\.\d+)?)\s*%$""")
    private val PERCENT_BARE = Regex("""(\d+(?:\.\d+)?)\s*%""")

    /** Declared last because Kotlin initialises an object's properties in source order, and this
     *  one reads [PRECISION]. Enough precision that rounding to [MAX_DECIMALS] is never the
     *  evaluator's own rounding showing through. */
    private val CONFIG: ExpressionConfiguration = ExpressionConfiguration.builder()
        .mathContext(MathContext(PRECISION, RoundingMode.HALF_UP))
        // -2^2 is -4. The library's default reads it as (-2)^2.
        .powerOfPrecedence(OperatorIfc.OPERATOR_PRECEDENCE_POWER_HIGHER)
        .build()
}
