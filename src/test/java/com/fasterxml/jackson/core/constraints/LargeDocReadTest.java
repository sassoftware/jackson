package com.fasterxml.jackson.core.constraints;

import java.io.*;
import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.core.async.ByteArrayFeeder;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import com.fasterxml.jackson.core.testsupport.MockDataInput;

/**
 * Tests for {@code StreamReadConstraints.maxDocumentLength} enforcement
 * across all parser entry points.
 */
public class LargeDocReadTest extends BaseTest
{
    private static final long MAX_DOC_10K = 10_000L;

    private final JsonFactory JSON_F_DOC_10K = JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder()
                    .maxDocumentLength(MAX_DOC_10K)
                    .build())
            .build();

    private final JsonFactory JSON_F_DEFAULT = new JsonFactory();

    // Helper: generate a JSON object of at least targetBytes size
    private static String generateJSON(int targetBytes) {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        int i = 0;
        while (sb.length() < targetBytes) {
            if (i > 0) sb.append(",");
            sb.append("\"key").append(i).append("\":\"value").append(i).append("\"");
            i++;
        }
        sb.append("}");
        return sb.toString();
    }

    private static void consumeTokens(JsonParser p) throws Exception {
        while (p.nextToken() != null) { }
    }

    /*
    /**********************************************************
    /* Tests: InputStream (UTF8StreamJsonParser)
    /**********************************************************
     */

    public void testInputStreamExceedsLimit() throws Exception {
        final String doc = generateJSON((int) MAX_DOC_10K + 1000);
        byte[] bytes = doc.getBytes(StandardCharsets.UTF_8);
        try (JsonParser p = JSON_F_DOC_10K.createParser(new ByteArrayInputStream(bytes))) {
            consumeTokens(p);
            fail("expected StreamConstraintsException");
        } catch (StreamConstraintsException e) {
            verifyException(e, "Document length");
            verifyException(e, "exceeds the maximum allowed");
        }
    }

    public void testInputStreamUnderLimitSucceeds() throws Exception {
        final String doc = generateJSON(100);
        byte[] bytes = doc.getBytes(StandardCharsets.UTF_8);
        try (JsonParser p = JSON_F_DOC_10K.createParser(new ByteArrayInputStream(bytes))) {
            consumeTokens(p);
        }
    }

    /*
    /**********************************************************
    /* Tests: Reader (ReaderBasedJsonParser)
    /**********************************************************
     */

    public void testReaderExceedsLimit() throws Exception {
        final String doc = generateJSON((int) MAX_DOC_10K + 1000);
        try (JsonParser p = JSON_F_DOC_10K.createParser(new StringReader(doc))) {
            consumeTokens(p);
            fail("expected StreamConstraintsException");
        } catch (StreamConstraintsException e) {
            verifyException(e, "Document length");
            verifyException(e, "exceeds the maximum allowed");
        }
    }

    public void testReaderUnderLimitSucceeds() throws Exception {
        final String doc = generateJSON(100);
        try (JsonParser p = JSON_F_DOC_10K.createParser(new StringReader(doc))) {
            consumeTokens(p);
        }
    }

    /*
    /**********************************************************
    /* Tests: Async non-blocking (NonBlockingJsonParser)
    /**********************************************************
     */

    public void testAsyncExceedsLimit() throws Exception {
        final String doc = generateJSON((int) MAX_DOC_10K + 1000);
        byte[] bytes = doc.getBytes(StandardCharsets.UTF_8);
        try (JsonParser p = JSON_F_DOC_10K.createNonBlockingByteArrayParser()) {
            ByteArrayFeeder feeder = (ByteArrayFeeder) p.getNonBlockingInputFeeder();
            feeder.feedInput(bytes, 0, bytes.length);
            feeder.endOfInput();
            consumeTokens(p);
            fail("expected StreamConstraintsException");
        } catch (StreamConstraintsException e) {
            verifyException(e, "Document length");
            verifyException(e, "exceeds the maximum allowed");
        }
    }

    public void testAsyncUnderLimitSucceeds() throws Exception {
        final String doc = generateJSON(100);
        byte[] bytes = doc.getBytes(StandardCharsets.UTF_8);
        try (JsonParser p = JSON_F_DOC_10K.createNonBlockingByteArrayParser()) {
            ByteArrayFeeder feeder = (ByteArrayFeeder) p.getNonBlockingInputFeeder();
            feeder.feedInput(bytes, 0, bytes.length);
            feeder.endOfInput();
            consumeTokens(p);
        }
    }

    /*
    /**********************************************************
    /* Tests: DataInput fail-fast
    /**********************************************************
     */

    // [core#1570] Should fail fast when DataInput used with maxDocumentLength set
    public void testDataInputWithDocLengthLimitFails() throws Exception {
        final String doc = generateJSON(100);
        try (JsonParser p = JSON_F_DOC_10K.createParser(new MockDataInput(doc))) {
            fail("expected StreamConstraintsException");
        } catch (StreamConstraintsException e) {
            verifyException(e, "DataInput");
            verifyException(e, "maxDocumentLength");
        }
    }

    // [core#1570] DataInput without maxDocumentLength should still work
    public void testDataInputWithoutDocLengthLimitWorks() throws Exception {
        final String doc = generateJSON(100);
        try (JsonParser p = JSON_F_DEFAULT.createParser(new MockDataInput(doc))) {
            consumeTokens(p);
        }
    }

    /*
    /**********************************************************
    /* Tests: default factory (no limit)
    /**********************************************************
     */

    public void testDefaultFactoryNoLimit() throws Exception {
        // With default factory, large docs should succeed
        final String doc = generateJSON(50_000);
        byte[] bytes = doc.getBytes(StandardCharsets.UTF_8);

        // InputStream
        try (JsonParser p = JSON_F_DEFAULT.createParser(new ByteArrayInputStream(bytes))) {
            consumeTokens(p);
        }
        // Reader
        try (JsonParser p = JSON_F_DEFAULT.createParser(new StringReader(doc))) {
            consumeTokens(p);
        }
        // Async
        try (JsonParser p = JSON_F_DEFAULT.createNonBlockingByteArrayParser()) {
            ByteArrayFeeder feeder = (ByteArrayFeeder) p.getNonBlockingInputFeeder();
            feeder.feedInput(bytes, 0, bytes.length);
            feeder.endOfInput();
            consumeTokens(p);
        }
    }
}
