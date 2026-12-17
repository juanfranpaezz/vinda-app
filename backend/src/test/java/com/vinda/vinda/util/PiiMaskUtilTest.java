package com.vinda.vinda.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for PiiMaskUtil.
 * Coverage: null/empty, malformed, short, normal — both email + phone.
 */
class PiiMaskUtilTest {

    // ======= maskEmail =======

    @Test
    void maskEmail_normal_keepsFirstAndLastOfLocal() {
        assertEquals("j***n@gmail.com", PiiMaskUtil.maskEmail("juan@gmail.com"));
    }

    @Test
    void maskEmail_singleCharLocal_keepsFirstOnly() {
        assertEquals("a***@b.com", PiiMaskUtil.maskEmail("a@b.com"));
    }

    @Test
    void maskEmail_twoCharLocal_keepsFirstOnly() {
        assertEquals("a***@c.com", PiiMaskUtil.maskEmail("ab@c.com"));
    }

    @Test
    void maskEmail_null_returnsNullSentinel() {
        assertEquals("(null)", PiiMaskUtil.maskEmail(null));
    }

    @Test
    void maskEmail_empty_returnsNullSentinel() {
        assertEquals("(null)", PiiMaskUtil.maskEmail(""));
    }

    @Test
    void maskEmail_noAtSign_returnsFullyMasked() {
        assertEquals("***", PiiMaskUtil.maskEmail("notanemail"));
    }

    @Test
    void maskEmail_atAtStart_returnsFullyMasked() {
        assertEquals("***", PiiMaskUtil.maskEmail("@gmail.com"));
    }

    @Test
    void maskEmail_longLocal_keepsFirstAndLast() {
        assertEquals("j***z@example.com", PiiMaskUtil.maskEmail("juanfranciscopaezz@example.com"));
    }

    // ======= maskPhone =======

    @Test
    void maskPhone_normal_keepsFirstTwoLastTwo() {
        assertEquals("54***78", PiiMaskUtil.maskPhone("541112345678"));
    }

    @Test
    void maskPhone_null_returnsNullSentinel() {
        assertEquals("(null)", PiiMaskUtil.maskPhone(null));
    }

    @Test
    void maskPhone_empty_returnsNullSentinel() {
        assertEquals("(null)", PiiMaskUtil.maskPhone(""));
    }

    @Test
    void maskPhone_shortReturnsFullyMasked() {
        assertEquals("***", PiiMaskUtil.maskPhone("1234"));
    }

    @Test
    void maskPhone_fiveDigits_keepsFirstTwoLastTwo() {
        assertEquals("12***45", PiiMaskUtil.maskPhone("12345"));
    }
}
