package com.phoneai.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class OrionSseToolAccumulatorNullTest {
    private fun delta(args: Any?, name: String? = null): JSONArray = JSONArray().put(
        JSONObject().put("index", 0).put("function", JSONObject().apply {
            if (name != null) put("name", name)
            put("arguments", args ?: JSONObject.NULL)
        })
    )

    @Test fun literalNullFragmentInCodeIsKept() {
        val acc = OrionSseToolAccumulator()
        acc.feed(delta("{\"code\":\"var car=", "python"))
        acc.feed(delta("null"))
        acc.feed(delta(";\"}"))
        val args = acc.toJson().getJSONObject(0).getJSONObject("function").getString("arguments")
        assertEquals("{\"code\":\"var car=null;\"}", args)
    }

    @Test fun jsonNullFragmentIsIgnored() {
        val acc = OrionSseToolAccumulator()
        acc.feed(delta("{\"a\":1}", "t"))
        acc.feed(delta(null))
        assertEquals("{\"a\":1}", acc.toJson().getJSONObject(0).getJSONObject("function").getString("arguments"))
    }
}
