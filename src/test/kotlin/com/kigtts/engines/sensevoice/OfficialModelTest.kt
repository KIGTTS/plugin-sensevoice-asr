// SPDX-License-Identifier: GPL-3.0-only
package com.kigtts.engines.sensevoice

import com.kigtts.plugin.api.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class OfficialModelTest {
    private val entries = listOf("config.yaml", "am.mvn", "tokens.json", "model_quant.onnx")
    private val index = entries.joinToString(",", """{"Code":200,"Data":{"Files":[""", "]}}") {
        """{"Path":"$it","Size":100,"Revision":"${"1".repeat(40)}","Sha256":"${"f".repeat(64)}"}"""
    }

    @Test fun onlyTheExpectedFilesAtResolvedRevisionsCanBeDownloaded() {
        val files = OfficialModel.parse(index)
        assertEquals(entries, files.map { it.name })
        assertTrue(files.all { it.url == "https://modelscope.cn/models/iic/SenseVoiceSmall-onnx/resolve/${it.revision}/${it.name}" })
        for (bad in listOf(index.replace("am.mvn", "../am.mvn"), index.replace("100,", "999999999,"),
            index.replace("1111", "../x"), index.replace("ffff", "ZZZZ"), index.replace("tokens.json", "am.mvn"))) {
            assertTrue(runCatching { OfficialModel.parse(bad) }.isFailure)
        }
    }

    @Test fun cancelledDownloadKeepsImportsAndCleansPartialFiles() = runBlocking {
        val root = Files.createTempDirectory("sv-test").toFile()
        try {
            val env = object : PluginEnvironment {
                override val assets = root
                override val storage = PluginStorage(root)
                override suspend fun download(url: String, relativePath: String, sha256: String?): File {
                    val file = storage.file(relativePath)
                    if (url == OfficialModel.INDEX) return file.apply { writeText(index) }
                    file.writeText("partial")
                    throw CancellationException()
                }
            }
            val old = env.storage.models
            File(old, "model.onnx").writeText("imported")
            File(old, "tokens.txt").writeText("tokens")
            assertTrue(runCatching { OfficialModel.install(env) { fail() } }.exceptionOrNull() is CancellationException)
            assertEquals(old, OfficialModel.active(env.storage))
            assertTrue(env.storage.temporary.listFiles()!!.isEmpty())
            val ready = env.storage.directory("tmp/new")
            File(ready, "model.int8.onnx").writeText("new")
            File(ready, "tokens.txt").writeText("tokens")
            OfficialModel.activate(env.storage, ready)
            assertNotEquals(old, OfficialModel.active(env.storage))
            OfficialModel.preferImported(env.storage)
            assertEquals("imported", ModelFiles.find(OfficialModel.active(env.storage))!!.model.readText())
        } finally { root.deleteRecursively() }
    }

    @Test fun officialExportUsesTheSameFilesAsTheRuntime() = runBlocking {
        val input = System.getenv("SENSEVOICE_FIXTURE")?.let(::File) ?: return@runBlocking
        val env = object : PluginEnvironment {
            override val assets = input
            override val storage = PluginStorage(Files.createTempDirectory("sv-test").toFile())
            override suspend fun download(url: String, relativePath: String, sha256: String?): File {
                val file = File(input, if (url == OfficialModel.INDEX) "svon.json" else url.substringAfterLast('/'))
                if (sha256 != null) {
                    val md = MessageDigest.getInstance("SHA-256")
                    file.inputStream().use { stream ->
                        val buf = ByteArray(65536)
                        while (true) { val n = stream.read(buf); if (n < 0) break; md.update(buf, 0, n) }
                    }
                    assertEquals(sha256, md.digest().joinToString("") { "%02x".format(it) })
                }
                return file.copyTo(storage.file(relativePath))
            }
        }
        try {
            OfficialModel.install(env) {
                OfficialModel.activate(env.storage, it)
                val files = ModelFiles.find(OfficialModel.active(env.storage))!!
                assertEquals(25055, files.tokens.readLines().size)
                files.model.parentFile!!.copyRecursively(File(input, "kotlin/sensevoice"), overwrite = true)
            }
        } finally { env.storage.root.deleteRecursively() }
    }
}
