package com.ateliertime.domain

/** The actual Google Play internal testing opt-in link supplied by the owner. */
object AtelierShareContent {
    const val INTERNAL_TEST_LINK =
        "https://play.google.com/apps/internaltest/4701316454174169620"

    /** User controls which WhatsApp recipient gets the draft; no automatic send. */
    fun whatsappMessage(): String =
        "Atelier Time — an art studio timer for artists\n" +
            "Join Atelier Time's Google Play internal test:\n" +
            INTERNAL_TEST_LINK
}
