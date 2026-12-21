/* NetSentry (2026) - Anupam Pradhan. Part of NetSentry, a modified version of Warden by sammyZi. Licensed under the GNU GPL v3. */

package com.netsentry.app.premium

/**
 * Play account countries where ads pay for the app, premium features open with an ad and three
 * ads buy an ad-free day. These are markets where few people pay for apps; everywhere else the
 * app has no ads at all.
 */
object AdCountries {
    val CODES: Set<String> = setOf(
        // South Asia
        "IN", "PK", "BD", "NP", "LK",
        // South-East Asia
        "ID", "PH", "VN", "TH", "MY", "MM", "KH", "LA",
        // Middle East, Turkey, Caucasus and Central Asia
        "TR", "EG", "IQ", "JO", "LB", "UZ", "KZ", "KG", "AZ", "GE", "AM",
        // Africa
        "NG", "KE", "GH", "TZ", "UG", "ET", "ZA", "DZ", "MA", "TN", "SN", "CI", "CM", "ZM", "ZW",
        // Latin America
        "BR", "MX", "CO", "AR", "PE", "CL", "EC", "BO", "PY", "GT", "DO", "HN", "SV", "NI", "VE",
        // Eastern Europe outside the EU
        "UA", "MD", "RS", "BA", "AL", "MK",
    )

    /** True when a Play country code (any case, any spaces) is an ad country. */
    fun isAdCountry(country: String): Boolean = country.trim().uppercase() in CODES
}
