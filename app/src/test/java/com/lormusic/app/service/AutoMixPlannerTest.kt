package com.lormusic.app.service

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoMixPlannerTest {
    @Test fun choosesSafeOverlapWithoutAnalysis() {
        assertEquals(4200L, planOverlap(180_000, null))
    }

    @Test fun shortensOverlapForTwoLoudEdges() {
        val loud = TrackEdge(.12, .11, 500)
        assertEquals(1500L, planOverlap(180_000, loud to loud))
    }

    @Test fun usesAnOverlapOfFourBeatsForCompatibleTempoEstimates() {
        val a = TrackEdge(.06, .05, 500)
        val b = TrackEdge(.06, .05, 520)
        assertEquals(2000L, planOverlap(180_000, a to b))
    }

    @Test fun keepsTheFallbackWhenTemposDoNotMatch() {
        val a = TrackEdge(.06, .05, 500)
        val b = TrackEdge(.06, .05, 760)
        assertEquals(4200L, planOverlap(180_000, a to b))
    }
}
