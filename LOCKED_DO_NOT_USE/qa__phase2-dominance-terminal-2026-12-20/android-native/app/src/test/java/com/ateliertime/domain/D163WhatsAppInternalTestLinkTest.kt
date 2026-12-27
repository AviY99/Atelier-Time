package com.ateliertime.domain

import org.junit.Assert.*
import org.junit.Test

class D163WhatsAppInternalTestLinkTest {
    @Test fun usesExactOwnerProvidedInternalTestingJoinLink() {
        assertEquals("https://play.google.com/apps/internaltest/4701316454174169620",
            AtelierShareContent.INTERNAL_TEST_LINK)
    }

    @Test fun whatsappDraftIncludesTheRealInviteLink() {
        assertTrue(AtelierShareContent.whatsappMessage()
            .contains(AtelierShareContent.INTERNAL_TEST_LINK))
    }

    @Test fun whatsappDraftDoesNotUseUnpublishedPublicStoreLink() {
        assertFalse(AtelierShareContent.whatsappMessage()
            .contains("/store/apps/details"))
    }

    @Test fun whatsappDraftDoesNotUseInstagram() {
        assertFalse(AtelierShareContent.whatsappMessage()
            .contains("instagram", ignoreCase = true))
    }
}
