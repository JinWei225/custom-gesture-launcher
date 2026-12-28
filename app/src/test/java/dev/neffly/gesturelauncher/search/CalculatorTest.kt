package dev.neffly.gesturelauncher.search

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.Locale

/**
 * The two halves of [Calculator] are tested separately on purpose: that it computes the right
 * answer, and — at least as important for a search bar — that it stays quiet for the ordinary
 * queries it sees on every other keystroke.
 */
class CalculatorTest {

    private fun calc(query: String) = Calculator.evaluate(query)

    // Results use the reader's own separators, so the expectations below are for one locale.
    private lateinit var savedLocale: Locale

    @Before
    fun pinLocale() {
        savedLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreLocale() = Locale.setDefault(savedLocale)

    @Test
    fun `superscript digits are powers`() {
        assertEquals("10", calc("3²+1"))
        assertEquals("8", calc("2³"))
        assertEquals("1,024", calc("2¹⁰"))
    }

    @Test
    fun `a tiny result shows its exponent instead of rounding to zero`() {
        assertEquals("-1E-11", calc("0.1-0.10000000001"))
        assertEquals("1E-12", calc("1/10^12"))
        assertEquals("0", calc("1-1"))
    }

    @Test
    fun `a signed percentage after an operator is just that percentage`() {
        assertEquals("-0.5", calc("5*-10%"))
        assertEquals("55", calc("50+10%"))
    }

    // --- arithmetic ---------------------------------------------------------

    @Test
    fun `evaluates the four operations with correct precedence`() {
        assertEquals("7", calc("1 + 2 * 3"))
        assertEquals("9", calc("(1 + 2) * 3"))
        assertEquals("2.5", calc("10 / 4"))
        assertEquals("-5", calc("5 - 10"))
    }

    /** The reason for choosing a BigDecimal evaluator over a double-based one. */
    @Test
    fun `adds decimals without binary floating point error`() {
        assertEquals("0.3", calc("0.1 + 0.2"))
    }

    @Test
    fun `supports powers, functions and constants`() {
        assertEquals("1,024", calc("2^10"))
        assertEquals("4", calc("sqrt(16)"))
        assertEquals("5", calc("abs(-5)"))
        assertEquals("3", calc("max(1, 3)"))
        assertEquals("3.1415926536", calc("pi * 1"))
    }

    /** Function names are matched case-insensitively, so nobody has to shout at a search box. */
    @Test
    fun `accepts functions in any case`() {
        assertEquals("4", calc("SQRT(16)"))
        assertEquals("4", calc("Sqrt(16)"))
    }

    // --- percentages --------------------------------------------------------

    @Test
    fun `reads percent of as a fraction of the second number`() {
        assertEquals("10", calc("20% of 50"))
        assertEquals("30", calc("15% of 200"))
    }

    @Test
    fun `adds and subtracts a percentage of the running total`() {
        assertEquals("55", calc("50 + 10%"))
        assertEquals("45", calc("50 - 10%"))
        // Anchored to the whole left-hand side: 10% of 3, not 10% of the 2 beside the sign.
        assertEquals("3.3", calc("1 + 2 + 10%"))
    }

    @Test
    fun `reads a bare percentage as a fraction`() {
        assertEquals("0.15", calc("15%"))
        assertEquals("30", calc("200 * 15%"))
    }

    // --- operations in words ------------------------------------------------

    @Test
    fun `reads operations typed as words`() {
        assertEquals("8", calc("5 plus 3"))
        assertEquals("8", calc("5 add 3"))
        assertEquals("2", calc("5 minus 3"))
        assertEquals("2", calc("5 subtract 3"))
        assertEquals("15", calc("5 Times 3"))
        assertEquals("15", calc("5times3"))
        assertEquals("15", calc("5 multiply 3"))
        assertEquals("15", calc("5 multiply by 3"))
        assertEquals("15", calc("5 multiplied by 3"))
        assertEquals("2.5", calc("10 divide 4"))
        assertEquals("2.5", calc("10 divided by 4"))
        assertEquals("1,024", calc("2 to the power of 10"))
        assertEquals("0.5", calc("2 to the power of minus 1"))
        assertEquals("26", calc("5 squared plus 1"))
        assertEquals("8", calc("2 cubed"))
        assertEquals("11", calc("5 plus 3 times 2"))
        assertEquals("-15", calc("5 times minus 3"))
        assertEquals("8", calc("sqrt(16) times 2"))
    }

    @Test
    fun `reads percent as a word`() {
        assertEquals("10", calc("20 percent of 50"))
        assertEquals("55", calc("50 plus 10 per cent"))
    }

    /** What a speech recognizer writes for "multiply". */
    @Test
    fun `reads an x between numbers as multiplication`() {
        assertEquals("15", calc("5 x 3"))
        assertEquals("15", calc("5 X 3"))
        assertEquals("15", calc("5x3"))
        assertEquals("15", calc("5 x by 3"))
        assertEquals("15", calc("5 × by 3"))
        assertEquals("15", calc("5 ✖ 3"))
        assertEquals("0", calc("0 x 10"))
        assertEquals("50", calc("10x5"))
        assertEquals("5", calc("1.0x5"))
    }

    @Test
    fun `leaves the x of a hexadecimal number alone`() {
        assertEquals("17", calc("0x10 + 1"))
        assertEquals("17", calc("1 + 0x10"))
    }

    @Test
    fun `ignores names and searches containing operation words`() {
        listOf(
            "plus 500", "Plus500", "disney plus", "1 plus", "oneplus 13", "one plus 13", "minus 5", "times 100",
            "new york times", "new york times 2024", "x", "x 5", "iphone x", "iphone x 2", "mac os x 10", "4x4 tyres",
            "windows 10 x", "xbox 360", "add 5", "20 percent off", "google one plus 100", "divide 2", "3 times a day"
        ).forEach { assertNull(it, calc(it)) }
    }

    // --- CJK keyboard input -------------------------------------------------

    /** A pinyin keyboard in Chinese mode types `＊`, not `*`, which used to mean no calculator row
     *  at all unless the user switched input language first. */
    @Test
    fun `reads the fullwidth arithmetic a CJK keyboard produces`() {
        assertEquals("144", calc("12＊12"))
        assertEquals("7", calc("１＋２＊３"))
        assertEquals("9", calc("（1＋2）＊3"))
        assertEquals("2.5", calc("10／4"))
        assertEquals("55", calc("50＋10％"))
    }

    /** The ideographic full stop is the decimal-point key on that keyboard. */
    @Test
    fun `reads the ideographic full stop as a decimal point`() {
        assertEquals("4", calc("3。5＋0。5"))
    }

    /** No compatibility decomposition, so these are mapped by hand. */
    @Test
    fun `reads the multiplication, division and minus signs`() {
        assertEquals("144", calc("12 × 12"))
        assertEquals("4", calc("12 ÷ 3"))
        assertEquals("-5", calc("5 − 10"))
    }

    /** Folding must not turn ordinary CJK searching into a calculator row. */
    @Test
    fun `ignores CJK text that isn't arithmetic`() {
        assertNull(calc("微信"))
        assertNull(calc("小红书3。0"))
        assertNull(calc("支付宝－转账"))
    }

    // --- formatting ---------------------------------------------------------

    @Test
    fun `groups thousands and drops trailing zeros`() {
        assertEquals("1,000,000", calc("1000 * 1000"))
        assertEquals("2", calc("4 / 2"))
    }

    @Test
    fun `rounds a repeating decimal instead of printing full precision`() {
        assertEquals("0.3333333333", calc("1 / 3"))
    }

    @Test
    fun `falls back to exponent form for results too large to read`() {
        assertEquals("1E16", calc("10^16"))
    }

    @Test
    fun `a leading minus applies after the power, as on paper`() {
        assertEquals("-4", calc("-2^2"))
        assertEquals("-1E16", calc("-10^16"))
        assertEquals("4", calc("(-2)^2"))
        assertEquals("-9", calc("1-10^1"))
    }

    @Test
    fun `a negative exponent still reads as one`() {
        assertEquals("0.5", calc("2^-1"))
        assertEquals("0.25", calc("2 ^ - 2"))
        assertEquals("-0.5", calc("-2^-1"))
    }

    // --- knowing when not to answer -----------------------------------------

    @Test
    fun `ignores ordinary search queries`() {
        assertNull(calc("gmail"))
        assertNull(calc("settings"))
        assertNull(calc("play store"))
    }

    /** The cases that made the undefined-identifier check worth delegating to the evaluator:
     *  every one of these contains both a digit and an operator character. */
    @Test
    fun `ignores words that merely look like arithmetic`() {
        assertNull(calc("e-mail"))
        assertNull(calc("3-in-1"))
        assertNull(calc("wi-fi 6"))
    }

    @Test
    fun `ignores a bare number`() {
        assertNull(calc("12"))
        assertNull(calc("2024"))
    }

    @Test
    fun `ignores blank and malformed input`() {
        assertNull(calc(""))
        assertNull(calc("   "))
        assertNull(calc("1 +"))
        assertNull(calc("(1 + 2"))
    }

    /** Division by zero raises from inside BigDecimal rather than the library's own exceptions,
     *  which is why the catch is deliberately broad. */
    @Test
    fun `ignores division by zero`() {
        assertNull(calc("1 / 0"))
    }

    @Test
    fun `ignores text pasted in bulk`() {
        assertNull(calc("1 + 1 " + "x".repeat(300)))
    }
}
