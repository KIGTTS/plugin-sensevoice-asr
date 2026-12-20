// SPDX-License-Identifier: GPL-3.0-only
package com.kigtts.engines.sensevoice

import com.kigtts.plugin.api.PluginJson
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

/** FunASR supplies the vocabulary and CMVN separately. Keep the original graph and weights intact. */
internal object OfficialExport {
    fun prepare(source: File, ready: File) {
        val config = File(source, "config.yaml").readLines().map(String::trim)
        require(config.containsAll(listOf("model: SenseVoiceSmall", "fs: 16000", "n_mels: 80", "lfr_m: 7", "lfr_n: 6")))
        val tokens = PluginJson.parseToJsonElement(File(source, "tokens.json").readText()).jsonArray
        require(tokens.size == 25055 && tokens.first().jsonPrimitive.content == "<unk>")
        File(ready, "tokens.txt").bufferedWriter().use { out ->
            tokens.forEachIndexed { id, value ->
                val token = value.jsonPrimitive
                require(token.isString && token.content.isNotEmpty() && token.content.none { it == '\n' || it == '\r' })
                out.write("${token.content} $id\n")
            }
        }
        val stats = File(source, "am.mvn").readText()
        fun vector(tag: String): String {
            require(tag in stats)
            val values = stats.substringAfter(tag).substringAfter('[').substringBefore(']').trim().split(Regex("\\s+"))
            require(values.size == 560 && values.all { it.toFloatOrNull()?.isFinite() == true })
            return values.joinToString(",")
        }
        val metadata = linkedMapOf(
            "normalize_samples" to "0", "lfr_window_size" to "7", "lfr_window_shift" to "6",
            "version" to "2", "model_type" to "sense_voice_ctc", "model_author" to "iic",
            "vocab_size" to tokens.size.toString(), "neg_mean" to vector("<AddShift>"), "inv_stddev" to vector("<Rescale>"),
            "lang_auto" to "0", "lang_zh" to "3", "lang_en" to "4", "lang_yue" to "7",
            "lang_ja" to "11", "lang_ko" to "12", "lang_nospeech" to "13", "with_itn" to "14", "without_itn" to "15"
        )
        val model = File(ready, "model.int8.onnx")
        check(File(source, "model_quant.onnx").renameTo(model))
        require(model.inputStream().use { it.read() == 8 })
        model.appendBytes(encodeMetadata(metadata))
    }

    // ONNX ModelProto.metadata_props = repeated StringStringEntryProto, field 14, wire type 2.
    private fun encodeMetadata(values: Map<String, String>): ByteArray {
        val output = ByteArrayOutputStream()
        for ((name, value) in values) {
            val entry = ByteArrayOutputStream()
            entry.field(1, name.toByteArray())
            entry.field(2, value.toByteArray())
            output.field(14, entry.toByteArray())
        }
        return output.toByteArray()
    }

    private fun OutputStream.field(number: Int, bytes: ByteArray) {
        write((number shl 3) or 2)
        var size = bytes.size
        while (size >= 128) {
            write((size and 127) or 128)
            size = size ushr 7
        }
        write(size)
        write(bytes)
    }
}
