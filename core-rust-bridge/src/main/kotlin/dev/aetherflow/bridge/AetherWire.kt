package dev.aetherflow.bridge

import org.json.JSONArray
import org.json.JSONObject

object AetherNative {
    init {
        System.loadLibrary("aetherflow_core")
    }

    @JvmStatic external fun exchange(bytes: ByteArray): ByteArray
}

class AetherError(val code: String, message: String) : Exception(message)

object AetherWire {
    fun call(method: String, args: Any): Any? {
        val bytes = JSONObject().put("fn", method).put("args", args).toString().toByteArray()
        val out = JSONObject(String(AetherNative.exchange(bytes), Charsets.UTF_8))
        out.optJSONObject("error")?.let {
            throw AetherError(it.getString("code"), it.getString("message"))
        }
        return out.opt("ok")?.takeUnless { it == JSONObject.NULL }
    }

    fun search(query: String) = call("search", JSONObject().put("q", query)) as JSONArray

    fun fit(args: JSONObject) = call("fit", args) as? JSONArray

    fun palette(rgb: Int) = call("palette", rgb) as JSONObject
}
