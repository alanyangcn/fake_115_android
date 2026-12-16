package com.zhumeng.fake115.data

import org.junit.Assert.*
import org.junit.Test
import com.zhumeng.fake115.data.model.NetDiskQuery
import com.zhumeng.fake115.data.model.NetDiskFile

class DriveContractsTest {
    @Test fun listUsesRootAndFolderMixContract() {
        val query = NetDiskQuery().toMap()
        assertEquals("0", query["cid"])
        assertEquals("0", query["fc_mix"])
    }
    @Test fun listForcesRequestedSortOverFolderMemory() {
        val query = NetDiskQuery(orderBy = "file_name", asc = 1).toMap()
        assertEquals("1", query["custom_order"])
        assertEquals("file_name", query["o"])
        assertEquals("1", query["asc"])
    }
    @Test fun idsPreservePrecisionAndRejectRootForFiles() {
        assertEquals("3453630900415081379", DriveContracts.id("3453630900415081379"))
        assertEquals("0", DriveContracts.id("0", true))
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.id("00") }
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.id("00", true) }
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.id("012") }
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.id("1e3") }
    }
    @Test fun namesRejectTraversalAndTrim() {
        assertEquals("电影", DriveContracts.name(" 电影 "))
        listOf("..", "a/b", "a\\b", "a\nb", "").forEach { value ->
            assertThrows(IllegalArgumentException::class.java) { DriveContracts.name(value) }
        }
    }
    @Test fun noteEscapesMarkupWithoutEscapingLineBreaks() {
        assertEquals(mapOf("fid" to "123", "file_desc" to "&lt;b&gt;&amp;<br>next"), DriveContracts.validate("note", mapOf("fid" to "123", "file_desc" to "<b>&\nnext")))
    }
    @Test fun recycleRestoreAndClearUseDistinctPayloads() {
        val selected = mapOf("rid[0]" to "3453630900415081379")
        assertEquals(selected, DriveContracts.validate("restore", selected))
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.validate("restore", emptyMap()) }
        val clear = mapOf("confirmation" to "清空回收站", "password" to "")
        assertEquals(mapOf("password" to ""), DriveContracts.validate("clean", clear))
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.validate("clean", clear + selected) }
    }
    @Test fun permanentDeleteNeedsExactConfirmationAndNeverForwardsIt() {
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.validate("clean", mapOf("rid[0]" to "1")) }
        assertEquals(mapOf("rid[0]" to "1", "password" to "secret"), DriveContracts.validate("clean", mapOf("rid[0]" to "1", "password" to "secret", "confirmation" to "永久删除")))
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.validate("clean", mapOf("confirmation" to "永久删除")) }
    }
    @Test fun offlineDeleteNeverAcceptsFileDeletionFlag() {
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.validate("offlineDelete", mapOf("hash[0]" to "a".repeat(40), "flag" to "1")) }
        assertEquals(mapOf("hash[0]" to "a".repeat(40)), DriveContracts.validate("offlineDelete", mapOf("hash[0]" to "a".repeat(40))))
    }
    @Test fun offlineAddRejectsCredentialsAndUnsupportedProtocols() {
        listOf("file:///etc/passwd", "https://user:pass@example.com/a", "magnet:?xt=bad").forEach { url ->
            assertThrows(IllegalArgumentException::class.java) { DriveContracts.validate("offlineAdd", mapOf("url" to url, "wp_path_id" to "0")) }
        }
        assertEquals("", DriveContracts.validate("offlineAdd", mapOf("url" to "https://example.com/a", "wp_path_id" to "0"))["savepath"])
    }
    @Test fun targetsRejectSelfAndDescendants() {
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.assertTarget("12", "13", listOf("0", "12")) }
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.assertTarget("12", "12", emptyList()) }
        DriveContracts.assertTarget("12", "0", emptyList())
    }
    @Test fun globalSearchKeepsCategoryAndLabelButUsesRoot() {
        val form = NetDiskQuery(cid = "9", search = "  movie  ", searchAll = true, type = "4", label = "3", foldersOnly = true, star = "1", orderBy = "duration").toMap()
        assertEquals("0", form["cid"])
        assertEquals("movie", form["search_value"])
        assertEquals("4", form["type"])
        assertEquals("3", form["file_label"])
        assertEquals("1", form["nf"])
        assertEquals("1", form["star"])
        assertEquals("user_utime", form["o"])
        assertEquals("9", NetDiskQuery(cid = "9", label = "3", searchAll = true).toMap()["cid"])
    }
    @Test fun renamePreservesOnlyFileExtensions() {
        fun file(id: String, name: String, directory: Boolean) = NetDiskFile(
            id, "0", directory, name, null, null, 0L, null, null, null,
            null, null, false, false, false, null, null,
        )
        assertEquals(listOf("1" to "旅行9.mkv", "2" to "旅行10", "3" to "旅行11"),
            DriveContracts.renamePreview(listOf(file("1", "old.mkv", false), file("2", "folder.ext", true), file("3", ".hidden", false)), "旅行", 9, true))
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.renamePreview(emptyList(), "name", -1, true) }
    }
    @Test fun labelFormsKeepSeparatorAndRejectColorInjection() {
        assertEquals(mapOf("name[]" to "电影\u0007#abcdef"), DriveContracts.validate("labelCreate", mapOf("name[]" to " 电影 \u0007#abcdef")))
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.validate("labelEdit", mapOf("id" to "1", "name" to "label", "color" to "red;")) }
        assertEquals("2,3", DriveContracts.validate("tag", mapOf("file_ids" to "1", "file_label" to "2,3,2", "action" to "remove"))["file_label"])
    }
    @Test fun mutationsRejectMultipleFilesAndUnknownParameters() {
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.validate("move", mapOf("fid[0]" to "1", "fid[1]" to "2", "pid" to "0")) }
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.validate("star", mapOf("file_id" to "1,2", "star" to "1")) }
        assertThrows(IllegalArgumentException::class.java) { DriveContracts.validate("rename", mapOf("files_new_name[0]" to "x")) }
        assertEquals(mapOf("pid" to "0", "cname" to "新建"), DriveContracts.validate("folders", mapOf("pid" to "0", "cname" to " 新建 ")))
    }

}
