package dev.aetherflow.bridge

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BridgeTest {
    @Test
    fun sharedFixtures() {
        File("../rust-core/tests/parity_cases.jsonl").forEachLine {
            val test = JSONObject(it)
            val output = AetherWire.call(test.getString("fn"), test.get("args"))
            assertTrue(
                it,
                JSONObject()
                    .put("v", test.get("ok"))
                    .similar(JSONObject().put("v", output ?: JSONObject.NULL)),
            )
        }
    }

    @Test
    fun rejectedRequest() {
        assertThrows(AetherError::class.java) { AetherWire.call("unknown", 42) }
    }
}
