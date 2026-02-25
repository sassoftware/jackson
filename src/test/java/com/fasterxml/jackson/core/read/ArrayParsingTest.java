package com.fasterxml.jackson.core.read;

import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.core.async.ByteArrayFeeder;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.core.testsupport.MockDataInput;

/**
 * Set of additional unit for verifying array parsing, specifically
 * edge cases.
 */
public class ArrayParsingTest
    extends com.fasterxml.jackson.core.BaseTest
{
    public void testValidEmpty() throws Exception
    {
        final String DOC = "[   \n  ]";

        JsonParser jp = createParserUsingStream(DOC, "UTF-8");
        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.END_ARRAY, jp.nextToken());
        assertNull(jp.nextToken());
        jp.close();
    }

    public void testInvalidEmptyMissingClose() throws Exception
    {
        final String DOC = "[ ";

        JsonParser jp = createParserUsingStream(DOC, "UTF-8");
        assertToken(JsonToken.START_ARRAY, jp.nextToken());

        try {
            jp.nextToken();
            fail("Expected a parsing error for missing array close marker");
        } catch (JsonParseException jex) {
            verifyException(jex, "expected close marker for ARRAY");
        }
        jp.close();
    }

    public void testInvalidMissingFieldName() throws Exception
    {
        final String DOC = "[  : 3 ] ";

        JsonParser jp = createParserUsingStream(DOC, "UTF-8");
        assertToken(JsonToken.START_ARRAY, jp.nextToken());

        try {
            jp.nextToken();
            fail("Expected a parsing error for odd character");
        } catch (JsonParseException jex) {
            verifyException(jex, "Unexpected character");
        }
        jp.close();
    }

    public void testInvalidExtraComma() throws Exception
    {
        final String DOC = "[ 24, ] ";

        JsonParser jp = createParserUsingStream(DOC, "UTF-8");
        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.VALUE_NUMBER_INT, jp.nextToken());
        assertEquals(24, jp.getIntValue());

        try {
            jp.nextToken();
            fail("Expected a parsing error for missing array close marker");
        } catch (JsonParseException jex) {
            verifyException(jex, "expected a value");
        }
        jp.close();
    }
    
    /**
     * Tests the missing value as 'null' in an array 
     * This needs enabling of the Feature.ALLOW_MISSING_VALUES in JsonParser
     * This tests both Stream based parsing and the Reader based parsing
     * @throws Exception
     */
    public void testMissingValueAsNullByEnablingFeature() throws Exception
    {
    	_testMissingValueByEnablingFeature(true);
    	_testMissingValueByEnablingFeature(false);
    }

    /**
     * Tests the missing value in an array by not enabling 
     * the Feature.ALLOW_MISSING_VALUES
     * @throws Exception
     */
    public void testMissingValueAsNullByNotEnablingFeature() throws Exception
    {
    	_testMissingValueNotEnablingFeature(true);
    	_testMissingValueNotEnablingFeature(false);
    }
    
    /**
     * Tests the not missing any value in an array by enabling the 
     * Feature.ALLOW_MISSING_VALUES in JsonParser
     * This tests both Stream based parsing and the Reader based parsing for not missing any value
     * @throws Exception
     */
    public void testNotMissingValueByEnablingFeature() throws Exception
    {
        _testNotMissingValueByEnablingFeature(true);
        _testNotMissingValueByEnablingFeature(false);
    }
    
    private void _testMissingValueByEnablingFeature(boolean useStream) throws Exception {
        String DOC = "[ \"a\",,,,\"abc\", ] ";

        JsonFactory f = JsonFactory.builder()
                .enable(JsonReadFeature.ALLOW_MISSING_VALUES)
                .build();
        JsonParser jp = useStream ? createParserUsingStream(f, DOC, "UTF-8")
   			          : createParserUsingReader(f, DOC);
        
        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
        assertEquals("a", jp.getValueAsString());
        
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.END_ARRAY, jp.nextToken());
        assertNull(jp.nextToken());
             
        jp.close();

        // And another take
        DOC = "[,] ";
        jp = useStream ? createParserUsingStream(f, DOC, "UTF-8")
                : createParserUsingReader(f, DOC);

        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.VALUE_NULL, jp.nextToken());
        assertToken(JsonToken.END_ARRAY, jp.nextToken());
        assertNull(jp.nextToken());

        jp.close();
    }
    
    private void _testMissingValueNotEnablingFeature(boolean useStream) throws Exception {
    	final String DOC = "[ \"a\",,\"abc\"] ";

    	JsonFactory f = new JsonFactory();
    	
        JsonParser jp = useStream ? createParserUsingStream(f, DOC, "UTF-8")
   			          : createParserUsingReader(f, DOC);
        
        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
        assertEquals("a", jp.getValueAsString());
        try {
	        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
	        fail("Expecting exception here");
        }
        catch(JsonParseException ex){
        	verifyException(ex, "expected a valid value", "expected a value");
        }
        jp.close();
    }
    
    private void _testNotMissingValueByEnablingFeature(boolean useStream) throws Exception {
        final String DOC = "[ \"a\",\"abc\"] ";

        JsonFactory f = JsonFactory.builder()
                .enable(JsonReadFeature.ALLOW_MISSING_VALUES)
                .build();
        JsonParser jp = useStream ? createParserUsingStream(f, DOC, "UTF-8")
   			          : createParserUsingReader(f, DOC);
        
        assertToken(JsonToken.START_ARRAY, jp.nextToken());
        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
        assertEquals("a", jp.getValueAsString());
        
        assertToken(JsonToken.VALUE_STRING, jp.nextToken());
        assertToken(JsonToken.END_ARRAY, jp.nextToken());
             
        jp.close();
    }

    /**
     * Test for CVE-2025-52999: Unlimited JSON nesting depth allows StackOverflowError DoS.
     *
     * <p>This test exhibits two distinct behaviours depending on the code under test:
     * <ul>
     *   <li><b>2.13.5</b>: the parser accepts unlimited nesting; the recursive
     *       application-side traversal ({@link #processTokenRecursively}) eventually exhausts
     *       the JVM call stack and throws {@link StackOverflowError} — the exact DoS vector
     *       described in CVE-2025-52999.</li>
     *   <li><b>Remediated build</b>: the parser itself enforces {@code DEFAULT_MAX_DEPTH = 1000}
     *       and throws {@link com.fasterxml.jackson.core.exc.StreamConstraintsException} at
     *       nesting depth 1001, long before the stack can overflow.</li>
     * </ul>
     */
    public void testCVE_2025_52999() throws Exception {
        // 20,000 nesting levels: deep enough to overflow the JVM call stack on any platform
        // (macOS default thread stack is 8 MB; ~4 Java frames per nesting level = ~80,000
        // frames, well past the ~50,000-frame ceiling).  The patched parser short-circuits
        // at depth 1001, so it never gets close to overflowing.
        final int depth = 20000;
        final String DOC = createDeepNestedDoc(depth);

        JsonParser jp = createParserUsingStream(new JsonFactory(), DOC, "UTF-8");

        try {
            // A real application would traverse the token stream with a recursive helper;
            // that is exactly the pattern that makes the CVE exploitable.
            processTokenRecursively(jp, 0);

            // If we reach here the parser accepted every nesting level without either
            // enforcing a depth limit or causing a stack overflow — unexpected either way.
            fail("CVE-2025-52999: parser silently accepted " + depth
                    + " nesting levels; expected StreamConstraintsException (remediated) "
                    + "or StackOverflowError (unpatched/vulnerable).");

        } catch (com.fasterxml.jackson.core.exc.StreamConstraintsException e) {
            // ── REMEDIATED BEHAVIOUR ──────────────────────────────────────────────────────────
            // The fix is in place: parser rejected the document at depth 1001.
            String message = e.getMessage();
            assertTrue("Exception message should mention 'Depth'", message.contains("Depth"));
            assertTrue("Exception message should mention observed depth 1001", message.contains("1001"));
            assertTrue("Exception message should mention configured limit 1000", message.contains("1000"));

        } catch (StackOverflowError e) {
            // ── CVE-2025-52999 VULNERABILITY PRESENT (2.13.5) ───────────────────────────────
            // The parser placed no depth limit on the document, so processTokenRecursively
            // exhausted the JVM call stack.  Any application that recursively processes
            // Jackson's token stream is vulnerable to this StackOverflowError DoS.
            fail("CVE-2025-52999 VULNERABILITY PRESENT: StackOverflowError after " + depth
                    + " nesting levels — parser enforces no depth limit"
                    + " (2.13.5)");
        } finally {
            try { jp.close(); } catch (Exception ignored) { }
        }
    }
    
    /**
     * Verifies that StreamReadConstraints correctly enforces a custom maxNestingDepth:
     * exactly at the limit succeeds; one beyond fails with the expected message.
     * Also exercises the getMaxNestingDepth() accessor.
     */
    public void testCustomNestingDepthConstraint() throws Exception {
        final int CUSTOM_LIMIT = 5;
        final StreamReadConstraints sc = StreamReadConstraints.builder()
                .maxNestingDepth(CUSTOM_LIMIT)
                .build();

        // Accessor must reflect the configured value
        assertEquals(CUSTOM_LIMIT, sc.getMaxNestingDepth());

        // Exactly at the limit — must NOT throw
        sc.validateNestingDepth(CUSTOM_LIMIT);

        // One over the limit — must throw with the correct message
        try {
            sc.validateNestingDepth(CUSTOM_LIMIT + 1);
            fail("Expected StreamConstraintsException for depth " + (CUSTOM_LIMIT + 1)
                    + " with limit " + CUSTOM_LIMIT);
        } catch (com.fasterxml.jackson.core.exc.StreamConstraintsException e) {
            verifyException(e, "Depth (" + (CUSTOM_LIMIT + 1) + ") exceeds the maximum allowed nesting depth (" + CUSTOM_LIMIT + ")");
        }

        // Verify that the exception message contains both the observed and configured depth
        try {
            sc.validateNestingDepth(100);
            fail("Expected StreamConstraintsException");
        } catch (com.fasterxml.jackson.core.exc.StreamConstraintsException e) {
            final String msg = e.getMessage();
            assertTrue("Message should contain actual depth", msg.contains("100"));
            assertTrue("Message should contain limit", msg.contains(String.valueOf(CUSTOM_LIMIT)));
        }
    }

    // [CVE-2025-52999] Object nesting depth limit
    public void testObjectNestingDepthLimit() throws Exception {
        final int MAX_DEPTH = 1000;
        JsonFactory f = new JsonFactory();

        // Exactly at limit — must succeed
        JsonParser p = f.createParser(deepObjectDoc(MAX_DEPTH));
        try {
            int reached = drainIterative(p);
            assertEquals("Expected to reach depth " + MAX_DEPTH, MAX_DEPTH, reached);
        } finally {
            p.close();
        }

        // One beyond limit — must be rejected
        p = f.createParser(deepObjectDoc(MAX_DEPTH + 1));
        try {
            int reached = drainIterative(p);
            fail("CVE-2025-52999 VULNERABILITY PRESENT: parser returned depth " + reached
                    + " for " + (MAX_DEPTH + 1) + "-level nested objects"
                    + " — nesting depth limit is not enforced");
        } catch (Exception e) {
            verifyException(e, "Depth");
            verifyException(e, "exceeds the maximum");
        } finally {
            p.close();
        }
    }

    // [CVE-2025-52999] DataInput parser nesting depth limit
    public void testDataInputParserDepthLimit() throws Exception {
        final int MAX_DEPTH = 1000;
        final String docStr = deepArrayDoc(MAX_DEPTH + 1);
        JsonFactory f = new JsonFactory();

        JsonParser p = createParserForDataInput(f, new MockDataInput(docStr));
        try {
            int reached = drainIterative(p);
            fail("CVE-2025-52999 VULNERABILITY PRESENT: DataInput parser returned depth " + reached
                    + " for " + (MAX_DEPTH + 1) + "-level nested arrays"
                    + " — nesting depth limit is not enforced in UTF8DataInputJsonParser");
        } catch (Exception e) {
            verifyException(e, "Depth");
            verifyException(e, "exceeds the maximum");
        } finally {
            p.close();
        }
    }

    // [CVE-2025-52999] Non-blocking parser nesting depth limit
    public void testNonBlockingParserDepthLimit() throws Exception {
        final int MAX_DEPTH = 1000;
        final byte[] doc = deepArrayDoc(MAX_DEPTH + 1).getBytes("UTF-8");
        JsonFactory f = new JsonFactory();

        JsonParser p = f.createNonBlockingByteArrayParser();
        try {
            ByteArrayFeeder feeder = (ByteArrayFeeder) p.getNonBlockingInputFeeder();
            feeder.feedInput(doc, 0, doc.length);
            feeder.endOfInput();
            JsonToken t;
            int depth = 0, maxDepth = 0;
            while ((t = p.nextToken()) != null && t != JsonToken.NOT_AVAILABLE) {
                if (t == JsonToken.START_ARRAY || t == JsonToken.START_OBJECT) {
                    if (++depth > maxDepth) maxDepth = depth;
                } else if (t == JsonToken.END_ARRAY || t == JsonToken.END_OBJECT) {
                    depth--;
                }
            }
            fail("CVE-2025-52999 VULNERABILITY PRESENT: non-blocking parser returned depth " + maxDepth
                    + " for " + (MAX_DEPTH + 1) + "-level nested arrays"
                    + " — nesting depth limit is not enforced in NonBlockingJsonParserBase");
        } catch (Exception e) {
            verifyException(e, "Depth");
            verifyException(e, "exceeds the maximum");
        } finally {
            p.close();
        }
    }

    /**
     * Recursively process JSON tokens to simulate real-world application behavior.
     * This is where StackOverflowError occurs with deeply nested JSON.
     * 
     * Many real applications use recursive patterns like this to process JSON,
     * and that's where CVE-2025-52999 becomes a critical DoS vulnerability.
     */
    private void processTokenRecursively(JsonParser parser, int depth) throws Exception {
        JsonToken token = parser.nextToken();
        if (token == null) {
            return;
        }
        
        if (token == JsonToken.START_ARRAY || token == JsonToken.START_OBJECT) {
            // Recursively process the nested structure
            // This is the pattern that causes StackOverflowError with deep nesting
            processTokenRecursively(parser, depth + 1);
        } else if (token == JsonToken.END_ARRAY || token == JsonToken.END_OBJECT) {
            // End of container
            return;
        } else {
            // Process value token
            processTokenRecursively(parser, depth);
        }
        
        // Continue processing siblings
        processTokenRecursively(parser, depth);
    }
    
    // Helper: build JSON that is {@code depth} array-levels deep: [[[...\"v\"...]]]]
    private static String deepArrayDoc(int depth) {
        StringBuilder sb = new StringBuilder(depth * 2 + 5);
        for (int i = 0; i < depth; i++) sb.append('[');
        sb.append("\"v\"");
        for (int i = 0; i < depth; i++) sb.append(']');
        return sb.toString();
    }

    // Helper: build JSON that is {@code depth} object-levels deep: {"a":{"a":...}}
    private static String deepObjectDoc(int depth) {
        StringBuilder sb = new StringBuilder(depth * 7 + 5);
        for (int i = 0; i < depth; i++) sb.append("{\"a\":");
        sb.append("\"v\"");
        for (int i = 0; i < depth; i++) sb.append('}');
        return sb.toString();
    }

    // Helper: consume all tokens iteratively and return the maximum nesting depth reached
    private static int drainIterative(JsonParser p) throws Exception {
        int depth = 0, maxDepth = 0;
        JsonToken t;
        while ((t = p.nextToken()) != null) {
            if (t == JsonToken.START_ARRAY || t == JsonToken.START_OBJECT) {
                if (++depth > maxDepth) maxDepth = depth;
            } else if (t == JsonToken.END_ARRAY || t == JsonToken.END_OBJECT) {
                depth--;
            }
        }
        return maxDepth;
    }

    /**
     * Helper method to create deeply nested JSON document
     * Creates structure like: [{"a":[{"a":[...]}]}]
     */
    private String createDeepNestedDoc(final int depth) {
        StringBuilder sb = new StringBuilder();
        sb.append("[");
        for (int i = 0; i < depth; i++) {
            sb.append("{\"a\":[");
        }
        sb.append("\"val\"");
        for (int i = 0; i < depth; i++) {
            sb.append("]}");
        }
        sb.append("]");
        return sb.toString();
    }
}
