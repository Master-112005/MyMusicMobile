package com.myplayer.music

import com.myplayer.music.util.VolumeScale
import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeScaleTest {
    @Test
    fun mapsDeviceStepsToPercent() {
        assertEquals(0, VolumeScale.percent(0, 0, 15))
        assertEquals(7, VolumeScale.percent(1, 0, 15))
        assertEquals(50, VolumeScale.percent(8, 1, 15))
        assertEquals(100, VolumeScale.percent(15, 0, 15))
    }

    @Test
    fun mapsPercentToDeviceSteps() {
        assertEquals(0, VolumeScale.index(0, 0, 15))
        assertEquals(8, VolumeScale.index(50, 0, 15))
        assertEquals(15, VolumeScale.index(100, 0, 15))
        assertEquals(15, VolumeScale.index(150, 0, 15))
        assertEquals(1, VolumeScale.index(-20, 1, 15))
    }

    @Test
    fun handlesDegenerateRanges() {
        assertEquals(0, VolumeScale.percent(10, 0, 0))
        assertEquals(5, VolumeScale.index(50, 5, 5))
    }
}
