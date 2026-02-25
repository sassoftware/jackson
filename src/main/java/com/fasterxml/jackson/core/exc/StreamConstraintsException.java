package com.fasterxml.jackson.core.exc;

import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.core.util.RequestPayload;

/**
 * Exception type used to indicate violations of stream constraints
 * (for example {@link com.fasterxml.jackson.core.StreamReadConstraints})
 * when reading or writing content.
 *
 * @since 2.15
 */
public class StreamConstraintsException extends StreamReadException {
    private static final long serialVersionUID = 2L;
    public StreamConstraintsException(String msg) {
        super((JsonParser) null, msg);
    }

    public StreamConstraintsException(String msg, JsonLocation loc) {
        super((JsonParser) null, msg, loc);
    }

    @Override
    /**
     * Assign originating {@link JsonParser} to this exception instance.
     * This method mutates the current exception and returns {@code this}
     * to allow fluent chaining (for example: {@code ex.withParser(p)
     * .withRequestPayload(payload)}).
     *
     * @param p Parser instance to attach to the exception
     * @return this exception instance (for chaining)
     */
    public StreamConstraintsException withParser(JsonParser p) {
        _processor = p;
        return this;
    }

    @Override
    /**
     * Assign a {@link RequestPayload} to this exception for improved
     * diagnostics. This mutates the current instance and returns it to
     * enable fluent chaining.
     *
     * @param payload payload to attach to the exception
     * @return this exception instance (for chaining)
     */
    public StreamConstraintsException withRequestPayload(RequestPayload payload) {
        _requestPayload = payload;
        return this;
    }
    
}
