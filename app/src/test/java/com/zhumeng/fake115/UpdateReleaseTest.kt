package com.zhumeng.fake115

import com.zhumeng.fake115.update.AUTO_UPDATE_CHECK_COOLDOWN_MS
import com.zhumeng.fake115.update.UpdateRelease
import com.zhumeng.fake115.update.shouldSkipAutoUpdateCheck
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UpdateReleaseTest {
    private val base = "https://115.example"
    private fun release() = JSONObject("""{"release":{"tag":"v1.2.3","versionCode":1002003,"notes":"更新说明","sha256":"${"a".repeat(64)}","size":1234,"downloadPath":"/api/app-releases/1002003/download"}}""")
    @Test fun stableVersionsHaveOrderedCodes() {
        assertEquals(1002003, UpdateRelease.versionCode("v1.2.3"))
        for (tag in listOf("v1.2.3-beta", "v1.1000.0", "v999999.0.0")) assertNull(UpdateRelease.versionCode(tag))
    }
    @Test fun backendReleaseMatchesVersionAndResolvesAgainstConfiguredSite() {
        val value = UpdateRelease.parse(release(), 1, base)
        assertEquals(1002003, value?.code)
        assertEquals("$base/api/app-releases/1002003/download", value?.url)
        assertNull(UpdateRelease.parse(release(), 1002003, base))
        assertNull(UpdateRelease.parse(JSONObject("""{"release":null}"""), 1, base))
        val invalid = release().apply { getJSONObject("release").put("versionCode", 3) }
        assertNull(UpdateRelease.parse(invalid, 1, base))
    }
    @Test fun rejectsMissingDigestForeignDownloadsAndOversizedApks() {
        for ((key, value) in listOf("sha256" to "", "downloadPath" to "https://evil.example/app.apk", "downloadPath" to "//evil.example/app.apk", "size" to 33554433)) {
            val json = release().apply { getJSONObject("release").put(key, value) }
            assertNull(UpdateRelease.parse(json, 1, base))
        }
    }
    @Test fun autoUpdateCheckRespects12HourCooldownAndClockSkew() {
        val lastCheck = 1_700_000_000_000L
        assertFalse(shouldSkipAutoUpdateCheck(lastSuccessCheckMs = 0L, nowMs = lastCheck))
        assertTrue(shouldSkipAutoUpdateCheck(lastSuccessCheckMs = lastCheck, nowMs = lastCheck))
        assertTrue(
            shouldSkipAutoUpdateCheck(
                lastSuccessCheckMs = lastCheck,
                nowMs = lastCheck + AUTO_UPDATE_CHECK_COOLDOWN_MS - 1L,
            )
        )
        assertFalse(
            shouldSkipAutoUpdateCheck(
                lastSuccessCheckMs = lastCheck,
                nowMs = lastCheck + AUTO_UPDATE_CHECK_COOLDOWN_MS,
            )
        )
        assertFalse(
            shouldSkipAutoUpdateCheck(
                lastSuccessCheckMs = lastCheck,
                nowMs = lastCheck - 1_000L,
            )
        )
    }
}
