package com.aploa.prismmail

/** FCM data values are strings; accept numeric Bundle values as well, without coercing fractions. */
internal enum class MailIdStatus { VALID, MISSING, INVALID, ACCOUNT_CHANGED }
internal data class MailIdResult(val id: Long?, val status: MailIdStatus)
internal fun parsePushMailId(value: Any?): MailIdResult {
    if (value == null) return MailIdResult(null, MailIdStatus.MISSING)
    val raw = when (value) {
        is String -> value.trim()
        is Long, is Int, is Short, is Byte -> value.toString()
        else -> return MailIdResult(null, MailIdStatus.INVALID)
    }
    if (raw.isEmpty()) return MailIdResult(null, MailIdStatus.MISSING)
    val id = raw.takeIf { it.all { c -> c in '0'..'9' } }?.toLongOrNull()?.takeIf { it > 0L }
    return MailIdResult(id, if (id == null) MailIdStatus.INVALID else MailIdStatus.VALID)
}
internal data class PushRoute(
    val id: Long?, val status: MailIdStatus, val sequence: Long,
    val account: String?,
)
