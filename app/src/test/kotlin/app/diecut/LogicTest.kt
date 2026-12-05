package app.diecut

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test
    fun oneDoesNotTurn() = assertFalse(Timing.due(1, 30, 0, 10_000_000))

    @Test
    fun tapOnlyDoesNotTurn() = assertFalse(Timing.due(3, 0, 0, 10_000_000))

    @Test
    fun turnsAfterTheInterval() {
        assertFalse(Timing.due(3, 60, 0, 30 * 60_000L))
        assertTrue(Timing.due(3, 60, 0, 60 * 60_000L))
        // A periodic update a few seconds early still counts.
        assertTrue(Timing.due(3, 60, 0, 59 * 60_000L + 30_000L))
    }

    @Test
    fun fourAppsInAStripGoInARow() {
        val f = Grid.fit(4, 300f, 70f, 0f)
        assertEquals(4, f.cols)
        assertEquals(1, f.rows)
    }

    @Test
    fun fourAppsInASquareGoTwoByTwo() {
        val f = Grid.fit(4, 140f, 140f, 0f)
        assertEquals(2, f.cols)
        assertEquals(2, f.rows)
    }

    @Test
    fun iconsAreCapped() = assertEquals(72f, Grid.fit(1, 400f, 400f, 0f).icon, 0.01f)

    @Test
    fun stepsHaveAFloor() = assertEquals(2, Grid.steps(5f, 10f, 2))
}

class SizesTest {
    @Test
    fun nearlyTheSameSizeIsOne() {
        val s = Sizes.distinct(listOf(150f to 150f, 152f to 149f, 300f to 120f))
        assertEquals(listOf(150f to 150f, 300f to 120f), s)
    }

    @Test
    fun atMostThree() = assertEquals(3, Sizes.distinct(List(5) { (100f + it * 50) to 100f }).size)

    @Test
    fun emptySizesAreDropped() = assertEquals(listOf(100f to 80f), Sizes.distinct(listOf(0f to 0f, 100f to 80f)))

    @Test
    fun smallFacesGetTheFullDensity() =
        assertEquals(2.5f, Sizes.scale(listOf(150f to 150f), 3f, 2.5f, 1_200_000f, 3_000_000f), 0.001f)

    @Test
    fun aBigFaceIsCapped() {
        val u = Sizes.scale(listOf(400f to 800f), 3f, 2.5f, 1_200_000f, 10_000_000f)
        assertTrue(400 * 800 * u * u <= 1_200_000f * 1.001f)
    }

    @Test
    fun facesShareTheBudget() {
        val sizes = listOf(350f to 500f, 700f to 250f, 400f to 400f)
        val u = Sizes.scale(sizes, 3f, 2.5f, 1_200_000f, 1_500_000f)
        val total = sizes.sumOf { (it.first * it.second * u * u).toDouble() }
        assertTrue(total <= 1_500_000.0 * 1.001)
        assertTrue(u < 2.5f)
    }

    @Test
    fun theBudgetIsAScreenfulAndAHalfWithAMargin() = assertEquals(1080f * 2400 * 0.9f, Sizes.budget(1080, 2400), 1f)
}

class UpcomingTest {
    private val oct2 = java.time.LocalDate.of(2026, 10, 2)

    @Test
    fun countsDownToTheNextOne() {
        val g = Upcoming.groups(listOf(Day("a", "Priya", 10, 5), Day("b", "Sam", 12, 1)), oct2, 3)
        assertEquals(3, g[0].daysAway)
        assertEquals("Priya", g[0].people[0].name)
        assertEquals("3 days to go", Upcoming.countdown(g[0].daysAway))
    }

    @Test
    fun aDayGoneByIsNextYear() {
        val g = Upcoming.groups(listOf(Day("a", "Priya", 10, 1)), oct2, 1)
        assertEquals(java.time.LocalDate.of(2027, 10, 1), g[0].date)
    }

    @Test
    fun todayIsToday() {
        val g = Upcoming.groups(listOf(Day("a", "Priya", 10, 2)), oct2, 1)
        assertEquals(0, g[0].daysAway)
        assertEquals("Today", Upcoming.countdown(0))
    }

    @Test
    fun sharedDaysGoTogether() {
        val g = Upcoming.groups(listOf(Day("a", "Rahul", 10, 5), Day("b", "Priya", 10, 5), Day("c", "Sam", 11, 1)), oct2, 3)
        assertEquals(2, g.size)
        assertEquals("Priya & Rahul's birthdays", Upcoming.occasion(g[0].people))
    }

    @Test
    fun threeNames() = assertEquals("Priya, Rahul & Sam", Upcoming.names(listOf("Priya", "Rahul", "Sam")))

    @Test
    fun aLeapDayFallsOnThe28th() {
        val d = Upcoming.next(Day("a", "Leap", 2, 29), java.time.LocalDate.of(2027, 1, 1))
        assertEquals(java.time.LocalDate.of(2027, 2, 28), d)
    }

    @Test
    fun contactDates() {
        assertEquals(10 to 5, Upcoming.monthDay("1990-10-05"))
        assertEquals(10 to 5, Upcoming.monthDay("--10-05"))
        assertEquals(10 to 5, Upcoming.monthDay("19901005"))
        assertEquals(2 to 29, Upcoming.monthDay("2000-02-29T00:00:00Z"))
        assertEquals(null, Upcoming.monthDay("1990-13-05"))
        assertEquals(null, Upcoming.monthDay("soon"))
    }

    @Test
    fun aFewDpIsNotAResize() {
        assertFalse(Timing.resized("320x60", 322, 58))
        assertTrue(Timing.resized("320x60", 250, 60))
    }

    @Test
    fun aSpecialDayIsItsName() =
        assertEquals("Trip to Goa", Upcoming.occasion(listOf(Day("a", "Trip to Goa", 12, 20, Day.Kind.SPECIAL))))

    @Test
    fun sizesFallIntoTheirClasses() {
        assertEquals(SizeClass.SMALL, Classes.of(150f, 150f))
        assertEquals(SizeClass.WIDE, Classes.of(320f, 150f))
        assertEquals(SizeClass.WIDE, Classes.of(330f, 80f))
        assertEquals(SizeClass.TALL, Classes.of(150f, 320f))
        assertEquals(SizeClass.LARGE, Classes.of(320f, 300f))
        // Nearly square but small is still small.
        assertEquals(SizeClass.SMALL, Classes.of(200f, 160f))
        assertEquals(SizeClass.SMALL, Classes.of(0f, 0f))
    }
}

class TapsTest {
    private fun photos(n: Int) = List(n) { "p$it.jpg" }

    @Test
    fun anEmptyPhotoOpensThePicker() =
        assertEquals(Act.Editor(Start.PHOTOS), Taps.face(Widget(Kind.PHOTO), 0, 0, false))

    @Test
    fun severalPhotosOnTapShowTheNext() =
        assertEquals(Act.Next, Taps.face(Widget(Kind.PHOTO, photos = photos(2), change = Change.TAP), 2, 0, false))

    @Test
    fun onePhotoOrATimedChangeOpensTheEditor() {
        assertEquals(Act.Editor(Start.NONE), Taps.face(Widget(Kind.PHOTO, photos = photos(1), change = Change.TAP), 1, 0, false))
        assertEquals(Act.Editor(Start.NONE), Taps.face(Widget(Kind.PHOTO, photos = photos(3), change = Change.DAY), 3, 0, false))
    }

    @Test
    fun missingPhotosCountAsNone() =
        assertEquals(Act.Editor(Start.PHOTOS), Taps.face(Widget(Kind.PHOTO, photos = photos(3)), 0, 0, false))

    @Test
    fun aClockOpensTheAlarms() = assertEquals(Act.Alarms, Taps.face(Widget(Kind.CLOCK), 0, 0, false))

    @Test
    fun aCountdownCelebratesOnTheDay() {
        assertEquals(Act.Celebrate, Taps.face(Widget(Kind.COUNTDOWN), 0, 0, true))
        assertEquals(Act.Editor(Start.DATES), Taps.face(Widget(Kind.COUNTDOWN), 0, 0, false))
    }

    @Test
    fun aNoteOpensItsWords() = assertEquals(Act.Editor(Start.NOTE), Taps.face(Widget(Kind.NOTE), 0, 0, false))

    @Test
    fun appsOpenTheListOnlyWhenEmpty() {
        assertEquals(Act.Editor(Start.APPS), Taps.face(Widget(Kind.APPS), 0, 0, false))
        assertEquals(Act.Editor(Start.NONE), Taps.face(Widget(Kind.APPS, apps = listOf("a/.A")), 0, 1, false))
    }
}

class ContrastTest {
    @Test
    fun blackOnWhiteIsTwentyOne() = assertEquals(21.0, Contrast.ratio(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)

    @Test
    fun theSameColourIsOne() = assertEquals(1.0, Contrast.ratio(0xFF808080.toInt(), 0xFF808080.toInt()), 0.001)

    @Test
    fun theFixedAccentsRead() {
        // Mustard paper with its deep red, post red paper with its light mustard.
        assertTrue(Contrast.ratio(0xFFE2B13C.toInt(), 0xFF96281E.toInt()) >= 3.0)
        assertTrue(Contrast.ratio(0xFFC8402F.toInt(), 0xFFFFD66E.toInt()) >= 3.0)
    }
}
