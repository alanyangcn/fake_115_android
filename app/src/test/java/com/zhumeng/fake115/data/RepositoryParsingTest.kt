package com.zhumeng.fake115.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import com.zhumeng.fake115.ui.home.movieHasActressId
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.InvalidKeyException
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException

class RepositoryParsingTest {

    @Test
    fun driveEnsureSuccessAcceptsTrueAndOne() {
        DriveOperations.ensureSuccess(JSONObject("""{"state":true}"""))
        DriveOperations.ensureSuccess(JSONObject("""{"state":1}"""))
        DriveOperations.ensureSuccess(JSONObject("""{"state":"1"}"""))
    }

    @Test
    fun driveEnsureSuccessHandlesAuthAndSecurityErrors() {
        val err99 = assertThrows(IllegalStateException::class.java) {
            DriveOperations.ensureSuccess(JSONObject("""{"state":false,"errno":99}"""))
        }
        assertTrue(err99.message.orEmpty().contains("登录已失效"))

        val errLoginMsg = assertThrows(IllegalStateException::class.java) {
            DriveOperations.ensureSuccess(JSONObject("""{"state":false,"error":"Cookie expired"}"""))
        }
        assertTrue(errLoginMsg.message.orEmpty().contains("登录已失效"))

        val err911 = assertThrows(IllegalStateException::class.java) {
            DriveOperations.ensureSuccess(JSONObject("""{"state":false,"errNo":911}"""))
        }
        assertTrue(err911.message.orEmpty().contains("安全验证"))

        val errOther = assertThrows(IllegalStateException::class.java) {
            DriveOperations.ensureSuccess(JSONObject("""{"state":false,"errcode":"20004!@#"}"""))
        }
        assertEquals("115 操作失败（错误码 20004）", errOther.message)
    }

    @Test
    fun netDiskParseFilesDistinguishesDirectoriesFilesAndPinnedFlags() {
        val rows = JSONArray(
            """
            [
              {
                "fid": "0",
                "cid": "1001",
                "pid": "0",
                "n": "合集目录",
                "is_top": "1",
                "te": "1710000000"
              },
              {
                "cid": "1001",
                "fid": "2002",
                "n": "demo.mp4",
                "s": 1048576,
                "ico": "mp4",
                "play_long": 3600,
                "iv": 1,
                "m": 1,
                "p": 1,
                "u": "https://img.example.com/thumb.jpg",
                "pc": "abc123",
                "is_top": "true",
                "fdesc": "null"
              }
            ]
            """.trimIndent()
        )

        val files = parseNetDiskFiles(rows)
        assertEquals(2, files.size)

        val folder = files[0]
        assertTrue(folder.isDirectory)
        assertEquals("1001", folder.id)
        assertEquals("0", folder.parentId)
        assertEquals("合集目录", folder.n)
        assertTrue(folder.isPinned)
        assertEquals(1710000000L, folder.updateTime)

        val video = files[1]
        assertFalse(video.isDirectory)
        assertEquals("2002", video.id)
        assertEquals("1001", video.parentId)
        assertEquals(1048576L, video.size)
        assertEquals(3600L, video.durationSeconds)
        assertTrue(video.isVideo)
        assertTrue(video.isStarred)
        assertTrue(video.isEncrypted)
        assertTrue(video.isPinned)
        assertEquals("abc123", video.pc)
        assertNull(video.remark)
    }

    @Test
    fun netDiskParsePathAndDetailPreserveFields() {
        val path = parseNetDiskPath(
            JSONArray("""[{"cid":"0","pid":"0","name":""},{"cid":"1001","pid":"0","name":"电影"}]""")
        )
        assertEquals(2, path.size)
        assertEquals("目录", path[0].name)
        assertEquals("电影", path[1].name)

        val detailJson = JSONObject(
            """
            {
              "file_name": "sample.mkv",
              "pick_code": "pc999",
              "sha1": "ABCDEF",
              "size": "12345",
              "play_long": 180,
              "ctime": "1700000000",
              "is_share": "1",
              "is_private": 1,
              "fl": [{"id":"1","name":"4K","color":"#ff0000"},{"id":"2","name":"null"}],
              "paths": [{"file_id":"0","file_name":"根目录"}]
            }
            """.trimIndent()
        )
        val detail = parseNetDiskFileDetail(detailJson, id = "2002", isDirectory = false)
        assertEquals("sample.mkv", detail.fileName)
        assertEquals("pc999", detail.pickCode)
        assertTrue(detail.isShare)
        assertTrue(detail.isPrivate)
        assertEquals(1, detail.labels.size)
        assertEquals("4K", detail.labels[0].name)
        assertEquals(1, detail.paths.size)
    }

    @Test
    fun libraryParsersHandleVideosDetailAndM3u8() {
        val videos = parseLibraryVideos(
            JSONArray(
                """
                [
                  {
                    "id": 7,
                    "fid": "9988",
                    "pc": "pc7",
                    "fanhao": "ABC-123",
                    "name": "测试影片",
                    "cover": "null",
                    "actressIds": "1,2",
                    "isFavorite": 1,
                    "favoriteAt": 1711111111
                  }
                ]
                """.trimIndent()
            )
        )
        assertEquals(1, videos.size)
        assertEquals("ABC-123", videos[0].fanhao)
        assertNull(videos[0].cover)
        assertEquals(1711111111L, videos[0].favoriteAt)

        val detail = parseLibraryVideoDetail(
            JSONObject(
                """
                {
                  "id": 7,
                  "fid": "9988",
                  "fileName": "ABC-123.mp4",
                  "pc": "pc7",
                  "fanhao": "ABC-123",
                  "name": "测试影片",
                  "duration": 7200,
                  "studio": "null",
                  "genres": ["剧情", "null", ""],
                  "actresses": ["演员A"]
                }
                """.trimIndent()
            )
        )
        assertNull(detail.studio)
        assertEquals(listOf("剧情"), detail.genres)
        assertEquals(listOf("演员A"), detail.actresses)

        val playlist = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=3000000
            
            https://cdn.115.com/video/signed/index.m3u8?t=123&sign=xyz
        """.trimIndent()
        assertEquals(
            "https://cdn.115.com/video/signed/index.m3u8?t=123&sign=xyz",
            parsePlayableM3u8Url(playlist),
        )
        assertThrows(IllegalStateException::class.java) {
            parsePlayableM3u8Url("#EXTM3U\n#EXT-X-ENDLIST")
        }
    }

    @Test
    fun sensitiveApiUrlAndBaseUrlNormalizationWorkAsExpected() {
        assertTrue(isSensitiveApiUrl("${ApiConfig.BASE_URL}/api/auth/login"))
        assertTrue(isSensitiveApiUrl("${ApiConfig.BASE_URL}/api/auth115/cookie"))
        assertTrue(isSensitiveApiUrl("https://115.com/api/video/m3u8/abc.m3u8"))
        assertFalse(isSensitiveApiUrl("${ApiConfig.BASE_URL}/api/videos/library"))

        assertEquals(ApiConfig.BASE_URL, AppSettings.normalizeBaseUrl("   "))
        assertEquals("https://lucky.ohh.qzz.io", AppSettings.normalizeBaseUrl("https://115.529528.xyz/"))
        assertEquals("https://example.com", AppSettings.normalizeBaseUrl(" https://example.com/// "))
        assertThrows(IllegalArgumentException::class.java) {
            AppSettings.normalizeBaseUrl("ftp://example.com")
        }
    }

    @Test
    fun securePrefsCryptoHandlesLegacyEmptyAndRecoverableErrors() {
        assertEquals("enc:v1:", SecurePrefsCrypto.PREFIX)

        val emptyResult = SecurePrefsCrypto.decrypt("")
        assertEquals("", emptyResult.plainText)
        assertFalse(emptyResult.needsMigration)
        assertFalse(emptyResult.corrupted)

        val legacyResult = SecurePrefsCrypto.decrypt("UID=1; CID=2")
        assertEquals("UID=1; CID=2", legacyResult.plainText)
        assertTrue(legacyResult.needsMigration)
        assertFalse(legacyResult.corrupted)

        val corruptedDefault = DecryptResult(plainText = "", needsMigration = false, corrupted = true)
        assertTrue(corruptedDefault.corrupted)

        assertTrue(SecurePrefsCrypto.isRecoverableKeystoreError(KeyStoreException("corrupted")))
        assertTrue(SecurePrefsCrypto.isRecoverableKeystoreError(InvalidKeyException("permanently invalidated")))
        assertTrue(SecurePrefsCrypto.isRecoverableKeystoreError(UnrecoverableKeyException("unrecoverable")))
        assertTrue(SecurePrefsCrypto.isRecoverableKeystoreError(ProviderException("keystore error")))
        assertTrue(
            SecurePrefsCrypto.isRecoverableKeystoreError(
                RuntimeException("wrapped", KeyStoreException("inner")),
            )
        )
        assertFalse(SecurePrefsCrypto.isRecoverableKeystoreError(IllegalArgumentException("bad input")))
    }

    @Test
    fun parseActressesFiltersMalformedRowsAndNormalizesFields() {
        val rows = JSONArray(
            """
            [
              {"id": 0, "name": "无效ID"},
              {"id": 2, "name": "null"},
              {"id": 3, "name": "   "},
              {
                "id": 10,
                "name": " 演员甲 ",
                "avatar": "null",
                "videoCount": -3,
                "isFavorite": 1,
                "favoriteAt": 0,
                "isFavoriteAllVideos": 1
              }
            ]
            """.trimIndent()
        )
        val parsed = parseActresses(rows)
        assertEquals(1, parsed.size)
        assertEquals(10, parsed[0].id)
        assertEquals("演员甲", parsed[0].name)
        assertNull(parsed[0].avatar)
        assertEquals(0, parsed[0].videoCount)
        assertNull(parsed[0].favoriteAt)
        assertEquals(1, parsed[0].isFavoriteAllVideos)
    }

    @Test
    fun netDiskParseFilesSkipsRowsWithInvalidIds() {
        val rows = JSONArray(
            """
            [
              {"fid": "", "cid": "", "n": "坏目录"},
              {"fid": "not-digits", "cid": "1001", "n": "坏文件"},
              {"fid": "2002", "cid": "1001", "n": "正常文件.mp4"}
            ]
            """.trimIndent()
        )
        val files = parseNetDiskFiles(rows)
        assertEquals(1, files.size)
        assertEquals("2002", files[0].id)
        assertEquals("正常文件.mp4", files[0].n)
    }

    @Test
    fun movieHasActressIdMatchesExactCommaSeparatedToken() {
        assertTrue(movieHasActressId("1, 2, 12", 2))
        assertTrue(movieHasActressId("12", 12))
        assertFalse(movieHasActressId("12,21", 2))
        assertFalse(movieHasActressId(null, 2))
        assertFalse(movieHasActressId("1,2", 0))
    }

    @Test
    fun idempotentGetRetryAllowsSingleTransientIoRetryAndBlocksWrites() {
        assertTrue(shouldRetryIdempotentGet("GET", IOException("reset"), attempt = 0))
        assertTrue(shouldRetryIdempotentGet("get", SocketTimeoutException("timeout"), attempt = 0))
        assertFalse(shouldRetryIdempotentGet("GET", IOException("reset"), attempt = 1))
        assertFalse(shouldRetryIdempotentGet("POST", IOException("reset"), attempt = 0))
        assertFalse(shouldRetryIdempotentGet("DELETE", SocketTimeoutException("timeout"), attempt = 0))
        assertFalse(shouldRetryIdempotentGet("PUT", IOException("reset"), attempt = 0))
        assertFalse(shouldRetryIdempotentGet("PATCH", IOException("reset"), attempt = 0))
        assertFalse(shouldRetryIdempotentGet("GET", CancellationException("cancelled"), attempt = 0))
        assertFalse(shouldRetryIdempotentGet("GET", IllegalStateException("bad json"), attempt = 0))
    }

    @Test
    fun libraryParsersFilterMalformedRowsAndSanitizeJsonNulls() {
        val videos = parseLibraryVideos(
            JSONArray(
                """
                [
                  "not-an-object",
                  {"id": 0, "name": "无效ID"},
                  {
                    "id": 9,
                    "fid": null,
                    "pc": "pc9",
                    "fanhao": null,
                    "name": "null",
                    "cover": null
                  }
                ]
                """.trimIndent()
            )
        )
        assertEquals(1, videos.size)
        assertEquals(9, videos[0].id)
        assertEquals("", videos[0].fid)
        assertEquals("", videos[0].fanhao)
        assertEquals("", videos[0].name)
        assertNull(videos[0].cover)

        val genres = parseLibraryGenres(
            JSONArray(
                """
                [
                  "bad",
                  {"id": 0, "name": "无效"},
                  {"id": 1, "name": null},
                  {"id": 2, "name": "null"},
                  {"id": 3, "name": " 科幻 ", "videoCount": -5}
                ]
                """.trimIndent()
            )
        )
        assertEquals(1, genres.size)
        assertEquals(3, genres[0].id)
        assertEquals("科幻", genres[0].name)
        assertEquals(0, genres[0].videoCount)

        val detail = parseLibraryVideoDetail(
            JSONObject(
                """
                {
                  "id": 9,
                  "fid": null,
                  "fileName": null,
                  "pc": "pc9",
                  "fanhao": null,
                  "name": null,
                  "size": -100,
                  "duration": -10,
                  "studio": null
                }
                """.trimIndent()
            )
        )
        assertEquals("", detail.fid)
        assertEquals("", detail.fileName)
        assertEquals("", detail.fanhao)
        assertEquals("", detail.name)
        assertEquals(0L, detail.size)
        assertEquals(0, detail.duration)
        assertNull(detail.studio)
    }
}
