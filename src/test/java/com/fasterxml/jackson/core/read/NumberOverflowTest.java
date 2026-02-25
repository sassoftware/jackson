package com.fasterxml.jackson.core.read;

import java.math.BigInteger;

import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.core.exc.InputCoercionException;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;

public class NumberOverflowTest
    extends com.fasterxml.jackson.core.BaseTest
{
    private final JsonFactory FACTORY = new JsonFactory();

    // NOTE: this should be long enough to trigger perf problems
    private final static int BIG_NUM_LEN = 199999;
    private final static String BIG_POS_INTEGER;
    static {
        StringBuilder sb = new StringBuilder(BIG_NUM_LEN);
        for (int i = 0; i < BIG_NUM_LEN; ++i) {
            sb.append('9');
        }
        BIG_POS_INTEGER = sb.toString();
    }

    private final static String BIG_POS_DOC = "["+BIG_POS_INTEGER+"]";
    private final static String BIG_NEG_DOC = "[ -"+BIG_POS_INTEGER+"]";

    // [Sonatype-2022-6438] numeric value size limits via StreamReadConstraints
    // Parser must reject numbers longer than DEFAULT_MAX_NUM_LEN (1000 digits) before
    // any type conversion, preventing pathological BigInteger/BigDecimal CPU consumption.
    public void testSonatype_2022_6438() throws Exception
    {
        final int maxLen = StreamReadConstraints.DEFAULT_MAX_NUM_LEN; // 1000

        // Build a number with maxLen+1 digits (1001 nines) — must be rejected
        StringBuilder sb = new StringBuilder(maxLen + 2);
        for (int i = 0; i <= maxLen; i++) sb.append('9');
        final String TOO_LONG = sb.toString();

        // Build a number with exactly maxLen digits (1000 nines) — must be accepted
        final String EXACTLY_MAX = TOO_LONG.substring(0, maxLen);

        // Build a float with a fractional part of maxLen+1 digits — must be rejected
        // e.g. "0.<1001 nines>"  => fractLen=1001, intLen=1, total=1002
        final String TOO_LONG_FLOAT = "0." + TOO_LONG;
        // A float just within the limit: "0.<999 nines>" => total digits = 1000
        final String OK_FLOAT = "0." + EXACTLY_MAX.substring(0, maxLen - 1);

        // Build a scientific-notation float whose exponent alone exceeds the limit:
        // "1e<1001 nines>" => intLen=1, fractLen=0, expLen=1001, total=1002
        final String TOO_LONG_EXP = "1e" + TOO_LONG;
        // Scientific notation just within the limit: intLen=1, expLen=999, total=1000
        final String OK_EXP = "1e" + EXACTLY_MAX.substring(0, maxLen - 1);

        for (int mode : ALL_MODES) {
            // 1. Integer one digit over the limit must throw StreamConstraintsException
            JsonParser p = createParser(FACTORY, mode, "[" + TOO_LONG + "]");
            assertToken(JsonToken.START_ARRAY, p.nextToken());
            try {
                JsonToken t = p.nextToken();
                // Vulnerability: parser silently returned the token instead of rejecting the number
                fail("Sonatype-2022-6438 VULNERABILITY PRESENT: parser returned " + t
                        + " for a " + (maxLen + 1) + "-digit integer"
                        + " — number length limit is not enforced");
            } catch (StreamConstraintsException e) {
                verifyException(e, "Number length");
                verifyException(e, "exceeds the maximum length");
            }
            p.close();

            // 2. Integer of exactly DEFAULT_MAX_NUM_LEN digits must succeed
            p = createParser(FACTORY, mode, "[" + EXACTLY_MAX + "]");
            assertToken(JsonToken.START_ARRAY, p.nextToken());
            assertToken(JsonToken.VALUE_NUMBER_INT, p.nextToken());
            assertToken(JsonToken.END_ARRAY, p.nextToken());
            p.close();

            // 3. Float whose total digit count exceeds the limit must throw StreamConstraintsException
            p = createParser(FACTORY, mode, "[" + TOO_LONG_FLOAT + "]");
            assertToken(JsonToken.START_ARRAY, p.nextToken());
            try {
                JsonToken t = p.nextToken();
                fail("Sonatype-2022-6438 VULNERABILITY PRESENT: parser returned " + t
                        + " for a float with a " + (maxLen + 1) + "-digit fraction"
                        + " — number length limit is not enforced");
            } catch (StreamConstraintsException e) {
                verifyException(e, "Number length");
                verifyException(e, "exceeds the maximum length");
            }
            p.close();

            // 4. Float whose total digit count equals the limit must succeed
            p = createParser(FACTORY, mode, "[" + OK_FLOAT + "]");
            assertToken(JsonToken.START_ARRAY, p.nextToken());
            assertToken(JsonToken.VALUE_NUMBER_FLOAT, p.nextToken());
            assertToken(JsonToken.END_ARRAY, p.nextToken());
            p.close();

            // 5. Scientific notation: exponent alone pushes total over limit — must throw
            // Attack vector: "1e<1001 nines>" — tiny mantissa, enormous exponent digit string
            p = createParser(FACTORY, mode, "[" + TOO_LONG_EXP + "]");
            assertToken(JsonToken.START_ARRAY, p.nextToken());
            try {
                JsonToken t = p.nextToken();
                fail("Sonatype-2022-6438 VULNERABILITY PRESENT: parser returned " + t
                        + " for scientific notation with a " + (maxLen + 1) + "-digit exponent"
                        + " — number length limit is not enforced");
            } catch (StreamConstraintsException e) {
                verifyException(e, "Number length");
                verifyException(e, "exceeds the maximum length");
            }
            p.close();

            // 6. Scientific notation with exponent at exactly the limit must succeed
            p = createParser(FACTORY, mode, "[" + OK_EXP + "]");
            assertToken(JsonToken.START_ARRAY, p.nextToken());
            assertToken(JsonToken.VALUE_NUMBER_FLOAT, p.nextToken());
            assertToken(JsonToken.END_ARRAY, p.nextToken());
            p.close();
        }
    }

    // [Sonatype-2022-6438] Scientific notation (exponent-only length attack) via non-blocking parser.
    // "1e<1001 nines>" has intLen=1, fractLen=0, expLen=1001 — total digits = 1002 > 1000.
    // The non-blocking parser must enforce validateFPLength at each float-completion site.
    public void testNonBlockingParserExponentLengthLimit() throws Exception
    {
        final int maxLen = StreamReadConstraints.DEFAULT_MAX_NUM_LEN; // 1000
        // intLen=1 + expLen=maxLen+1 = 1002 total digits — must be rejected
        StringBuilder sb = new StringBuilder(maxLen + 4);
        sb.append('9'); // one extra digit so TOO_LONG string is maxLen+1 nines
        for (int i = 0; i <= maxLen; i++) sb.append('9');
        final String tooLongExp = "1e" + sb.substring(0, maxLen + 1);
        final byte[] doc = ("[" + tooLongExp + "]").getBytes("UTF-8");
        JsonParser p = FACTORY.createNonBlockingByteArrayParser();
        com.fasterxml.jackson.core.async.ByteArrayFeeder feeder =
                (com.fasterxml.jackson.core.async.ByteArrayFeeder) p.getNonBlockingInputFeeder();
        feeder.feedInput(doc, 0, doc.length);
        feeder.endOfInput();
        assertToken(JsonToken.START_ARRAY, p.nextToken());
        try {
            p.nextToken(); // must throw — total FP digit length 1002 > 1000
            fail("Should not pass: scientific notation with " + (maxLen + 1) + "-digit exponent");
        } catch (StreamConstraintsException e) {
            verifyException(e, "Number length");
            verifyException(e, "exceeds the maximum length");
        }
        p.close();
    }

    public void testSimpleLongOverflow() throws Exception
    {
        BigInteger below = BigInteger.valueOf(Long.MIN_VALUE);
        below = below.subtract(BigInteger.ONE);
        BigInteger above = BigInteger.valueOf(Long.MAX_VALUE);
        above = above.add(BigInteger.ONE);

        String DOC_BELOW = below.toString() + " ";
        String DOC_ABOVE = below.toString() + " ";

        for (int mode : ALL_MODES) {
            JsonParser p = createParser(FACTORY, mode, DOC_BELOW);
            p.nextToken();
            try {
                long x = p.getLongValue();
                fail("Expected an exception for underflow (input "+p.getText()+"): instead, got long value: "+x);
            } catch (InputCoercionException e) {
                verifyException(e, "out of range of long");
            }
            p.close();

            p = createParser(mode, DOC_ABOVE);
            p.nextToken();
            try {
                long x = p.getLongValue();
                fail("Expected an exception for underflow (input "+p.getText()+"): instead, got long value: "+x);
            } catch (InputCoercionException e) {
                verifyException(e, "out of range of long");
            }
            p.close();
        }
    }

    // Note: only 4 cardinal types; `short`, `byte` and `char` use same code paths
    // Note: due to [jackson-core#493], we'll skip DataInput-backed parser

    // [jackson-core#488]
    public void testMaliciousLongOverflow() throws Exception
    {
        // With Sonatype-2022-6438 enforcement, BIG_NUM_LEN (199999) >> DEFAULT_MAX_NUM_LEN (1000),
        // so the parser now rejects the number at tokenization time before type conversion.
        // Note: MODE_DATA_INPUT skipped — 199999-byte doc exceeds the DataInput internal buffer
        // (pre-existing limitation, unrelated to this CVE fix).
        for (int mode : ALL_STREAMING_MODES) {
            for (String doc : new String[] { BIG_POS_DOC, BIG_NEG_DOC }) {
                JsonParser p = createParser(mode, doc);
                assertToken(JsonToken.START_ARRAY, p.nextToken());
                try {
                    p.nextToken();
                    fail("Should not pass");
                } catch (StreamConstraintsException e) {
                    verifyException(e, "Number length");
                    verifyException(e, "exceeds the maximum length");
                }
                p.close();
            }
        }
    }    

    // [jackson-core#488]
    public void testMaliciousIntOverflow() throws Exception
    {
        // With Sonatype-2022-6438 enforcement, BIG_NUM_LEN (199999) >> DEFAULT_MAX_NUM_LEN (1000),
        // so the parser now rejects the number at tokenization time before type conversion.
        // Note: MODE_DATA_INPUT skipped — 199999-byte doc exceeds the DataInput internal buffer
        // (pre-existing limitation, unrelated to this CVE fix).
        for (int mode : ALL_STREAMING_MODES) {
            for (String doc : new String[] { BIG_POS_DOC, BIG_NEG_DOC }) {
                JsonParser p = createParser(mode, doc);
                assertToken(JsonToken.START_ARRAY, p.nextToken());
                try {
                    p.nextToken();
                    fail("Should not pass");
                } catch (StreamConstraintsException e) {
                    verifyException(e, "Number length");
                    verifyException(e, "exceeds the maximum length");
                }
                p.close();
            }
        }
    }    

    // [jackson-core#488]
    public void testMaliciousBigIntToDouble() throws Exception
    {
        // With Sonatype-2022-6438 enforcement, BIG_NUM_LEN (199999) >> DEFAULT_MAX_NUM_LEN (1000),
        // so the parser now rejects the number at tokenization time.
        // Note: MODE_DATA_INPUT skipped — 199999-byte doc exceeds the DataInput internal buffer.
        for (int mode : ALL_STREAMING_MODES) {
            JsonParser p = createParser(mode, BIG_POS_DOC);
            assertToken(JsonToken.START_ARRAY, p.nextToken());
            try {
                p.nextToken();
                fail("Should not pass");
            } catch (StreamConstraintsException e) {
                verifyException(e, "Number length");
                verifyException(e, "exceeds the maximum length");
            }
            p.close();
        }
    }    

    // [jackson-core#488]
    public void testMaliciousBigIntToFloat() throws Exception
    {
        // With Sonatype-2022-6438 enforcement, BIG_NUM_LEN (199999) >> DEFAULT_MAX_NUM_LEN (1000),
        // so the parser now rejects the number at tokenization time.
        // Note: MODE_DATA_INPUT skipped — 199999-byte doc exceeds the DataInput internal buffer.
        for (int mode : ALL_STREAMING_MODES) {
            JsonParser p = createParser(mode, BIG_POS_DOC);
            assertToken(JsonToken.START_ARRAY, p.nextToken());
            try {
                p.nextToken();
                fail("Should not pass");
            } catch (StreamConstraintsException e) {
                verifyException(e, "Number length");
                verifyException(e, "exceeds the maximum length");
            }
            p.close();
        }
    }

    // [Sonatype-2022-6438] Non-blocking (async byte-array) parser must enforce the default
    // 1000-digit limit just like the synchronous parsers.
    public void testNonBlockingParserNumericLengthLimit() throws Exception
    {
        final byte[] doc = ("[" + BIG_POS_INTEGER + "]").getBytes("UTF-8");
        JsonParser p = FACTORY.createNonBlockingByteArrayParser();
        com.fasterxml.jackson.core.async.ByteArrayFeeder feeder =
                (com.fasterxml.jackson.core.async.ByteArrayFeeder) p.getNonBlockingInputFeeder();
        feeder.feedInput(doc, 0, doc.length);
        feeder.endOfInput();
        assertToken(JsonToken.START_ARRAY, p.nextToken());
        try {
            p.nextToken(); // the big-integer token — must throw
            fail("Should not pass");
        } catch (StreamConstraintsException e) {
            verifyException(e, "Number length");
            verifyException(e, "exceeds the maximum length");
        }
        p.close();
    }

    // [Sonatype-2022-6438] Verify StreamReadConstraints numeric API directly:
    // getMaxNumberLength(), validateIntegerLength(), validateFPLength().
    public void testCustomMaxNumberLengthConstraint() throws Exception
    {
        final int CUSTOM_LIMIT = 5;
        com.fasterxml.jackson.core.StreamReadConstraints sc =
                com.fasterxml.jackson.core.StreamReadConstraints.builder()
                        .maxNumberLength(CUSTOM_LIMIT)
                        .build();

        // Accessor must reflect the configured value
        assertEquals(CUSTOM_LIMIT, sc.getMaxNumberLength());

        // Exactly at limit — must succeed (no exception)
        sc.validateIntegerLength(CUSTOM_LIMIT);
        sc.validateFPLength(CUSTOM_LIMIT);

        // One over the limit — must throw for both integer and float paths
        try {
            sc.validateIntegerLength(CUSTOM_LIMIT + 1);
            fail("Expected StreamConstraintsException for integer length " + (CUSTOM_LIMIT + 1));
        } catch (StreamConstraintsException e) {
            verifyException(e, "Number length");
            verifyException(e, "exceeds the maximum length");
            // Message must embed both the observed length and the configured limit
            verifyException(e, String.valueOf(CUSTOM_LIMIT + 1));
            verifyException(e, String.valueOf(CUSTOM_LIMIT));
        }

        try {
            sc.validateFPLength(CUSTOM_LIMIT + 1);
            fail("Expected StreamConstraintsException for FP length " + (CUSTOM_LIMIT + 1));
        } catch (StreamConstraintsException e) {
            verifyException(e, "Number length");
            verifyException(e, "exceeds the maximum length");
        }

        // Default constraints must have DEFAULT_MAX_NUM_LEN
        assertEquals(StreamReadConstraints.DEFAULT_MAX_NUM_LEN,
                StreamReadConstraints.defaults().getMaxNumberLength());
    }
}
