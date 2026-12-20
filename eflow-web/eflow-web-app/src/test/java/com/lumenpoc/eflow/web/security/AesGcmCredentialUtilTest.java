package com.lumenpoc.eflow.web.security;

import java.util.Base64;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AesGcmCredentialUtilTest {
    private static final String TEST_KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void roundTripProducesDistinctCiphertextsWithRandomIv() {
        AesGcmCredentialUtil util = new AesGcmCredentialUtil(TEST_KEY);
        String c1 = util.encrypt("oms_db_pw");
        String c2 = util.encrypt("oms_db_pw");
        assertNotEquals(c1, c2, "Random IV must produce distinct ciphertexts");
        assertEquals("oms_db_pw", util.decrypt(c1));
        assertEquals("oms_db_pw", util.decrypt(c2));
    }

    @Test
    void missingKeyIsRejected() {
        assertThrows(IllegalStateException.class, () -> new AesGcmCredentialUtil(""));
        assertThrows(IllegalStateException.class, () -> new AesGcmCredentialUtil(null));
    }
}
