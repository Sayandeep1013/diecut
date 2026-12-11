package app.diecut

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollageTest {
    private val w = 300f
    private val h = 150f

    @Test
    fun aTouchLandsOnTheTopCard() {
        val under = Card("a", Shape.STAMP, x = 0.5f, y = 0.5f, size = 0.6f)
        val over = Card("b", Shape.STAMP, x = 0.55f, y = 0.5f, size = 0.6f)
        // Both cover the middle: the later one is on top.
        assertEquals(1, CollageLayout.hit(listOf(under, over), 150f, 75f, w, h))
        // Far left, only the first reaches.
        val (cw, _) = CollageLayout.dims(under, w, h)
        assertEquals(0, CollageLayout.hit(listOf(under, over), 150f - cw / 2 + 2f, 75f, w, h))
        // Empty paper.
        assertEquals(-1, CollageLayout.hit(listOf(under, over), 2f, 2f, w, h))
    }

    @Test
    fun aTiltedCardIsHitWhereItIsDrawn() {
        val c = Card("a", Shape.STAMP, x = 0.5f, y = 0.5f, size = 0.4f, angle = 90f)
        val (cw, ch) = CollageLayout.dims(c, w, h)
        // Turned a quarter, its long side runs up and down.
        assertEquals(0, CollageLayout.hit(listOf(c), 150f, 75f - cw / 2 + 2f, w, h))
        assertEquals(-1, CollageLayout.hit(listOf(c), 150f + ch / 2 + 4f, 75f, w, h))
    }

    @Test
    fun aScatterKeepsEveryCardOnTheWidget() {
        val cards = List(6) { Card("p$it") }
        for (seed in 0 until 20) {
            val laid = CollageLayout.scatter(cards, w, h, seed)
            assertEquals(6, laid.size)
            for (c in laid) {
                assertTrue(c.x in 0.05f..0.95f)
                assertTrue(c.y in 0.3f..0.7f)
                assertTrue(c.angle in -11f..11f)
            }
            // Left to right, roughly in order.
            assertTrue(laid.first().x < laid.last().x)
        }
    }

    @Test
    fun noCardIsCutOffAtTheEdge() {
        // A real 4x2 widget, wider than tall, and every look a card can have.
        val ww = 320f
        val wh = 150f
        val shapes = listOf(Shape.STAMP, Shape.POLAROID, Shape.FRAME)
        for (n in 1..6) for (seed in 0 until 30) {
            val cards = List(n) { Card("p$it", shapes[(it + seed) % 3]) }
            for (c in CollageLayout.scatter(cards, ww, wh, seed)) {
                val (cw, ch) = CollageLayout.dims(c, ww, wh)
                val a = Math.toRadians(c.angle.toDouble())
                val halfW = (cw * Math.abs(Math.cos(a)) + ch * Math.abs(Math.sin(a))) / 2
                val halfH = (cw * Math.abs(Math.sin(a)) + ch * Math.abs(Math.cos(a))) / 2
                val tol = 0.01
                if (halfW * 2 <= ww) assertTrue("n=$n seed=$seed x", c.x * ww - halfW >= -tol && c.x * ww + halfW <= ww + tol)
                if (halfH * 2 <= wh) assertTrue("n=$n seed=$seed y", c.y * wh - halfH >= -tol && c.y * wh + halfH <= wh + tol)
            }
        }
        // A card dragged off the side comes back on.
        val off = CollageLayout.keepIn(Card("a", x = 0.98f, y = 0.5f, size = 0.5f, angle = 10f), ww, wh)
        assertTrue(off.x < 0.98f)
    }

    @Test
    fun newCardsTakeTurnsBetweenStampAndPolaroid() {
        val placed = CollageLayout.place(listOf(Card("a")), listOf("b", "c"), 1)
        assertEquals(listOf(Shape.POLAROID, Shape.STAMP), placed.map { it.shape })
        assertEquals(listOf("b", "c"), placed.map { it.photo })
    }

    @Test
    fun aCollageListsItsCardsPictures() {
        val w = Widget(Kind.COLLAGE).withCards(listOf(Card("a"), Card("b")))
        assertEquals(listOf("a", "b"), w.photos)
        assertTrue(w.filled)
        assertFalse(Widget(Kind.COLLAGE).filled)
    }

    @Test
    fun stacksAndSlideshowsAreCards() {
        assertTrue(Change.SWIPE.cards)
        assertTrue(Change.SECONDS_5.cards)
        assertFalse(Change.TAP.cards)
        assertFalse(Change.DAY.cards)
        // They never turn by the clock: the launcher turns them.
        assertFalse(Timing.due(3, Change.SECONDS_30.minutes, 0, 10_000_000))
    }

    @Test
    fun aCollageOpensTheEditor() {
        assertEquals(Act.Editor(Start.PHOTOS), Taps.face(Widget(Kind.COLLAGE), 0, 0, false))
        assertEquals(Act.Editor(Start.NONE), Taps.face(Widget(Kind.COLLAGE).withCards(listOf(Card("a"))), 1, 0, false))
    }
}
