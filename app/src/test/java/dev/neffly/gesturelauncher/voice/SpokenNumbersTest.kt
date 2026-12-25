package dev.neffly.gesturelauncher.voice

import dev.neffly.gesturelauncher.search.Command
import dev.neffly.gesturelauncher.search.Commands
import java.time.Duration
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenNumbersTest {

    private fun timer(spoken: String) = (Commands.parse(SpokenNumbers.toDigits("timer $spoken")) as Command.Timer)
    private fun alarm(spoken: String) = (Commands.parse(SpokenNumbers.toDigits("alarm $spoken")) as Command.Alarm)
    private fun event(spoken: String) = (Commands.parse(SpokenNumbers.toDigits("event $spoken")) as Command.Event)

    @Test
    fun `timer lengths`() {
        fun check(spoken: String, minutes: Long) =
            assertEquals(spoken, Command.Timer(Duration.ofMinutes(minutes), ""), timer(spoken))
        check("ten minutes", 10)
        check("twenty-five minutes", 25)
        check("forty five minutes", 45)
        check("five", 5)
        check("a minute", 1)
        check("an hour", 60)
        check("half an hour", 30)
        check("a quarter of an hour", 15)
        check("three quarters of an hour", 45)
        check("one hour and thirty minutes", 90)
        check("1 hour 30 minutes", 90)
        check("an hour and a half", 90)
        check("two and a half hours", 150)
        check("10 minutes", 10)
    }

    @Test
    fun `a number that can't be read whole gives no length rather than a wrong one`() {
        assertEquals(null, timer("one hundred twenty minutes").length)
    }

    @Test
    fun `alarm times`() {
        fun check(spoken: String, hour: Int, minute: Int) =
            assertEquals(spoken, LocalTime.of(hour, minute), alarm(spoken).time)
        check("seven", 7, 0)
        check("seven am", 7, 0)
        check("seven thirty", 7, 30)
        check("six forty-five pm", 18, 45)
        check("nine oh five", 9, 5)
        check("seven o'clock", 7, 0)
        check("half past seven", 7, 30)
        check("a quarter to one", 12, 45)
        check("ten to seven", 6, 50)
        check("twenty past 8", 8, 20)
    }

    @Test
    fun `an event keeps the number words in its title`() {
        val event = event("dinner with two friends tomorrow seven thirty pm")
        assertEquals("dinner with two friends", event.title)
        assertEquals(LocalTime.of(19, 30), event.start)
        assertEquals(LocalTime.of(19, 0), event("dinner tomorrow seven pm").start)
        assertEquals(LocalTime.of(19, 30), event("dinner tomorrow half past seven pm").start)
    }
}
