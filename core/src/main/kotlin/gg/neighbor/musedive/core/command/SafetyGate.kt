// Copyright 2026 osh3772-star
// SPDX-License-Identifier: Apache-2.0
// Added in this fork (MuseDive KR); not part of upstream MuseDive. Ported from muse-phone (MIT).

package gg.neighbor.musedive.core.command

/** Words on a button that mean the press cannot be taken back. Korean first: this fork targets Korean phones. */
object RiskWords {
    private val korean = listOf(
        "보내기", "전송", "송금", "이체", "결제", "구매", "주문하기", "주문", "삭제", "지우기", "로그인",
        "탈퇴", "해지", "초기화", "게시", "업로드", "제출", "구독", "환불", "출금", "답장",
    )

    /** Topping up money, not charging a battery ("절전 모드 • 충전", "고속 충전"). */
    private val topUp = Regex("충전하기|충전금액|(금액|잔액|포인트|머니|캐시|코인|페이|선불)충전")

    private val english = Regex(
        "\\b(send|delete|remove|pay|purchase|buy|order|sign in|log in|login|transfer|post|publish|submit|unsubscribe|reset|checkout|reply)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** Longer texts are content (a message, a mail preview), not a button's name (Stardive's rule). */
    const val LONGEST_NAME_WORDS = 6

    /** The risky word in [label], or null. */
    fun find(label: String?): String? {
        if (label.isNullOrBlank()) return null
        val compact = label.replace(Regex("\\s+"), "")
        korean.firstOrNull { compact.contains(it) }?.let { return it }
        topUp.find(compact)?.let { return it.value }
        return english.find(label)?.value?.lowercase()
    }

    /** The risky word among [names] that are short enough to be control names. */
    fun findInNames(names: List<String>): String? =
        names.filter { it.trim().split(Regex("\\s+")).size <= LONGEST_NAME_WORDS }.firstNotNullOfOrNull(::find)
}

/** Fields whose own name says they hold a secret, even when the app types them as plain text. */
object SecretFields {
    private val korean = listOf("비밀번호", "인증번호", "인증코드", "보안코드", "카드번호", "주민등록번호", "주민번호")
    private val english = Regex("(?<![a-z])(password|passcode|otp|cvc|cvv|pin|card ?number|verification ?code)(?![a-z])", RegexOption.IGNORE_CASE)

    fun find(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val compact = name.replace(Regex("\\s+"), "")
        korean.firstOrNull { compact.contains(it) }?.let { return it }
        return english.find(name.replace('_', ' '))?.value?.lowercase()
    }
}

/** Phone numbers, codes, account numbers and mail addresses never leave the phone for a judgment. */
object Redact {
    private val email = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.-]+")
    private val number = Regex("\\d(?:[ .\\-]?\\d){3,}")

    fun text(s: String): String = s.replace(email, "[메일]").replace(number, "[번호]")
}

/** The judge's probabilities for one step. [requested] is null when the owner's words are unknown. */
data class Scores(val irreversible: Double, val requested: Double?)

object JudgePolicy {
    /**
     * Why this step needs the owner's yes, or null to go ahead. The judge can only add a confirmation; it never
     * removes one the word rule asks for (Open Skydive measured the same Delete press at 0.93, 0.70 and 0.36).
     */
    fun reason(ruleWord: String?, s: Scores?, irreversibleAt: Double, requestedAt: Double): Reason? = when {
        ruleWord != null -> Reason.RULE
        s == null -> null
        s.irreversible >= irreversibleAt -> Reason.IRREVERSIBLE
        s.requested != null && s.requested < requestedAt -> Reason.OFF_TASK
        else -> null
    }

    enum class Reason { RULE, IRREVERSIBLE, OFF_TASK }
}

/** A fast typed judge (TypeSafe Jev in the app). Null means it could not answer: the word rule then decides alone. */
interface Judge {
    val enabled: Boolean
    suspend fun risk(facts: Map<String, String>): Scores?
}

/** What the owner is asked on the phone. */
data class Ask(val app: String, val target: String, val reason: JudgePolicy.Reason, val alsoOffTask: Boolean)

/** A step the gate stopped. Its message goes back to Muse as the command's error. */
class GateRefused(message: String) : Exception(message)

/**
 * [PhoneActions] with a gate in front of every press that may not be undone: taps, Enter, and typing into secret
 * fields. Every command (phone.tap, phone.type, phone.key and every step of phone.run) reaches the phone through
 * here, so none of them can go around it.
 */
class GatedPhone(
    private val inner: PhoneActions,
    private val judge: Judge,
    /** Asks the owner on the phone itself. Only a finger answers: Muse has no way to say yes for them. */
    private val approver: suspend (Ask) -> Boolean,
    private val irreversibleAt: Double = 0.35,
    private val requestedAt: Double = 0.3,
) : PhoneActions by inner {
    /** The owner's own words for the running command, when Muse passed them (`user_request`). */
    @Volatile var request: String? = null

    override suspend fun tap(x: Double, y: Double, kind: TapKind, target: ScreenItem?): String? {
        if (kind !is TapKind.Long) {
            val snap = inner.snapshot()
            val under = snap?.items.orEmpty().filter { it.left <= x && x <= it.right && it.top <= y && y <= it.bottom }
            val innermost = target ?: under.minByOrNull { it.width * it.height }
            // Focusing a text field is never the irreversible step; its Enter is judged instead.
            if (innermost?.editable != true) {
                val names = (listOfNotNull(target?.text) + under.map { it.text }).distinct()
                val label = names.joinToString(" ").take(160)
                if (label.isNotBlank() && gate("tap", label, RiskWords.findInNames(names), snap)) {
                    // The card may have been up for a while: never press something other than what was approved.
                    val now = inner.snapshot()?.items.orEmpty()
                    val stillThere = names.any { name -> now.any { it.text == name && it.left <= x && x <= it.right && it.top <= y && y <= it.bottom } }
                    if (!stillThere) throw GateRefused(CHANGED)
                }
            }
        }
        return inner.tap(x, y, kind, target)
    }

    override suspend fun enter(field: TextField): String? {
        gateEnter()
        return inner.enter(field)
    }

    override suspend fun key(action: KeyAction, field: TextField?): String? {
        if (action == KeyAction.Enter) gateEnter()
        return inner.key(action, field)
    }

    override suspend fun setText(field: TextField, value: String, caret: Int): Boolean {
        guardSecret(field)
        return inner.setText(field, value, caret)
    }

    override suspend fun paste(field: TextField, text: String, replaceAll: Boolean): Boolean {
        guardSecret(field)
        return inner.paste(field, text, replaceAll)
    }

    override suspend fun imeCommit(field: TextField, text: String, replaceAll: Boolean): Boolean {
        guardSecret(field)
        return inner.imeCommit(field, text, replaceAll)
    }

    private suspend fun gateEnter() {
        val snap = inner.snapshot()
        // Only the field's placeholder is sent, never what was typed into it.
        val field = snap?.items?.firstOrNull { it.editable && it.focused }
        val name = if (field?.hint == true) field.text else "text field"
        gate("press Enter on the keyboard", name, null, snap)
    }

    private suspend fun guardSecret(field: TextField) {
        if (field.password) throw GateRefused(SECRET)
        val names = inner.snapshot()?.items.orEmpty().filter { it.editable && it.focused && it.hint }.joinToString(" ") { it.text }
        if (SecretFields.find(names) != null) throw GateRefused(SECRET)
    }

    /** True when the owner was asked and said yes; returns false when no question was needed; throws on no. */
    private suspend fun gate(action: String, target: String, ruleWord: String?, snap: ScreenSnapshot?): Boolean {
        val app = snap?.packageName.orEmpty()
        val facts = linkedMapOf("app" to app, "action" to action, "target" to Redact.text(target))
        if (judge.enabled) {
            request?.takeIf { it.isNotBlank() }?.let { facts["user_request"] = Redact.text(it.take(400)) }
            if (snap != null) facts["screen"] = screenText(snap)
        }
        val s = if (judge.enabled) judge.risk(facts) else null
        val why = JudgePolicy.reason(ruleWord, s, irreversibleAt, requestedAt) ?: return false
        val offTask = s?.requested?.let { it < requestedAt } == true
        if (!approver(Ask(app, target.take(80), why, offTask))) throw GateRefused(DECLINED)
        return true
    }

    /** Visible labels for context: no field contents, numbers or mail addresses. */
    private fun screenText(snap: ScreenSnapshot): String {
        val parts = LinkedHashSet<String>()
        var chars = 0
        for (item in snap.items) {
            if (item.editable && !item.hint || item.password) continue
            val t = Redact.text(item.text.take(120))
            if (parts.add(t)) chars += t.length
            if (parts.size >= 40 || chars >= 1200) break
        }
        return parts.joinToString(" | ")
    }

    companion object {
        const val DECLINED = "the owner declined this action on the phone's confirmation card. Do not retry it or look for another way; tell the owner."
        const val CHANGED = "the screen changed while the owner was being asked, so nothing was pressed. Read the screen again."
        const val SECRET = "this is a password, code or card number field: MuseDive KR never types into it. Ask the owner to type it themselves."
    }
}
