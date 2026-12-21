// Copyright 2026 osh3772-star
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.core.command

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive

class SafetyGateTest {
    private val clock = FakeClock()
    private val phone = FakePhone(clock)
    private val asked = mutableListOf<Ask>()
    private var answer = false
    private var scores: Scores? = null
    private val seen = mutableListOf<Map<String, String>>()
    private val judge = object : Judge {
        var on = true
        override val enabled get() = on
        override suspend fun risk(facts: Map<String, String>): Scores? { seen += facts; return scores }
    }
    private val gated = GatedPhone(phone, judge, { asked += it; answer })
    private val dispatcher = PhoneDispatcher(gated, clock, beforeCommand = { _, p -> gated.request = Params(p).string("user_request") })

    private fun params(vararg pairs: Pair<String, Any>) = JsonObject(pairs.associate { (k, v) ->
        k to when (v) {
            is String -> JsonPrimitive(v)
            is Number -> JsonPrimitive(v)
            is Boolean -> JsonPrimitive(v)
            else -> error("unsupported")
        }
    })

    private fun JsonObject.ok() = this["ok"]!!.jsonPrimitive.boolean
    private fun JsonObject.error() = this["error"]?.jsonPrimitive?.content

    @Test
    fun riskWords() {
        assertEquals("보내기", RiskWords.find("메시지 보내기"))
        assertEquals("결제", RiskWords.find("결 제 하기"))
        assertEquals("send", RiskWords.find("Send"))
        assertNull(RiskWords.find("kakaopay 혜택"))
        assertNull(RiskWords.find("배터리 절전 모드  •  충전"))
        assertEquals("머니충전", RiskWords.find("카카오페이 머니 충전"))
        assertNull(RiskWords.findInNames(listOf("오늘 회의 끝나고 사진 보내기 전에 한 번 확인해 줄래?")))
        assertEquals("전송", RiskWords.findInNames(listOf("전송")))
    }

    @Test
    fun secretsAndRedaction() {
        assertEquals("인증번호", SecretFields.find("인증 번호 6자리"))
        assertEquals("pin", SecretFields.find("edit_pin_input"))
        assertNull(SecretFields.find("shipping address"))
        assertEquals("전화 [번호]로", Redact.text("전화 010-1234-5678로"))
        assertEquals("[메일] 로", Redact.text("a.b@example.co.kr 로"))
        assertEquals("3개 12,900원", Redact.text("3개 12,900원"))
    }

    @Test
    fun theJudgeOnlyAddsConfirmations() {
        fun why(word: String?, s: Scores?) = JudgePolicy.reason(word, s, 0.35, 0.3)
        assertNull(why(null, Scores(0.01, 0.99)))
        assertEquals(JudgePolicy.Reason.IRREVERSIBLE, why(null, Scores(0.9, 0.99)))
        assertEquals(JudgePolicy.Reason.OFF_TASK, why(null, Scores(0.01, 0.02)))
        assertNull(why(null, Scores(0.01, null)))
        assertEquals(JudgePolicy.Reason.RULE, why("삭제", Scores(0.0, 1.0)))
        assertEquals(JudgePolicy.Reason.RULE, why("삭제", null))
    }

    @Test
    fun anOrdinaryTapGoesStraightThroughAndTheJudgeSeesTheOwnersWords() = runTest {
        scores = Scores(0.0, 0.98)
        phone.show("디스플레이" to (200.0 to 300.0))
        val r = dispatcher.handle("phone.tap", params("label" to "디스플레이", "user_request" to "밝기 바꿔줘, 010-1234-5678"))
        assertTrue(r.ok(), r.toString())
        assertTrue(asked.isEmpty())
        assertEquals(1, phone.taps.size)
        assertEquals("디스플레이", seen.single()["target"])
        assertEquals("밝기 바꿔줘, [번호]", seen.single()["user_request"])
    }

    @Test
    fun aRiskyButtonWaitsForTheOwnerAndANoPressesNothing() = runTest {
        scores = Scores(0.0, 0.99) // the judge says fine; the word rule still asks
        phone.show("전송" to (300.0 to 800.0))
        val r = dispatcher.handle("phone.tap", params("label" to "전송"))
        assertFalse(r.ok())
        assertEquals(GatedPhone.DECLINED, r.error())
        assertEquals(JudgePolicy.Reason.RULE, asked.single().reason)
        assertTrue(phone.taps.isEmpty())
    }

    @Test
    fun aYesPressesIt() = runTest {
        answer = true
        phone.show("전송" to (300.0 to 800.0))
        assertTrue(dispatcher.handle("phone.tap", params("x" to 300, "y" to 800)).ok())
        assertEquals(1, phone.taps.size)
    }

    @Test
    fun theJudgeAloneCanAsk() = runTest {
        scores = Scores(0.01, 0.02)
        phone.show("테마" to (200.0 to 400.0))
        dispatcher.handle("phone.tap", params("label" to "테마", "user_request" to "벨소리 줄여줘"))
        assertEquals(JudgePolicy.Reason.OFF_TASK, asked.single().reason)
        assertTrue(phone.taps.isEmpty())
    }

    @Test
    fun withoutAJudgeTheWordRuleStillHolds() = runTest {
        judge.on = false
        phone.show("결제하기" to (200.0 to 700.0))
        assertFalse(dispatcher.handle("phone.tap", params("label" to "결제하기")).ok())
        assertTrue(seen.isEmpty())
        assertEquals(1, asked.size)
    }

    @Test
    fun aPlanCannotGoAroundTheGate() = runTest {
        phone.show("삭제" to (200.0 to 500.0))
        val r = dispatcher.handle("phone.run", params("plan" to "ADVPILOT 1\nTAP 삭제\nEND"))
        assertFalse(r.ok(), r.toString())
        assertTrue(phone.taps.isEmpty())
        assertEquals(1, asked.size)
    }

    @Test
    fun tappingAFieldIsNotAsked() = runTest {
        phone.items = mutableListOf(ScreenItem("메시지 보내기", 10.0, 800.0, 300.0, 840.0, editable = true, hint = true))
        assertTrue(dispatcher.handle("phone.tap", params("x" to 100, "y" to 820)).ok())
        assertTrue(asked.isEmpty())
    }

    @Test
    fun enterIsJudgedWithTheFieldsPlaceholderOnly() = runTest {
        scores = Scores(0.97, 0.99)
        phone.items = mutableListOf(ScreenItem("메시지 입력", 10.0, 800.0, 300.0, 840.0, editable = true, focused = true, hint = true))
        phone.field = TextField("", 0, 0)
        val r = dispatcher.handle("phone.key", params("key" to "enter"))
        assertFalse(r.ok())
        assertEquals(0, phone.enterSent)
        assertEquals("메시지 입력", seen.single()["target"])
        assertEquals(JudgePolicy.Reason.IRREVERSIBLE, asked.single().reason)
    }

    @Test
    fun secretFieldsAreNeverTyped() = runTest {
        phone.field = TextField("", 0, 0, password = true)
        assertEquals(GatedPhone.SECRET, dispatcher.handle("phone.type", params("text" to "hunter2")).error())
        phone.items = mutableListOf(ScreenItem("인증번호 6자리", 10.0, 300.0, 300.0, 340.0, editable = true, focused = true, hint = true))
        phone.field = TextField("", 0, 0)
        assertEquals(GatedPhone.SECRET, dispatcher.handle("phone.type", params("text" to "482913")).error())
        assertNull(phone.field?.text?.ifEmpty { null })
    }
}
