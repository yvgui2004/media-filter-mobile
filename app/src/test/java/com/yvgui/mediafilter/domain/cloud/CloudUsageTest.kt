package com.yvgui.mediafilter.domain.cloud

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudUsageTest {

    @Test
    fun parsesOpenAiUsage() {
        val usage = CloudUsage.fromJson(
            JSONObject("""{"prompt_tokens":1200,"completion_tokens":34,"total_tokens":1234}"""),
        )
        assertNotNull(usage)
        assertEquals(1200, usage!!.promptTokens)
        assertEquals(34, usage.completionTokens)
        assertEquals(1234, usage.totalTokens)
        assertTrue(usage.known)
    }

    @Test
    fun acceptsInputOutputAliases() {
        val usage = CloudUsage.fromJson(
            JSONObject("""{"input_tokens":10,"output_tokens":5}"""),
        )
        assertEquals(CloudUsage(10, 5, 15), usage)
    }

    @Test
    fun fallsBackToPromptPlusCompletion() {
        val usage = CloudUsage.fromJson(
            JSONObject("""{"prompt_tokens":7,"completion_tokens":3}"""),
        )
        assertEquals(10, usage?.totalTokens)
    }

    @Test
    fun returnsNullWhenNothingReported() {
        assertNull(CloudUsage.fromJson(null))
        assertNull(CloudUsage.fromJson(JSONObject("{}")))
        assertNull(
            CloudUsage.fromJson(
                JSONObject("""{"prompt_tokens":0,"completion_tokens":0,"total_tokens":0}"""),
            ),
        )
    }

    @Test
    fun sumsUsages() {
        val sum = CloudUsage(10, 2, 12) + CloudUsage(5, 1, 6)
        assertEquals(CloudUsage(15, 3, 18), sum)
    }

    @Test
    fun estimatesCostOnlyWhenPriced() {
        val usage = CloudUsage(promptTokens = 1_000_000, completionTokens = 500_000, totalTokens = 1_500_000)
        assertNull(CloudPricing().estimate(usage))
        assertEquals(
            2.0 + 4.0,
            CloudPricing(inputPerMillion = 2.0, outputPerMillion = 8.0).estimate(usage)!!,
            0.0001,
        )
        assertNull(CloudPricing(2.0, 8.0).estimate(CloudUsage()))
    }
}
