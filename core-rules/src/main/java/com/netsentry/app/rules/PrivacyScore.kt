/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */
package com.netsentry.app.rules

enum class Grade { A, B, C, D, E, F }

/** What the score is built from, for one app or the whole phone, over the same time range. */
data class PrivacyInputs(
    val trackerDomains: Int,
    val trackerCompanies: Int,
    /** Bytes sent with the screen off, 0..1. */
    val backgroundShare: Double,
    val countries: Int,
    /** Tracker attempts that were blocked, 0..1. */
    val trackersBlockedShare: Double,
)

/** Reasons are short machine keys; the UI turns them into text (details are Pro). */
data class PrivacyScore(val grade: Grade, val points: Int, val reasons: List<String>)

/**
 * Pure A-F privacy score (Free; per-reason details Pro). 100 points, minus: trackers (3 each, max 30),
 * tracker companies (4 each, max 20), background sending (up to 20), many countries (2 each above 3,
 * max 10); plus up to 20 back for trackers NetSentry blocked.
 */
fun privacyScore(i: PrivacyInputs): PrivacyScore {
    val reasons = mutableListOf<String>()
    var p = MAX
    val t = (i.trackerDomains * PER_TRACKER).coerceAtMost(TRACKER_CAP).also { if (it > 0) reasons += "trackers" }
    val c = (i.trackerCompanies * PER_COMPANY).coerceAtMost(COMPANY_CAP).also { if (it > 0) reasons += "companies" }
    val b = (i.backgroundShare.coerceIn(0.0, 1.0) * BG_CAP).toInt().also { if (it >= BG_NOTE) reasons += "background" }
    val k = ((i.countries - FREE_COUNTRIES).coerceAtLeast(0) * PER_COUNTRY).coerceAtMost(COUNTRY_CAP).also { if (it > 0) reasons += "countries" }
    p -= t + c + b + k
    val back = ((t + c) * i.trackersBlockedShare.coerceIn(0.0, 1.0)).toInt().coerceAtMost(BLOCK_BONUS).also { if (it > 0) reasons += "blocked" }
    p = (p + back).coerceIn(0, MAX)
    val grade = when {
        p >= A_MIN -> Grade.A
        p >= B_MIN -> Grade.B
        p >= C_MIN -> Grade.C
        p >= D_MIN -> Grade.D
        p >= E_MIN -> Grade.E
        else -> Grade.F
    }
    return PrivacyScore(grade, p, reasons)
}

private const val MAX = 100
private const val PER_TRACKER = 3
private const val TRACKER_CAP = 30
private const val PER_COMPANY = 4
private const val COMPANY_CAP = 20
private const val BG_CAP = 20
private const val BG_NOTE = 5
private const val FREE_COUNTRIES = 3
private const val PER_COUNTRY = 2
private const val COUNTRY_CAP = 10
private const val BLOCK_BONUS = 20
private const val A_MIN = 90
private const val B_MIN = 80
private const val C_MIN = 65
private const val D_MIN = 50
private const val E_MIN = 35
