// SPDX-License-Identifier: GPL-3.0-only
package com.kigtts.engines.sensevoice

import com.kigtts.plugin.api.PluginEnvironment
import com.kigtts.plugin.api.PluginJson
import com.kigtts.plugin.api.PluginStorage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.*
import java.io.File
import java.util.UUID

/** Only use the upstream quantized CPU export. Never take a URL from a remote manifest. */
internal object OfficialModel {
    private const val REPO = "iic/SenseVoiceSmall-onnx"
    const val INDEX = "https://modelscope.cn/api/v1/models/$REPO/repo/files?Revision=master&Recursive=true"
    private val sizes = linkedMapOf("config.yaml" to 65536L, "am.mvn" to 256000L,
        "tokens.json" to 2000000L, "model_quant.onnx" to 384L * 1024 * 1024)
    data class Asset(val name: String, val size: Long, val hash: String, val revision: String) {
        val url get() = "https://modelscope.cn/models/$REPO/resolve/$revision/$name"
    }

    fun parse(index: String): List<Asset> {
        val root = PluginJson.parseToJsonElement(index).jsonObject
        require(root.getValue("Code").jsonPrimitive.int == 200)
        val files = root.getValue("Data").jsonObject.getValue("Files").jsonArray
        return sizes.map { (name, limit) ->
            val file = files.single { it.jsonObject["Path"]?.jsonPrimitive?.content == name }.jsonObject
            val size = file.getValue("Size").jsonPrimitive.long
            val hash = file.getValue("Sha256").jsonPrimitive.content.lowercase()
            val revision = file.getValue("Revision").jsonPrimitive.content.lowercase()
            require(size in 1..limit && hash.matches(Regex("[a-f0-9]{64}")) && revision.matches(Regex("[a-f0-9]{40}")))
            Asset(name, size, hash, revision)
        }
    }

    fun active(storage: PluginStorage): File {
        val official = storage.file("official-sensevoice")
        return if (!storage.file("config/manual-model").exists() && ModelFiles.find(official) != null)
            official else storage.models
    }

    fun preferImported(storage: PluginStorage) {
        if (ModelFiles.find(storage.models) != null) {
            storage.configuration
            storage.file("config/manual-model").writeText("1")
        }
    }

    suspend fun install(env: PluginEnvironment, commit: suspend (File) -> Unit) {
        val folder = "tmp/official-${UUID.randomUUID()}"
        val staging = env.storage.directory(folder)
        try {
            val index = env.download(INDEX, "$folder/index.json")
            require(index.length() in 1..1024L * 1024)
            val assets = parse(index.readText())
            val ready = File(staging, "ready").apply { check(mkdir()) }
            for (asset in assets) {
                currentCoroutineContext().ensureActive()
                val file = env.download(asset.url, "$folder/${asset.name}", asset.hash)
                require(file.length() == asset.size)
            }
            currentCoroutineContext().ensureActive()
            OfficialExport.prepare(staging, ready)
            currentCoroutineContext().ensureActive()
            commit(ready)
        } finally {
            staging.deleteRecursively()
        }
    }

    fun activate(storage: PluginStorage, ready: File) {
        val target = storage.file("official-sensevoice")
        val old = storage.file("tmp/previous-${UUID.randomUUID()}")
        val marker = storage.file("config/manual-model")
        if (target.exists()) check(target.renameTo(old))
        try {
            check(ready.renameTo(target))
            if (marker.exists() && !marker.delete()) {
                check(target.renameTo(ready))
                error("manual-model")
            }
        } catch (error: Exception) {
            if (old.exists()) check(old.renameTo(target))
            throw error
        }
        if (old.exists()) old.deleteRecursively()
    }
}
