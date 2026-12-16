package com.novashop.payment.application.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HmacSignatureVerifierTest {

    private static final String KNOWN_VECTOR = "423d5f47df19542202f38c637a52b611bb55a2e800ce01339b151a5cdd2456c7";

    @Test
    void matchesKnownVector() {
        HmacSignatureVerifier verifier = new HmacSignatureVerifier("dev-mock-secret");
        String signature = verifier.sign("1700000000", "nonce-1", "{}");
        assertEquals(KNOWN_VECTOR, signature);
        assertTrue(verifier.verify("1700000000", "nonce-1", "{}", signature));
    }

    @Test
    void rejectsTamperedSignature() {
        HmacSignatureVerifier verifier = new HmacSignatureVerifier("dev-mock-secret");
        assertFalse(verifier.verify("1700000000", "nonce-1", "{}",
                "0000000000000000000000000000000000000000000000000000000000000000"));
    }

    @Test
    void differentSecretProducesDifferentSignature() {
        HmacSignatureVerifier a = new HmacSignatureVerifier("dev-mock-secret");
        HmacSignatureVerifier b = new HmacSignatureVerifier("other-secret");
        assertNotEquals(a.sign("1700000000", "nonce-1", "{}"),
                b.sign("1700000000", "nonce-1", "{}"));
    }
}
