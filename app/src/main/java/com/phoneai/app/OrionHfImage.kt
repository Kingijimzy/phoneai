package com.phoneai.app

import org.json.JSONObject

/** Hugging Face Inference Providers image routes tried in order with the owner's saved key; pure parsing lives here. */
internal object OrionHfImage {
    data class Attempt(val label: String, val url: String, val body: (String, Int, Int) -> String)

    val attempts: List<Attempt> = listOf(
        Attempt("Hugging Face / fal-ai FLUX.1 Krea", "https://router.huggingface.co/fal-ai/fal-ai/flux/krea") { p, w, h -> falBody(p, w, h) },
        Attempt("Hugging Face / fal-ai FLUX.1 schnell", "https://router.huggingface.co/fal-ai/fal-ai/flux/schnell") { p, w, h -> falBody(p, w, h) },
        Attempt("Hugging Face / hf-inference SDXL", "https://router.huggingface.co/hf-inference/models/stabilityai/stable-diffusion-xl-base-1.0") { p, w, h ->
            JSONObject().put("inputs", p).put("parameters", JSONObject().put("width", w).put("height", h)).toString()
        }
    )

    /** NVIDIA's hosted FLUX (build.nvidia.com): bearer nvapi key, reply carries artifacts[0].base64. */
    val nvidiaAttempts: List<Attempt> = listOf(
        Attempt("NVIDIA FLUX.1 dev", "https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.1-dev") { p, w, h ->
            JSONObject().put("prompt", p).put("width", nearest(w)).put("height", nearest(h)).put("steps", 28).put("cfg_scale", 3.5).put("seed", 0).toString()
        },
        Attempt("NVIDIA FLUX.1 schnell", "https://ai.api.nvidia.com/v1/genai/black-forest-labs/flux.1-schnell") { p, w, h ->
            JSONObject().put("prompt", p).put("width", nearest(w)).put("height", nearest(h)).put("steps", 4).put("seed", 0).toString()
        }
    )

    /** NVIDIA accepts only a fixed set of sizes; pick the closest. */
    fun nearest(v: Int): Int = intArrayOf(768, 832, 896, 960, 1024, 1088, 1152, 1216, 1280, 1344).minByOrNull { kotlin.math.abs(it - v) } ?: 1024

    private fun falBody(p: String, w: Int, h: Int): String =
        JSONObject().put("prompt", p).put("image_size", JSONObject().put("width", w).put("height", h)).put("sync_mode", true).toString()

    /** Where the picture is in a JSON reply: an https/data URL, or base64. Null when none. */
    fun locate(json: String): String? = runCatching {
        val o = JSONObject(json)
        o.optJSONArray("artifacts")?.optJSONObject(0)?.optString("base64")?.takeIf { it.isNotBlank() }?.let { return@runCatching "base64:$it" }
        val item = o.optJSONArray("images")?.optJSONObject(0)
            ?: o.optJSONArray("data")?.optJSONObject(0)
            ?: o.optJSONObject("image")
            ?: o
        item.optString("url").takeIf { it.isNotBlank() }
            ?: item.optString("b64_json").takeIf { it.isNotBlank() }?.let { "base64:$it" }
    }.getOrNull()

    /** The strongest sizes these routes accept, kept to multiples of 8 and a sane range. */
    fun dims(size: String): Pair<Int, Int> {
        val (w, h) = size.split("x").let { (it.getOrNull(0)?.toIntOrNull() ?: 1024) to (it.getOrNull(1)?.toIntOrNull() ?: 1024) }
        fun fit(v: Int) = (v.coerceIn(256, 1536) / 8) * 8
        return fit(w) to fit(h)
    }
}
