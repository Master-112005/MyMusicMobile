package com.myplayer.music

import com.myplayer.music.core.HomeTunesCore
import com.myplayer.music.data.UpdateFeed
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTunesCoreTest {
    @Test
    fun pairingLinkIsParsed() {
        val link = HomeTunesCore.parsePairingUri("hometunes://pair?host=192.168.1.20&port=8080&code=123456")
        assertEquals("http://192.168.1.20:8080", link.serverUrl)
        assertEquals("123456", link.code)
    }

    @Test
    fun bothServerNamesAreAccepted() {
        assertTrue(HomeTunesCore.isSupportedServerName("MyMusicServer"))
        assertTrue(HomeTunesCore.isSupportedServerName("HomeTunes"))
        assertFalse(HomeTunesCore.isSupportedServerName("OtherServer"))
        assertFalse(HomeTunesCore.isSupportedServerName(""))
        assertFalse(HomeTunesCore.isSupportedServerName(null))
    }

    @Test
    fun pairingCodeAllowsSpacesAndDashes() {
        assertTrue(HomeTunesCore.isValidPairingCode("123 456"))
        assertTrue(HomeTunesCore.isValidPairingCode("123-456"))
        assertFalse(HomeTunesCore.isValidPairingCode("12345"))
    }

    @Test
    fun onlyTheTailscaleRangeIsAccepted() {
        assertTrue(HomeTunesCore.isTailscaleIpv4("100.64.0.1"))
        assertTrue(HomeTunesCore.isTailscaleIpv4("100.127.255.254"))
        assertFalse(HomeTunesCore.isTailscaleIpv4("100.128.0.1"))
        assertFalse(HomeTunesCore.isTailscaleIpv4("192.168.1.20"))
    }

    @Test
    fun versionsCompareNumerically() {
        assertTrue(HomeTunesCore.isNewer("v1.0.10", "1.0.9"))
        assertFalse(HomeTunesCore.isNewer("1.0.8", "1.0.8"))
    }

    @Test
    fun fullServerErrorExplainsTheTwoPhoneLimit() {
        val error = com.myplayer.music.data.HomeTunesException(
            "already_paired",
            "This server is already paired with 2 phones. Remove a phone before pairing another.",
            409,
        )
        val message = HomeTunesCore.friendlyPairingError(error)
        assertTrue(message.contains("2 phones"))
        assertTrue(message.contains("Remove one"))
    }

    @Test
    fun releaseManifestFromTheWorkflowIsUnderstood() {
        val release = UpdateFeed.normalise(
            JSONObject()
                .put("version", "1.0.8")
                .put("apk", "MyMusic-1.0.8.apk")
                .put("apkUrl", "https://example.com/MyMusic-1.0.8.apk"),
        )!!
        assertEquals("1.0.8", release.version)
        assertEquals("MyMusic-1.0.8.apk", release.apkName)
    }
}
